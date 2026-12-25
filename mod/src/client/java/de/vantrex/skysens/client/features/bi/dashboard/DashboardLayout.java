package de.vantrex.skysens.client.features.bi.dashboard;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The layout maths of {@link BiDashboardScreen} that depend on the window size: the toolbar above the content and the
 * scrolling tab list of the sidebar. Plain integers, no Minecraft, so it is unit tested.
 * <p>
 * The toolbar has the range bar on the left and, on the same line, the member and profile selectors (or the note of
 * the session view) on the right. When they don't fit side by side, the selectors (or the note) get the first line and
 * the range bar moves below them; a range bar that is still too wide gets narrower segments and then wraps.
 */
final class DashboardLayout {

    static final int LINE_H = 18;
    static final int LINE_GAP = 4;
    static final int PROFILE_W = 140;
    static final int MEMBER_W = 110;
    /** A selector narrower than this next to the range bar gets a line of its own instead. */
    static final int MIN_SELECTOR_W = 80;
    /** Room a range segment has around its label: normally, and in a window too narrow for that. */
    static final int SEGMENT_PAD = 14;
    static final int COMPACT_SEGMENT_PAD = 6;
    /** The range bar's background reaches this far around its segments (both sides together). */
    private static final int BAR_PAD = 4;

    /** A horizontal span on one toolbar line; {@code x} is relative to the left edge of the toolbar. */
    record Span(int x, int line, int w) {
        /** The offset from the top of the toolbar. */
        int y() {
            return line * (LINE_H + LINE_GAP);
        }
    }

    /**
     * @param segments one per range label, inside the bar
     * @param bars     the background of the range bar, one per line it takes
     * @param profile  the profile selector, null when not wanted
     * @param member   the member selector, null when not wanted
     * @param note     the session view's note, null when not wanted
     */
    record Toolbar(List<Span> segments, List<Span> bars, @Nullable Span profile, @Nullable Span member,
                   @Nullable Span note, int height) {
    }

    private DashboardLayout() {
    }

    /**
     * @param width      room between the content paddings
     * @param labels     the text widths of the range segments, in order
     * @param selectors  whether the profile selector is wanted (every range but the session view)
     * @param withMember whether the member selector is wanted too
     * @param noteWidth  width of the session view's note, 0 for none
     */
    static Toolbar toolbar(int width, int[] labels, boolean selectors, boolean withMember, int noteWidth) {
        int total = 0;
        for (int label : labels) {
            total += label + SEGMENT_PAD;
        }
        // one line: what is left of the range bar goes to the profile first, then to the member
        if (selectors) {
            final int pw = Math.min(PROFILE_W, width - total - 12);
            final int mw = Math.min(MEMBER_W, width - pw - total - 12);
            if (pw >= MIN_SELECTOR_W && (!withMember || mw >= MIN_SELECTOR_W)) {
                final Span profile = new Span(width - pw, 0, pw);
                final Span member = withMember ? new Span(width - pw - 6 - mw, 0, mw) : null;
                return range(width, labels, 0, profile, member, null);
            }
        } else if (noteWidth == 0 || total + BAR_PAD + 12 + noteWidth <= width) {
            final Span note = noteWidth == 0 ? null : new Span(width - noteWidth, 0, noteWidth);
            return range(width, labels, 0, null, null, note);
        }
        if (!selectors) {
            final int w = Math.min(noteWidth, width);
            return range(width, labels, 1, null, null, new Span(width - w, 0, w));
        }
        int pw = Math.min(PROFILE_W, width);
        Span member = null;
        if (withMember) {
            pw = Math.min(PROFILE_W, (width - 5) / 2);
            final int mw = Math.min(MEMBER_W, width - 6 - pw);
            if (PROFILE_W + 6 + MEMBER_W <= width) {
                pw = PROFILE_W;
            }
            member = new Span(width - pw - 6 - mw, 0, mw);
        }
        return range(width, labels, 1, new Span(width - pw, 0, pw), member, null);
    }

    private static Toolbar range(int width, int[] labels, int firstLine, @Nullable Span profile,
                                 @Nullable Span member, @Nullable Span note) {
        int total = BAR_PAD;
        for (int label : labels) {
            total += label + SEGMENT_PAD;
        }
        final int pad = total <= width ? SEGMENT_PAD : COMPACT_SEGMENT_PAD;
        final List<Span> segments = new ArrayList<>(labels.length);
        final List<Span> bars = new ArrayList<>();
        int line = firstLine;
        int x = BAR_PAD / 2;
        for (int label : labels) {
            final int w = Math.min(label + pad, width - BAR_PAD);
            if (x > BAR_PAD / 2 && x + w > width - BAR_PAD / 2) {
                bars.add(new Span(0, line, x + BAR_PAD / 2));
                line++;
                x = BAR_PAD / 2;
            }
            segments.add(new Span(x, line, w));
            x += w;
        }
        bars.add(new Span(0, line, x + BAR_PAD / 2));
        return new Toolbar(segments, bars, profile, member, note, line * (LINE_H + LINE_GAP) + LINE_H);
    }

    /** The height of a list of {@code rows} rows of {@code rowH}, {@code gap} apart. */
    static int listHeight(int rows, int rowH, int gap) {
        return rows <= 0 ? 0 : rows * (rowH + gap) - gap;
    }

    /**
     * The scroll offset closest to {@code scroll} that shows the whole row {@code index}, kept {@code margin} away from
     * the edges where the list can scroll on (the fades), and within the list.
     */
    static int reveal(int scroll, int index, int rows, int rowH, int gap, int viewH, int margin) {
        final int top = index * (rowH + gap);
        final int m = Math.max(0, Math.min(margin, (viewH - rowH) / 2));
        int result = scroll;
        if (top + rowH + m > result + viewH) {
            result = top + rowH + m - viewH;
        }
        if (top - m < result) {
            result = top - m;
        }
        return Math.max(0, Math.min(result, Math.max(0, listHeight(rows, rowH, gap) - viewH)));
    }
}
