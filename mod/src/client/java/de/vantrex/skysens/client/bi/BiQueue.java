package de.vantrex.skysens.client.bi;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The on-disk upload queue: {@code config/skysens/bi/queue/<playerUuid>/<segmentStartMillis>.jsonl[.gz]}, one JSON
 * event per line. Append-only, so it is not a {@code RepositoryRegistry} repository. See
 * {@code docs/architecture/bi.md#upload-queue}.
 * <ul>
 *     <li>Lines are appended on the queue's own daemon thread ("SkySens BI Queue"), never on the client thread, and
 *     flushed after every line, so a crash loses at most the line being written.</li>
 *     <li>The open segment is closed after {@link #MAX_EVENTS_PER_SEGMENT} events, before it would exceed the batch
 *     byte limit ({@code EventLimits.MAX_BATCH_BYTES}), or after {@link #MAX_SEGMENT_AGE_MS}.
 *     Only closed segments are uploaded. Segments left over from an earlier run are closed.</li>
 *     <li>The open segment is plain {@code .jsonl} (crash-safe appends). A closed segment is gzip-compressed on the
 *     queue thread to {@code .jsonl.gz} (written to a {@code .tmp} file and moved into place, so a crash leaves
 *     either the plain or the complete compressed file). Plain closed segments (queues of older builds, or a crash
 *     before compression) stay readable and are compressed by a sweep at start-up. The size cap counts bytes on
 *     disk.</li>
 *     <li>The queue keeps the lines opaque: it only checks that a line is a JSON object, so its format is the
 *     shared {@code EventDto}'s JSON and nothing else.</li>
 * </ul>
 * File operations are synchronized on this object; they are short (one line, one directory listing).
 */
public final class BiQueue {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    /** A segment is closed after this many events (one segment is one upload batch). */
    static final int MAX_EVENTS_PER_SEGMENT = EventLimits.MAX_BATCH_EVENTS;
    /** ... or when it is this old. */
    static final long MAX_SEGMENT_AGE_MS = 60_000L;
    /**
     * The queue holds at most this many segment files, whatever their size. Quiet play writes one tiny segment a
     * minute, so without it a backend that is away for weeks leaves a directory that is slow to list (every 30 s on
     * the queue thread, and on every uploader step). About 660 hours of play time at one segment a minute, so with compressed segments it is about equal to the default size cap.
     */
    static final int MAX_SEGMENTS = 40_000;
    /** Room left in a segment for the batch envelope ({@code {"schemaVersion":1,"events":[...]}}). */
    private static final int BATCH_ENVELOPE_BYTES = 1024;
    private static final String SUFFIX = ".jsonl";
    private static final String GZ_SUFFIX = ".jsonl.gz";
    private static final String TMP_SUFFIX = ".tmp";
    private static final Pattern SEGMENT_NAME = Pattern.compile("\\d{1,19}\\.jsonl(\\.gz)?");
    private static final Pattern ACCOUNT_DIR = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final Path root;
    private final Runnable onSegmentClosed;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread t = new Thread(runnable, "SkySens BI Queue");
        t.setDaemon(true);
        return t;
    });

    /** Segments dropped at the size cap since start, of any account ({@link #droppedSegments()}). */
    private final AtomicLong droppedSegments = new AtomicLong();

    // guarded by this
    private @Nullable UUID openAccount;
    private @Nullable Path openPath;
    private @Nullable BufferedWriter openWriter;
    private int openCount;
    private long openBytes;
    private long openedAt;

    /**
     * @param root            the queue directory ({@code config/skysens/bi/queue})
     * @param onSegmentClosed called (on the queue thread) whenever a segment was closed, to wake the uploader
     */
    BiQueue(@NotNull Path root, @NotNull Runnable onSegmentClosed) {
        this.root = root;
        this.onSegmentClosed = onSegmentClosed;
        this.thread.scheduleWithFixedDelay(this::closeIfDue, 5, 5, TimeUnit.SECONDS);
        this.thread.execute(this::compressLeftovers);
    }

    /** Appends a line to the account's open segment, asynchronously. Never blocks the caller. */
    void submit(@NotNull UUID account, @NotNull String jsonLine) {
        try {
            thread.execute(() -> append(account, jsonLine));
        } catch (RejectedExecutionException e) {
            // shutting down: the line is lost, like a crash at that moment
        }
    }

    /** Runs {@code task} on the queue thread now and then every {@code periodSeconds}. */
    void schedule(@NotNull Runnable task, long periodSeconds) {
        thread.scheduleWithFixedDelay(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                LOGGER.warn("[SkySens] BI queue task failed", e);
            }
        }, 0, periodSeconds, TimeUnit.SECONDS);
    }

    /**
     * Writes the pending lines, closes the open segment and stops the queue thread, waiting at most
     * {@code timeoutMs}. Called on game shutdown; only local disk work, so it is quick.
     */
    void shutdown(long timeoutMs) {
        try {
            thread.execute(this::closeOpen);
        } catch (RejectedExecutionException ignored) {
            return;
        }
        thread.shutdown();
        try {
            if (!thread.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)) {
                LOGGER.warn("[SkySens] BI queue did not finish writing within {} ms", timeoutMs);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void append(UUID account, String line) {
        try {
            final long lineBytes = line.getBytes(StandardCharsets.UTF_8).length + 1L;
            // a segment is one upload batch: keep it under the batch byte limit too (the envelope needs a little)
            if (openWriter != null && (!account.equals(openAccount)
                    || openBytes + lineBytes > EventLimits.MAX_BATCH_BYTES - BATCH_ENVELOPE_BYTES)) {
                closeOpen();
            }
            if (openWriter == null) {
                open(account);
            }
            openWriter.write(line);
            openWriter.write('\n');
            openWriter.flush();
            openCount++;
            openBytes += lineBytes;
            if (openCount >= MAX_EVENTS_PER_SEGMENT) {
                closeOpen();
            }
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Could not write to the BI queue ({}), event dropped", e.toString());
            closeQuietly();
        }
    }

    private void open(UUID account) throws IOException {
        final Path dir = accountDir(account);
        Files.createDirectories(dir);
        long start = System.currentTimeMillis();
        Path path = dir.resolve(start + SUFFIX);
        while (Files.exists(path) || Files.exists(dir.resolve(start + GZ_SUFFIX))) {
            path = dir.resolve(++start + SUFFIX);
        }
        openWriter = Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE);
        openPath = path;
        openAccount = account;
        openCount = 0;
        openBytes = 0;
        openedAt = System.currentTimeMillis();
    }

    private synchronized void closeIfDue() {
        if (openWriter != null && System.currentTimeMillis() - openedAt >= MAX_SEGMENT_AGE_MS) {
            closeOpen();
        }
    }

    private synchronized void closeOpen() {
        if (openWriter == null) {
            return;
        }
        final boolean empty = openCount == 0;
        final Path path = openPath;
        closeQuietly();
        if (empty && path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // an empty file is skipped by the uploader anyway
            }
            return;
        }
        if (path != null) {
            compress(path);
        }
        try {
            onSegmentClosed.run();
        } catch (RuntimeException e) {
            LOGGER.warn("[SkySens] BI segment listener failed", e);
        }
    }

    private void closeQuietly() {
        try {
            if (openWriter != null) {
                openWriter.close();
            }
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Could not close a BI queue segment ({})", e.toString());
        }
        openWriter = null;
        openPath = null;
        openAccount = null;
        openCount = 0;
    }

    // ------------------------------------------------------------------ reading (uploader thread)

    /** Closed segments of one account, oldest first. */
    synchronized List<Path> closedSegments(@NotNull UUID account) {
        final List<Path> segments = new ArrayList<>();
        final Path dir = accountDir(account);
        if (!Files.isDirectory(dir)) {
            return segments;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (SEGMENT_NAME.matcher(path.getFileName().toString()).matches() && !path.equals(openPath)
                        // a plain file next to its compressed twin is a leftover of a crash: the twin is complete
                        && !(!isGzip(path) && Files.exists(gzOf(path)))) {
                    segments.add(path);
                }
            }
        } catch (IOException e) {
            LOGGER.debug("[SkySens] Could not list the BI queue {}", dir, e);
        }
        segments.sort(Comparator.comparingLong(BiQueue::startMillis));
        return segments;
    }

    /**
     * The JSON object lines of a segment. Blank lines are ignored; a line that is not a JSON object (e.g. cut off by
     * a crash) is skipped and logged.
     */
    static List<String> readEvents(@NotNull Path segment) throws IOException {
        final List<String> events = new ArrayList<>();
        int malformed = 0;
        for (String line : readLines(segment)) {
            final String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                final JsonElement element = JsonParser.parseString(trimmed);
                if (element.isJsonObject()) {
                    events.add(trimmed);
                    continue;
                }
            } catch (JsonParseException ignored) {
                // counted below
            }
            malformed++;
        }
        if (malformed > 0) {
            LOGGER.warn("[SkySens] Skipped {} malformed line(s) in BI queue segment {}", malformed, segment.getFileName());
        }
        return events;
    }

    /**
     * The lines of a segment, plain or gzip. A plain segment the queue thread compressed since it was listed is read
     * from its compressed twin.
     */
    private static List<String> readLines(Path segment) throws IOException {
        try {
            return readLinesOf(segment);
        } catch (NoSuchFileException e) {
            if (!isGzip(segment)) {
                return readLinesOf(gzOf(segment));
            }
            throw e;
        }
    }

    private static List<String> readLinesOf(Path file) throws IOException {
        if (!isGzip(file)) {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        }
        final List<String> lines = new ArrayList<>();
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file), 8192);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    /** Deletes an uploaded (or unusable) closed segment. Returns false if the file is still there. */
    synchronized boolean delete(@NotNull Path segment) {
        if (segment.equals(openPath)) {
            return false;
        }
        try {
            Files.deleteIfExists(segment);
            if (!isGzip(segment)) {
                Files.deleteIfExists(gzOf(segment)); // compressed since the uploader listed it
            }
            return true;
        } catch (IOException e) {
            LOGGER.debug("[SkySens] Could not delete BI queue segment {}", segment.getFileName(), e);
            return false;
        }
    }

    /**
     * Writes {@code lines} as new closed segments right after {@code segment} (used to split a segment the backend
     * found too large) and deletes the original.
     */
    synchronized void split(@NotNull Path segment, @NotNull List<List<String>> parts) throws IOException {
        long start = startMillis(segment);
        final Path dir = segment.getParent();
        final List<Path> written = new ArrayList<>();
        try {
            for (List<String> part : parts) {
                Path path;
                do {
                    path = dir.resolve(++start + GZ_SUFFIX);
                } while (Files.exists(path) || Files.exists(dir.resolve(start + SUFFIX)));
                writeGzip(path, part);
                written.add(path);
            }
        } catch (IOException e) {
            for (Path path : written) {
                Files.deleteIfExists(path);
            }
            throw e;
        }
        Files.deleteIfExists(segment);
        if (!isGzip(segment)) {
            Files.deleteIfExists(gzOf(segment));
        }
    }

    // ------------------------------------------------------------------ compression (queue thread)

    /** Compresses every closed plain segment of every account (older builds, or a crash before compression). */
    private synchronized void compressLeftovers() {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (DirectoryStream<Path> accounts = Files.newDirectoryStream(root)) {
            for (Path dir : accounts) {
                if (!Files.isDirectory(dir) || !ACCOUNT_DIR.matcher(dir.getFileName().toString()).matches()) {
                    continue;
                }
                try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
                    for (Path path : files) {
                        final String name = path.getFileName().toString();
                        if (name.endsWith(TMP_SUFFIX)) {
                            Files.deleteIfExists(path); // a compression cut off by a crash
                        } else if (SEGMENT_NAME.matcher(name).matches() && !isGzip(path) && !path.equals(openPath)) {
                            compress(path);
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[SkySens] Could not compress the old BI queue segments", e);
        }
    }

    /** Replaces a closed plain segment by its gzip twin. On any failure the plain file stays (it is still valid). */
    private synchronized void compress(Path plain) {
        final Path gz = gzOf(plain);
        final Path tmp = plain.resolveSibling(gz.getFileName() + TMP_SUFFIX);
        try {
            if (!Files.exists(gz)) {
                try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(tmp), 8192)) {
                    Files.copy(plain, out);
                }
                Files.move(tmp, gz, StandardCopyOption.ATOMIC_MOVE);
            }
            Files.deleteIfExists(plain);
        } catch (IOException e) {
            LOGGER.debug("[SkySens] Could not compress BI queue segment {} ({})", plain.getFileName(), e.toString());
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // swept at the next start
            }
        }
    }

    private static void writeGzip(Path path, List<String> lines) throws IOException {
        final StringBuilder text = new StringBuilder();
        for (String line : lines) {
            text.append(line).append('\n');
        }
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(path, StandardOpenOption.CREATE_NEW), 8192)) {
            out.write(text.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static boolean isGzip(Path path) {
        return path.getFileName().toString().endsWith(".gz");
    }

    private static Path gzOf(Path plain) {
        return plain.resolveSibling(plain.getFileName() + ".gz");
    }

    /**
     * Deletes every segment of one account, the open one included, after the lines already submitted were written
     * (it runs on the queue thread behind them). Used after the player deleted their data on the backend, so nothing
     * recorded before the delete is uploaded afterwards. Blocks the caller (the uploader thread) for at most
     * {@code timeoutMs}.
     *
     * @return how many segment files were deleted, or -1 if the queue thread did not finish in time
     */
    int purge(@NotNull UUID account, long timeoutMs) {
        final CompletableFuture<Integer> done;
        try {
            done = CompletableFuture.supplyAsync(() -> purgeNow(account), thread);
        } catch (RejectedExecutionException e) {
            return -1;
        }
        try {
            return done.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        } catch (ExecutionException | TimeoutException e) {
            return -1;
        }
    }

    private synchronized int purgeNow(UUID account) {
        if (account.equals(openAccount)) {
            closeQuietly();
        }
        int deleted = 0;
        final Path dir = accountDir(account);
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (SEGMENT_NAME.matcher(path.getFileName().toString()).matches()) {
                    try {
                        Files.deleteIfExists(path);
                        deleted++;
                    } catch (IOException e) {
                        LOGGER.warn("[SkySens] Could not delete BI queue segment {} ({})", path.getFileName(),
                                e.toString());
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Could not list the BI queue {} ({})", dir, e.toString());
        }
        return deleted;
    }

    // ------------------------------------------------------------------ size and cap

    /** Bytes and segment count of one account's queue (including the open segment). */
    synchronized long[] size(@NotNull UUID account) {
        long bytes = 0;
        int count = 0;
        final Path dir = accountDir(account);
        if (Files.isDirectory(dir)) {
            try {
                for (long size : segmentSizes(dir).values()) {
                    bytes += size;
                    count++;
                }
            } catch (IOException e) {
                LOGGER.debug("[SkySens] Could not list the BI queue {}", dir, e);
            }
        }
        return new long[]{bytes, count};
    }

    /**
     * Drops the oldest closed segments of all accounts until the whole queue is at most {@code limitBytes} and
     * {@link #MAX_SEGMENTS} files.
     *
     * @return how many segments were dropped
     */
    synchronized int enforceLimit(long limitBytes) {
        if (!Files.isDirectory(root)) {
            return 0;
        }
        final List<Path> all = new ArrayList<>();
        final Map<Path, Long> sizes = new HashMap<>();
        long total = 0;
        try (DirectoryStream<Path> accounts = Files.newDirectoryStream(root)) {
            for (Path dir : accounts) {
                if (!Files.isDirectory(dir) || !ACCOUNT_DIR.matcher(dir.getFileName().toString()).matches()) {
                    continue;
                }
                for (Map.Entry<Path, Long> entry : segmentSizes(dir).entrySet()) {
                    total += entry.getValue();
                    if (!entry.getKey().equals(openPath)) {
                        all.add(entry.getKey());
                        sizes.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.debug("[SkySens] Could not list the BI queue", e);
            return 0;
        }
        int count = all.size();
        if (total <= limitBytes && count <= MAX_SEGMENTS) {
            return 0;
        }
        all.sort(Comparator.comparingLong(BiQueue::startMillis));
        int dropped = 0;
        for (Path path : all) {
            if (total <= limitBytes && count <= MAX_SEGMENTS) {
                break;
            }
            final long size = sizes.getOrDefault(path, 0L);
            try {
                Files.deleteIfExists(path);
                total -= size;
                count--;
                dropped++;
                droppedSegments.incrementAndGet();
            } catch (IOException e) {
                LOGGER.warn("[SkySens] Could not drop BI queue segment {} ({})", path.getFileName(), e.toString());
            }
        }
        return dropped;
    }

    /**
     * How many segments {@link #enforceLimit} dropped since the game started, of any account. Events were lost when it
     * grows: the networth recorder then sends its next item list in full. Any thread.
     */
    long droppedSegments() {
        return droppedSegments.get();
    }

    private Path accountDir(UUID account) {
        return root.resolve(account.toString());
    }

    /**
     * Segment files of one account directory with their sizes. Walks the directory so the sizes come with the listing
     * (on Windows without one stat call per file: 40,000 files take about 0.1 s instead of 1.3 s).
     */
    private static Map<Path, Long> segmentSizes(Path dir) throws IOException {
        final Map<Path, Long> sizes = new HashMap<>();
        Files.walkFileTree(dir, EnumSet.noneOf(FileVisitOption.class), 1,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file,
                            BasicFileAttributes attrs) {
                        if (SEGMENT_NAME.matcher(file.getFileName().toString()).matches()) {
                            sizes.put(file, attrs.size());
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException e) {
                        return FileVisitResult.CONTINUE;
                    }
                });
        return sizes;
    }

    static long startMillis(Path segment) {
        final String name = segment.getFileName().toString();
        try {
            return Long.parseLong(name.substring(0, name.indexOf('.')));
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            return Long.MAX_VALUE;
        }
    }
}
