package de.vantrex.skysens.backend.networth.application.service;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.application.port.in.ApplyNetworthEventsUseCase;
import de.vantrex.skysens.backend.networth.application.port.in.DeleteNetworthDataUseCase;
import de.vantrex.skysens.backend.networth.application.port.in.NetworthEventInput;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthItemStore;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthSyncStore;
import de.vantrex.skysens.backend.networth.application.port.out.Savepoints;
import de.vantrex.skysens.backend.networth.domain.ItemChange;
import de.vantrex.skysens.backend.networth.domain.ReadingMarker;
import de.vantrex.skysens.backend.networth.domain.SyncState;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The projection of the item events into {@code networth_item} and {@code networth_sync} (see
 * {@code docs/architecture/networth.md#backend}). Runs inside the ingest's transaction; every event is validated in
 * Java first and applied under its own savepoint, so a failing event never fails the ingest: on PostgreSQL a failed
 * statement would abort the whole transaction, the uploader would retry the same batch forever and every BI upload of
 * the account would stall. Such an event stays stored, the profile's item set is marked out of sync, and the next
 * full list repairs it.
 */
@Service
public class NetworthProjectionService implements ApplyNetworthEventsUseCase, DeleteNetworthDataUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(NetworthProjectionService.class);
    /** A player's projection errors are logged at most once per this interval. */
    static final Duration LOG_INTERVAL = Duration.ofHours(1);

    private final NetworthItemStore items;
    private final NetworthSyncStore sync;
    private final Savepoints savepoints;
    private final Clock clock;
    private final Map<UUID, Instant> lastLogged = new ConcurrentHashMap<>();

    NetworthProjectionService(NetworthItemStore items, NetworthSyncStore sync, Savepoints savepoints, Clock clock) {
        this.items = items;
        this.sync = sync;
        this.savepoints = savepoints;
        this.clock = clock;
    }

    @Override
    public void apply(UUID player, List<NetworthEventInput> events) {
        for (NetworthEventInput event : events) {
            if (event.profileId() == null) {
                continue;
            }
            if (EventTypes.NETWORTH_ITEM.equals(event.type())) {
                applyItem(player, event);
            } else if (EventTypes.NETWORTH_READING.equals(event.type())) {
                applyReading(player, event);
            }
        }
    }

    private void applyItem(UUID player, NetworthEventInput event) {
        ItemChange change;
        try {
            change = ItemChange.parse(event.key(), event.amount(), event.coins(), event.attributes());
        } catch (IllegalArgumentException e) {
            failed(player, event, readingOf(event), e);
            return;
        }
        try {
            savepoints.run(() -> {
                if (change.op() == ItemChange.Op.REMOVE) {
                    items.remove(player, event.profileId(), change.identity());
                } else {
                    items.upsert(player, event.profileId(), change, event.occurredAt());
                }
            });
        } catch (RuntimeException e) {
            failed(player, event, change.reading(), e);
        }
    }

    /**
     * Closes a reading: a full list deletes the items it didn't contain (their {@code last_seq} is another seq; items
     * of a half-uploaded full list stay until its marker arrives), any other reading checks that it continues the last
     * applied one.
     */
    private void applyReading(UUID player, NetworthEventInput event) {
        ReadingMarker marker;
        try {
            marker = ReadingMarker.parse(event.attributes());
        } catch (IllegalArgumentException e) {
            failed(player, event, null, e);
            return;
        }
        try {
            savepoints.run(() -> {
                SyncState state = sync.find(player, event.profileId());
                if (marker.full()) {
                    items.retainReading(player, event.profileId(), marker.seq());
                }
                sync.save(player, event.profileId(), state.after(marker, event.occurredAt()));
            });
        } catch (RuntimeException e) {
            failed(player, event, marker.seq(), e);
        }
    }

    private void failed(UUID player, NetworthEventInput event, Long reading, RuntimeException cause) {
        logOnce(player, event, cause);
        try {
            savepoints.run(() -> sync.save(player, event.profileId(),
                    sync.find(player, event.profileId()).failed(reading, event.occurredAt())));
        } catch (RuntimeException e) {
            LOG.warn("Could not mark the networth item set out of sync: {}", e.toString());
        }
    }

    private void logOnce(UUID player, NetworthEventInput event, RuntimeException cause) {
        Instant now = clock.instant();
        Instant last = lastLogged.get(player);
        if (last != null && now.isBefore(last.plus(LOG_INTERVAL))) {
            return;
        }
        lastLogged.put(player, now);
        lastLogged.values().removeIf(at -> now.isAfter(at.plus(LOG_INTERVAL)));
        LOG.warn("Networth projection skipped a {} event of player {} (item set marked out of sync; further errors "
                + "of this player are not logged for {}): {}", event.type(), player, LOG_INTERVAL, cause.toString());
    }

    private static Long readingOf(NetworthEventInput event) {
        String value = event.attributes() == null ? null : event.attributes().get(AttributeKeys.NW_READING);
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    @Transactional
    public void delete(UUID player, ProfileFilter filter) {
        if (filter instanceof ProfileFilter.Unknown) {
            return;
        }
        items.delete(player, filter);
        sync.delete(player, filter);
    }
}
