package de.vantrex.skysens.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.hud.HudRegistry;
import de.vantrex.skysens.client.core.hud.MovableHud;
import de.vantrex.skysens.client.ui.HudEditorLayout.Rect;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import de.vantrex.skysens.client.util.KeyUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Moves and scales every {@link MovableHud} ({@code /skysens hud}, or the button in General): drag with the left mouse
 * button (snaps, Shift switches that off), arrow keys nudge (Shift: further), Ctrl + mouse wheel scales, right click
 * resets, Ctrl+Z undoes. Shows all elements with a preview, also switched off ones and outside SkyBlock; the live HUD
 * isn't drawn meanwhile. Saves when closed.
 */
public class HudEditorScreen extends Screen {

    private static final float SCALE_STEP = 0.05f;
    private static final float SNAP_DISTANCE = 4f;
    private static final int NUDGE = 1;
    private static final int NUDGE_FAR = 10;
    private static final int UNDO_LIMIT = 50;
    /** Positions are floats stored in percent; this keeps rounding noise from widening an outline by a pixel. */
    private static final float EPSILON = 0.001f;
    private static final int OUTLINE = 0xFFAAAAAA;
    private static final int OUTLINE_ACTIVE = 0xFFFFFFFF;
    private static final int OUTLINE_DISABLED = 0xFFAA5555;
    private static final int HOVER_FILL = 0x30FFFFFF;
    private static final int LABEL_PADDING = 3;
    private static final int HINT_PADDING = 6;
    private static final int HINT_MARGIN = 4;
    private static final String HINT_SEPARATOR = " · ";
    private static final List<String> HINTS = List.of("Drag to move", "Shift + Drag: no snapping", "Arrows: nudge",
            "Shift + Arrows: 10 px", "Ctrl + Scroll: scale", "Right click: reset", "Ctrl + Z: undo",
            "Esc: save and close");

    /** Changes of one kind that follow each other on the same element are undone in one step. */
    private enum Change {
        DRAG, NUDGE, SCALE, RESET
    }

    private record Undo(MovableHud hud, Change change, Runnable restore) {
    }

    private final @Nullable Screen parent;
    private final Deque<Undo> undos = new ArrayDeque<>();
    private List<MovableHud> huds = List.of();
    private @Nullable MovableHud dragging;
    /** The element the mouse was last moved onto, null if it was moved onto none. */
    private @Nullable MovableHud pointed;
    /** Set on opening and resizing: the mouse may rest on an element already, without having moved. */
    private boolean findPointed;
    /** The element that was last clicked or nudged. */
    private @Nullable MovableHud selected;
    /** How to undo the running drag; null once it is on the undo stack. */
    private @Nullable Runnable beforeDrag;
    /** Whether the next change may be merged into the newest undo step. */
    private boolean mergeUndo;
    private @Nullable Float guideX;
    private @Nullable Float guideY;
    private double grabX;
    private double grabY;

    public HudEditorScreen(@Nullable Screen parent) {
        super(Component.literal("SkySens HUD Editor"));
        this.parent = parent;
    }

    /** Opens the editor. Queued, so a chat screen that is just being closed doesn't close it again. */
    public static void open() {
        final Minecraft client = Minecraft.getInstance();
        client.schedule(() -> {
            // Don't return to the chat screen the command was typed in
            final Screen parent = client.gui.screen() instanceof ChatScreen ? null : client.gui.screen();
            client.gui.setScreen(new HudEditorScreen(parent));
        });
    }

    @Override
    protected void init() {
        this.huds = HudRegistry.getInstance().all();
        this.findPointed = true;
        Theme.loadFromConfig();
        UiText.loadFromConfig();
        HudRegistry.getInstance().setEditing(true);
    }

