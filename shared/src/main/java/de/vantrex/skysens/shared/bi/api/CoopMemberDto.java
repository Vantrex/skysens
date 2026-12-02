package de.vantrex.skysens.shared.bi.api;

/**
 * A co-op member in a share grant ({@link CoopStateDto}, {@link ShareResult}).
 *
 * @param uuid Minecraft account UUID
 * @param name Minecraft name as last known to the backend (the name resolved for the grant, or the name of the
 *             member's last login)
 */
public record CoopMemberDto(String uuid, String name) {
}
