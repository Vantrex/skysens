package de.vantrex.skysens.client.bi.networth;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the recorder last sent for one account and profile: the baseline of the next diff (design T074 3.3). Kept in
 * {@code config/skysens/networth/<account>/<profile>.sent.json.gz} ({@link SentStateFile}); field names are persisted.
 *
 * @param version    file format, {@link #VERSION}
 * @param origin     backend origin the events were queued for; another origin gets a full list
 * @param seq        seq of the last sent {@code networth.reading} marker, 0 before the first
 * @param lastFullAt when the last full item list was queued (epoch millis), 0 if never
 * @param items      per identity, the item as last sent
 * @param categories per category, the values last recorded and when
 * @param containers per container key, what was last sent and when
 */
public record SentState(int version, @NotNull String origin, long seq, long lastFullAt,
                        @NotNull Map<String, NetworthReading.ItemState> items,
                        @NotNull Map<String, SentCategory> categories,
                        @NotNull Map<String, SentContainer> containers) {

    public static final int VERSION = 1;

    public SentState {
        origin = origin == null ? "" : origin;
        items = items == null ? new LinkedHashMap<>() : new LinkedHashMap<>(items);
        categories = categories == null ? new LinkedHashMap<>() : new LinkedHashMap<>(categories);
        containers = containers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(containers);
    }

    /** Nothing sent yet: the next reading is a full list. */
    public static @NotNull SentState empty() {
        return new SentState(VERSION, "", 0, 0, null, null, null);
    }

    /**
     * A category's last record.
     *
     * @param values what was recorded
     * @param at     when (epoch millis)
     */
    public record SentCategory(@NotNull NetworthReading.CategoryState values, long at) {
    }

    /**
     * A container's last {@code networth.container}.
     *
     * @param hash   its content hash then
     * @param readAt its reading time then
     * @param at     when it was sent (epoch millis)
     */
    public record SentContainer(@Nullable String hash, long readAt, long at) {
    }
}
