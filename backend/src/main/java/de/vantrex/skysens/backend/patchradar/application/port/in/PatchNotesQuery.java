package de.vantrex.skysens.backend.patchradar.application.port.in;

import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.backend.patchradar.domain.Suggestion;
import java.util.List;
import java.util.Map;

/** The stored patch notes with their order suggestions ({@code GET /public/patch-notes}). */
public interface PatchNotesQuery {

    /** Most notes {@link #recent(int, String)} answers. */
    int MAX_LIMIT = 50;

    /**
     * The newest {@code limit} notes (1 to {@link #MAX_LIMIT}), newest first.
     *
     * @param clientAddress the caller's address, for the rate limit
     * @throws de.vantrex.skysens.backend.common.error.ApiException 429 when the address asks too often
     */
    RecentPatchNotes recent(int limit, String clientAddress);

    /**
     * @param etag        strong validator of this answer, quoted: changes whenever a note, its items or its
     *                    suggestions (with the bazaar prices) do
     * @param notes       newest first
     * @param itemNames   display name of every item id the notes name
     * @param suggestions per thread id, most confident first; empty for notes without any
     */
    record RecentPatchNotes(String etag, List<PatchNote> notes, Map<String, String> itemNames,
            Map<Long, List<Suggestion>> suggestions) {

        public RecentPatchNotes {
            notes = List.copyOf(notes);
            itemNames = Map.copyOf(itemNames);
            suggestions = Map.copyOf(suggestions);
        }

        /** The suggestions of {@code note}, empty if none. */
        public List<Suggestion> suggestionsOf(PatchNote note) {
            return suggestions.getOrDefault(note.threadId(), List.of());
        }
    }
}
