package de.vantrex.skysens.shared.bi.api;

import java.util.List;

/**
 * Answer to {@code PUT /coop/{profileId}/share}.
 *
 * @param granted    the members the caller now shares the profile with
 * @param unresolved requested names that are not a Minecraft account (skipped; the rest is granted)
 */
public record ShareResult(List<CoopMemberDto> granted, List<String> unresolved) {
}
