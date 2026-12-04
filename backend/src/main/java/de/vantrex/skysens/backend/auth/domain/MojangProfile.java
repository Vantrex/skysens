package de.vantrex.skysens.backend.auth.domain;

import java.util.UUID;

/** The profile Mojang's {@code hasJoined} confirms. */
public record MojangProfile(UUID uuid, String name) {
}
