package de.vantrex.skysens.client.config.annotation;

/**
 * Optional interface for the enum of a {@link ConfigEditorMultiSelect} list, to leave constants out of the list
 * the user picks from (e.g. constants that are only kept because their names are saved in configs).
 */
public interface MultiSelectEntry {

    /** Whether the user can pick this constant. Constants that return false are not listed. */
    boolean isSelectable();

}
