package de.vantrex.skysens.backend.patchradar.application.port.in;

import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import java.util.List;
import java.util.Map;

/** The stored patch notes ({@code GET /patch-notes}). */
public interface PatchNotesQuery {

    /** Most notes {@link #recent(int)} answers. */
    int MAX_LIMIT = 50;

    /** The newest {@code limit} notes (1 to {@link #MAX_LIMIT}), newest first. */
    RecentPatchNotes recent(int limit);

    /**
     * @param etag      strong validator of this answer, quoted: changes whenever a note, its lines or its items do
     * @param notes     newest first
     * @param itemNames display name of every item id the notes name
     */
    record RecentPatchNotes(String etag, List<PatchNote> notes, Map<String, String> itemNames) {

        public RecentPatchNotes {
            notes = List.copyOf(notes);
            itemNames = Map.copyOf(itemNames);
        }
    }
}
