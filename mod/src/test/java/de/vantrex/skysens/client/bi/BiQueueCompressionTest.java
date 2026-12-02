package de.vantrex.skysens.client.bi;

import com.google.gson.Gson;
import de.vantrex.skysens.shared.bi.api.EventDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiQueueCompressionTest {

    private static final UUID ACCOUNT = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final Gson GSON = new Gson();

    @TempDir
    Path root;

    private Path dir() {
        return root.resolve(ACCOUNT.toString());
    }

    private static List<String> lines(int n, String tag) {
        final List<String> lines = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            lines.add("{\"eventId\":\"" + tag + i + "\",\"type\":\"drop.item\"}");
        }
        return lines;
    }

    private List<String> fileNames() throws IOException {
        try (Stream<Path> files = Files.list(dir())) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void closedSegmentIsCompressedAndReadBack() throws IOException {
        final BiQueue queue = new BiQueue(root, () -> { });
        final List<String> lines = lines(50, "a");
        for (String line : lines) {
            queue.submit(ACCOUNT, line);
        }
        queue.shutdown(5000);

        final List<String> names = fileNames();
        assertEquals(1, names.size(), names.toString());
        assertTrue(names.getFirst().endsWith(".jsonl.gz"), names.toString());
        final List<Path> segments = new BiQueue(root, () -> { }).closedSegments(ACCOUNT);
        assertEquals(1, segments.size());
        assertEquals(lines, BiQueue.readEvents(segments.getFirst()));
    }

    @Test
    void openSegmentStaysPlain() throws Exception {
        final BiQueue queue = new BiQueue(root, () -> { });
        queue.submit(ACCOUNT, lines(1, "x").getFirst());
        // the append runs on the queue thread: wait until the file is there
        for (int i = 0; i < 100 && !Files.isDirectory(dir()); i++) {
            Thread.sleep(20);
        }
        Thread.sleep(100);
        final List<String> names = fileNames();
        assertEquals(1, names.size());
        assertTrue(names.getFirst().endsWith(".jsonl"), names.toString());
        assertTrue(queue.closedSegments(ACCOUNT).isEmpty());
        queue.shutdown(5000);
    }

    @Test
    void plainSegmentsOfOlderBuildsAreReadableAndGetCompressed() throws IOException {
        Files.createDirectories(dir());
        final List<String> lines = lines(10, "old");
        final Path plain = dir().resolve("1000.jsonl");
        Files.write(plain, lines, StandardCharsets.UTF_8);

        // readable as it is, before any sweep
        assertEquals(lines, BiQueue.readEvents(plain));

        final BiQueue queue = new BiQueue(root, () -> { });
        queue.shutdown(5000); // runs the start-up sweep on the queue thread first
        assertEquals(List.of("1000.jsonl.gz"), fileNames());
        assertEquals(lines, BiQueue.readEvents(dir().resolve("1000.jsonl.gz")));
    }

    @Test
    void readingAPlainPathCompressedMeanwhileFallsBackToTheTwin() throws IOException {
        Files.createDirectories(dir());
        final Path gz = dir().resolve("2000.jsonl.gz");
        final List<String> lines = lines(3, "t");
        try (var out = new GZIPOutputStream(Files.newOutputStream(gz))) {
            out.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(lines, BiQueue.readEvents(dir().resolve("2000.jsonl")));
    }

    @Test
    void deleteRemovesBothVariantsAndTwinsAreListedOnce() throws IOException {
        Files.createDirectories(dir());
        Files.write(dir().resolve("3000.jsonl"), lines(1, "d"), StandardCharsets.UTF_8);
        Files.write(dir().resolve("3000.jsonl.gz"), new byte[]{1}); // crash between move and delete
        Files.write(dir().resolve("3000.jsonl.gz.tmp"), new byte[]{1}); // never listed
        final BiQueue queue = new BiQueue(root, () -> { });
        // do not run the sweep's effect on this check: list immediately is racy, so check via a fresh listing helper
        queue.shutdown(5000);
        // the sweep dropped the stale plain twin and the tmp
        assertEquals(List.of("3000.jsonl.gz"), fileNames());

        final BiQueue again = new BiQueue(root, () -> { });
        final List<Path> listed = again.closedSegments(ACCOUNT);
        assertEquals(1, listed.size());
        assertTrue(again.delete(dir().resolve("3000.jsonl")));
        assertTrue(fileNames().isEmpty());
        again.shutdown(1000);
    }

    @Test
    void splitWritesCompressedParts() throws IOException {
        Files.createDirectories(dir());
        final Path plain = dir().resolve("4000.jsonl");
        final List<String> lines = lines(4, "s");
        Files.write(plain, lines, StandardCharsets.UTF_8);
        final BiQueue queue = new BiQueue(root, () -> { });
        queue.split(plain, List.of(lines.subList(0, 2), lines.subList(2, 4)));
        queue.shutdown(1000);
        assertEquals(List.of("4001.jsonl.gz", "4002.jsonl.gz"), fileNames());
        assertEquals(lines.subList(0, 2), BiQueue.readEvents(dir().resolve("4001.jsonl.gz")));
        assertEquals(lines.subList(2, 4), BiQueue.readEvents(dir().resolve("4002.jsonl.gz")));
    }

    @Test
    void startMillisHandlesBothSuffixes() {
        assertEquals(1234L, BiQueue.startMillis(Path.of("1234.jsonl")));
        assertEquals(1234L, BiQueue.startMillis(Path.of("1234.jsonl.gz")));
    }

    @Test
    void capAndFileLimitCountCompressedBytesOnDisk() throws IOException {
        final BiQueue queue = new BiQueue(root, () -> { });
        Files.createDirectories(dir());
        // three compressed segments of known on-disk size
        final byte[] noise = new byte[10_000];
        new Random(1).nextBytes(noise);
        for (int i = 1; i <= 3; i++) {
            Files.write(dir().resolve(i + ".jsonl.gz"), noise);
        }
        final long[] size = queue.size(ACCOUNT);
        assertEquals(30_000L, size[0]);
        assertEquals(3L, size[1]);
        assertEquals(1, queue.enforceLimit(25_000)); // drops only the oldest
        assertEquals(List.of("2.jsonl.gz", "3.jsonl.gz"), fileNames());
        assertEquals(0, queue.enforceLimit(20_000));
        queue.shutdown(1000);
        assertFalse(Files.exists(dir().resolve("1.jsonl.gz")));
    }

    @Test
    void fileLimitDropsTheOldestBeyondMaxSegments() throws IOException {
        final BiQueue queue = new BiQueue(root, () -> { });
        Files.createDirectories(dir());
        final byte[] tiny = {1};
        for (int i = 1; i <= BiQueue.MAX_SEGMENTS + 2; i++) {
            Files.write(dir().resolve(i + ".jsonl.gz"), tiny);
        }
        assertEquals(2, queue.enforceLimit(Long.MAX_VALUE));
        assertEquals(BiQueue.MAX_SEGMENTS, queue.size(ACCOUNT)[1]);
        assertFalse(Files.exists(dir().resolve("2.jsonl.gz")));
        assertTrue(Files.exists(dir().resolve("3.jsonl.gz")));
        queue.shutdown(5000);
    }

    /** Not an assertion of exact numbers: measures a realistic event mix and prints the result (see the PR). */
    @Test
    void measureRealisticMix() throws IOException {
        final Random rnd = new Random(42);
        final String session = UUID.randomUUID().toString();
        final String profile = UUID.randomUUID().toString();
        final String[] items = {"ENCHANTED_DIAMOND", "SUPERIOR_FRAGMENT", "WISE_FRAGMENT", "NECRON_HANDLE",
                "ENCHANTED_COAL", "RECOMBOBULATOR_3000", "WITHER_ESSENCE", "ENCHANTED_GOLD", "MITHRIL_ORE"};
        final String[] reasons = {"NPC_SELL", "BAZAAR", "DROP", "AH", "BANK", "TRADE"};
        final long base = 1_780_000_000_000L;

        // heavy hour: mix per hour
        final List<EventDto> hour = new ArrayList<>();
        long t;
        for (int i = 0; i < 700; i++) { // drops
            t = base + i * 3_600_000L / 700;
            hour.add(new EventDto(UUID.randomUUID().toString(), "drop.item", "DELTA", t, null, profile, session,
                    "dungeon", "Catacombs F7", items[rnd.nextInt(items.length)], (double) (1 + rnd.nextInt(64)),
                    Math.round(rnd.nextDouble() * 5_000_000) / 10.0, "chat",
                    Map.of("rarity", "RARE", "magicFind", "250", "activity", "DUNGEON")));
        }
        for (int i = 0; i < 700; i++) { // coins
            t = base + i * 3_600_000L / 700 + 1500;
            hour.add(new EventDto(UUID.randomUUID().toString(), "coins.change", "DELTA", t, null, profile, session,
                    "dungeon", "Catacombs F7", reasons[rnd.nextInt(reasons.length)], null,
                    Math.round((rnd.nextDouble() - 0.3) * 8_000_000) / 10.0, "sidebar", null));
        }
        for (int i = 0; i < 60; i++) { // purse snapshots
            t = base + i * 60_000L;
            hour.add(new EventDto(UUID.randomUUID().toString(), "coins.purse", "SNAPSHOT", t, null, profile, session,
                    "dungeon", null, null, Math.round(rnd.nextDouble() * 900_000_000) / 10.0, null, "sidebar", null));
        }
        for (int i = 0; i < 150; i++) { // bazaar and ah
            t = base + i * 24_000L;
            final boolean bz = i % 3 != 0;
            hour.add(new EventDto(UUID.randomUUID().toString(), bz ? "bazaar.order.filled" : "ah.sold", "MARK", t,
                    null, profile, session, "hub", "Bazaar Alley", items[rnd.nextInt(items.length)],
                    (double) (1 + rnd.nextInt(1000)), Math.round(rnd.nextDouble() * 9_000_000) / 10.0, "chat",
                    bz ? Map.of("side", "SELL", "unitPrice", "1234.5") : Map.of("auctionId", UUID.randomUUID().toString())));
        }
        for (int i = 0; i < 12; i++) { // time.active every 5 min
            t = base + (i + 1) * 300_000L;
            hour.add(new EventDto(UUID.randomUUID().toString(), "time.active", "SPAN", t, 300_000L, profile, session,
                    "dungeon", null, "dungeon", null, null, "client", null));
        }
        hour.add(new EventDto(UUID.randomUUID().toString(), "session.start", "MARK", base, null, profile, session,
                null, null, null, null, null, "client", Map.of("modVersion", "1.0.4-alpha.1", "reason", "JOIN")));

        // order like a real stream: by time
        hour.sort((a, b) -> Long.compare(a.occurredAt(), b.occurredAt()));
        final List<String> all = new ArrayList<>();
        for (EventDto e : hour) {
            all.add(GSON.toJson(e));
        }

        // segmented as the queue does: a segment closes after 60 s (or 500 events), so heavy play gives ~1 per minute
        long plainBytes = 0;
        long gzBytes = 0;
        int segments = 0;
        int from = 0;
        while (from < all.size()) {
            final long windowEnd = hour.get(from).occurredAt() + 60_000L;
            int to = from;
            while (to < all.size() && to - from < 500 && hour.get(to).occurredAt() < windowEnd) {
                to++;
            }
            final List<String> part = all.subList(from, to);
            final Path plain = root.resolve("m" + from + ".jsonl");
            final Path p = root.resolve("m" + from + ".jsonl.gz");
            Files.write(plain, part, StandardCharsets.UTF_8);
            try (var out = new GZIPOutputStream(Files.newOutputStream(p))) {
                Files.copy(plain, out);
            }
            plainBytes += Files.size(plain);
            gzBytes += Files.size(p);
            segments++;
            from = to;
        }
        final double ratio = (double) plainBytes / gzBytes;
        final double avgEvent = (double) plainBytes / all.size();
        final double mb = 50.0 * 1024 * 1024;
        System.out.printf("BI-QUEUE-MEASURE events/h=%d segments/h=%d avgEventBytes=%.1f plainKB/h=%.1f gzKB/h=%.1f ratio=%.2f "
                        + "hoursPlain50MB=%.1f hoursGz50MB=%.1f%n",
                all.size(), segments, avgEvent, plainBytes / 1024.0, gzBytes / 1024.0, ratio,
                mb / plainBytes, mb / gzBytes);
        assertTrue(ratio > 3.0, "ratio " + ratio);
    }
}
