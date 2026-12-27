package de.vantrex.skysens.client.features.bi.dashboard;

import com.mojang.blaze3d.platform.InputConstants;
import de.vantrex.skysens.client.ui.SearchField;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import de.vantrex.skysens.client.ui.widget.ConfirmButtons;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/**
 * The popover of the range bar's "Custom" segment: "Last N days" or "From - to" (dates {@code dd.mm.yyyy}, optional
 * times {@code hh:mm}, in the player's time zone). The input is checked on every change; Apply (or Enter) is only
 * possible with a valid range, otherwise the reason is shown in red.
 */
final class CustomRangeEditor {

    static final int WIDTH = 280;
    private static final int PAD = 10;
    private static final int FIELD_H = 16;
    private static final int ROW_GAP = 6;
    private static final int BTN_H = 18;
    private static final int LABEL_W = 34;
    private static final int RECENT_ROW_H = 14;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private enum Mode { LAST_DAYS, BETWEEN }

    private final Consumer<DashboardRange> onApply;
    private final Runnable onCancel;
    private final SearchField days;
    private final SearchField fromDate;
    private final SearchField fromTime;
    private final SearchField toDate;
    private final SearchField toTime;
    private Mode mode = Mode.LAST_DAYS;
    private DashboardRange.Parsed parsed = DashboardRange.Parsed.fail("");
    /** The recently applied custom ranges (newest first), read when the popover opens. */
    private List<DashboardRange> recent = List.of();

    // geometry of the last frame
    private int x, y, h;
    private int[] lastChip = new int[4];
    private int[] betweenChip = new int[4];
    private int[] cancel = new int[4];
    private int[] apply = new int[4];
    private int recentY;
    private int maxHeight = Integer.MAX_VALUE;

    CustomRangeEditor(Consumer<DashboardRange> onApply, Runnable onCancel) {
        this.onApply = onApply;
        this.onCancel = onCancel;
        this.days = field("14", 4, cp -> cp >= '0' && cp <= '9');
        this.fromDate = field("dd.mm.yyyy", 10, CustomRangeEditor::dateChar);
        this.fromTime = field("hh:mm", 5, CustomRangeEditor::timeChar);
        this.toDate = field("dd.mm.yyyy", 10, CustomRangeEditor::dateChar);
        this.toTime = field("hh:mm", 5, CustomRangeEditor::timeChar);
    }

    private SearchField field(String placeholder, int maxLength, IntPredicate filter) {
        return new SearchField(text -> validate()).noHint().placeholder(placeholder).maxLength(maxLength)
                .charFilter(filter).onEnter(this::tryApply);
    }

    private static boolean dateChar(int cp) {
        return (cp >= '0' && cp <= '9') || cp == '.' || cp == '-';
    }

    private static boolean timeChar(int cp) {
        return (cp >= '0' && cp <= '9') || cp == ':';
    }

    /**
     * Fills the inputs from {@code current} if it is a custom range, else from {@code remembered} (the last custom
     * range), else "last 14 days" and "the last 7 days up to today".
     */
    void open(DashboardRange current, @Nullable DashboardRange remembered) {
        recent = RecentRanges.list();
        final DashboardRange source = current.custom() ? current : remembered;
        final LocalDate today = LocalDate.now();
        days.setText("14");
        fromDate.setText(DashboardRange.INPUT_DATE.format(today.minusDays(6)));
        fromTime.setText("");
        toDate.setText(DashboardRange.INPUT_DATE.format(today));
        toTime.setText("");
        mode = Mode.LAST_DAYS;
        if (source != null && source.customDays() > 0) {
            days.setText(Integer.toString(source.customDays()));
        } else if (source != null && source.start() != null && source.end() != null) {
            mode = Mode.BETWEEN;
            final LocalDateTime start = source.start();
            final LocalDateTime end = source.end();
            fromDate.setText(DashboardRange.INPUT_DATE.format(start));
            fromTime.setText(start.toLocalTime().equals(LocalTime.MIDNIGHT) ? "" : TIME.format(start));
            if (end.toLocalTime().equals(LocalTime.MIDNIGHT)) {
                toDate.setText(DashboardRange.INPUT_DATE.format(end.toLocalDate().minusDays(1)));
                toTime.setText("");
            } else {
                toDate.setText(DashboardRange.INPUT_DATE.format(end));
                toTime.setText(TIME.format(end));
            }
        }
        focus(mode == Mode.LAST_DAYS ? days : fromDate);
        validate();
    }

    private List<SearchField> fields() {
        return mode == Mode.LAST_DAYS ? List.of(days) : List.of(fromDate, fromTime, toDate, toTime);
    }

    private void focus(@Nullable SearchField field) {
        for (SearchField f : List.of(days, fromDate, fromTime, toDate, toTime)) {
            f.setFocused(f == field);
        }
    }

    private void validate() {
        parsed = mode == Mode.LAST_DAYS ? DashboardRange.parseLastDays(days.text())
                : DashboardRange.parseBetween(fromDate.text(), fromTime.text(), toDate.text(), toTime.text(),
                LocalDateTime.now());
    }

