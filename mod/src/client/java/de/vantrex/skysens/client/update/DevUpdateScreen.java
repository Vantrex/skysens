package de.vantrex.skysens.client.update;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.FittingMultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * The dev update prompt: a vanilla {@link ConfirmScreen} (same title, message, buttons and behaviour) with a
 * "What's new since your build" box between the message and the buttons. The box scrolls when the list is longer than
 * the space left on screen, so the buttons always stay visible. Without a changelog it is a plain ConfirmScreen.
 */
final class DevUpdateScreen extends ConfirmScreen {

    private static final Component HEADER = Component.literal("What's new since your build")
            .withStyle(ChatFormatting.BOLD);
    private static final int MAX_BOX_WIDTH = 340;
    /** Free space kept above and below the layout. */
    private static final int SCREEN_MARGIN = 16;
    /** ConfirmScreen's layout spacing and the extra padding above its buttons. */
    private static final int SPACING = 8;
    private static final int BUTTONS_PADDING = 16;
    private static final int BUTTON_HEIGHT = 20;

    private final DevChangelog changelog;
    private LayoutElement messageElement;
    private ChangesBox box;

    DevUpdateScreen(BooleanConsumer callback, Component title, Component message, Component yes, Component no,
                    DevChangelog changelog) {
        super(callback, title, message, yes, no);
        this.changelog = changelog;
    }

    @Override
    protected LayoutElement addMessage() {
        messageElement = super.addMessage();
        return messageElement;
    }

    @Override
    protected void addAdditionalText() {
        if (changelog.isEmpty()) {
            return;
        }
        layout.addChild(new StringWidget(HEADER, font));
        box = layout.addChild(new ChangesBox(boxWidth(), format(changelog), font));
    }

    @Override
    protected void repositionElements() {
        if (box != null) {
            box.setWidth(boxWidth());
            box.fitHeight(maxBoxHeight());
        }
        super.repositionElements();
    }

    private int boxWidth() {
        return Math.min(width - 50, MAX_BOX_WIDTH);
    }

    /** Screen height minus everything else in the layout, so the buttons never move off screen. */
    private int maxBoxHeight() {
        int messageHeight = messageElement == null ? 0 : messageElement.getHeight();
        int rest = 2 * SCREEN_MARGIN
                + font.lineHeight + SPACING          // title
                + messageHeight + SPACING            // message
                + font.lineHeight + SPACING          // header
                + SPACING + BUTTONS_PADDING + BUTTON_HEIGHT;
        // at least two lines, on a tiny window the layout is cramped anyway
        return Math.max(height - rest, 2 * font.lineHeight + box.padding());
    }

    /** "New" / "Fixes" / "Other" sections with one "• title" line per change, newest first. */
    static Component format(DevChangelog changelog) {
        MutableComponent text = Component.empty();
        boolean first = true;
        first = section(text, "New", ChatFormatting.GREEN, changelog.features(), first);
        first = section(text, "Fixes", ChatFormatting.GOLD, changelog.fixes(), first);
        section(text, "Other", ChatFormatting.AQUA, changelog.other(), first);
        if (!changelog.complete()) {
            text.append("\n\n").append(Component.literal("Older changes may not be listed.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        return text;
    }

    private static boolean section(MutableComponent text, String name, ChatFormatting color, List<String> titles,
                                   boolean first) {
        if (titles.isEmpty()) {
            return first;
        }
        if (!first) {
            text.append("\n\n");
        }
        text.append(Component.literal(name).withStyle(color, ChatFormatting.BOLD));
        for (String title : titles) {
            text.append("\n").append(Component.literal("• " + title).withStyle(ChatFormatting.WHITE));
        }
        return false;
    }

    /** Vanilla scrolling text box that can size itself to its content up to a maximum height. */
    private static final class ChangesBox extends FittingMultiLineTextWidget {

        ChangesBox(int width, Component text, Font font) {
            super(0, 0, width, 0, text, font);
        }

        int padding() {
            return totalInnerPadding();
        }

        void fitHeight(int max) {
            setHeight(Math.min(getInnerHeight() + totalInnerPadding(), max));
            refreshScrollAmount();
        }
    }
}
