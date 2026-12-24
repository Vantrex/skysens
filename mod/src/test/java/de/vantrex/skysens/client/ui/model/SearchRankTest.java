package de.vantrex.skysens.client.ui.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SearchRankTest {

    private static int rank(String query) {
        return SearchRank.rank(SearchRank.words(query), "Boss Sound", "Plays when it spawns", "Slayer › Alerts");
    }

    @Test
    void wordsMatchInAnyOrder() {
        assertEquals(SearchRank.NAME, rank("sound boss"));
        assertEquals(SearchRank.NAME, rank("  BOSS   sound "));
    }

    @Test
    void everyWordHasToOccur() {
        assertEquals(SearchRank.NO_MATCH, rank("boss wardrobe"));
    }

    @Test
    void rankSaysWhereTheWordsAre() {
        assertEquals(SearchRank.PARTLY_NAME, rank("sound slayer"));
        assertEquals(SearchRank.DESCRIPTION, rank("spawns slayer"));
        assertEquals(SearchRank.PATH, rank("alerts slayer"));
        assertEquals(List.of(), SearchRank.words("   "));
    }
}
