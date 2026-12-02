package de.vantrex.skysens.shared.bi.api;

/**
 * A period in which BI was recording, from {@code session.start}/{@code session.end} markers (see
 * {@code docs/architecture/bi.md#tracked-and-not-tracked-periods}). Everything outside is "not tracked".
 *
 * @param from   epoch millis, inclusive
 * @param to     epoch millis, exclusive
 * @param member UUID of the player whose recording it is
 */
public record TrackedInterval(Long from, Long to, String member) {
}
