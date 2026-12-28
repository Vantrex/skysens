package de.vantrex.skysens.client.features.chatfilter;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.HudRenderFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.core.hud.MovableHud;
import de.vantrex.skysens.client.features.chatfilter.config.ChatFilterCategory;
import de.vantrex.skysens.client.util.Brand;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.NumberUtil;
import lombok.Getter;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * Where the cheap drops {@link CheapDropFilter} takes out of the chat go: at once into the drop feed HUD and, added up,
 * into a chat line every few minutes. The line is only shown to the player, nothing is sent to the server. Collected
 * drops are kept over server switches and dropped on disconnect. Client thread.
 */
@SkySensFeature
public class CheapDropFeedFeature implements AfterTickFeature, HudRenderFeature {

    @Getter
    private static final CheapDropFeedFeature instance = new CheapDropFeedFeature();

    private static final int SUMMARY_ITEMS = 5;

    private final DropFeed<Component> feed = new DropFeed<>();
    private final DropSummary<Component> summary = new DropSummary<>();
    private final DropFeedHud hud = new DropFeedHud();

    private CheapDropFeedFeature() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            this.feed.clear();
            this.summary.clear();
        }));
    }

    private static ChatFilterCategory config() {
        return SkysensConfig.getInstance().chatFilterCategory;
    }

    private static long feedDurationMs() {
        return (long) (config().dropFeedSeconds * 1_000);
    }

    /**
     * Adds a drop to the feed and the summary, whichever are on. The feed line starts with {@code prefix} and adds up
     * drops of the same item and {@code rarity} (the prefix as plain text); both are null for a drop without rarity.
     */
    void add(String id, String rarity, Component prefix, Component name, long amount, double coins) {
        final long now = System.currentTimeMillis();
        if (config().dropFeed) {
            final String key = rarity == null ? id : rarity + " " + id;
            this.feed.add(key, prefix, name, amount, coins, now, feedDurationMs());
        }
        this.addToSummary(id, name, amount, coins, now);
    }

    /** Like {@link #add}, but the feed shows the drop on a line of its own, which never adds up. */
    void addProc(Component prefix, String id, Component name, long amount, double coins) {
        final long now = System.currentTimeMillis();
        if (config().dropFeed) {
            this.feed.addProc(prefix, id, name, amount, coins, now, feedDurationMs());
        }
        this.addToSummary(id, name, amount, coins, now);
    }

    private void addToSummary(String id, Component name, long amount, double coins, long now) {
        if (config().dropSummary) {
            this.summary.add(id, name, amount, coins, now);
        }
    }

    @Override
    public boolean isActive() {
        return SkysensClient.getInstance().isOnSkyBlock();
    }

    @Override
    public void afterTick() {
        if (!config().dropFeed) {
            this.feed.clear();
        }
        // without a player the message would be lost, e.g. while switching servers
        if (Minecraft.getInstance().player == null || this.summary.isEmpty()) {
            return;
        }
        // switched off with drops still collected: they were kept out of the chat, so they are still reported
        final boolean off = !config().dropSummary || !config().cheapDropsToActionBar || !config().enabled;
        if (off || this.summary.isDue(System.currentTimeMillis(), (long) (config().dropSummaryMinutes * 60_000))) {
            ClientUtil.sendMessage(summaryLine(this.summary.drain()));
        }
    }

    private static Component summaryLine(List<DropTally<Component>> drops) {
        final MutableComponent line = Brand.prefix().append(Component.literal("§7Cheap drops: "));
        double coins = 0;
        for (int i = 0; i < drops.size(); i++) {
            coins += drops.get(i).coins();
            if (i < SUMMARY_ITEMS) {
                if (i > 0) {
                    line.append(Component.literal("§7, "));
                }
                line.append(item(drops.get(i)));
            }
        }
        if (drops.size() > SUMMARY_ITEMS) {
            final MutableComponent all = Component.empty();
            for (int i = 0; i < drops.size(); i++) {
                if (i > 0) {
                    all.append(Component.literal("\n"));
                }
                all.append(item(drops.get(i))).append(coins("  ", drops.get(i).coins()));
            }
            line.append(Component.literal(" and " + (drops.size() - SUMMARY_ITEMS) + " more")
                    .withStyle(style -> style.withColor(ChatFormatting.GRAY).withUnderlined(true)
                            .withHoverEvent(new HoverEvent.ShowText(all))));
        }
        return line.append(Component.literal("§7 (")).append(coins("+", coins)).append(Component.literal("§7)"));
    }

    /** "63x Flawed Peridot Gemstone". */
    static MutableComponent item(DropTally<Component> tally) {
        return Component.empty()
                .append(Component.literal("§f" + String.format("%,d", tally.amount()) + "x "))
                .append(tally.name());
    }

    static Component coins(String before, double coins) {
        return Component.literal("§6" + before + NumberUtil.formatCoins(coins));
    }

    @Override
    public void renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        if (!config().dropFeed) {
            return;
        }
        final long now = System.currentTimeMillis();
        final long duration = feedDurationMs();
        this.hud.draw(graphics, this.feed.lines(now, duration), now, duration);
    }

    @Override
    public List<MovableHud> movableHuds() {
        return List.of(this.hud);
    }

}
