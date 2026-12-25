package de.vantrex.skysens.client.ui.widget;

import de.vantrex.skysens.client.config.annotation.ConfigDangerButton;
import de.vantrex.skysens.client.config.annotation.LiveDescription;
import de.vantrex.skysens.client.ui.model.OptionNode;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiText;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * {@link ConfigEditorButton} on a {@link Runnable} field: a button that runs it. Has no value to reset. If the
 * Runnable also implements {@link LiveDescription}, its text replaces the static description (e.g. a status line).
 * {@link ConfigDangerButton} draws it outlined in the danger colour instead of the accent fill.
 */
public class ButtonWidget extends CardWidget {

    private static final int PADDING_X = 8;
    private static final int HEIGHT = 16;

    public ButtonWidget(OptionNode node) {
        super(node);
    }

    @Override
    protected String description() {
        if (node.get() instanceof LiveDescription live) {
            final String text = live.liveDescription();
            return text == null ? "" : text;
        }
        return super.description();
    }

    private String label() {
        final ConfigEditorButton button = node.annotation(ConfigEditorButton.class);
        return button == null || button.buttonText().isBlank() ? "Open" : button.buttonText();
    }

    @Override
    protected int controlWidth() {
        return UiText.width(label(), UiText.Weight.SEMIBOLD) + 2 * PADDING_X;
    }

    @Override
    protected int controlHeight() {
        return HEIGHT;
    }

    private boolean overButton(double mx, double my) {
        return RenderUtil.inside(mx, my, controlX(), controlY(), controlWidth(), controlHeight());
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int cx, int cy, int mouseX, int mouseY, float partialTick) {
        final int w = controlWidth();
        final boolean hover = overButton(mouseX, mouseY);
        int textColour = 0xFFFFFFFF;
        if (node.annotation(ConfigDangerButton.class) != null) {
            textColour = Theme.DANGER;
            RenderUtil.roundedRectWithBorder(g, cx, cy, w, HEIGHT, 4,
                    RenderUtil.withAlpha(Theme.DANGER, hover ? 0.24f : 0.1f), RenderUtil.withAlpha(Theme.DANGER, 0.7f));
        } else {
            RenderUtil.roundedRect(g, cx, cy, w, HEIGHT, 4, hover ? Theme.ACCENT_HOVER : Theme.ACCENT);
        }
        UiText.draw(g, label(), cx + PADDING_X, cy + (HEIGHT - UiText.lineHeight()) / 2 + 1, textColour,
                UiText.Weight.SEMIBOLD);
    }

    @Override
    protected boolean onMouseClicked(double mx, double my, int button) {
        if (button == 0 && overButton(mx, my) && node.get() instanceof Runnable action) {
            playClick();
            action.run();
            return true;
        }
        return false;
    }
}
