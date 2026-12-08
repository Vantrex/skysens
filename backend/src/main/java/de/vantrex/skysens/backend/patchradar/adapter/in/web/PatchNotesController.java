package de.vantrex.skysens.backend.patchradar.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.patchradar.application.port.in.PatchNotesQuery;
import de.vantrex.skysens.backend.patchradar.application.port.in.PatchNotesQuery.RecentPatchNotes;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNoteLineDto;
import de.vantrex.skysens.shared.bi.api.PatchNotesResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

/**
 * {@code GET /api/v1/patch-notes}: the newest Hypixel Team patch notes with the items they name (T087). Login required
 * (the bearer filter covers every {@code /api/v1} path outside {@code /public}). A matching {@code If-None-Match} gets
 * 304, so the mod's poll costs no body while nothing changed.
 */
@RestController
public class PatchNotesController {

    static final int DEFAULT_LIMIT = 20;

    private final PatchNotesQuery notes;

    PatchNotesController(PatchNotesQuery notes) {
        this.notes = notes;
    }

    @GetMapping(ApiPaths.PATCH_NOTES)
    public ResponseEntity<PatchNotesResponse> recent(AuthenticatedPlayer player, WebRequest request,
            @RequestParam(value = QueryParams.LIMIT, required = false) String limit) {
        RecentPatchNotes recent = notes.recent(Params.limit(limit, DEFAULT_LIMIT, PatchNotesQuery.MAX_LIMIT));
        // Sets 304 and the ETag header itself; nothing else is written then.
        if (request.checkNotModified(recent.etag())) {
            return null;
        }
        List<PatchNoteDto> dtos = new ArrayList<>(recent.notes().size());
        for (PatchNote note : recent.notes()) {
            List<PatchNoteLineDto> lines = new ArrayList<>(note.lines().size());
            for (NoteLine line : note.lines()) {
                lines.add(new PatchNoteLineDto(line.section(), line.depth(), line.text(), line.itemIds()));
            }
            dtos.add(new PatchNoteDto(note.threadId(), note.source().name(), note.title(), note.url(),
                    note.publishedAt().toEpochMilli(), lines));
        }
        return ResponseEntity.ok()
                .eTag(recent.etag())
                .cacheControl(CacheControl.noCache().cachePrivate())
                .body(new PatchNotesResponse(dtos, recent.itemNames()));
    }
}
