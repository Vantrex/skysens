package de.vantrex.skysens.backend.event;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.backend.query.EventScope;
import de.vantrex.skysens.backend.query.QueryParser;
import de.vantrex.skysens.backend.query.ScopeFactory;
import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.EventBatch;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.StoredEvent;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** {@code POST /api/v1/events} (ingest) and {@code GET /api/v1/events} (raw events, paged). */
@RestController
public class EventController {

    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {
    };

    private final IngestService ingest;
    private final EventRepository events;
    private final ScopeFactory scopes;
    private final JsonMapper json;

    public EventController(IngestService ingest, EventRepository events, ScopeFactory scopes, JsonMapper json) {
        this.ingest = ingest;
        this.events = events;
        this.scopes = scopes;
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
            throw QueryParser.invalid("Request body is missing or not a valid event batch");
        }
        if (batch == null) {
            throw QueryParser.invalid("Request body is missing");
        }
        if (batch.events() != null && batch.events().size() > EventLimits.MAX_BATCH_EVENTS) {
            throw tooLarge();
        }
        return ingest.ingest(player, batch);
    }

    private static ApiException tooLarge() {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, ApiErrorCodes.PAYLOAD_TOO_LARGE,
                "A batch may hold at most " + EventLimits.MAX_BATCH_EVENTS + " events and "
                        + EventLimits.MAX_BATCH_BYTES + " bytes; split it");
    }

    @GetMapping(ApiPaths.EVENTS)
    public EventPage list(AuthenticatedPlayer player,
            @RequestParam(name = QueryParams.PROFILE, required = false) String profile,
            @RequestParam(name = QueryParams.FROM, required = false) String from,
            @RequestParam(name = QueryParams.TO, required = false) String to,
            @RequestParam(name = QueryParams.TYPES, required = false) String types,
            @RequestParam(name = QueryParams.MEMBER, required = false) String member,
            @RequestParam(name = QueryParams.LIMIT, required = false) String limit,
            @RequestParam(name = QueryParams.CURSOR, required = false) String cursor,
            @RequestParam(name = QueryParams.ATTR, required = false) String attr) {
        EventScope scope = scopes.scope(player, profile, from, to, types, member, attr);
        int pageSize = QueryParser.limit(limit, EventLimits.DEFAULT_EVENTS_PAGE, EventLimits.MAX_EVENTS_PAGE);
        // One extra row tells whether there is a next page.
        List<EventRepository.EventRow> rows = events.page(scope, EventCursor.decode(cursor), pageSize + 1);
        String next = null;
        if (rows.size() > pageSize) {
            rows = rows.subList(0, pageSize);
            EventRepository.EventRow last = rows.getLast();
            next = new EventCursor(last.occurredAt(), last.playerUuid(), last.eventId()).encode();
        }
        return new EventPage(rows.stream().map(this::toStored).toList(), next);
    }

    private StoredEvent toStored(EventRepository.EventRow row) {
        EventDto dto = new EventDto(
                row.eventId().toString(),
                row.type(),
                row.kind(),
                row.occurredAt().toEpochMilli(),
                row.durationMs(),
                row.profileId() == null ? null : row.profileId().toString(),
                row.sessionId().toString(),
                row.island(),
                row.zone(),
                row.key(),
                row.amount(),
                row.coins(),
                row.source(),
                row.attributes() == null ? null : json.readValue(row.attributes(), ATTRIBUTES));
        return new StoredEvent(row.playerUuid().toString(), dto, row.receivedAt().toEpochMilli(), row.clockAdjusted());
    }
}
