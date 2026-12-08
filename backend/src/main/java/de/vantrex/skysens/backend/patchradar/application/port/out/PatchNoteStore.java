package de.vantrex.skysens.backend.patchradar.application.port.out;

import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** The {@code patch_note} table. Only the poller writes it. */
public interface PatchNoteStore {

    /** Of {@code threadIds}, the stored ones, each with whether its note is complete. */
    Map<Long, Boolean> stored(Collection<Long> threadIds);

    /** Inserts or replaces the note with its thread id. */
    void save(PatchNote note);

    /** The newest {@code limit} notes by publish time, newest first. */
    List<PatchNote> recent(int limit);

    /** Every stored note (for matching them again when the item names change). */
    List<PatchNote> all();
}
