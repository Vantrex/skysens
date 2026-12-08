package de.vantrex.skysens.backend.patchradar.adapter.out.forum;

import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchRadarRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

/**
 * Reads a XenForo post ({@code div.bbWrapper}) into lines.
 *
 * <p>With bullet lists: one line per {@code li}, its own text without its nested lists, the depth from the lists
 * around it, the section from the nearest heading ({@code h1}-{@code h6}) before it. Without any list: one line per
 * paragraph (text between {@code <br>}s). The feeds' "Read more" link is dropped.
 */
final class PostHtml {

    private PostHtml() {
    }

    /**
     * The first post of a thread page.
     *
     * @throws ForumException if there is no post, the first post is not by the Hypixel Team, or it has no lines (a
     *                        challenge or error page looks like this)
     */
    static List<NoteLine> threadLines(String html) {
        Document page = Jsoup.parse(html);
        Element post = page.selectFirst("article.message--post");
        if (post == null) {
            throw new ForumException("thread page has no post");
        }
        if (!PatchRadarRules.OFFICIAL_AUTHOR.equals(post.attr("data-author"))) {
            throw new ForumException("first post is not by " + PatchRadarRules.OFFICIAL_AUTHOR);
        }
        Element wrapper = post.selectFirst(".message-body .bbWrapper");
        if (wrapper == null) {
            throw new ForumException("first post has no body");
        }
        List<NoteLine> lines = lines(wrapper);
        if (lines.isEmpty()) {
            throw new ForumException("first post has no text");
        }
        return lines;
    }

    /** A feed item's copy of the post ({@code content:encoded}); empty if it has no text. */
    static List<NoteLine> contentLines(String html) {
        Document fragment = Jsoup.parseBodyFragment(html == null ? "" : html);
        Element wrapper = fragment.selectFirst(".bbWrapper");
        return lines(wrapper == null ? fragment.body() : wrapper);
    }

    static List<NoteLine> lines(Element wrapper) {
        Element body = wrapper.clone();
        for (Element link : body.select("a")) {
            if (link.text().strip().equalsIgnoreCase("Read more")) {
                link.remove();
            }
        }
        body.select("script, style, img").remove();
        Elements items = body.select("li");
        List<NoteLine> lines = items.isEmpty() ? paragraphs(body) : bullets(body);
        return lines.size() > PatchRadarRules.MAX_LINES ? List.copyOf(lines.subList(0, PatchRadarRules.MAX_LINES))
                : lines;
    }

    private static List<NoteLine> bullets(Element body) {
        List<NoteLine> lines = new ArrayList<>();
        String[] section = {null};
        body.traverse((node, depth) -> {
            if (!(node instanceof Element element)) {
                return;
            }
            String tag = element.normalName();
            if (tag.length() == 2 && tag.charAt(0) == 'h' && Character.isDigit(tag.charAt(1))) {
                // "➥ Changes" -> "Changes"
                String heading = clean(element.text()).replaceFirst("^[^\\p{L}\\p{N}]+", "");
                section[0] = heading.isEmpty() ? null : heading;
            } else if (tag.equals("li")) {
                String text = ownText(element);
                if (!text.isEmpty()) {
                    lines.add(NoteLine.of(section[0], listDepth(element, body), text));
                }
            }
        });
        return lines;
    }

    /** The text of {@code li} without the lists nested in it. */
    private static String ownText(Element li) {
        Element copy = li.clone();
        copy.select("ul, ol").remove();
        return clean(copy.text());
    }

    private static int listDepth(Element li, Element root) {
        int lists = 0;
        for (Element parent = li.parent(); parent != null && parent != root; parent = parent.parent()) {
            String tag = parent.normalName();
            if (tag.equals("ul") || tag.equals("ol")) {
                lists++;
            }
        }
        return Math.max(0, lists - 1);
    }

    private static List<NoteLine> paragraphs(Element body) {
        StringBuilder text = new StringBuilder();
        collect(body, text);
        List<NoteLine> lines = new ArrayList<>();
        for (String paragraph : text.toString().split("\n")) {
            String line = clean(paragraph);
            if (!line.isEmpty()) {
                lines.add(NoteLine.of(null, 0, line));
            }
        }
        return lines;
    }

    /** Text with a line break for every {@code br} and block element. */
    private static void collect(Node node, StringBuilder text) {
        for (Node child : node.childNodes()) {
            if (child instanceof TextNode textNode) {
                text.append(textNode.getWholeText().replace('\n', ' '));
            } else if (child instanceof Element element) {
                String tag = element.normalName();
                if (tag.equals("br")) {
                    text.append('\n');
                    continue;
                }
                boolean block = element.isBlock();
                if (block) {
                    text.append('\n');
                }
                collect(element, text);
                if (block) {
                    text.append('\n');
                }
            }
        }
    }

    /** Whitespace collapsed, zero-width characters removed, cut to the longest kept line. */
    static String clean(String text) {
        String cleaned = text.replace("​", "").replace(' ', ' ').replaceAll("\\s+", " ").strip();
        if (cleaned.length() > PatchRadarRules.MAX_LINE_LENGTH) {
            cleaned = cleaned.substring(0, PatchRadarRules.MAX_LINE_LENGTH - 1).strip() + "…";
        }
        return cleaned.toLowerCase(Locale.ROOT).equals("read more") ? "" : cleaned;
    }
}
