package de.vantrex.skysens.client.features.activity;

import de.vantrex.skysens.client.chatcommand.ChatCommand;
import de.vantrex.skysens.client.chatcommand.ChatCommandContext;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.activity.config.ActivityAccordion;
import de.vantrex.skysens.client.util.ChatLimits;
import de.vantrex.skysens.client.util.TimeUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code !activity [n]} sends the latest activities, most recent first, with counts, durations and how long ago,
 * e.g. "Recent: M7 x5 (32m, 3m ago) | Inferno Demonlord IV x14 (25m, 40m ago) | now: Dungeon Hub".
 * The oldest entries that don't fit into a chat message are dropped.
 */
public class ActivityCommand implements ChatCommand {

    private static final int MAX_COUNT = 10;

    @Override
    public @NotNull String name() {
        return "activity";
    }

    @Override
    public @NotNull String description() {
        return "Shows my latest activities";
    }

    @Override
    public @NotNull String usage() {
        return "[count]";
    }

    @Override
    public boolean isEnabled() {
        return SkysensConfig.getInstance().chatCommandsCategory.commands.activity;
    }

    @Override
    public void execute(@NotNull ChatCommandContext context) {
        final ActivityAccordion config = SkysensConfig.getInstance().chatCommandsCategory.activity;
        int count = Math.round(config.defaultCount);
        if (context.hasArgs()) {
            try {
                count = Integer.parseInt(context.arg(0));
            } catch (NumberFormatException ignored) {
                // keep the default
            }
        }
        count = Math.max(1, Math.min(MAX_COUNT, count));

        final ActivityTracker tracker = ActivityTracker.getInstance();
        final long now = System.currentTimeMillis();
        final List<String> parts = new ArrayList<>();
        for (final ActivityTracker.Entry entry : tracker.recent(count)) {
            parts.add(format(entry, now));
        }
        final String current = config.includeCurrent ? tracker.currentLocation() : null;
        final String nowPart = current == null ? "" : "now: " + current;

        final int maxLength = context.maxReplyLength();
        final String tail = nowPart.isEmpty() ? "" : " | " + nowPart;
        final String reply;
        if (parts.isEmpty()) {
            reply = nowPart.isEmpty() ? "No recent activity" : nowPart;
        } else {
            // most recent first, so the oldest entries are the ones dropped
            final String head = "Recent: ";
            final String recent = ChatLimits.joinFitting(parts, " | ", Math.max(0, maxLength - head.length() - tail.length()));
            reply = recent.isEmpty() ? nowPart : head + recent + tail;
        }
        context.reply(reply);
    }

    private static String format(ActivityTracker.Entry entry, long now) {
        final StringBuilder text = new StringBuilder(entry.label);
        if (entry.type.isCountable() && entry.count > 1) {
            text.append(" x").append(entry.count);
        }
        text.append(" (");
        if (entry.duration() > 0) {
            text.append(TimeUtil.formatHoursMinutes(entry.duration())).append(", ");
        }
        text.append(TimeUtil.formatHoursMinutes(now - entry.end)).append(" ago)");
        return text.toString();
    }

}
