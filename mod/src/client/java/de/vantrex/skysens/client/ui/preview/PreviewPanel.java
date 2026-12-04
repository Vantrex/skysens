package de.vantrex.skysens.client.ui.preview;

import de.vantrex.skysens.client.config.annotation.ConfigPreview;
import de.vantrex.skysens.client.ui.model.OptionNode;
import de.vantrex.skysens.client.ui.render.Animated;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import de.vantrex.skysens.client.ui.widget.AccordionWidget;
import de.vantrex.skysens.client.ui.widget.OptionWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The live preview column of the config screen (T067). While a top-level section with {@link ConfigPreview} is open,
 * the content gives up a column on its right and the section's preview is drawn there, following the section while
 * it scrolls. The column only appears or goes away when such a section opens or closes (never while scrolling), and
 * not at all when the content would get too narrow or the preview would not fit the viewport's height.
 * <p>
 * Use per frame: {@link #reserve} before laying out the content (its result is the width to give up), then
 * {@link #place} after the layout, then {@link #render}.
 */
public final class PreviewPanel {

    /** Gap between the options and the panel. */
    private static final int GAP = 8;
    /** The options keep at least this width; below it there is no panel. */
    private static final int MIN_CONTENT_W = 240;
    private static final int MAX_W = 190;
    private static final int PAD = 8;

    private final Map<OptionNode, SectionPreview> previews = new HashMap<>();
    private final Animated reserved = new Animated(0f, 160f);

    private AccordionWidget section;
    private SectionPreview preview;
    private int panelW;
    private int innerH;
    private int x;
    private int y;
    private int h;
    private boolean visible;
    private boolean dragging;

    /**
     * Picks the open preview section of the page and returns the width the content gives up for it (animated).
     *
     * @param widgets       the page's top-level widgets
     * @param contentW      content width without the panel (viewport width minus padding)
     * @param availableH    height the panel may use (viewport height minus padding)
     * @param viewportTop   top of the viewport, to pick the most visible section
     * @param viewportH     viewport height
     */
    public int reserve(List<OptionWidget> widgets, boolean searching, int contentW, int availableH, int viewportTop,
                       int viewportH) {
        AccordionWidget best = null;
        int bestVisible = -1;
        if (!searching) {
            for (OptionWidget w : widgets) {
                if (w instanceof AccordionWidget a && a.isExpanded() && a.node().annotation(ConfigPreview.class) != null) {
                    int top = Math.max(a.top(), viewportTop);
                    int bottom = Math.min(a.top() + a.height(), viewportTop + viewportH);
                    int seen = Math.max(0, bottom - top);
                    if (seen > bestVisible) {
                        best = a;
                        bestVisible = seen;
                    }
                }
            }
        }
        SectionPreview next = best == null ? null : previewFor(best.node());
        int target = 0;
        if (next != null) {
            panelW = fitWidth(next, contentW, availableH);
            if (panelW > 0) {
                target = panelW + GAP;
            } else {
                next = null;
            }
        }
        if (next != preview) {
            dragging = false;
        }
        section = next == null ? null : best;
        preview = next;
        if (Math.round(reserved.targetValue()) != target) {
            reserved.target(target);
        }
        return Math.round(reserved.value());
    }

    /** Widest panel (up to {@link #MAX_W}) that leaves the options their room and fits the height; 0 = none. */
    private int fitWidth(SectionPreview p, int contentW, int availableH) {
        int w = Math.min(MAX_W, contentW - MIN_CONTENT_W - GAP);
        for (; w >= p.minWidth() + 2 * PAD; w -= 4) {
            if (panelHeight(p, w) <= availableH) {
                return w;
            }
        }
        return 0;
    }

    private int headerH(SectionPreview p) {
        int lh = UiText.lineHeight();
        return lh + 4 + (p.note() == null ? 0 : lh + 2);
    }

    private int panelHeight(SectionPreview p, int w) {
        return PAD + headerH(p) + p.height(w - 2 * PAD) + PAD;
    }

    private SectionPreview previewFor(OptionNode node) {
        return previews.computeIfAbsent(node, n -> {
            Class<? extends SectionPreview> type = n.annotation(ConfigPreview.class).value();
            try {
                var constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                return constructor.newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("@ConfigPreview needs a no-argument constructor: " + type, e);
            }
        });
    }

    /**
     * Positions the panel after the content was laid out: at the right edge, level with its section and kept inside
     * the viewport while the section is in view (it scrolls away with the section's end).
     *
     * @param right right edge of the content (viewport right minus padding)
     */
    public void place(int right, int viewportTop, int viewportH, int padding) {
        visible = false;
        if (preview == null || section == null || Math.round(reserved.value()) < panelW + GAP) {
            return;
        }
        h = panelHeight(preview, panelW);
        innerH = h - 2 * PAD - headerH(preview);
        x = right - panelW;
        int sectionTop = section.top();
        int sectionBottom = sectionTop + section.height();
        int top = Math.max(sectionTop, viewportTop + padding);
        top = Math.min(top, sectionBottom - h);
        y = top;
        visible = y + h > viewportTop && y < viewportTop + viewportH;
    }

    public boolean isVisible() {
        return visible;
    }

    public boolean contains(double mx, double my) {
        return visible && RenderUtil.inside(mx, my, x, y, panelW, h);
    }

    /** Draws the panel; call inside the content's scissor, before the overlays' stratum. */
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!visible) {
            return;
        }
        int radius = Theme.style().cards() ? Theme.CARD_RADIUS : 3;
        RenderUtil.roundedRectWithBorder(g, x, y, panelW, h, radius, Theme.CARD, Theme.BORDER);
        int lh = UiText.lineHeight();
        int ty = y + PAD;
        UiText.draw(g, "Preview", x + PAD, ty, Theme.TEXT, UiText.Weight.SEMIBOLD);
        ty += lh + 4;
        String note = preview.note();
        if (note != null) {
            UiText.draw(g, UiText.ellipsize(note, panelW - 2 * PAD), x + PAD, ty - 2, Theme.TEXT_FAINT);
            ty += lh + 2;
        }
        boolean over = contains(mouseX, mouseY) || dragging;
        preview.render(g, x + PAD, ty, panelW - 2 * PAD, innerH, over ? mouseX : -10000, over ? mouseY : -10000);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!contains(mx, my)) {
            return false;
        }
        dragging = preview.mouseClicked(mx, my, button);
        return true;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return dragging && preview != null && preview.mouseDragged(mx, my, button, dx, dy);
    }

    /** Mouse wheel over the panel, offered to the preview first (e.g. zoom). */
    public boolean mouseScrolled(double mx, double my, double scrollY) {
        return contains(mx, my) && preview.mouseScrolled(mx, my, scrollY);
    }

    public void mouseReleased(double mx, double my, int button) {
        if (dragging && preview != null) {
            preview.mouseReleased(mx, my, button);
        }
        dragging = false;
    }
}
