package de.vantrex.skysens.backend.patchradar.domain;

/**
 * A forum request failed or its answer was unusable (status, timeout, a challenge page instead of the feed or thread,
 * a first post not by the Hypixel Team). The message names the reason only; it is logged, never sent to a client.
 */
public class ForumException extends RuntimeException {

    public ForumException(String message) {
        super(message);
    }

    public ForumException(String message, Throwable cause) {
        super(message, cause);
    }
}
