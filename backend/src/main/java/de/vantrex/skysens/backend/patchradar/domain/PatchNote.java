package de.vantrex.skysens.backend.patchradar.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A stored patch note.
 *
 * @param threadId    the forum thread id
 * @param source      alpha or live forum
 * @param title       the thread title
 * @param url         the thread on hypixel.net
 * @param publishedAt when the thread was posted
 * @param fetchedAt   when its lines were read
 * @param complete    {@code true} if the lines come from the thread page; {@code false} if the thread page couldn't
 *                    be read and they come from the feed's cut-off copy (fetched again later)
 * @param lines       the lines with their matched items
 */
public record PatchNote(long threadId, PatchSource source, String title, String url, Instant publishedAt,
        Instant fetchedAt, boolean complete, List<NoteLine> lines) {

    public PatchNote {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(publishedAt, "publishedAt");
        Objects.requireNonNull(fetchedAt, "fetchedAt");
        lines = List.copyOf(lines);
    }

    public PatchNote withLines(List<NoteLine> newLines) {
        return new PatchNote(threadId, source, title, url, publishedAt, fetchedAt, complete, newLines);
    }
}