    @Override
    public void removed() {
        HudRegistry.getInstance().setEditing(false);
        this.endDrag();
        SkysensConfig.getConfig().saveToFile();
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // no blur, the previews have to look like the real HUD
        graphics.fill(0, 0, this.width, this.height, 0x40000000);
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        Theme.update();
        if (this.findPointed) {
            // only once: an element nudged away from under the mouse stays the one the arrow keys move
            this.pointed = this.hudAt(mouseX, mouseY);
            this.findPointed = false;
        }
        final MovableHud active = this.active();
        for (final MovableHud hud : this.huds) {
            this.drawHud(graphics, hud, hud == active);
        }
        this.drawGuides(graphics);
        if (this.dragging == null) {
            this.drawHint(graphics, active);
        }
        if (active != null) {
            final Rect label = this.labelRect(active);
            // on a backing, it often lies over another element
            RenderUtil.roundedRectWithBorder(graphics, (int) label.left(), (int) label.top(), (int) label.width(),
                    (int) label.height(), 3, Theme.POPOVER, Theme.POPOVER_BORDER);
            UiText.draw(graphics, label(active), (int) label.left() + LABEL_PADDING, (int) label.top() + 2,
                    Theme.TEXT);
        }
    }

    /** The element that is highlighted and that the arrow keys move. */
    private @Nullable MovableHud active() {
        if (this.dragging != null) {
            return this.dragging;
        }
        return this.pointed != null ? this.pointed : this.selected;
    }

    private void drawHud(GuiGraphicsExtractor graphics, MovableHud hud, boolean active) {
        final float scale = hud.scale();
        final Rect rect = this.rect(hud);
        graphics.pose().pushMatrix();
        graphics.pose().translate(rect.left(), rect.top());
        graphics.pose().scale(scale, scale);
        hud.renderPreview(graphics);
        graphics.pose().popMatrix();

        final int x0 = (int) Math.floor(rect.left() + EPSILON) - 1;
        final int y0 = (int) Math.floor(rect.top() + EPSILON) - 1;
        final int x1 = (int) Math.ceil(rect.left() + rect.width() - EPSILON) + 1;
        final int y1 = (int) Math.ceil(rect.top() + rect.height() - EPSILON) + 1;
        if (active) {
            graphics.fill(x0, y0, x1, y1, HOVER_FILL);
        }
        final int color = !hud.isEnabled() ? OUTLINE_DISABLED : active ? OUTLINE_ACTIVE : OUTLINE;
        graphics.fill(x0, y0, x1, y0 + 1, color);
        graphics.fill(x0, y1 - 1, x1, y1, color);
        graphics.fill(x0, y0, x0 + 1, y1, color);
        graphics.fill(x1 - 1, y0, x1, y1, color);
    }

    private static String label(MovableHud hud) {
        return hud.name() + (hud.isEnabled() ? "" : " (disabled)") + String.format(" · %.0f%%", hud.scale() * 100f);
    }

    /** The label's box: above the element, or below it if there is no room. */
    private Rect labelRect(MovableHud hud) {
        final Rect rect = this.rect(hud);
        final int width = UiText.width(label(hud)) + 2 * LABEL_PADDING;
        final int height = UiText.lineHeight() + 3;
        final int above = (int) Math.floor(rect.top() + EPSILON) - height - 2;
        final int top = above >= 0 ? above : (int) Math.ceil(rect.top() + rect.height() - EPSILON) + 2;
        final float left = Math.max(0f, Math.min(rect.left() - 1, this.width - width));
        return new Rect(left, top, width, height);
    }

    private void drawGuides(GuiGraphicsExtractor graphics) {
        if (this.guideX != null) {
            final int x = Math.min((int) (this.guideX + EPSILON), this.width - 1);
            graphics.fill(x, 0, x + 1, this.height, Theme.ACCENT);
        }
        if (this.guideY != null) {
            final int y = Math.min((int) (this.guideY + EPSILON), this.height - 1);
            graphics.fill(0, y, this.width, y + 1, Theme.ACCENT);
        }
    }

