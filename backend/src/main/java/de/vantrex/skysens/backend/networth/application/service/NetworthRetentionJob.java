package de.vantrex.skysens.backend.networth.application.service;

import de.vantrex.skysens.backend.event.application.port.in.PruneEventsUseCase;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes {@code networth.item} and {@code networth.reading} events older than
 * {@link EventLimits#NETWORTH_ITEM_RETENTION_DAYS} days, once a day (and 10 minutes after every start, since deploys
 * restart the timer). The one documented exception to keeping raw events forever; the category totals and
 * {@code networth.container} stay, and so do the projection tables (the current state). See
 * {@code docs/architecture/networth.md#retention-the-one-exception}.
 */
@Component
public class NetworthRetentionJob {

    private static final Logger LOG = LoggerFactory.getLogger(NetworthRetentionJob.class);
    static final List<String> PRUNED_TYPES = List.of(EventTypes.NETWORTH_ITEM, EventTypes.NETWORTH_READING);

    private final PruneEventsUseCase events;
    private final Clock clock;

    NetworthRetentionJob(PruneEventsUseCase events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT10M", fixedDelayString = "PT24H")
    public void prune() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(EventLimits.NETWORTH_ITEM_RETENTION_DAYS));
        try {
            long deleted = events.deleteOlderThan(PRUNED_TYPES, cutoff);
            if (deleted > 0) {
                LOG.info("Deleted {} networth item events older than {} days", deleted,
                        EventLimits.NETWORTH_ITEM_RETENTION_DAYS);
            }
        } catch (RuntimeException e) {
            LOG.warn("Networth item event prune failed, retried tomorrow: {}", e.toString());
        }
    }
}
