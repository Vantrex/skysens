package de.vantrex.skysens.backend.patchradar.domain;

import java.util.List;

/**
 * The answer to a conditional feed request.
 *
 * @param notModified  the feed didn't change since {@code If-Modified-Since} (304); {@code items} is empty then
 * @param lastModified the answer's {@code Last-Modified}, for the next request; {@code null} if it sent none
 * @param items        the feed's items in the feed's order
 */
public record FeedResult(boolean notModified, String lastModified, List<FeedItem> items) {

    public FeedResult {
        items = List.copyOf(items);
    }

    public static FeedResult unchanged(String lastModified) {
        return new FeedResult(true, lastModified, List.of());
    }
}
