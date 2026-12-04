package de.vantrex.skysens.backend.event.application.port.in;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.EventBatch;
import de.vantrex.skysens.shared.bi.api.IngestResult;

/** {@code POST /events}, see {@code docs/architecture/bi.md#idempotent-ingest}. */
public interface IngestEventsUseCase {

    /**
     * Validates each event on its own, stores the valid ones idempotently for {@code player} and keeps the profiles up
     * to date. The batch size limits are checked by the web adapter before parsing.
     */
    IngestResult ingest(AuthenticatedPlayer player, EventBatch batch);
}
