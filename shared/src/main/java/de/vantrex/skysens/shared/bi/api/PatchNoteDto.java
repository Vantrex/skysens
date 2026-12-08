package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * A patch note by the Hypixel Team from the SkyBlock alpha or patch notes forum (T087, {@code GET /patch-notes}).
 *
 * @param id          the forum thread id, stable: the mod remembers the newest one it alerted about
 * @param source      {@link #ALPHA} or {@link #LIVE}
 * @param title       the thread title, e.g. {@code "[December 7] Mining Remastered Alpha Testing #3"}
 * @param url         the thread on hypixel.net
 * @param publishedAt epoch millis the thread was posted
 * @param lines       the post's lines with the item ids matched in each
 * @param suggestions order suggestions for the liquid bazaar items the note moves, most confident first
 */
public record PatchNoteDto(long id, String source, String title, String url, long publishedAt,
        List<PatchNoteLineDto> lines, List<PatchSuggestionDto> suggestions) {

    /** Notes from the SkyBlock alpha network forum. */
    public static final String ALPHA = "ALPHA";
    /** Notes from the SkyBlock patch notes forum (released changes). */
    public static final String LIVE = "LIVE";
}