    private void tryApply() {
        validate();
        if (parsed.range() != null) {
            onApply.accept(parsed.range());
        }
    }

    /** Height of the popover for the current mode. */
    int height() {
        final int rows = mode == Mode.LAST_DAYS ? 1 : 2;
        return PAD + 14 + FIELD_H + 10 + rows * (FIELD_H + ROW_GAP) + messageLines().size() * 10 + recentHeight() + 8 + BTN_H + PAD;
    }

    private int recentHeight() {
        final int rows = recentRows();
        return rows == 0 ? 0 : 8 + 12 + rows * RECENT_ROW_H;
    }

    /** As many recent ranges as fit in {@link #maxHeight}: a low window drops the oldest, never the buttons. */
    private int recentRows() {
        final int rows = mode == Mode.LAST_DAYS ? 1 : 2;
        final int rest = PAD + 14 + FIELD_H + 10 + rows * (FIELD_H + ROW_GAP) + messageLines().size() * 10 + 8 + BTN_H
                + PAD;
        return Math.max(0, Math.min(recent.size(), (maxHeight - rest - 8 - 12) / RECENT_ROW_H));
    }

    /** The room the popover may take; set by the screen before drawing. */
    void limitHeight(int height) {
        maxHeight = height;
    }

    private static String recentLabel(DashboardRange r) {
        return r.customDays() > 0 ? r.label() : r.phrase();
    }

    private List<FormattedCharSequence> messageLines() {
        return UiText.wrap(message(), WIDTH - 2 * PAD);
    }

    private String message() {
        if (parsed.range() == null) {
            return parsed.error() == null ? "" : parsed.error();
        }
        final String zone = ZoneId.systemDefault().getId();
        return mode == Mode.LAST_DAYS
                ? "Today and the days before it, your time (" + zone + ")."
                : "Shows " + parsed.range().phrase() + ", your time (" + zone + "). Without a time: whole days.";
    }

    /** Draws the popover with its top-left corner at ({@code px}, {@code py}). */
    void render(GuiGraphicsExtractor g, int px, int py, int mouseX, int mouseY) {
        x = px;
        y = py;
        h = height();
        RenderUtil.shadow(g, x, y, WIDTH, h, 6);
        RenderUtil.roundedRectWithBorder(g, x, y, WIDTH, h, 6, Theme.POPOVER, Theme.POPOVER_BORDER);
        UiText.draw(g, "Custom range", x + PAD, y + PAD, Theme.TEXT, UiText.Weight.SEMIBOLD);

        // mode: two segments
        int cy = y + PAD + 14;
        final int segW = (WIDTH - 2 * PAD - 4) / 2;
        RenderUtil.roundedRect(g, x + PAD, cy, WIDTH - 2 * PAD, FIELD_H, 5, Theme.INPUT);
        lastChip = new int[]{x + PAD + 2, cy + 2, segW, FIELD_H - 4};
        betweenChip = new int[]{x + PAD + 2 + segW, cy + 2, segW, FIELD_H - 4};
        segment(g, lastChip, "Last N days", mode == Mode.LAST_DAYS, mouseX, mouseY);
        segment(g, betweenChip, "From - to", mode == Mode.BETWEEN, mouseX, mouseY);
        cy += FIELD_H + 10;

        final int textDy = (FIELD_H - UiText.lineHeight()) / 2 + 1;
        if (mode == Mode.LAST_DAYS) {
            UiText.draw(g, "Last", x + PAD, cy + textDy, Theme.TEXT_MUTED);
            days.layout(x + PAD + LABEL_W, cy, 50, FIELD_H);
            days.render(g, mouseX, mouseY);
            UiText.draw(g, "days, up to " + DashboardRange.MAX_CUSTOM_DAYS, x + PAD + LABEL_W + 58, cy + textDy,
                    Theme.TEXT_MUTED);
            cy += FIELD_H + ROW_GAP;
        } else {
            final int dateW = 92;
            final int timeW = 56;
            UiText.draw(g, "From", x + PAD, cy + textDy, Theme.TEXT_MUTED);
            fromDate.layout(x + PAD + LABEL_W, cy, dateW, FIELD_H);
            fromTime.layout(x + PAD + LABEL_W + dateW + 6, cy, timeW, FIELD_H);
            fromDate.render(g, mouseX, mouseY);
            fromTime.render(g, mouseX, mouseY);
            UiText.draw(g, "time optional", x + PAD + LABEL_W + dateW + timeW + 12, cy + textDy, Theme.TEXT_FAINT);
            cy += FIELD_H + ROW_GAP;
            UiText.draw(g, "To", x + PAD, cy + textDy, Theme.TEXT_MUTED);
            toDate.layout(x + PAD + LABEL_W, cy, dateW, FIELD_H);
            toTime.layout(x + PAD + LABEL_W + dateW + 6, cy, timeW, FIELD_H);
            toDate.render(g, mouseX, mouseY);
            toTime.render(g, mouseX, mouseY);
            cy += FIELD_H + ROW_GAP;
        }

        final int colour = parsed.range() == null ? Theme.DANGER : Theme.TEXT_FAINT;
        for (FormattedCharSequence line : messageLines()) {
            UiText.drawLine(g, line, x + PAD, cy, colour);
            cy += 10;
        }

        final int recentRows = recentRows();
        if (recentRows > 0) {
            cy += 8;
            UiText.draw(g, "Recent", x + PAD, cy, Theme.TEXT_MUTED, UiText.Weight.SEMIBOLD);
            cy += 12;
            recentY = cy;
            for (int i = 0; i < recentRows; i++) {
                final int ry = cy + i * RECENT_ROW_H;
                final boolean hover = RenderUtil.inside(mouseX, mouseY, x + PAD, ry, WIDTH - 2 * PAD, RECENT_ROW_H);
                if (hover) {
                    RenderUtil.roundedRect(g, x + PAD, ry, WIDTH - 2 * PAD, RECENT_ROW_H, 4, Theme.HOVER_OVERLAY);
                }
                UiText.draw(g, recentLabel(recent.get(i)), x + PAD + 4, ry + (RECENT_ROW_H - UiText.lineHeight()) / 2 + 1,
                        hover ? Theme.TEXT : Theme.TEXT_MUTED);
            }
        }

        final int[] panel = {x, y, WIDTH, h};
        cancel = ConfirmButtons.button(panel, 0, PAD, BTN_H, 8);
        apply = ConfirmButtons.button(panel, 1, PAD, BTN_H, 8);
        ConfirmButtons.drawCancel(g, cancel, mouseX, mouseY);
        if (parsed.range() != null) {
            ConfirmButtons.draw(g, apply, "Apply", Theme.ACCENT, Theme.ACCENT_HOVER, 0xFFFFFFFF, mouseX, mouseY);
        } else {
            ConfirmButtons.draw(g, apply, "Apply", Theme.TRACK, Theme.TRACK, Theme.TEXT_FAINT, -1, -1);
        }
    }

