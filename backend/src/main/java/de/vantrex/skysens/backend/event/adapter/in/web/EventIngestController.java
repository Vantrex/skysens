package de.vantrex.skysens.backend.event.adapter.in.web;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.event.application.port.in.IngestEventsUseCase;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.EventBatch;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** {@code POST /api/v1/events} (ingest). {@code GET /api/v1/events} is the query feature's. */
@RestController
public class EventIngestController {

    private final IngestEventsUseCase ingest;
    private final JsonMapper json;

    EventIngestController(IngestEventsUseCase ingest, JsonMapper json) {
        this.ingest = ingest;
        this.json = json;
    }

    @PostMapping(ApiPaths.EVENTS)
    public IngestResult ingest(AuthenticatedPlayer player, HttpServletRequest request) throws IOException {
        // The body is read here, not by @RequestBody, so its size is bounded before parsing, also for chunked bodies.
        if (request.getContentLengthLong() > EventLimits.MAX_BATCH_BYTES) {
            throw tooLarge();
        }
        byte[] body;
        try (InputStream in = request.getInputStream()) {
            body = in.readNBytes(EventLimits.MAX_BATCH_BYTES + 1);
        }
        if (body.length > EventLimits.MAX_BATCH_BYTES) {
            throw tooLarge();
        }
        EventBatch batch;
        try {
            batch = json.readValue(body, EventBatch.class);
        } catch (JacksonException e) {
            throw ApiException.invalid("Request body is missing or not a valid event batch");
        }
        if (batch == null) {
            throw ApiException.invalid("Request body is missing");
        }
        if (batch.events() != null && batch.events().size() > EventLimits.MAX_BATCH_EVENTS) {
            throw tooLarge();
        }
        return ingest.ingest(player, batch);
    }

    private static ApiException tooLarge() {
        return new ApiException(ApiException.Status.CONTENT_TOO_LARGE, ApiErrorCodes.PAYLOAD_TOO_LARGE,
                "A batch may hold at most " + EventLimits.MAX_BATCH_EVENTS + " events and "
                        + EventLimits.MAX_BATCH_BYTES + " bytes; split it");
    }
}
