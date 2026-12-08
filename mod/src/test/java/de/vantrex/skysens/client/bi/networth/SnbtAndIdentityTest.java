package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.client.skyblock.networth.ItemSnapshot;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link Snbt}, {@link NetworthIdentity} and the item preparation of {@link NetworthInputs}. */
class SnbtAndIdentityTest {

    private static final UUID ACCOUNT = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    @Test
    void parsesTypedValuesInOrder() {
        final Map<String, Object> tree = Snbt.parseCompound(
                "{id:\"HYPERION\",enchantments:{sharpness:6,ultimate_wise:5},hot_potato_count:15b,"
                        + "donated_museum:1b,stars:5s,timestamp:1700000000000L,boost:1.5f,ratio:2.25d,"
                        + "gems:[I;1,2,3],runes:[{MUSIC:3}],'odd key':'it\\'s',\"esc\":\"a\\\"b\\\\c\",flag:true}");
        assertEquals(List.of("id", "enchantments", "hot_potato_count", "donated_museum", "stars", "timestamp", "boost",
                "ratio", "gems", "runes", "odd key", "esc", "flag"), List.copyOf(tree.keySet()));
        assertEquals("HYPERION", tree.get("id"));
        assertEquals(Map.of("sharpness", 6L, "ultimate_wise", 5L), tree.get("enchantments"));
        assertEquals(15L, tree.get("hot_potato_count"));
        assertEquals(1L, tree.get("donated_museum"));
        assertEquals(1_700_000_000_000L, tree.get("timestamp"));
        assertEquals(1.5, tree.get("boost"));
        assertEquals(2.25, tree.get("ratio"));
        assertEquals(List.of(1L, 2L, 3L), tree.get("gems"));
        assertEquals(List.of(Map.of("MUSIC", 3L)), tree.get("runes"));
        assertEquals("a\"b\\c", tree.get("esc"));
        assertEquals("it's", tree.get("odd key"));
        assertEquals(1L, tree.get("flag"));
    }

    @Test
    void petInfoStaysAJsonString() {
        final Map<String, Object> tree = Snbt.parseCompound(
                "{id:\"PET\",petInfo:\"{\\\"type\\\":\\\"ENDER_DRAGON\\\",\\\"tier\\\":\\\"LEGENDARY\\\"}\"}");
        assertEquals("{\"type\":\"ENDER_DRAGON\",\"tier\":\"LEGENDARY\"}", tree.get("petInfo"));
        assertEquals("ENDER_DRAGON;4", NetworthInputs.eventKey("PET", tree));
    }

    @Test
    void rejectsBrokenText() {
        assertThrows(IllegalArgumentException.class, () -> Snbt.parseCompound("{id:\"X\""));
        assertThrows(IllegalArgumentException.class, () -> Snbt.parseCompound("{id:\"X\"} trailing"));
        assertEquals(Map.of(), NetworthInputs.extra("{broken"));
    }

    @Test
    void unwrapsExtraAttributes() {
        assertEquals(Map.of("id", "HYPERION"), NetworthInputs.extra("{ExtraAttributes:{id:\"HYPERION\"}}"));
    }

    @Test
    void uuidIdentityIsHashedAndStable() {
        final String a = NetworthIdentity.ofUuid(ACCOUNT, "5d4c3b2a-0000-4000-8000-000000000001");
        assertTrue(a.matches("u:[0-9a-f]{16}"), a);
        assertEquals(a, NetworthIdentity.ofUuid(ACCOUNT, "5D4C3B2A-0000-4000-8000-000000000001"));
        assertNotEquals(a, NetworthIdentity.ofUuid(UUID.randomUUID(), "5d4c3b2a-0000-4000-8000-000000000001"));
        // fixed value: the formula is persisted (backend rows and sent sets are keyed by it)
        assertEquals("u:" + NetworthIdentity.sha256Hex(
                "0f8fad5b-d9cb-469f-a165-70867728950e|5d4c3b2a-0000-4000-8000-000000000001", 16), a);
    }

    @Test
    void stackIdentityFitsAndSeparatesContainersAndVariants() {
        final String inSack = NetworthIdentity.ofStack("SACK_LARGE_ENCHANTED_AGRONOMY_SACK", "ENCHANTED_HAY_BALE", "{}");
        assertTrue(inSack.matches("s:[0-9a-f]{8}\\|ENCHANTED_HAY_BALE\\|[0-9a-f]{8}"), inSack);
        assertNotEquals(inSack, NetworthIdentity.ofStack("SACK_FARMING", "ENCHANTED_HAY_BALE", "{}"));
        assertNotEquals(inSack, NetworthIdentity.ofStack("SACK_LARGE_ENCHANTED_AGRONOMY_SACK", "ENCHANTED_HAY_BALE",
                "{\"enchantments\":{\"x\":1}}"));
        final String longKey = "x".repeat(300);
        for (final String id : List.of("A", "ENCHANTMENT_ULTIMATE_SOUL_EATER_5", longKey)) {
            final String identity = NetworthIdentity.ofStack(longKey, id, longKey);
            assertTrue(identity.length() <= EventLimits.MAX_NETWORTH_IDENTITY_LENGTH, identity);
        }
        final String hashed = NetworthIdentity.ofStack("INVENTORY", longKey, null);
        assertTrue(hashed.matches("s:[0-9a-f]{8}\\|#[0-9a-f]{16}\\|[0-9a-f]{8}"), hashed);
    }

    @Test
    void variantIgnoresKeyOrder() {
        assertEquals(NetworthInputs.canonical(Snbt.parseCompound("{a:1,b:{d:2,c:3}}")),
                NetworthInputs.canonical(Snbt.parseCompound("{b:{c:3,d:2},a:1}")));
    }

    @Test
    void loreKeepsTheRarityLineLast() {
        final ItemSnapshot coop = new ItemSnapshot(0, "X", "X", 1, "", null, true, true, "LEGENDARY COSMETIC");
        assertEquals(List.of(NetworthInputs.COOP_SOULBOUND_LINE, "LEGENDARY COSMETIC"), NetworthInputs.lore(coop));
        final ItemSnapshot solo = new ItemSnapshot(0, "X", "X", 1, "", null, true, false, "");
        assertEquals(List.of(NetworthInputs.SOULBOUND_LINE), NetworthInputs.lore(solo));
    }
}
