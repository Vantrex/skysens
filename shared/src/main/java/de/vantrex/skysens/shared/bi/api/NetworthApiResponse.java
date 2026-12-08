package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code GET /networth/hypixel} (T085): the networth computed now from the Hypixel profile API with the
 * same engine and prices as the tracker. Computed on demand and kept in the backend's memory only for a short time;
 * nothing of it is stored (Hypixel's API policy: no history from API data).
 *
 * @param status        {@link NetworthApi#READY}, {@link NetworthApi#PENDING} or {@link NetworthApi#UNAVAILABLE}
 * @param reason        with UNAVAILABLE, one of the {@code NetworthApi.REASON_*} values, else {@code null}
 * @param retryAfter    seconds until asking again makes sense (PENDING, THROTTLED, NO_PRICES, DOWN), else
 *                      {@code null}
 * @param profile       profile UUID
 * @param profileName   Hypixel's name of the profile ({@code cute_name}), or {@code null}
 * @param fetchedAt     epoch millis of the Hypixel answer (READY)
 * @param expiresAt     epoch millis until which the same answer is served (READY)
 * @param members       the caller first, then the co-op members who share with the caller (READY)
 * @param memberCount   current members of the profile (READY)
 * @param hiddenMembers members not shown because they don't share with the caller (READY)
 */
public record NetworthApiResponse(String status, String reason, Integer retryAfter, String profile,
        String profileName, Long fetchedAt, Long expiresAt, List<NetworthApiMemberDto> members, Integer memberCount,
        Integer hiddenMembers) {
}
