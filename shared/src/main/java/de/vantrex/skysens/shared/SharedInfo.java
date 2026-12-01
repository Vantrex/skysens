package de.vantrex.skysens.shared;

/**
 * Placeholder for the shared module, which holds the DTOs and helpers used by both the mod and the backend.
 * It must stay free of Minecraft, Fabric and Spring dependencies.
 */
public final class SharedInfo {

    /** Version of the mod/backend protocol. Bump it when a shared DTO changes incompatibly. */
    public static final int PROTOCOL_VERSION = 1;

    private SharedInfo() {
    }
}
