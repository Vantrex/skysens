package de.vantrex.skysens.client.features.coins;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.event.LocationChangeEvent;
import de.vantrex.skysens.client.skyblock.event.ProfileChangeEvent;
import de.vantrex.skysens.client.skyblock.event.PurseChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import de.vantrex.skysens.client.skyblock.player.PurseParser;
import de.vantrex.skysens.client.util.ScoreboardUtil;
import de.vantrex.skysens.shared.bi.event.CoinReasons;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.OptionalLong;

/**
 * Records the purse as BI events (read-only: sidebar, chat and the BI events of other features, nothing is sent).
 * <ul>
 *     <li>{@code coins.change} for every purse diff, {@code key} = a {@link CoinReasons} value. The first reading
 *     after joining, an island or profile change, or a missing purse line is a baseline, not a change.</li>
 *     <li>{@code coins.purse} snapshots, at most once a minute and on the first reading of a new profile.</li>
 * </ul>
 * The attribution itself is {@link CoinsAttributor}. Hints come from chat ({@link CoinsLineParser}) and from
 * {@code bazaar.*} / {@code ah.*} BI events with coins. Runs with BI off too (it only feeds the session cache then).
 */
@SkySensFeature
public final class CoinsTracker implements RawGameMessageListeningFeature, AfterTickFeature {

    @Getter
    private static final CoinsTracker instance = new CoinsTracker();

    private static final int READ_INTERVAL_TICKS = 10;
    private static final long SNAPSHOT_INTERVAL_MS = 60_000L;

    private final CoinsAttributor attributor = new CoinsAttributor();
    private int ticks;
    private long lastSnapshot;
    private boolean snapshotNow;
    private Object lastLevel;

    private CoinsTracker() {
        EventListenerRegistry.REGISTRY.registerListener(event -> this.attributor.reset(), SkyblockJoinEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.attributor.reset(), SkyblockQuitEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.attributor.reset(), LocationChangeEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(this::onProfileChange, ProfileChangeEvent.class);
        BiRecorder.getInstance().addObserver(this::onBiEvent);
    }

    private void onProfileChange(ProfileChangeEvent event) {
        this.attributor.reset();
        this.snapshotNow = event.getNewProfile() != null;
    }

    private void onBiEvent(String type, Double coins) {
        if (coins == null || coins == 0) {
            return;
        }
        final String reason;
        if (type.startsWith("bazaar.")) {
            reason = CoinReasons.BAZAAR;
        } else if (type.startsWith("ah.")) {
            reason = CoinReasons.AH;
        } else {
            return;
        }
        this.emit(this.attributor.addHint(reason, coins, 1, System.currentTimeMillis()));
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text == null) {
            return;
        }
        CoinsLineParser.parse(text).ifPresent(hint ->
                this.emit(this.attributor.addHint(hint.reason(), hint.coins(), hint.tolerance(), System.currentTimeMillis())));
    }

    @Override
    public void afterTick() {
        if (++this.ticks % READ_INTERVAL_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final Object level = Minecraft.getInstance().level;
        if (level != this.lastLevel) {
            // a new world (server switch, profile switch): the purse shown may belong to something else
            this.lastLevel = level;
            this.attributor.reset();
        }
        final List<String> lines = ScoreboardUtil.getSidebarLines();
        if (!lines.isEmpty()) {
            final OptionalLong purse = PurseParser.parse(lines);
            if (purse.isPresent()) {
                this.emit(this.attributor.onReading(purse.getAsLong(), now));
                this.snapshot(purse.getAsLong(), now);
                return;
            }
            // a sidebar without the purse (dungeon, event): what it was is unknown afterwards
            this.attributor.reset();
        }
        this.emit(this.attributor.poll(now));
    }

    private void snapshot(long purse, long now) {
        if (!this.snapshotNow && now - this.lastSnapshot < SNAPSHOT_INTERVAL_MS) {
            return;
        }
        this.snapshotNow = false;
        this.lastSnapshot = now;
        BiRecorder.getInstance().record(BiEvent.snapshot(EventTypes.COINS_PURSE).amount(purse));
    }

    private void emit(List<CoinsAttributor.Change> changes) {
        for (final CoinsAttributor.Change change : changes) {
            BiRecorder.getInstance().record(BiEvent.delta(EventTypes.COINS_CHANGE).key(change.reason()).coins(change.coins()));
            EventListenerRegistry.REGISTRY.fireEvent(new PurseChangeEvent(change.reason(), change.coins()));
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }
}
