package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Choice;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;

import java.util.List;

/** What a tab that needs one profile shows while none is selected. */
final class ProfileChoice {

    private ProfileChoice() {
    }

    /** {@code text} with a button per profile; without any profile, why there is none. */
    static List<Block> blocks(String text, List<Chip> profiles) {
        if (profiles.isEmpty()) {
            return List.of(new Note("No profiles yet", "The backend has no data for any of your profiles yet. They "
                    + "show up once BI has uploaded events, about once a minute while you play. Then press Refresh.",
                    NoteKind.INFO));
        }
        return List.of(new Choice("Pick a profile", text, profiles));
    }
}
