package de.vantrex.skysens.client.ui;

import de.vantrex.skysens.client.skyblock.coop.CoopMemberTracker;
import de.vantrex.skysens.client.skyblock.coop.CoopRepository.Coop;
import de.vantrex.skysens.client.skyblock.coop.CoopRepository.Member;
import de.vantrex.skysens.client.ui.render.ButtonColors;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiScale;
import de.vantrex.skysens.client.ui.render.UiText;
import de.vantrex.skysens.client.util.TimeUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Lists the cached co-op members from {@link CoopMemberTracker}, a click sends {@code !warpto <member>} to co-op chat.
 * Without cached members it explains how to get them.
 * <p>
 * Drawn as a SkySens window at the menu scale ({@link UiScale}); the buttons are real widgets in that virtual
 * space, so Tab, the arrow keys, Enter and Space work as on any screen.
 */
public class WarpToMenuScreen extends Screen {

    private static final int WINDOW_WIDTH = 240;
    private static final int PADDING = 12;
    private static final int TITLE_HEIGHT = 20;
    private static final int LINE_HEIGHT = 10;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 4;
    private static final int MARGIN = 8;

    private List<Member> members = List.of();
    /** Shown above the buttons, or in place of them if there are no members; wrapped to the window. */
    private final List<FormattedCharSequence> hint = new ArrayList<>();
    private int windowX;
    private int windowY;
    private int windowHeight;

    public WarpToMenuScreen() {
        super(Component.literal("Warp to co-op member"));
    }

    /** Opens the menu. Queued, so a chat screen that is just being closed doesn't close it again. */
    public static void open() {
        final Minecraft client = Minecraft.getInstance();
        client.schedule(() -> client.gui.setScreen(new WarpToMenuScreen()));
    }

    @Override
    protected void init() {
        Theme.loadFromConfig();
        UiText.loadFromConfig();
        UiScale.begin();
        final CoopMemberTracker tracker = CoopMemberTracker.getInstance();
        tracker.refresh();
        final Coop coop = tracker.getCoop();
        final boolean live = tracker.isLive();
        this.members = coop == null ? List.of() : coop.members;
        this.hint.clear();
        final int inner = WINDOW_WIDTH - 2 * PADDING;
        for (final String line : hint(coop, live)) {
            this.hint.addAll(UiText.wrap(line, inner));
        }

        final int count = this.members.size() + 1;
        final int above = PADDING + TITLE_HEIGHT + (this.hint.isEmpty() ? 0 : this.hint.size() * LINE_HEIGHT + 6);
        // lower buttons on a small screen with a large co-op, so all of them stay on it
        final int step = Math.min(BUTTON_HEIGHT + BUTTON_GAP,
                (UiScale.height() - 2 * MARGIN - above - PADDING) / count);
        final int buttonHeight = step - BUTTON_GAP;
        this.windowHeight = above + count * step - BUTTON_GAP + PADDING;
        this.windowX = (UiScale.width() - WINDOW_WIDTH) / 2;
        this.windowY = Math.max(MARGIN, (UiScale.height() - this.windowHeight) / 2);

        int y = this.windowY + above;
        for (final Member member : this.members) {
            final String label = member.online ? member.name
                    : member.name + " (Offline" + (member.offlineFor == null ? "" : " " + member.offlineFor) + ")";
            final MenuButton button = new MenuButton(y, buttonHeight, label, () -> this.warpTo(member.name));
            // a cached offline status may be outdated, the warp just doesn't happen if they are offline
            button.active = member.online || !live;
            this.addRenderableWidget(button);
            y += step;
        }
        this.addRenderableWidget(new MenuButton(y, buttonHeight, "Cancel", this::onClose));
    }

    @Override
    public void removed() {
        UiScale.end();
    }

    private static List<String> hint(Coop coop, boolean live) {
        if (coop == null) {
            return List.of("No co-op members registered yet.",
                    "Visit your private island once, SkySens reads them from the tab list.");
        }
        if (coop.members.isEmpty()) {
            return List.of("No other co-op members found on this profile.");
        }
        if (live) {
            return List.of();
        }
        if (coop.lastSeenAt == 0) {
            return List.of("Online status from co-op join/leave messages,",
                    "visit your private island to see all members.");
        }
        final long minutes = TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - coop.lastSeenAt);
        return List.of("Online status from your private island, " + TimeUtil.formatAge(minutes));
    }

    private void warpTo(String member) {
        this.onClose();
        final ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            // our own client sees the message too and arms the invite auto-accept, see WarpToService
            connection.sendCommand("cchat !warpto " + member);
        }
    }

    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        Theme.update();
        graphics.fill(0, 0, this.width, this.height, Theme.BACKDROP);
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        final float factor = UiScale.factor();
        graphics.pose().pushMatrix();
        graphics.pose().scale(factor, factor);
        RenderUtil.shadow(graphics, this.windowX, this.windowY, WINDOW_WIDTH, this.windowHeight, Theme.WINDOW_RADIUS);
        RenderUtil.roundedRectWithBorder(graphics, this.windowX, this.windowY, WINDOW_WIDTH, this.windowHeight,
                Theme.WINDOW_RADIUS, Theme.PANEL, Theme.BORDER);
        final int center = this.windowX + WINDOW_WIDTH / 2;
        int y = this.windowY + PADDING;
        UiText.drawCentered(graphics, this.title.getString(), center, y, Theme.TEXT, UiText.Weight.DISPLAY);
        y += TITLE_HEIGHT;
        for (final FormattedCharSequence line : this.hint) {
            UiText.drawLine(graphics, line, this.windowX + PADDING, y, Theme.TEXT_MUTED);
            y += LINE_HEIGHT;
        }
        super.extractRenderState(graphics, (int) (mouseX / factor), (int) (mouseY / factor), delta);
        graphics.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        return super.mouseClicked(virtual(event), doubleClick);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent event) {
        return super.mouseReleased(virtual(event));
    }

    /** The event in the virtual coordinates the buttons are laid out in. */
    private static MouseButtonEvent virtual(MouseButtonEvent event) {
        final float factor = UiScale.factor();
        return new MouseButtonEvent(event.x() / factor, event.y() / factor, event.buttonInfo());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A neutral SkySens button spanning the window, with an accent ring while it has the keyboard focus. */
    private final class MenuButton extends AbstractButton {

        private final Runnable action;

        private MenuButton(int y, int height, String label, Runnable action) {
            super(WarpToMenuScreen.this.windowX + PADDING, y, WINDOW_WIDTH - 2 * PADDING, height,
                    Component.literal(label));
            this.action = action;
        }

        @Override
        public void onPress(@NotNull InputWithModifiers input) {
            this.action.run();
        }

        @Override
        protected void extractContents(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            final ButtonColors colors = this.active
                    ? ButtonColors.of(Theme.POPOVER, Theme.TEXT, this.isHovered())
                    : ButtonColors.disabled(Theme.POPOVER, Theme.TEXT, Theme.TEXT_FAINT);
            RenderUtil.roundedRectWithBorder(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), 4,
                    colors.fill(), colors.border());
            if (this.isFocused()) {
                RenderUtil.roundedRing(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), 4,
                        Theme.ACCENT);
            }
            UiText.drawCentered(graphics, UiText.ellipsize(this.getMessage().getString(), this.getWidth() - 8),
                    this.getX() + this.getWidth() / 2,
                    this.getY() + (this.getHeight() - UiText.lineHeight()) / 2 + 1, colors.text(),
                    UiText.Weight.SEMIBOLD);
        }

        @Override
        public void updateWidgetNarration(@NotNull NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }
}
