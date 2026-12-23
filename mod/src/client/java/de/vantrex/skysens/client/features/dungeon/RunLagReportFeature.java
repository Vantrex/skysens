package de.vantrex.skysens.client.features.dungeon;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.chatcommand.ChatChannel;
import de.vantrex.skysens.client.chatcommand.ChatCommandService;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.Feature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.dungeon.config.LagReportAccordion;
import de.vantrex.skysens.client.skyblock.event.KuudraRunCompleteEvent;
import de.vantrex.skysens.client.skyblock.lag.LagMeasurement;
import de.vantrex.skysens.client.skyblock.party.PartyTracker;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.TimeUtil;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * After a dungeon or Kuudra run, reports the time lost to server lag (T089), e.g.
 * "Lost 4.3s due to lag. Time without lag: 5m58s. Lag in ticks: 86". The run is measured by {@link DungeonRunDetector}
 * and {@code KuudraRunTracker} with the server ticks of {@code ServerTickCounter} (from the game time of time packets).
 * Sent to party chat while in a party (if enabled), else shown only to the player, after a delay so it comes after the
 * end-of-run messages. In debug mode every run logs "[lag] ..." lines: the measurement, then whether it was reported.
 * <p>
 * "Time without lag" is the run time minus the lost time: for dungeons Hypixel's own run time from the summary, for
 * Kuudra (no time in chat) the measured time from Elle's start line.
 */
@SkySensFeature
public class RunLagReportFeature implements Feature {

    public RunLagReportFeature() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(this::onDungeonRun, DungeonRunCompleteEvent.class);
        registry.registerListener(this::onKuudraRun, KuudraRunCompleteEvent.class);
    }

    @Override
    public boolean isActive() {
        return config().enabled;
    }

    private void onDungeonRun(DungeonRunCompleteEvent event) {
        debugRun("dungeon " + event.getFloor() + ": Hypixel run time " + event.getSeconds() + " s", event.getLag());
        this.report(event.getLag(), event.lagFreeMillis());
    }

    private void onKuudraRun(KuudraRunCompleteEvent event) {
        final LagMeasurement lag = event.getLag();
        debugRun("kuudra T" + event.getTier() + ": measured run time " + event.getDurationMs() / 1000 + " s", lag);
        this.report(lag, lag == null ? 0 : lag.lagFreeMillis());
    }

    private void report(@Nullable LagMeasurement lag, long lagFreeMillis) {
        final LagReportAccordion config = config();
        if (!config.enabled || lag == null || lag.lostMillis() <= 0
                || lag.lostMillis() < Math.round(config.minimumLostSeconds * 1000.0)) {
            return;
        }
        final String message = message(lag.lostMillis(), lagFreeMillis, lag.missingTicks());
        // the report waits for the measurement (up to a time packet after the end line); the delay is a minimum from
        // the end line, not added on top
        final long sinceEndMs = (System.nanoTime() - lag.endNanos()) / 1_000_000L;
        final long delayMs = Math.max(0L, Math.round(config.delaySeconds * 1000.0) - sinceEndMs);
        SkysensClient.SCHEDULER.schedule(() -> Minecraft.getInstance().execute(() -> send(message)),
                delayMs, TimeUnit.MILLISECONDS);
    }

    /** "[lag] dungeon M2: Hypixel run time 87 s, lost 1234 ms, threshold 1000 ms, reported" in debug mode. */
    private static void debugRun(String run, @Nullable LagMeasurement lag) {
        final LagReportAccordion config = config();
        final long threshold = Math.round(config.minimumLostSeconds * 1000.0);
        final String outcome = !config.enabled ? "report disabled"
                : lag == null ? "not reported (no measurement)"
                : lag.lostMillis() <= 0 || lag.lostMillis() < threshold ? "not reported (below threshold)" : "reported";
        ClientUtil.sendDebug("[lag] " + run + ", lost " + (lag == null ? "?" : lag.lostMillis()) + " ms, threshold "
                + threshold + " ms, " + outcome);
    }

    /** Client thread. Party chat while in a party (asks Hypixel if the party state is unknown), else locally. */
    private static void send(String message) {
        if (!config().partyChat) {
            ClientUtil.sendPrefixed("§7" + message);
            return;
        }
        final PartyTracker party = PartyTracker.getInstance();
        if (party.isKnown()) {
            sendTo(party.isInParty(), message);
            return;
        }
        party.checkInParty().thenAccept(inParty -> sendTo(inParty.orElse(false), message));
    }

    private static void sendTo(boolean party, String message) {
        if (party) {
            ChatCommandService.getInstance().send(ChatChannel.PARTY, message);
        } else {
            ClientUtil.sendPrefixed("§7" + message);
        }
    }

    /** "Lost 4.3s due to lag. Time without lag: 5m58s. Lag in ticks: 86". Pure. */
    static @NotNull String message(long lostMillis, long lagFreeMillis, long missingTicks) {
        return "Lost " + formatLost(lostMillis) + " due to lag. Time without lag: "
                + TimeUtil.formatRunTime(lagFreeMillis / 1000.0) + ". Lag in ticks: " + missingTicks;
    }

    /** Tenths of a second below a minute ("4.3s"), else minutes and seconds ("1m 05s"). */
    private static String formatLost(long millis) {
        if (millis < 59_950L) {
            return String.format(Locale.ROOT, "%.1fs", millis / 1000.0);
        }
        final long seconds = Math.round(millis / 1000.0);
        return seconds / 60 + "m " + String.format(Locale.ROOT, "%02d", seconds % 60) + "s";
    }

    private static LagReportAccordion config() {
        return SkysensConfig.getInstance().dungeonCategory.lagReport;
    }

}
