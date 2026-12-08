package de.vantrex.skysens.backend.patchradar.adapter.out.persistence;

import java.util.List;

/**
 * {@code patch_note.lines}: {@code { "v": 1, "lines": [ { "s": section, "d": depth, "t": text, "i": [ids] } ] }}.
 * The keys are stored: never rename one.
 */
record LinesJson(int v, List<Line> lines) {

    static final int VERSION = 1;

    record Line(String s, int d, String t, List<String> i) {
    }
}
