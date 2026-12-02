package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /stats/latest}: the latest SNAPSHOT per key and member.
 *
 * @param type      the event type
 * @param snapshots sorted by key, then member
 */
public record LatestResponse(String type, List<SnapshotDto> snapshots) {
}
