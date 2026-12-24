package de.vantrex.skysens.client.features.bi.session;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.bi.BiSessionCache;
import de.vantrex.skysens.client.bi.config.SessionGraphAccordion;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.HudRenderFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.core.hud.MovableHud;
import de.vantrex.skysens.client.skyblock.player.AfkTracker;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * The live session graph (T033): a HUD card with the profit of the current SkyBlock session over time, profit per
 * active hour and optionally the purse. Everything comes from {@link BiSessionCache}, which is fed whether BI is on or
 * off, so it never needs the backend. The timeline is sampled on every tick on SkyBlock, also while the HUD is off, so
 * turning it on mid-session shows the session so far.
 */
@SkySensFeature
public class SessionGraphFeature implements AfterTickFeature, HudRenderFeature {

    private final SessionTimeline timeline = new SessionTimeline();
    private final Movable movable = new Movable();
    private final List<MovableHud> movableHuds = List.of(this.movable);

    private static SessionGraphAccordion config() {
        return SkysensConfig.getInstance().biCategory.sessionGraph;
    }

    @Override
    public boolean isActive() {
        return SkysensClient.getInstance().isOnSkyBlock();
    }

    @Override
    public void afterTick() {
        final BiSessionCache cache = BiRecorder.getInstance().cache();
        this.timeline.tick(System.currentTimeMillis(), cache.startedAt(),
                cache.total(EventTypes.PROFIT_GAIN).coins(), purse(cache), !AfkTracker.getInstance().isAfk());
    }

    /** The latest purse reading of the session, {@code NaN} if none. */
    private static double purse(BiSessionCache cache) {
        final var byKey = cache.byKey(EventTypes.COINS_PURSE);
        if (byKey.isEmpty()) {
            return Double.NaN;
        }
        double sum = 0;
        for (BiSessionCache.Totals totals : byKey.values()) {
            sum += totals.amount();
        }
        return sum;
    }

    @Override
    public void renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        if (!config().enabled) {
            return;
        }
        final Minecraft client = Minecraft.getInstance();
        final float scale = config().scale;
        graphics.pose().pushMatrix();
        final int sw = client.getWindow().getGuiScaledWidth();
        final int sh = client.getWindow().getGuiScaledHeight();
        graphics.pose().translate(this.movable.left(sw, sh), this.movable.top(sw, sh));
        graphics.pose().scale(scale, scale);
        SessionGraphHud.draw(graphics, view(), config().showPurse);
        graphics.pose().popMatrix();
    }

    private SessionGraphHud.View view() {
        final long now = System.currentTimeMillis();
        final long start = BiRecorder.getInstance().cache().startedAt();
        return new SessionGraphHud.View(this.timeline.points(now), this.timeline.profit(),
                this.timeline.profitPerHour(), this.timeline.purse(), Math.max(0, now - start),
                this.timeline.activeMs());
    }

    /** Made-up session for the HUD editor when there is nothing yet. */
    private static SessionGraphHud.View sample() {
        final List<SessionTimeline.Point> points = new ArrayList<>();
        final long hour = 3_600_000L;
        double profit = 0;
        double purse = 4_000_000;
        for (int i = 0; i <= 30; i++) {
            profit += 120_000 + 90_000 * Math.sin(i * 0.7) - (i == 12 ? 900_000 : 0);
            purse += 60_000 + 40_000 * Math.cos(i * 0.5);
            final double shownPurse = i % 9 == 4 ? Double.NaN : purse;
            points.add(new SessionTimeline.Point(i * hour / 20, profit, shownPurse, i * hour / 20));
        }
        return new SessionGraphHud.View(points, profit, profit / 1.5, purse, 3 * hour / 2, 3 * hour / 2);
    }

    @Override
    public List<MovableHud> movableHuds() {
        return this.movableHuds;
    }

    /** The card in the HUD editor, stored in the accordion's position and scale. */
    private final class Movable implements MovableHud {
        /** Gap to the screen edges at the default position, in GUI pixels. */
        private static final float MARGIN = 2f;


        @Override
        public String name() {
            return "Session Graph";
        }

        @Override
        public boolean isEnabled() {
            return config().enabled;
        }

        @Override
        public int width() {
            return SessionGraphHud.WIDTH;
        }

        @Override
        public int height() {
            return SessionGraphHud.height(config().showPurse);
        }

        @Override
        public float scale() {
            return config().scale;
        }

        @Override
        public void setScale(float scale) {
            config().scale = scale;
        }

        @Override
        public float left(int screenWidth, int screenHeight) {
            if (!config().moved) {
                // default: top right corner, right edge anchored to the screen edge
                return Math.max(0f, screenWidth - this.width() * this.scale() - MARGIN);
            }
            return screenWidth * config().x / 100f;
        }

        @Override
        public float top(int screenWidth, int screenHeight) {
            return config().moved ? screenHeight * config().y / 100f : MARGIN;
        }

        @Override
        public void moveTo(float left, float top, int screenWidth, int screenHeight) {
            config().moved = true;
            config().x = Math.clamp(left * 100f / screenWidth, 0f, 100f);
            config().y = Math.clamp(top * 100f / screenHeight, 0f, 100f);
        }

        @Override
        public void renderPreview(GuiGraphicsExtractor graphics) {
            final SessionGraphHud.View live = view();
            SessionGraphHud.draw(graphics, live.points().size() >= 3 ? live : sample(), config().showPurse);
        }

        @Override
        public void reset() {
            final SessionGraphAccordion defaults = new SessionGraphAccordion();
            config().moved = defaults.moved;
            config().x = defaults.x;
            config().y = defaults.y;
            config().scale = defaults.scale;
        }

        @Override
        public Runnable snapshot() {
            final SessionGraphAccordion config = config();
            final boolean moved = config.moved;
            final float x = config.x;
            final float y = config.y;
            final float scale = config.scale;
            return () -> {
                config.moved = moved;
                config.x = x;
                config.y = y;
                config.scale = scale;
            };
        }
    }
}
