package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.profit.ProfitRepository;
import de.vantrex.skysens.client.skyblock.profit.ProfitStats;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventKind;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventSources;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Imports {@code ProfitRepository.json} as aggregates into the "unknown profile" bucket, see
 * {@code docs/architecture/bi.md#profitrepositoryjson}. The repository is only read.
 * <p>
 * {@code overall} already contains the activities, so the events carry {@code legacyScope} ({@code overall} or
 * {@code activity}) and the dashboard must not add the two scopes up. The import name {@code profit} is permanent.
 */
final class ProfitLegacyImport implements BiMigration.LegacyImport {
    /** Persisted name, stored in {@code bi.migrated.<playerUuid>}. Never rename. */
    static final String NAME = "profit";
    /** {@code key} of the imported all-time overall total. */
    static final String ALL_TIME_KEY = "ALL_TIME";
    /** {@code key} of the imported reward chest totals. */
    static final String LEGACY_CHEST_KEY = "LEGACY";

    @Override
    public @NotNull String name() {
        return NAME;
    }

    @Override
    public @NotNull List<EventDto> collect(@NotNull UUID playerUuid) {
        final ProfitRepository repository = RepositoryRegistry.PROFIT_REPOSITORY;
        final List<EventDto> events = new ArrayList<>();
        final long now = System.currentTimeMillis();
        if (repository == null) {
            return events;
        }
        if (hasData(repository.overall)) {
            events.add(profit(playerUuid, now, "profit.overall", ALL_TIME_KEY, repository.overall, "overall"));
        }
        for (final Map.Entry<String, ProfitStats> activity : repository.activities.entrySet()) {
            final String name = activity.getKey();
            if (name == null || name.isBlank() || activity.getValue() == null || !hasData(activity.getValue())) {
                continue;
            }
            final String key = name.length() > EventLimits.MAX_KEY_LENGTH ? name.substring(0, EventLimits.MAX_KEY_LENGTH) : name;
            events.add(profit(playerUuid, now, "profit.activity|" + name, key, activity.getValue(), "activity"));
        }
        final ProfitRepository.DungeonChestStats chests = repository.dungeonChests;
        if (chests != null && chests.chests > 0) {
            final Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put(AttributeKeys.REVENUE, String.valueOf(Math.round(chests.revenue)));
            attributes.put(AttributeKeys.COST, String.valueOf(Math.round(chests.cost)));
            events.add(event(playerUuid, now, "profit.chests", EventTypes.DROP_CHEST, LEGACY_CHEST_KEY,
                    (double) chests.chests, chests.profit(), attributes));
        }
        return events;
    }

    private static boolean hasData(ProfitStats stats) {
        return stats.events > 0 || stats.profit != 0 || stats.uptimeMs > 0;
    }

    private static EventDto profit(UUID player, long now, String what, String key, ProfitStats stats, String scope) {
        final Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(AttributeKeys.LEGACY_SCOPE, scope);
        attributes.put(AttributeKeys.UPTIME_MS, String.valueOf(stats.uptimeMs));
        attributes.put(AttributeKeys.EVENTS, String.valueOf(stats.events));
        return event(player, now, what, EventTypes.PROFIT_GAIN, key, null, stats.profit, attributes);
    }

    private static EventDto event(UUID player, long now, String what, String type, String key, Double amount,
                                  double coins, Map<String, String> attributes) {
        return new EventDto(
                BiMigration.importEventId(player, what).toString(),
                type,
                EventKind.DELTA.name(),
                now,
                null,
                null,
                BiMigration.importSessionId(player).toString(),
                null,
                null,
                key,
                amount,
                coins,
                EventSources.IMPORT,
                attributes);
    }
}
