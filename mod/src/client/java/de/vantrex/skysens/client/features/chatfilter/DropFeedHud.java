package de.vantrex.skysens.client.features.chatfilter;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.hud.HudPosition;
import de.vantrex.skysens.client.core.hud.MovableHud;
import de.vantrex.skysens.client.features.chatfilter.config.ChatFilterCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * Draws the drop feed, one line per item and rarity and below them one per Pristine or Compact proc. By default it sits
 * in the top left corner, clear of the sidebar and the hotbar; on small GUI sizes a full feed reaches the default places
 * of the Trophy Frog and Year of the Witch displays. A moved feed on the right half of the screen has right aligned lines
 * and {@link HudPosition#x} is its right edge, otherwise the lines are left aligned and it is the left edge, so long
 * names stay on screen. The height is always that of a full feed, so snapping in the HUD editor knows how far it reaches.
 */
final class DropFeedHud implements MovableHud {

    private static final int LINE_HEIGHT = 10;
    private static final float MARGIN = 2f;
    private static final long FADE_MS = 1_000;

    /** A full feed, so the preview in the HUD editor is as high as the feed can get. */
    private static final List<Component> SAMPLE = List.of(
            sample("§6§lRARE DROP!", "§a", "Enchanted Ender Pearl", 6, 8_000),
            sample("§6§lGOOD CATCH!", "§a", "Enchanted Raw Cod", 2, 4_000),
            sample("§9§lVERY RARE DROP!", "§9", "Foul Flesh", 3, 75_000),
            sample("§d§lCRAZY RARE DROP!", "§a", "Enchanted Book", 1, 120_000),
            sample("§6§lPET DROP!", "§5", "Silverfish", 1, 6_000),
            pristine("Flawed Peridot Gemstone", 40, 96_000),
            compact("Enchanted Hard Stone", 1, 600),
            pristine("Flawed Ruby Gemstone", 31, 74_000),
            pristine("Flawed Peridot Gemstone", 43, 103_000),
            pristine("Flawed Peridot Gemstone", 28, 67_200));

    private static Component sample(String prefix, String color, String name, int amount, double coins) {
        return line(Component.literal(prefix), new DropTally<>(Component.literal(color + name), amount, coins));
    }

    private static Component pristine(String name, int amount, double coins) {
        return proc("§d§lPRISTINE!", name, amount, coins);
    }

    private static Component compact(String name, int amount, double coins) {
        return proc("§9§lCOMPACT!", name, amount, coins);
    }

    private static Component proc(String prefix, String name, int amount, double coins) {
        return line(Component.literal(prefix), new DropTally<>(Component.literal("§a" + name), amount, coins));
    }

    /** "+63x Flawed Peridot Gemstone  151k", with its prefix in front: "RARE DROP! +3x Foul Flesh  75k". */
    private static Component line(Component prefix, DropTally<Component> tally) {
        final MutableComponent line = Component.empty();
        if (prefix != null) {
            line.append(prefix).append(Component.literal(" "));
        }
        return line.append(Component.literal("§a+"))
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
        return position().moved && position().x > 50f;
    }

    void draw(GuiGraphicsExtractor graphics, List<DropFeed.Line<Component>> lines, long now, long durationMs) {
        if (lines.isEmpty()) {
            return;
        }
        final Font font = Minecraft.getInstance().font;
        final List<Component> texts = lines.stream().map(line -> line(line.prefix(), line.tally())).toList();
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
            return MARGIN;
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
        return 2 * DropFeed.MAX_LINES * LINE_HEIGHT;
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
        return position().moved ? screenHeight * position().y / 100f : MARGIN;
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
