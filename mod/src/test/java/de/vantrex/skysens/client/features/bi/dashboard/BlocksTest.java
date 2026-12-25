package de.vantrex.skysens.client.features.bi.dashboard;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlocksTest {

    private static final Blocks.Note NOTE = new Blocks.Note("Title", "Text", Blocks.NoteKind.INFO);
    private static final Blocks.Chart CHART = new Blocks.Chart("Profit", List.of(), Blocks.ValueFormat.COINS, false,
            "In", "Out", null);

    @Test
    void theFootnoteIsAddedOnceBelowAllCharts() {
        final List<Blocks.Block> page = new ArrayList<>(List.of(CHART, new Blocks.Pair(NOTE, CHART)));
        Blocks.addFootnote(page, "Times in UTC.");
        assertEquals(3, page.size());
        assertEquals(new Blocks.Footnote("Times in UTC."), page.get(2));
    }

    @Test
    void aChartInAPairGetsTheFootnoteToo() {
        final List<Blocks.Block> page = new ArrayList<>(List.of(new Blocks.Pair(NOTE, CHART)));
        Blocks.addFootnote(page, "Times in UTC.");
        assertEquals(2, page.size());
    }

    @Test
    void noFootnoteWithoutAChartOrText() {
        final List<Blocks.Block> notes = new ArrayList<>(List.of(NOTE));
        Blocks.addFootnote(notes, "Times in UTC.");
        assertEquals(List.of(NOTE), notes);
        final List<Blocks.Block> charts = new ArrayList<>(List.of(CHART));
        Blocks.addFootnote(charts, null);
        assertEquals(List.of(CHART), charts);
    }

    @Test
    void touchingUntrackedSpansAreJoinedAcrossBuckets() {
        final List<int[]> spans = Blocks.untrackedSpans(
                List.of(bar(0.5f, 1f), bar(0f, 0.25f, 0.75f, 1f), bar()), 100, 8f);
        assertEquals(2, spans.size());
        assertArrayEquals(new int[] {104, 110}, spans.get(0));
        assertArrayEquals(new int[] {114, 116}, spans.get(1));
    }

    private static Blocks.Bar bar(float... untracked) {
        return new Blocks.Bar(0, 1, "", "", 0, 0, untracked, 1f, false);
    }

    @Test
    void onlyASingleNoteOrChoiceIsALoneMessage() {
        assertTrue(Blocks.isLoneMessage(List.of(NOTE)));
        assertTrue(Blocks.isLoneMessage(List.of(new Blocks.Choice("Pick a profile", "Text", List.of()))));
        assertFalse(Blocks.isLoneMessage(List.of(NOTE, NOTE)));
        assertFalse(Blocks.isLoneMessage(List.of(CHART)));
        assertFalse(Blocks.isLoneMessage(List.of()));
    }
}
