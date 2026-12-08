package de.vantrex.skysens.backend.patchradar.domain;

import java.util.List;
import java.util.Objects;

/**
 * One line of a patch note: a bullet point, or a paragraph when the post has no list.
 *
 * @param section the heading above the line, or {@code null}
 * @param depth   nesting of the bullet, 0 at the top level
 * @param text    the line's own text, without its nested bullets
 * @param itemIds item ids named in the text, in order of appearance
 */
public record NoteLine(String section, int depth, String text, List<String> itemIds) {

    public NoteLine {
        Objects.requireNonNull(text, "text");
        itemIds = List.copyOf(itemIds);
        if (depth < 0) {
            throw new IllegalArgumentException("depth < 0");
        }
    }

    /** A line before matching. */
    public static NoteLine of(String section, int depth, String text) {
        return new NoteLine(section, depth, text, List.of());
    }

    public NoteLine withItems(List<String> ids) {
        return new NoteLine(section, depth, text, ids);
    }
}
