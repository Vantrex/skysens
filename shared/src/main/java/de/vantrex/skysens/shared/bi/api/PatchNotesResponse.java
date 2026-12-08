package de.vantrex.skysens.shared.bi.api;

import java.util.List;
import java.util.Map;

/**
 * {@code GET /patch-notes} (T087): the newest patch notes, newest first.
 *
 * @param notes     at most {@link QueryParams#LIMIT} notes (default 20, at most 50)
 * @param itemNames display name of every item id the notes' lines name (Hypixel's items resource)
 */
public record PatchNotesResponse(List<PatchNoteDto> notes, Map<String, String> itemNames) {
}
