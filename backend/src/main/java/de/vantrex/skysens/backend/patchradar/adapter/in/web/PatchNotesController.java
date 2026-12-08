package de.vantrex.skysens.backend.patchradar.adapter.in.web;

import de.vantrex.skysens.backend.common.validation.Params;
import de.vantrex.skysens.backend.patchradar.application.port.in.PatchNotesQuery;
import de.vantrex.skysens.backend.patchradar.application.port.in.PatchNotesQuery.RecentPatchNotes;
import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.backend.patchradar.domain.PatchNoteDtos;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNotesResponse;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

/**
 * {@code GET /api/v1/public/patch-notes}: the newest Hypixel Team patch notes with the items they name and order
 * suggestions (T087). Public (no login; PO 2026-12-08), rate limited per address (429 with {@code Retry-After}); a
 * matching {@code If-None-Match} gets 304. The caller's address is the connection's ({@code getRemoteAddr()}, behind
 * the proxy the forwarded address as configured), never a header the client sets.
 */
@RestController
public class PatchNotesController {

    static final int DEFAULT_LIMIT = 20;
    /** Clients and proxies may reuse an answer this long (the poll interval is minutes). */
    static final Duration MAX_AGE = Duration.ofSeconds(30);

    private final PatchNotesQuery notes;

    PatchNotesController(PatchNotesQuery notes) {
        this.notes = notes;
    }

    @GetMapping(ApiPaths.PUBLIC_PATCH_NOTES)
    public ResponseEntity<PatchNotesResponse> recent(HttpServletRequest servlet, WebRequest request,
            @RequestParam(value = QueryParams.LIMIT, required = false) String limit) {
        RecentPatchNotes recent = notes.recent(Params.limit(limit, DEFAULT_LIMIT, PatchNotesQuery.MAX_LIMIT),
                servlet.getRemoteAddr());
        // Sets 304 and the ETag header itself; nothing else is written then.
        if (request.checkNotModified(recent.etag())) {
            return null;
        }
        List<PatchNoteDto> dtos = new ArrayList<>(recent.notes().size());
        for (PatchNote note : recent.notes()) {
            dtos.add(PatchNoteDtos.dto(note, recent.suggestionsOf(note)));
        }
        return ResponseEntity.ok()
                .eTag(recent.etag())
                .cacheControl(CacheControl.maxAge(MAX_AGE).cachePublic())
                .body(new PatchNotesResponse(dtos, recent.itemNames()));
    }
}
