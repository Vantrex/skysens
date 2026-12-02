package de.vantrex.skysens.client.ui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import de.vantrex.skysens.client.config.annotation.ConfigSliderManualInput;
import de.vantrex.skysens.client.ui.model.OptionNode;
import de.vantrex.skysens.client.ui.render.Animated;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Util;

import java.util.Locale;

/**
 * Numeric option rendered as a pill slider with a value chip. Writes the exact boxed type of the option.
 */
public class SliderWidget extends CardWidget {

    private static final int TRACK_W = 100;
    private static final int CHIP_W = 30;
    private static final int MANUAL_CHIP_W = 42;
    private static final int GAP = 6;
    private static final int H = 14;
    private static final int MAX_INPUT_LENGTH = 16;

    private static SliderWidget focusedWidget;

    private final double min;
    private final double max;
    private final double step;
    private final ConfigSliderManualInput manualInput;
    private final Animated thumb = new Animated(8f, 100f);
    private int lastThumbBase = -1;
    private boolean dragging;
    private String editText;
    /** Left x of the track as of the last render/layout; used by drag handling. */
    private int trackX;

    public SliderWidget(OptionNode node) {
        super(node);
        this.manualInput = node.annotation(ConfigSliderManualInput.class);
        ConfigEditorSlider s = node.annotation(ConfigEditorSlider.class);
        if (s != null) {
            this.min = s.minValue();
            this.max = Math.max(s.minValue(), s.maxValue());
            this.step = s.minStep();
        } else {
            this.min = 0;
            this.max = 100;
            this.step = 1;
        }
    }

    @Override
    protected int controlWidth() {
        return TRACK_W + GAP + chipWidth();
    }

    private int chipWidth() {
        return manualInput == null ? CHIP_W : MANUAL_CHIP_W;
    }

    private int chipX() {
        return controlX() + TRACK_W + GAP;
    }

    private boolean overChip(double mx, double my) {
        return mx >= chipX() && mx < chipX() + chipWidth()
                && my >= controlY() && my < controlY() + H;
    }

    private boolean focused() {
        return focusedWidget == this;
    }

    @Override
    protected int controlHeight() {
        return H;
    }

    private boolean isIntegral() {
        Class<?> t = node.valueType();
        return t == int.class || t == Integer.class || t == long.class || t == Long.class;
    }

    private double current() {
        return node.get() instanceof Number n ? n.doubleValue() : min;
    }

    private double snap(double v) {
        double r = v;
        if (step > 0) {
            r = min + Math.round((v - min) / step) * step;
        }
        return Math.max(min, Math.min(max, r));
    }

    private Object box(double v) {
        Class<?> t = node.valueType();
        if (t == int.class || t == Integer.class) {
            return Integer.valueOf((int) Math.round(v));
        }
        if (t == long.class || t == Long.class) {
            return Long.valueOf(Math.round(v));
        }
        if (t == double.class || t == Double.class) {
            return Double.valueOf(Math.round(v * 1_000_000d) / 1_000_000d);
        }
        return Float.valueOf((float) v);
    }

    private void setValue(double v) {
        Object nv = box(snap(v));
        if (!nv.equals(node.get())) {
            node.set(nv);
        }
    }

    private void commitEdit() {
        if (!focused()) {
            return;
        }
        String text = editText;
        focusedWidget = null;
        editText = null;
        try {
            double value = Double.parseDouble(text);
            if (step > 0) {
                value = min + Math.round((value - min) / step) * step;
            }
            value = Math.max(manualInput.hardMin(), Math.min(manualInput.hardMax(), value));
            Object nv = box(value);
            if (!nv.equals(node.get())) {
                node.set(nv);
            }
        } catch (NumberFormatException ignored) {
        }
    }

    /** Commits a focused manual value when a click moves outside its chip. */
    public static void handleClick(double mx, double my) {
        SliderWidget focused = focusedWidget;
        if (focused != null && !focused.overChip(mx, my)) {
            focused.commitEdit();
        }
    }

    /** Discards any in-progress manual entry when the config screen closes. */
    public static void cancelFocusedEdit() {
        if (focusedWidget != null) {
            focusedWidget.editText = null;
            focusedWidget = null;
        }
    }

    private void setFromMouse(double mx) {
        double frac = Math.max(0.0, Math.min(1.0, (mx - trackX) / TRACK_W));
        setValue(min + frac * (max - min));
    }

