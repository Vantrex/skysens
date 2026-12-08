package de.vantrex.skysens.backend.patchradar.domain;

import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNoteLineDto;
import de.vantrex.skysens.shared.bi.api.PatchSuggestionDto;
import java.util.ArrayList;
import java.util.List;

/** Notes and suggestions as the REST API and the push send them. */
public final class PatchNoteDtos {

    private PatchNoteDtos() {
    }

    public static PatchNoteDto dto(PatchNote note, List<Suggestion> suggestions) {
        List<PatchNoteLineDto> lines = new ArrayList<>(note.lines().size());
        for (NoteLine line : note.lines()) {
            lines.add(new PatchNoteLineDto(line.section(), line.depth(), line.text(), line.itemIds()));
        }
        List<PatchSuggestionDto> ideas = new ArrayList<>(suggestions.size());
        for (Suggestion s : suggestions) {
            ideas.add(new PatchSuggestionDto(s.itemId(), s.direction().name(), s.confidence(), s.action().name(),
                    s.price(), s.instaBuy(), s.instaSell(), s.weeklyCoins(), s.reason(), s.line()));
        }
        return new PatchNoteDto(note.threadId(), note.source().name(), note.title(), note.url(),
                note.publishedAt().toEpochMilli(), lines, ideas);
    }
}
