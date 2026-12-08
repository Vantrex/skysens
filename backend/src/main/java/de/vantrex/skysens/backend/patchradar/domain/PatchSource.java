package de.vantrex.skysens.backend.patchradar.domain;

/** Which forum a patch note comes from. The names are stored ({@code patch_note.source}) and sent to the mod. */
public enum PatchSource {
    /** SkyBlock Alpha Network forum: changes being tested, not released yet. */
    ALPHA,
    /** SkyBlock Patch Notes forum: released changes. */
    LIVE
}
