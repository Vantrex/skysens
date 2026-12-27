package de.vantrex.skysens.client.skyblock.networth;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The on-disk form of one account's snapshot store for one profile: gzipped JSON,
 * {@code config/skysens/networth/<account uuid>/<profile id>.json.gz}. Field names are persisted. Written atomically
 * (temp file, then move). No Minecraft types, unit tested.
 *
 * @param version    format version, {@link #VERSION}
 * @param containers the latest snapshot per container
 * @param scalars    purse (and banks once known)
 */
public record SnapshotFile(int version, @NotNull List<ContainerSnapshot> containers, @NotNull List<ScalarReading> scalars) {

    public static final int VERSION = 1;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public SnapshotFile {
        containers = containers == null ? List.of() : List.copyOf(containers);
        scalars = scalars == null ? List.of() : List.copyOf(scalars);
    }

    /** Writes the file atomically: {@code <file>.tmp}, then moved over the old one. */
    public void write(@NotNull Path file) throws IOException {
        Files.createDirectories(file.getParent());
        final Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(tmp));
             Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            GSON.toJson(this, writer);
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Reads a file. A file that can't be read or parsed is renamed {@code <file>.broken-<millis>} and an empty store
     * is returned; a missing file is an empty store.
     */
    public static @NotNull SnapshotFile read(@NotNull Path file) {
        if (!Files.isRegularFile(file)) {
            return empty();
        }
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file));
             Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            final SnapshotFile parsed = GSON.fromJson(reader, SnapshotFile.class);
            if (parsed == null) {
                throw new JsonParseException("empty file");
            }
            return parsed.valid();
        } catch (IOException | RuntimeException e) {
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis()),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // it stays; the next save replaces it
            }
            return empty();
        }
    }

    public static @NotNull SnapshotFile empty() {
        return new SnapshotFile(VERSION, List.of(), List.of());
    }

    /** Drops entries Gson left incomplete (unknown enum names from a newer version, missing fields). */
    private SnapshotFile valid() {
        final List<ContainerSnapshot> goodContainers = this.containers.stream()
                .filter(c -> c != null && c.key() != null && c.kind() != null && c.items() != null
                        && c.items().stream().allMatch(i -> i != null && i.itemId() != null && i.name() != null
                        && i.data() != null && i.lastLoreLine() != null))
                .map(c -> new ContainerSnapshot(c.key(), c.kind(), c.title() == null ? "" : c.title(), c.items(),
                        c.readAt(), c.source() == null ? "" : c.source()))
                .toList();
        final List<ScalarReading> goodScalars = this.scalars.stream()
                .filter(s -> s != null && s.kind() != null)
                .map(s -> new ScalarReading(s.kind(), s.value(), s.readAt(), s.source() == null ? "" : s.source()))
                .toList();
        return new SnapshotFile(this.version, goodContainers, goodScalars);
    }
}