    /** The controls, in a box that stays clear of the elements and of the active element's label. */
    private void drawHint(GuiGraphicsExtractor graphics, @Nullable MovableHud active) {
        final List<String> lines = this.hintLines(Math.min(320, this.width - 2 * (HINT_MARGIN + HINT_PADDING)));
        final int lineStep = UiText.lineHeight() + 2;
        final int width = lines.stream().mapToInt(UiText::width).max().orElse(0) + 2 * HINT_PADDING;
        final int height = lines.size() * lineStep - 2 + 2 * HINT_PADDING;
        final List<Rect> occupied = new ArrayList<>();
        for (final MovableHud hud : this.huds) {
            final Rect rect = this.rect(hud);
            // with the outline
            occupied.add(new Rect(rect.left() - 1, rect.top() - 1, rect.width() + 2, rect.height() + 2));
        }
        if (active != null) {
            occupied.add(this.labelRect(active));
        }
        final Rect box = HudEditorLayout.placeHint(this.width, this.height, width, height, occupied, HINT_MARGIN);
        final int left = (int) box.left();
        final int top = (int) box.top();
        RenderUtil.roundedRectWithBorder(graphics, left, top, width, height, 4, Theme.POPOVER, Theme.POPOVER_BORDER);
        for (int i = 0; i < lines.size(); i++) {
            UiText.drawCentered(graphics, lines.get(i), left + width / 2, top + HINT_PADDING + i * lineStep, Theme.TEXT);
        }
    }

    /** The controls, joined into as few lines of at most the width as possible without splitting one. */
    private List<String> hintLines(int maxWidth) {
        final List<String> lines = new ArrayList<>();
        String line = "";
        for (final String hint : HINTS) {
            final String joined = line.isEmpty() ? hint : line + HINT_SEPARATOR + hint;
            if (!line.isEmpty() && UiText.width(joined) > maxWidth) {
                lines.add(line);
                line = hint;
            } else {
                line = joined;
            }
        }
        lines.add(line);
        return lines;
    }

    /** Position and scaled size of the element on this screen. */
    private Rect rect(MovableHud hud) {
        final float scale = hud.scale();
        return new Rect(hud.left(this.width, this.height), hud.top(this.width, this.height),
                hud.width() * scale, hud.height() * scale);
    }

    /** The topmost element under the point, null if there is none. */
    private @Nullable MovableHud hudAt(double x, double y) {
        for (int i = this.huds.size() - 1; i >= 0; i--) {
            final MovableHud hud = this.huds.get(i);
            final Rect rect = this.rect(hud);
            if (x >= rect.left() && x <= rect.left() + rect.width() && y >= rect.top() && y <= rect.top() + rect.height()) {
                return hud;
            }
        }
        return null;
    }

    /**
     * Moves the element so its top left corner is at the point, but keeps it on the screen.
     *
     * @return false if it is there already; its saved values are left alone then
     */
    private boolean moveClamped(MovableHud hud, float left, float top) {
        final Rect rect = this.rect(hud);
        final float newLeft = Math.clamp(left, 0f, Math.max(0f, this.width - rect.width()));
        final float newTop = Math.clamp(top, 0f, Math.max(0f, this.height - rect.height()));
        if (Math.abs(newLeft - rect.left()) < EPSILON && Math.abs(newTop - rect.top()) < EPSILON) {
            return false;
        }
        hud.moveTo(newLeft, newTop, this.width, this.height);
        return true;
    }

    private void pushUndo(MovableHud hud, Change change, Runnable restore) {
        final Undo newest = this.undos.peek();
        final boolean merge = this.mergeUndo && newest != null && newest.hud() == hud && newest.change() == change;
        this.mergeUndo = change == Change.NUDGE || change == Change.SCALE;
        if (merge) {
            return;
        }
        this.undos.push(new Undo(hud, change, restore));
        if (this.undos.size() > UNDO_LIMIT) {
            this.undos.removeLast();
        }
    }

    private void undo() {
        final Undo undo = this.undos.poll();
        if (undo != null) {
            undo.restore().run();
            this.selected = undo.hud();
            this.pointed = null;
            this.mergeUndo = false;
        }
    }

    private void nudge(MovableHud hud, int dx, int dy) {
        final Runnable restore = hud.snapshot();
        final Rect rect = this.rect(hud);
        this.selected = hud;
        if (this.moveClamped(hud, rect.left() + dx, rect.top() + dy)) {
            this.pushUndo(hud, Change.NUDGE, restore);
        }
    }

