package de.vantrex.skysens.shared.bi.api;

/**
 * One container of {@code GET /networth/latest} ("last seen").
 *
 * @param container container key ({@code ENDER_CHEST_3})
 * @param items     item count
 * @param value     buy order value
 * @param lastSeen  epoch millis of the reading
 * @param source    one of {@code NetworthSources}, or {@code null}
 * @param owner     UUID of the member whose container it is, only with {@code member=ALL} (every member has their
 *                  own {@code ENDER_CHEST_3}), else {@code null}
 */
public record NetworthContainerDto(String container, Long items, Double value, Long lastSeen, String source,
        String owner) {
}
