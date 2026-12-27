package de.vantrex.skysens.client.bi.networth;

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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Reads and writes a {@link SentState} as gzipped JSON ({@code <profile>.sent.json.gz}), atomically like the snapshot
 * store. A damaged file is renamed {@code .broken-<millis>} and read as "nothing sent" (the next reading is a full
 * list).
 */
public final class SentStateFile {

    /** File name suffix next to the snapshot store's {@code <profile>.json.gz}. Persisted name. */
    public static final String SUFFIX = ".sent.json.gz";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private SentStateFile() {
    }

    public static void write(@NotNull Path file, @NotNull SentState state) throws IOException {
        Files.createDirectories(file.getParent());
        final Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(tmp));
             Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            GSON.toJson(state, writer);
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** The state in the file; {@link SentState#empty()} if it is missing or damaged. */
    public static @NotNull SentState read(@NotNull Path file) {
        if (!Files.isRegularFile(file)) {
            return SentState.empty();
        }
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file));
             Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            final SentState parsed = GSON.fromJson(reader, SentState.class);
            if (parsed == null) {
                throw new JsonParseException("empty file");
            }
            return valid(parsed);
        } catch (IOException | RuntimeException e) {
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis()),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // it stays; the next write replaces it
            }
            return SentState.empty();
        }
    }

    /** Drops entries Gson left incomplete; a newer file format counts as nothing sent. */
    static @NotNull SentState valid(@NotNull SentState state) {
        if (state.version() != SentState.VERSION) {
            return SentState.empty();
        }
        final Map<String, NetworthReading.ItemState> items = new LinkedHashMap<>();
        state.items().forEach((uid, item) -> {
            if (uid != null && item != null && item.uid() != null && item.key() != null && item.container() != null
                    && item.name() != null) {
                items.put(uid, item);
            }
        });
        if (items.size() != state.items().size()) {
            // an item the backend has but we don't know any more could never be removed: start over with a full list
            return new SentState(SentState.VERSION, state.origin(), state.seq(), 0, items, null, null);
        }
        final Map<String, SentState.SentCategory> categories = new LinkedHashMap<>();
        state.categories().forEach((key, category) -> {
            if (key != null && category != null && category.values() != null && category.values().category() != null) {
                categories.put(key, category);
            }
        });
        final Map<String, SentState.SentContainer> containers = new LinkedHashMap<>();
        state.containers().forEach((key, container) -> {
            if (key != null && container != null) {
                containers.put(key, container);
            }
        });
        return new SentState(SentState.VERSION, state.origin(), state.seq(), state.lastFullAt(), items, categories,
                containers);
    }
}
