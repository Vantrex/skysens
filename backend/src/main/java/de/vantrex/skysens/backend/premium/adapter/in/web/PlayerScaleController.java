package de.vantrex.skysens.backend.premium.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.premium.application.port.in.PlayerScaleUseCase;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import de.vantrex.skysens.shared.bi.api.SharedPlayerScales;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code PUT/DELETE /api/v1/me/player-scale} (login) and {@code GET /api/v1/public/player-scales} (public), see
 * {@link PlayerScaleUseCase}. The public list carries an {@code ETag}; a matching {@code If-None-Match} gets 304.
 */
@RestController
public class PlayerScaleController {

    /** How long clients and proxies may reuse the public list without asking again. */
    static final Duration MAX_AGE = Duration.ofSeconds(60);

    private final PlayerScaleUseCase service;

    PlayerScaleController(PlayerScaleUseCase service) {
        this.service = service;
    }

    @PutMapping(ApiPaths.ME_PLAYER_SCALE)
    public ResponseEntity<Void> share(AuthenticatedPlayer player,
            @RequestBody(required = false) PlayerScaleRequest request) {
        service.share(player, request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(ApiPaths.ME_PLAYER_SCALE)
    public ResponseEntity<Void> clear(AuthenticatedPlayer player) {
        service.clear(player);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(ApiPaths.PUBLIC_PLAYER_SCALES)
    public ResponseEntity<SharedPlayerScales> shared(
            @RequestHeader(value = ApiPaths.VERSION_HEADER, required = false) String modVersion) {
        service.recordRead(modVersion);
        PlayerScaleUseCase.Snapshot snapshot = service.shared();
        // ResponseEntity with an ETag: Spring answers 304 without a body when If-None-Match matches.
        return ResponseEntity.ok()
                .eTag(snapshot.etag())
                .cacheControl(CacheControl.maxAge(MAX_AGE).cachePublic())
                .body(snapshot.body());
    }
}
