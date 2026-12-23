package de.vantrex.skysens.client.skyblock.kuudra;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.KuudraRunCompleteEvent;
import de.vantrex.skysens.client.skyblock.event.KuudraTierChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.lag.ServerTickCounter;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * Fires {@link KuudraRunCompleteEvent} when "KUUDRA DOWN!" appears while the sidebar shows a Kuudra tier (T015).
 * <p>
 * <b>Unverified in game.</b> Same approach as SkyHanni's public {@code features/nether/kuudra/KuudraApi.kt}
 * (SkyHanniStudios/SkyHanni, branch beta): the tier comes from the sidebar line {@code tierPattern}
 * ({@code " ⏣ Kuudra's Hollow (T5)"}, already read by {@code SidebarEventTracker}) and the end from
 * {@code completePattern} ({@code "KUUDRA DOWN!"}). SkyHanni has no pattern for a failed run or for phase times, so
 * only completed runs are recorded and there is no {@code phaseTimes}. The duration starts when the tier first shows.
 * <p>
 * For the lag report (T089) the run is also timed in real time and server ticks ({@link ServerTickCounter}) from Elle's
 * "[NPC] Elle: Okay adventurers, I will go and fish up Kuudra!" (the run start, <b>unverified in game</b>), or from the
 * tier showing if that line was missed, to "KUUDRA DOWN!".
 */
public final class KuudraRunTracker implements RawGameMessageListeningFeature {

    @Getter
    private static final KuudraRunTracker instance = new KuudraRunTracker();

    private static final Pattern DOWN = Pattern.compile("^\\s*KUUDRA DOWN!.*");
    private static final Pattern START = Pattern.compile("^\\s*\\[NPC] Elle: Okay adventurers, I will go and fish up Kuudra!\\s*$");

    private int tier;
    private long enteredAtMs;
    private ServerTickCounter.@Nullable Mark runStart;
    private boolean startSeen;

    private KuudraRunTracker() {
        final EventListenerRegistry registry = EventListenerRegistry.REGISTRY;
        registry.registerListener(this::onTier, KuudraTierChangeEvent.class);
        registry.registerListener(event -> this.reset(), SkyblockJoinEvent.class);
        registry.registerListener(event -> this.reset(), SkyblockQuitEvent.class);
    }

    private void reset() {
        this.tier = 0;
        this.enteredAtMs = 0;
        this.runStart = null;
        this.startSeen = false;
    }

    private void onTier(KuudraTierChangeEvent event) {
        this.tier = event.getTier();
        this.enteredAtMs = event.getTier() > 0 ? System.currentTimeMillis() : 0;
        this.runStart = event.getTier() > 0 ? ServerTickCounter.getInstance().mark() : null;
        this.startSeen = false;
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || this.tier <= 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text == null) {
            return;
        }
        if (!this.startSeen && START.matcher(text).matches()) {
            this.startSeen = true;
            this.runStart = ServerTickCounter.getInstance().mark();
        } else if (matchesDown(text)) {
            final long duration = Math.max(0L, System.currentTimeMillis() - this.enteredAtMs);
            final int finished = this.tier;
            final ServerTickCounter.Mark start = this.runStart;
            reset();
            if (start == null) {
                EventListenerRegistry.REGISTRY.fireEvent(new KuudraRunCompleteEvent(finished, duration, null));
                return;
            }
            // fired once the end is measured, at most a few seconds later (the time packet after the line)
            ServerTickCounter.getInstance().measureSince(start, "kuudra T" + finished, lag -> EventListenerRegistry.REGISTRY
                    .fireEvent(new KuudraRunCompleteEvent(finished, duration, lag)));
        }
    }

    static boolean matchesDown(String text) {
        return DOWN.matcher(text).matches();
    }

    @Override
    public boolean isActive() {
        return true;
    }
}
