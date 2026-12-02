package de.vantrex.skysens.backend.event;

import de.vantrex.skysens.backend.auth.AuthenticatedPlayer;
import de.vantrex.skysens.backend.player.PlayerRepository;
import de.vantrex.skysens.backend.player.ProfileRepository;
import de.vantrex.skysens.backend.query.QueryParser;
import de.vantrex.skysens.shared.bi.api.EventBatch;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.RejectedEvent;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code POST /events}: validates each event on its own, stores the valid ones idempotently and keeps the
 * {@code profile} table up to date. See {@code docs/architecture/bi.md#idempotent-ingest}.
 */
@Service
public class IngestService {

    private final EventRepository events;
    private final PlayerRepository players;
    private final ProfileRepository profiles;
    private final JsonMapper json;
    private final Clock clock;

    public IngestService(EventRepository events, PlayerRepository players, ProfileRepository profiles, JsonMapper json,
            Clock clock) {
        this.events = events;
        this.players = players;
        this.profiles = profiles;
        this.json = json;
        this.clock = clock;
    }

    /** Stores the batch for {@code player}. The batch size limits are checked by the controller. */
    @Transactional
    public IngestResult ingest(AuthenticatedPlayer player, EventBatch batch) {
        if (batch.schemaVersion() == null || batch.schemaVersion() < 1) {
            throw QueryParser.invalid("schemaVersion must be 1 or higher");
        }
        if (batch.events() == null) {
            throw QueryParser.invalid("events is required");
        }
        // Millisecond precision, like occurredAt, so stored times and cursors stay exact.
        Instant now = Instant.ofEpochMilli(clock.millis());
        // The player row exists from the login; re-asserting it keeps the foreign key safe (e.g. after a database
        // reset with a still valid token) and refreshes last_seen.
        players.upsert(player.uuid(), player.name(), now);

        int accepted = 0;
        int duplicates = 0;
        List<RejectedEvent> rejected = new ArrayList<>();
        Map<UUID, Instant[]> profileSpans = new LinkedHashMap<>();
        Map<UUID, NamedAt> profileNames = new LinkedHashMap<>();
        List<EventDto> list = batch.events();
        long skewMs = futureSkewMs(list, now);
        for (int i = 0; i < list.size(); i++) {
            EventDto event = list.get(i);
            Optional<String> problem = EventValidator.validate(event);
            if (problem.isPresent()) {
                rejected.add(new RejectedEvent(event == null ? null : event.eventId(), i, problem.get()));
                continue;
            }
            EventRepository.EventRow row = toRow(player.uuid(), event, batch.schemaVersion(), now, skewMs);
            if (!events.insertIfAbsent(row)) {
                duplicates++;
                continue;
            }
            accepted++;
            if (row.profileId() != null) {
                profileSpans.merge(row.profileId(), new Instant[] {row.occurredAt(), row.occurredAt()},
                        (a, b) -> new Instant[] {min(a[0], b[0]), max(a[1], b[1])});
                String name = profileName(event);
                if (name != null) {
                    profileNames.merge(row.profileId(), new NamedAt(name, row.occurredAt()),
                            (a, b) -> b.at().isBefore(a.at()) ? a : b);
                }
            }
        }
        profileSpans.forEach((profile, span) -> {
            NamedAt name = profileNames.get(profile);
            profiles.touch(player.uuid(), profile, span[0], span[1],
                    name == null ? null : name.name(), name == null ? null : name.at());
        });
        return new IngestResult(accepted, duplicates, rejected);
    }

    private record NamedAt(String name, Instant at) {
    }

    /** The {@code profileName} attribute of a {@code session.start}, or {@code null} if absent, blank or (trimmed) too long. */
    private static String profileName(EventDto event) {
        if (!EventTypes.SESSION_START.equals(event.type()) || event.attributes() == null) {
            return null;
        }
        String name = event.attributes().get(AttributeKeys.PROFILE_NAME);
        if (name == null) {
            return null;
        }
        name = name.trim();
        return name.isEmpty() || name.length() > EventLimits.MAX_PROFILE_NAME_LENGTH ? null : name;
    }

    /**
     * How far the batch's newest event lies in the future, in millis. Events beyond the allowed skew are moved back
     * by this much: the newest lands on the receive time and the others keep their distance to it, so a session
     * recorded with a clock that runs ahead keeps its order and its length.
     */
    private static long futureSkewMs(List<EventDto> list, Instant now) {
        long newest = Long.MIN_VALUE;
        for (EventDto event : list) {
            if (event != null && event.occurredAt() != null) {
                newest = Math.max(newest, event.occurredAt());
            }
        }
        return newest == Long.MIN_VALUE ? 0 : Math.max(0, newest - now.toEpochMilli());
    }

    private EventRepository.EventRow toRow(UUID player, EventDto event, int schemaVersion, Instant now, long skewMs) {
        Instant occurredAt = Instant.ofEpochMilli(event.occurredAt());
        boolean clockAdjusted = occurredAt.isAfter(now.plusMillis(EventLimits.MAX_FUTURE_SKEW_MS));
        if (clockAdjusted) {
            occurredAt = occurredAt.minusMillis(skewMs);
        }
        return new EventRepository.EventRow(
                player,
                UUID.fromString(event.eventId()),
                event.profileId() == null ? null : UUID.fromString(event.profileId()),
                UUID.fromString(event.sessionId()),
                event.type(),
                event.kind(),
                occurredAt,
                now,
                event.durationMs(),
                event.island(),
                event.zone(),
                event.key(),
                event.amount(),
                event.coins(),
                event.source(),
                event.attributes() == null || event.attributes().isEmpty() ? null : json.writeValueAsString(event.attributes()),
                schemaVersion,
                clockAdjusted);
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }
}
