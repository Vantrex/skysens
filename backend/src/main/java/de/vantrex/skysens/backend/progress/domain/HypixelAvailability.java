package de.vantrex.skysens.backend.progress.domain;

/** Whether the backend can call the keyed Hypixel API now ({@code GET /api/status} shows it as {@code hypixelApi}). */
public enum HypixelAvailability {
    /** Calls are possible (within the budget). */
    OK,
    /** No API key configured: the feature is off. */
    DISABLED,
    /** Hypixel refused the key; paused for {@code skysens.hypixel.key-invalid-pause}. */
    KEY_INVALID,
    /** The budget is used up or Hypixel throttles; paused until its reset. Queued fetches wait. */
    THROTTLED,
    /** Hypixel can't be reached or fails; paused with a growing backoff. Queued fetches wait. */
    DOWN
}
