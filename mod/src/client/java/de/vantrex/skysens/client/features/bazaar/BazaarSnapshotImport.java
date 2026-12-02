package de.vantrex.skysens.client.features.bazaar;

import de.vantrex.skysens.client.bi.BiMigration;
import de.vantrex.skysens.client.features.bazaar.BazaarOrderRepository.Order;
import de.vantrex.skysens.client.features.trading.TradeItemIds;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventKind;
import de.vantrex.skysens.shared.bi.event.EventSources;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Legacy import of {@code BazaarOrderRepository.json}: one {@code bazaar.order.snapshot} per open order, so the backend
 * can match later filled/claimed events to orders it never saw placed (docs/architecture/bi.md). The file is only read.
 */
public final class BazaarSnapshotImport implements BiMigration.LegacyImport {

    /** Persisted name, stored in {@code bi.migrated.<playerUuid>}. Never rename. */
    public static final String NAME = "bazaar";

    @Override
    public @NotNull String name() {
        return NAME;
    }

    @Override
    public @NotNull List<EventDto> collect(@NotNull UUID playerUuid) {
        final List<EventDto> events = new ArrayList<>();
        final Map<String, Integer> seen = new HashMap<>();
        final long now = System.currentTimeMillis();
        final String session = BiMigration.importSessionId(playerUuid).toString();
        for (final Order order : RepositoryRegistry.BAZAAR_ORDER_REPOSITORY.orders) {
            final String side = order.buy ? "BUY" : "SELL";
            final String identity = side + "|" + order.item + "|" + order.pricePerUnit + "|" + order.amount;
            // identical orders get their own, still deterministic, id
            final int occurrence = seen.merge(identity, 1, Integer::sum);
            final Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put(AttributeKeys.ITEM, order.item);
            attributes.put(AttributeKeys.SIDE, side);
            attributes.put(AttributeKeys.PRICE_PER_UNIT, BigDecimal.valueOf(order.pricePerUnit).stripTrailingZeros().toPlainString());
            attributes.put(AttributeKeys.FILLED, String.valueOf(order.filled));
            attributes.put(AttributeKeys.COMPLETE, String.valueOf(order.complete));
            events.add(new EventDto(
                    BiMigration.importEventId(playerUuid, "bazaar.snapshot|" + identity + "|" + occurrence).toString(),
                    EventTypes.BAZAAR_ORDER_SNAPSHOT,
                    EventKind.SNAPSHOT.name(),
                    now, null, null, session, null, null,
                    TradeItemIds.guessId(order.item),
                    (double) Math.max(0, order.amount - order.filled),
                    null,
                    EventSources.IMPORT,
                    attributes));
        }
        return events;
    }
}
