package de.vantrex.skysens.client.features.slayer.profit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SlayerBossKeyTest {

    @Test
    void keys() {
        assertEquals("INFERNO_4", SlayerBossKey.of("Inferno Demonlord IV"));
        assertEquals("REVENANT_5", SlayerBossKey.of("Revenant Horror V"));
        assertEquals("TARANTULA_4", SlayerBossKey.of("Tarantula Broodfather IV"));
        assertEquals("RIFTSTALKER_5", SlayerBossKey.of("Riftstalker Bloodfiend V"));
        assertEquals("INFERNO", SlayerBossKey.of("Inferno Demonlord"));
        assertNull(SlayerBossKey.of(null));
    }
}