    private static void segment(GuiGraphicsExtractor g, int[] r, String label, boolean active, int mouseX,
                                int mouseY) {
        final boolean hover = RenderUtil.inside(mouseX, mouseY, r[0], r[1], r[2], r[3]);
        if (active) {
            RenderUtil.roundedRect(g, r[0], r[1], r[2], r[3], 4, Theme.ACCENT_SOFT);
        } else if (hover) {
            RenderUtil.roundedRect(g, r[0], r[1], r[2], r[3], 4, Theme.HOVER_OVERLAY);
        }
        UiText.drawCentered(g, label, r[0] + r[2] / 2, r[1] + (r[3] - UiText.lineHeight()) / 2 + 1,
                active ? Theme.ACCENT : hover ? Theme.TEXT : Theme.TEXT_MUTED,
                active ? UiText.Weight.SEMIBOLD : UiText.Weight.REGULAR);
    }

    private static boolean inside(double mx, double my, int[] r) {
        return RenderUtil.inside(mx, my, r[0], r[1], r[2], r[3]);
    }

    /** Whether the point is on the popover (as drawn last frame). */
    boolean contains(double mx, double my) {
        return RenderUtil.inside(mx, my, x, y, WIDTH, h);
    }

    /** A left click on the popover; returns whether it played a button click. */
    boolean mouseClicked(double mx, double my) {
        if (inside(mx, my, lastChip) && mode != Mode.LAST_DAYS) {
            mode = Mode.LAST_DAYS;
            focus(days);
            validate();
            return true;
        }
        if (inside(mx, my, betweenChip) && mode != Mode.BETWEEN) {
            mode = Mode.BETWEEN;
            focus(fromDate);
            validate();
            return true;
        }
        for (int i = 0; i < recentRows(); i++) {
            if (RenderUtil.inside(mx, my, x + PAD, recentY + i * RECENT_ROW_H, WIDTH - 2 * PAD, RECENT_ROW_H)) {
                onApply.accept(recent.get(i));
                return true;
            }
        }
        if (inside(mx, my, cancel)) {
            onCancel.run();
            return true;
        }
        if (inside(mx, my, apply)) {
            if (parsed.range() == null) {
                return false;
            }
            tryApply();
            return true;
        }
        for (SearchField f : fields()) {
            f.mouseClicked(mx, my); // focuses the clicked one, unfocuses the rest
        }
        return false;
    }

    boolean keyPressed(KeyEvent e) {
        if (e.key() == InputConstants.KEY_TAB) {
            final List<SearchField> list = fields();
            int index = -1;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).isFocused()) {
                    index = i;
                }
            }
            final int step = e.hasShiftDown() ? -1 : 1;
            focus(list.get(Math.floorMod(index + step, list.size())));
            return true;
        }
        for (SearchField f : fields()) {
            if (f.isFocused()) {
                return f.keyPressed(e);
            }
        }
        if (e.key() == InputConstants.KEY_RETURN || e.key() == InputConstants.KEY_NUMPADENTER) {
            tryApply();
            return true;
        }
        return false;
    }

    boolean charTyped(CharacterEvent e) {
        for (SearchField f : fields()) {
            if (f.charTyped(e)) {
                return true;
            }
        }
        return false;
    }
}
