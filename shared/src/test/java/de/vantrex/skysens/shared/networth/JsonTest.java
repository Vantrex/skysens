package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.networth.util.Js;
import de.vantrex.skysens.shared.networth.util.Json;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JsonTest {

    @Test
    void parsesPetInfo() {
        Map<String, Object> pet = Js.map(Json.parse(
                "{\"type\":\"WOLF\",\"exp\":1.5E7,\"candyUsed\":3,\"skin\":null,\"hideInfo\":false,"
                        + "\"extra\":{\"a_mod\":true},\"list\":[1,\"x\\\"y\\u00e9\"]}"));
        assertEquals("WOLF", pet.get("type"));
        assertEquals(1.5e7, pet.get("exp"));
        assertEquals(3L, pet.get("candyUsed"));
        assertNull(pet.get("skin"));
        assertEquals(false, pet.get("hideInfo"));
        assertEquals(Map.of("a_mod", true), pet.get("extra"));
        assertEquals(List.of(1L, "x\"yé"), pet.get("list"));
        assertEquals(List.of("type", "exp", "candyUsed", "skin", "hideInfo", "extra", "list"),
                List.copyOf(pet.keySet()), "document order");
    }

    @Test
    void rejectsBrokenJson() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":1} x"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("[1,]"));
    }

    @Test
    void jsSemantics() {
        assertEquals("5", Js.str(5.0));
        assertEquals("undefined", Js.str(null));
        assertEquals(7, Js.parseIntDigits("§a7✪"));
        assertEquals(Double.NaN, Js.parseIntDigits(""));
        assertEquals(3, Js.num("3"));
        assertEquals("Ultimate Wise", Js.titleCase("ULTIMATE_WISE"));
        assertEquals("Hyperion", Js.stripFormatting("§d§lHyperion%%red%%"));
    }
}