    private void endDrag() {
        this.dragging = null;
        this.beforeDrag = null;
        this.guideX = null;
        this.guideY = null;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        this.pointed = this.hudAt(mouseX, mouseY);
        this.mergeUndo = false;
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        if (this.dragging != null) {
            return true;
        }
        final MovableHud hud = this.hudAt(event.x(), event.y());
        this.pointed = hud;
        this.selected = hud;
        this.mergeUndo = false;
        if (hud == null) {
            return super.mouseClicked(event, doubleClick);
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.dragging = hud;
            this.beforeDrag = hud.snapshot();
            this.grabX = event.x() - hud.left(this.width, this.height);
            this.grabY = event.y() - hud.top(this.width, this.height);
        } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            final Runnable restore = hud.snapshot();
            final Rect before = this.rect(hud);
            hud.reset();
            if (!before.equals(this.rect(hud))) {
                this.pushUndo(hud, Change.RESET, restore);
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent event, double dragX, double dragY) {
        if (this.dragging == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseDragged(event, dragX, dragY);
        }
        final Rect rect = this.rect(this.dragging);
        float left = (float) (event.x() - this.grabX);
        float top = (float) (event.y() - this.grabY);
        this.guideX = null;
        this.guideY = null;
        if (!keyDown(InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT)) {
            final List<Rect> others = this.huds.stream().filter(hud -> hud != this.dragging).map(this::rect).toList();
            final HudEditorLayout.Snap snap = HudEditorLayout.snap(new Rect(left, top, rect.width(), rect.height()),
                    others, this.width, this.height, SNAP_DISTANCE);
            left = snap.left();
            top = snap.top();
            this.guideX = snap.guideX();
            this.guideY = snap.guideY();
        }
        if (this.moveClamped(this.dragging, left, top) && this.beforeDrag != null) {
            this.pushUndo(this.dragging, Change.DRAG, this.beforeDrag);
            this.beforeDrag = null;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.dragging != null) {
            this.pointed = this.dragging;
            this.endDrag();
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        final MovableHud hud = this.dragging != null ? this.dragging : this.hudAt(mouseX, mouseY);
        if (hud == null || scrollY == 0 || !keyDown(InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        final float oldScale = hud.scale();
        final float stepped = Math.round((oldScale + Math.signum((float) scrollY) * SCALE_STEP) / SCALE_STEP) * SCALE_STEP;
        final float newScale = Math.clamp(stepped, hud.minScale(), hud.maxScale());
        if (newScale == oldScale) {
            return true;
        }
        final Runnable restore = hud.snapshot();
        // scale around the element's centre, so it doesn't jump away from the cursor
        final float centreX = hud.left(this.width, this.height) + hud.width() * oldScale / 2f;
        final float centreY = hud.top(this.width, this.height) + hud.height() * oldScale / 2f;
        hud.setScale(newScale);
        this.moveClamped(hud, centreX - hud.width() * newScale / 2f, centreY - hud.height() * newScale / 2f);
        if (this.dragging == hud) {
            this.grabX = mouseX - hud.left(this.width, this.height);
            this.grabY = mouseY - hud.top(this.width, this.height);
            // scaling while dragging is part of the drag
            if (this.beforeDrag != null) {
                this.pushUndo(hud, Change.DRAG, this.beforeDrag);
                this.beforeDrag = null;
            }
        } else {
            this.pushUndo(hud, Change.SCALE, restore);
        }
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        int dx = 0;
        int dy = 0;
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> dx = -1;
            case InputConstants.KEY_RIGHT -> dx = 1;
            case InputConstants.KEY_UP -> dy = -1;
            case InputConstants.KEY_DOWN -> dy = 1;
            default -> {
                if (event.hasControlDown() && KeyUtil.layoutKey(event) == InputConstants.KEY_Z) {
                    if (this.dragging == null) {
                        this.undo();
                    }
                    return true;
                }
                return super.keyPressed(event);
            }
        }
        final MovableHud hud = this.active();
        if (this.dragging == null && hud != null) {
            final int step = event.hasShiftDown() ? NUDGE_FAR : NUDGE;
            this.nudge(hud, dx * step, dy * step);
        }
        return true;
    }

    private static boolean keyDown(int left, int right) {
        final Window window = Minecraft.getInstance().getWindow();
        return InputConstants.isKeyDown(window, left) || InputConstants.isKeyDown(window, right);
    }

}
