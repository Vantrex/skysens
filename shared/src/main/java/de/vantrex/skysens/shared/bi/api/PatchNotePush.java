package de.vantrex.skysens.shared.bi.api;

import java.util.Map;

/**
 * Push message ({@link ApiPaths#PUSH}) when the backend stored a new patch note (T087).
 *
 * @param type      always {@link #TYPE}
 * @param note      the note with its lines, items and suggestions
 * @param itemNames display name of every item id the note names
 */
public record PatchNotePush(String type, PatchNoteDto note, Map<String, String> itemNames) {

    public static final String TYPE = "patch_note";
}
