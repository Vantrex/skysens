package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * One line of a patch note (T087): a bullet point of the post, or a paragraph when the post has no list.
 *
 * @param section the heading the line is under ({@code "Changes"}, {@code "Bug Fixes"}), or {@code null}
 * @param depth   0 for a top-level bullet, 1 for a bullet under it, ...
 * @param text    the line's own text (without its nested bullets)
 * @param items   SkyBlock item ids named in the line, in the order they appear; empty if none
 */
public record PatchNoteLineDto(String section, int depth, String text, List<String> items) {
}
