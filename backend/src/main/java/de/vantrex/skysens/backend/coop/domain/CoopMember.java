package de.vantrex.skysens.backend.coop.domain;

import java.util.UUID;

/** A player in a share grant, with the name known for them. */
public record CoopMember(UUID uuid, String name) {
}