    private String format(double v) {
        if (isIntegral() || step >= 1) {
            return String.valueOf(Math.round(v));
        }
        return String.format(Locale.ROOT, step < 0.1 ? "%.2f" : "%.1f", v);
    }

    private boolean overSlider(double mx, double my) {
        return mx >= controlX() - 4 && mx < controlX() + TRACK_W + 4
                && my >= controlY() && my < controlY() + H;
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int cx, int cy, int mouseX, int mouseY,
                                 float partialTick) {
        trackX = cx;
        double cur = current();
        double thumbValue = Math.max(min, Math.min(max, cur));
        double frac = max > min ? (thumbValue - min) / (max - min) : 0.0;
        int midY = cy + H / 2;
        int thumbCx = cx + (int) Math.round(frac * TRACK_W);

        int th = Theme.style().sliderTrackH();
        int trackTop = midY - th / 2;
        RenderUtil.roundedRect(g, cx, trackTop, TRACK_W, th, th / 2, Theme.TRACK);
        int fillW = thumbCx - cx;
        if (fillW > 0) {
            RenderUtil.roundedRect(g, cx, trackTop, fillW, th, th / 2, Theme.ACCENT);
        }

        int base = Theme.style().thumbSize();
        if (base != lastThumbBase) {
            lastThumbBase = base;
            thumb.snap(base);
        }
        boolean active = dragging || overSlider(mouseX, mouseY);
        thumb.target(active ? base + 2 : base);
        int r = Math.round(thumb.value() / 2f);
        RenderUtil.knob(g, thumbCx, midY, r, active ? 1f : 0.6f);

        int chipX = cx + TRACK_W + GAP;
        boolean focused = focused();
        int chipWidth = chipWidth();
        RenderUtil.inputBox(g, chipX, cy, chipWidth, H, 3, focused, Theme.ACCENT, Theme.BORDER);
        String label = focused ? editText + ((Util.getMillis() / 500) % 2 == 0 ? "|" : "") : format(cur);
        RenderUtil.scissor(g, chipX, cy, chipWidth, H);
        UiText.drawCentered(g, label, chipX + chipWidth / 2, cy + (H - UiText.lineHeight()) / 2 + 1,
                Theme.TEXT);
        RenderUtil.unscissor(g);
    }

    @Override
    protected boolean onMouseClicked(double mx, double my, int button) {
        if (button == 0 && manualInput != null && overChip(mx, my)) {
            if (focusedWidget != null && focusedWidget != this) {
                focusedWidget.commitEdit();
            }
            if (!focused()) {
                editText = format(current());
            }
            focusedWidget = this;
            return true;
        }
        if (focused()) {
            commitEdit();
        }
        if (button == 0 && overSlider(mx, my)) {
            trackX = controlX();
            dragging = true;
            setFromMouse(mx);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (!focused()) {
            return false;
        }
        if (e.isPaste()) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null) {
                for (int i = 0; i < clip.length(); i++) {
                    appendCharacter(clip.charAt(i));
                }
            }
            return true;
        }
        switch (e.key()) {
            case InputConstants.KEY_BACKSPACE -> {
                if (e.hasControlDownWithQuirk()) {
                    editText = "";
                } else if (!editText.isEmpty()) {
                    editText = editText.substring(0, editText.length() - 1);
                }
                return true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                commitEdit();
                return true;
            }
            default -> {
                return !e.hasControlDown();
            }
        }
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (!focused() || !e.isAllowedChatCharacter()) {
            return false;
        }
        String typed = e.codepointAsString();
        if (typed.length() == 1) {
            appendCharacter(typed.charAt(0));
        }
        return true;
    }

    private void appendCharacter(char c) {
        if (editText.length() >= MAX_INPUT_LENGTH) {
            return;
        }
        if (c >= '0' && c <= '9') {
            editText += c;
        } else if (c == '-' && editText.isEmpty()) {
            editText = "-";
        } else if (c == '.' && !isIntegral() && !editText.contains(".")) {
            editText = editText.isEmpty() ? "0." : editText + ".";
        }
    }

    @Override
    protected void onReset() {
        dragging = false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && button == 0) {
            setFromMouse(mx);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            return true;
        }
        return false;
    }

    // No mouseScrolled override: the wheel always scrolls the page, so scrolling past a
    // slider (e.g. mouse sensitivity) can never change its value by accident.
}
