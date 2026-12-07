package de.vantrex.skysens.backend.networth.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;

class NetworthRetentionJobTest {

    @Test
    void prunesItemAndReadingEventsOlderThan90Days() {
        List<Object[]> calls = new ArrayList<>();
        NetworthRetentionJob job = new NetworthRetentionJob((Collection<String> types, Instant cutoff) -> {
            calls.add(new Object[] {List.copyOf(types), cutoff});
            return 3;
        }, Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));
        job.prune();
        assertThat(calls).hasSize(1);
        assertThat(calls.getFirst()[0]).isEqualTo(List.of("networth.item", "networth.reading"));
        assertThat(calls.getFirst()[1]).isEqualTo(Instant.parse("2026-09-07T12:00:00Z"));
    }

    @Test
    void aFailedPruneIsRetriedNextTimeWithoutThrowing() {
        NetworthRetentionJob job = new NetworthRetentionJob((types, cutoff) -> {
            throw new IllegalStateException("database down");
        }, Clock.systemUTC());
        job.prune();
    }
}
