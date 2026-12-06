package de.vantrex.skysens.shared.bi.api;

/** Whether the stored item list of a profile is complete. Persisted names. */
public enum NetworthSyncState {
    IN_SYNC,
    /** A gap was detected or a projection failed; the next full list clears it. */
    OUT_OF_SYNC
}
