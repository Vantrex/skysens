package de.vantrex.skysens.backend.patchradar.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * One item of a forum RSS feed.
 *
 * @param threadId    the forum thread id (from the item's guid {@code urn:xenforo:thread:<id>})
 * @param source      the feed it came from
 * @param title       the thread title
 * @param url         the thread on hypixel.net
 * @param publishedAt when the thread was posted
 * @param author      the thread's author as the feed names it ({@code dc:creator})
 * @param contentHtml the post's HTML as the feed has it; usually cut off after a few lines ("Read more")
 */
public record FeedItem(long threadId, PatchSource source, String title, String url, Instant publishedAt,
        String author, String contentHtml) {

    public FeedItem {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(publishedAt, "publishedAt");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(contentHtml, "contentHtml");
    }

    /** Whether the Hypixel Team posted it: only those are patch notes, the alpha forum also has players' threads. */
    public boolean official() {
        return PatchRadarRules.OFFICIAL_AUTHOR.equals(author);
    }
}
