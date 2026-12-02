package de.vantrex.skysens.client.bi;

import de.vantrex.skysens.client.features.activity.ActivityTracker;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventKind;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventSources;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Imports the timeline of {@code ActivityTracker.json} as {@code activity.span} events with their real times, see
 * {@code docs/architecture/bi.md#activitytrackerjson}. The tracker is only read. Each event id is derived from the
 * entry's type, start and label, so a retry or a second install can't import an entry twice. The import name
 * {@code activity} is permanent.
 */
final class ActivityLegacyImport implements BiMigration.LegacyImport {

    /** Persisted name, stored in {@code bi.migrated.<playerUuid>}. Never rename. */
    static final String NAME = "activity";

    @Override
    public @NotNull String name() {
        return NAME;
    }

    @Override
    public @NotNull List<EventDto> collect(@NotNull UUID playerUuid) {
        final List<EventDto> events = new ArrayList<>();
        for (final ActivityTracker.Entry entry : ActivityTracker.getInstance().allEntries()) {
            events.add(toEvent(playerUuid, entry.type.name(), entry.label, entry.start, entry.end, entry.count));
        }
        return events;
    }

    static EventDto toEvent(UUID player, String type, String label, long start, long end, int count) {
        final String shownLabel = label.length() > EventLimits.MAX_ATTRIBUTE_VALUE_LENGTH
                ? label.substring(0, EventLimits.MAX_ATTRIBUTE_VALUE_LENGTH) : label;
        return new EventDto(
                BiMigration.importEventId(player, "activity|" + type + "|" + start + "|" + label).toString(),
                EventTypes.ACTIVITY_SPAN,
                EventKind.SPAN.name(),
                Math.max(1, end),
                Math.max(0, end - start),
                null,
                BiMigration.importSessionId(player).toString(),
                null,
                null,
                type,
                (double) count,
                null,
                EventSources.IMPORT,
                Map.of(AttributeKeys.LABEL, shownLabel));
    }
}
