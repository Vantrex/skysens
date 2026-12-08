package de.vantrex.skysens.backend.patchradar.application.port.out;

import de.vantrex.skysens.backend.patchradar.domain.FeedResult;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import java.util.List;

/** The hypixel.net forum: the two RSS feeds and the thread pages. */
public interface ForumSource {

    /**
     * Requests the feed of {@code source}, conditionally when {@code ifModifiedSince} is given.
     *
     * @param ifModifiedSince the {@code Last-Modified} of the last answer, or {@code null} for an unconditional request
     * @throws ForumException if the request fails or the answer is not an RSS feed
     */
    FeedResult feed(PatchSource source, String ifModifiedSince);

    /**
     * Reads the first post of a thread page into lines (without items).
     *
     * @throws ForumException if the request fails, the page has no first post, the first post is not by the Hypixel
     *                        Team, or it has no text
     */
    List<NoteLine> threadLines(String url);

    /** Reads a feed item's (cut-off) HTML copy of the post into lines (without items); empty if it has no text. */
    List<NoteLine> contentLines(String html);
}
