package de.vantrex.skysens.client.features.chatfilter;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.hud.HudPosition;
import de.vantrex.skysens.client.core.hud.MovableHud;
import de.vantrex.skysens.client.features.chatfilter.config.ChatFilterCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Draws the drop feed, one line per item. By default it sits in the bottom right corner, on a narrow screen above the
 * hearts so it doesn't cover the hotbar. On the right half of the screen
 * the lines are right aligned and {@link HudPosition#x} is the right edge, on the left half they are left aligned and it
 * is the left edge, so long names stay on screen. The height is always that of a full feed, so the top doesn't move.
 */
final class DropFeedHud implements MovableHud {

    private static final int LINE_HEIGHT = 10;
    private static final float MARGIN = 2f;
    private static final long FADE_MS = 1_000;
    /** Half the width of the hotbar, and the height of the hotbar with the bars above it. */
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int HOTBAR_HEIGHT = 50;

    private static final List<Component> SAMPLE = List.of(
            sample("§a", "Flawed Peridot Gemstone", 63, 151_000),
            sample("§a", "Enchanted Hard Stone", 2, 1_100),
            sample("§9", "Foul Flesh", 3, 75_000));

    private static Component sample(String color, String name, int amount, double coins) {
        return line(new DropTally<>(Component.literal(color + name), amount, coins));
    }

    /** "+63x Flawed Peridot Gemstone  151k". */
    private static Component line(DropTally<Component> tally) {
        return Component.literal("§a+")
                .append(CheapDropFeedFeature.item(tally))
                .append(CheapDropFeedFeature.coins("  ", tally.coins()));
    }

    private static ChatFilterCategory config() {
        return SkysensConfig.getInstance().chatFilterCategory;
    }

    private static HudPosition position() {
        return config().dropFeedPosition;
    }

    private static boolean rightAligned() {
        return !position().moved || position().x > 50f;
    }

    void draw(GuiGraphicsExtractor graphics, List<DropFeed.Line<Component>> lines, long now, long durationMs) {
        if (lines.isEmpty()) {
            return;
        }
        final Font font = Minecraft.getInstance().font;
        final List<Component> texts = lines.stream().map(line -> line(line.tally())).toList();
        final int width = texts.stream().mapToInt(font::width).max().orElse(0);
        final float scale = this.scale();
        graphics.pose().pushMatrix();
        graphics.pose().translate(this.left(graphics.guiWidth(), width * scale),
                this.top(graphics.guiWidth(), graphics.guiHeight()));
        graphics.pose().scale(scale, scale);
        for (int i = 0; i < texts.size(); i++) {
            final long left = durationMs - (now - lines.get(i).lastDropMs());
            final int alpha = (int) (255 * Math.clamp(left / (float) FADE_MS, 0f, 1f));
            // the font draws an almost transparent colour as opaque
            if (alpha < 8) {
                continue;
            }
            final int x = rightAligned() ? width - font.width(texts.get(i)) : 0;
            graphics.text(font, texts.get(i), x, i * LINE_HEIGHT, alpha << 24 | 0xFFFFFF, true);
        }
        graphics.pose().popMatrix();
    }

    private float left(int screenWidth, float scaledWidth) {
        if (!position().moved) {
            return screenWidth - scaledWidth - MARGIN;
        }
        final float edge = screenWidth * position().x / 100f;
        return rightAligned() ? edge - scaledWidth : edge;
    }

    @Override
    public String name() {
        return "Drop Feed";
    }

    @Override
    public boolean isEnabled() {
        return config().enabled && config().cheapDropsToActionBar && config().dropFeed;
    }

    @Override
    public int width() {
        final Font font = Minecraft.getInstance().font;
        return SAMPLE.stream().mapToInt(font::width).max().orElse(0);
    }

    @Override
    public int height() {
        return DropFeed.MAX_LINES * LINE_HEIGHT;
    }

    @Override
    public float scale() {
        return position().scale;
    }

    @Override
    public void setScale(float scale) {
        position().scale = scale;
    }

    @Override
    public float left(int screenWidth, int screenHeight) {
        return this.left(screenWidth, this.width() * this.scale());
    }

    @Override
    public float top(int screenWidth, int screenHeight) {
        if (position().moved) {
            return screenHeight * position().y / 100f;
        }
        final boolean reachesHotbar = screenWidth - this.width() * this.scale() - MARGIN
                < screenWidth / 2f + HOTBAR_HALF_WIDTH;
        return screenHeight - this.height() * this.scale() - (reachesHotbar ? HOTBAR_HEIGHT : MARGIN);
    }

    @Override
    public void moveTo(float left, float top, int screenWidth, int screenHeight) {
        final HudPosition position = position();
        final float width = this.width() * this.scale();
        final float edge = left + width / 2f > screenWidth / 2f ? left + width : left;
        position.moved = true;
        position.x = Math.clamp(edge * 100f / screenWidth, 0f, 100f);
        position.y = Math.clamp(top * 100f / screenHeight, 0f, 100f);
    }

    @Override
    public void renderPreview(GuiGraphicsExtractor graphics) {
        final Font font = Minecraft.getInstance().font;
        final int width = this.width();
        for (int i = 0; i < SAMPLE.size(); i++) {
            final int x = rightAligned() ? width - font.width(SAMPLE.get(i)) : 0;
            graphics.text(font, SAMPLE.get(i), x, i * LINE_HEIGHT, 0xFFFFFFFF, true);
        }
    }

    @Override
    public void reset() {
        position().reset();
    }

    @Override
    public Runnable snapshot() {
        return position().snapshot();
    }

}
