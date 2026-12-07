package de.vantrex.skysens.client.skyblock.networth;

import org.jetbrains.annotations.NotNull;

/**
 * A coin amount the store keeps (purse; banks once their format is known). Field names are persisted.
 *
 * @param kind   {@link ContainerKind#PURSE}, {@link ContainerKind#BANK_COOP} or {@link ContainerKind#BANK_PERSONAL}
 * @param value  coins
 * @param readAt when it was last read (epoch millis)
 * @param source a {@link de.vantrex.skysens.shared.bi.event.NetworthSources} value
 */
public record ScalarReading(@NotNull ContainerKind kind, double value, long readAt, @NotNull String source) {
}
