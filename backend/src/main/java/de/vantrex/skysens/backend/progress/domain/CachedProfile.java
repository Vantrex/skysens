package de.vantrex.skysens.backend.progress.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One profile as the latest fetch of any of its members returned it ({@code skyblock_profile_cache}). Lets co-op
 * members reuse each other's fetch within the refresh interval instead of costing a Hypixel request each.
 *
 * @param profile   the profile with all its current members
 * @param fetchedAt when Hypixel answered
 */
public record CachedProfile(SkyblockProfile profile, Instant fetchedAt) {
}
