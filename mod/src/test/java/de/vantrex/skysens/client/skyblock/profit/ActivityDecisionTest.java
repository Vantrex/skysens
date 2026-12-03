package de.vantrex.skysens.client.skyblock.profit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ActivityDecisionTest {

    @Test
    void dianaWithAForgottenQuestIsDiana() {
        // T040: digging with an open but stalled Tarantula quest on the sidebar
        assertEquals(ProfitService.DIANA, ActivityDecision.activity(true, false, false));
    }

    @Test
    void stalledQuestFallsThroughToTheIsland() {
        assertNull(ActivityDecision.activity(false, false, false));
        assertEquals(ProfitService.FISHING, ActivityDecision.activity(false, false, true));
    }

    @Test
    void progressingQuestIsSlayer() {
        assertEquals(ProfitService.SLAYER, ActivityDecision.activity(false, true, false));
        assertEquals(ProfitService.SLAYER, ActivityDecision.activity(false, true, true));
    }

    @Test
    void dianaComesFirst() {
        assertEquals(ProfitService.DIANA, ActivityDecision.activity(true, true, true));
    }

}
