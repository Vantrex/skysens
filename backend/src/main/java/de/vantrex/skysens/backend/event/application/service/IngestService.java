package de.vantrex.skysens.backend.event.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.event.application.port.in.IngestEventsUseCase;
import de.vantrex.skysens.backend.event.application.port.out.EventRepository;
import de.vantrex.skysens.backend.event.domain.EventRecord;
import de.vantrex.skysens.backend.networth.application.port.in.ApplyNetworthEventsUseCase;
import de.vantrex.skysens.backend.networth.application.port.in.NetworthEventInput;
import de.vantrex.skysens.backend.player.application.port.in.RecordPlayerUseCase;
import de.vantrex.skysens.backend.player.application.port.in.TrackProfilesUseCase;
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

/**
 * {@code POST /events}: validates each event on its own, stores the valid ones idempotently and keeps the profiles up
 * to date. See {@code docs/architecture/bi.md#idempotent-ingest}.
 */
@Service
public class IngestService implements IngestEventsUseCase {

    private final EventRepository events;
    private final RecordPlayerUseCase players;
    private final TrackProfilesUseCase profiles;
    private final ApplyNetworthEventsUseCase networth;
    private final Clock clock;

    IngestService(EventRepository events, RecordPlayerUseCase players, TrackProfilesUseCase profiles,
            ApplyNetworthEventsUseCase networth, Clock clock) {
        this.events = events;
        this.players = players;
        this.profiles = profiles;
        this.networth = networth;
        this.clock = clock;
    }

    @Override
    @Transactional
    public IngestResult ingest(AuthenticatedPlayer player, EventBatch batch) {
        if (batch.schemaVersion() == null || batch.schemaVersion() < 1) {
            throw ApiException.invalid("schemaVersion must be 1 or higher");
        }
        if (batch.events() == null) {
            throw ApiException.invalid("events is required");
        }
        // Millisecond precision, like occurredAt, so stored times and cursors stay exact.
        Instant now = Instant.ofEpochMilli(clock.millis());
        // The player row exists from the login; re-asserting it keeps the foreign key safe (e.g. after a database
        // reset with a still valid token) and refreshes last_seen.
        players.recordSeen(player.uuid(), player.name(), now);

        int accepted = 0;
        int duplicates = 0;
        List<RejectedEvent> rejected = new ArrayList<>();
        Map<UUID, Instant[]> profileSpans = new LinkedHashMap<>();
        Map<UUID, NamedAt> profileNames = new LinkedHashMap<>();
        List<NetworthEventInput> networthEvents = new ArrayList<>();
        List<EventDto> list = batch.events();
        long skewMs = futureSkewMs(list, now);
        for (int i = 0; i < list.size(); i++) {
            EventDto event = list.get(i);
            Optional<String> problem = EventValidator.validate(event);
            if (problem.isPresent()) {
                rejected.add(new RejectedEvent(event == null ? null : event.eventId(), i, problem.get()));
                continue;
            }
            EventRecord record = toRecord(player.uuid(), event, batch.schemaVersion(), now, skewMs);
            if (!events.insertIfAbsent(record)) {
                duplicates++;
                continue;
            }
            accepted++;
            if (record.type().startsWith(EventTypes.NETWORTH_PREFIX)) {
                networthEvents.add(new NetworthEventInput(record.profileId(), record.type(), record.occurredAt(),
                        record.key(), record.amount(), record.coins(), record.attributes()));
            }
            if (record.profileId() != null) {
                profileSpans.merge(record.profileId(), new Instant[] {record.occurredAt(), record.occurredAt()},
                        (a, b) -> new Instant[] {min(a[0], b[0]), max(a[1], b[1])});
                String name = profileName(event);
                if (name != null) {
                    profileNames.merge(record.profileId(), new NamedAt(name, record.occurredAt()),
                            (a, b) -> b.at().isBefore(a.at()) ? a : b);
                }
            }
        }
        profileSpans.forEach((profile, span) -> {
            NamedAt name = profileNames.get(profile);
            profiles.touch(player.uuid(), profile, span[0], span[1],
                    name == null ? null : name.name(), name == null ? null : name.at());
        });
        if (!networthEvents.isEmpty()) {
            // Only events inserted now (never a duplicate), in batch order. Never fails the ingest, see the use case.
            networth.apply(player.uuid(), networthEvents);
        }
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

    private static EventRecord toRecord(UUID player, EventDto event, int schemaVersion, Instant now, long skewMs) {
        Instant occurredAt = Instant.ofEpochMilli(event.occurredAt());
        boolean clockAdjusted = occurredAt.isAfter(now.plusMillis(EventLimits.MAX_FUTURE_SKEW_MS));
        if (clockAdjusted) {
            occurredAt = occurredAt.minusMillis(skewMs);
        }
        return new EventRecord(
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
                event.attributes() == null || event.attributes().isEmpty() ? null : event.attributes(),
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
