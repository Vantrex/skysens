package de.vantrex.skysens.client.features.chatfilter;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Cuts the item name out of a drop message, keeping its colours but no click or hover actions. */
final class DropItemName {

    private DropItemName() {
    }

    /** The name as the message shows it, plain white if the message doesn't contain it as it is. */
    static Component of(Component message, String name) {
        final StringBuilder plain = new StringBuilder();
        final List<Style> styles = new ArrayList<>();
        message.visit((FormattedText.StyledContentConsumer<Void>) (style, part) -> {
            // Hypixel also colours with § codes inside the text
            Style current = style;
            for (int i = 0; i < part.length(); i++) {
                if (part.charAt(i) == ChatFormatting.PREFIX_CODE && i + 1 < part.length()) {
                    final ChatFormatting code = ChatFormatting.getByCode(part.charAt(++i));
                    if (code != null) {
                        current = code == ChatFormatting.RESET ? style : current.applyLegacyFormat(code);
                    }
                    continue;
                }
                plain.append(part.charAt(i));
                styles.add(current);
            }
            return Optional.empty();
        }, Style.EMPTY);

        final int start = plain.indexOf(name);
        if (start < 0) {
            return Component.literal(name).withStyle(ChatFormatting.WHITE);
        }
        final MutableComponent result = Component.empty();
        int runStart = start;
        for (int i = start + 1; i <= start + name.length(); i++) {
            if (i == start + name.length() || !styles.get(i).equals(styles.get(runStart))) {
                final Style style = styles.get(runStart).withClickEvent(null).withHoverEvent(null).withInsertion(null);
                result.append(Component.literal(plain.substring(runStart, i)).withStyle(style));
                runStart = i;
            }
        }
        return result;
    }

}
