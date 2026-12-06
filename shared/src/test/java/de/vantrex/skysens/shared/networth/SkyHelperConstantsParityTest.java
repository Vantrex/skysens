package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.networth.constants.ApplicationWorth;
import de.vantrex.skysens.shared.networth.constants.MiscConstants;
import de.vantrex.skysens.shared.networth.constants.PetConstants;
import de.vantrex.skysens.shared.networth.constants.Prestiges;
import de.vantrex.skysens.shared.networth.constants.Reforges;
import de.vantrex.skysens.shared.networth.util.Js;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The ported constants equal SkyHelper-Networth's (application worth, enchantment worth, reforges, prestiges, misc,
 * pets). The fixture {@code skyhelper-constants.json} is a dump of their {@code constants/*.js} at the ported commit;
 * after updating the port, regenerate it and this test shows what changed.
 */
class SkyHelperConstantsParityTest {

    private static final Map<String, Object> UPSTREAM = Fixtures.resource("/networth/skyhelper-constants.json");

    @Test
    void applicationWorthMatches() throws IllegalAccessException {
        Map<String, Object> upstream = Js.map(UPSTREAM.get("applicationWorth"));
        int doubles = 0;
        for (Field field : ApplicationWorth.class.getFields()) {
            if (field.getType() == double.class) {
                doubles++;
            }
        }
        assertEquals(upstream.size(), doubles, "number of application worth values");
        for (Map.Entry<String, Object> entry : upstream.entrySet()) {
            String name = constantName(entry.getKey());
            assertEquals(Js.num(entry.getValue()), staticField(ApplicationWorth.class, name), name);
        }
        assertEquals(canonical(UPSTREAM.get("enchantmentsWorth")), canonical(ApplicationWorth.ENCHANTMENTS_WORTH));
    }

    @Test
    void reforgesAndPrestigesMatch() {
        assertEquals(canonical(UPSTREAM.get("reforges")), canonical(Reforges.REFORGES));
        assertEquals(canonical(UPSTREAM.get("prestiges")), canonical(Prestiges.PRESTIGES));
    }

    @Test
    void miscConstantsMatch() throws IllegalAccessException {
        assertSameFields(Js.map(UPSTREAM.get("misc")), MiscConstants.class);
    }

    @Test
    void petConstantsMatch() throws IllegalAccessException {
        assertSameFields(Js.map(UPSTREAM.get("pets")), PetConstants.class);
    }

    private static void assertSameFields(Map<String, Object> upstream, Class<?> type) throws IllegalAccessException {
        int fields = 0;
        for (Field field : type.getFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                fields++;
            }
        }
        assertEquals(upstream.size(), fields, "number of constants in " + type.getSimpleName());
        for (Map.Entry<String, Object> entry : upstream.entrySet()) {
            Object ours = staticField(type, entry.getKey());
            Object expected = ours instanceof Set<?> ? sortedStrings(entry.getValue()) : canonical(entry.getValue());
            assertEquals(expected, canonical(ours), type.getSimpleName() + "." + entry.getKey());
        }
    }

    /** {@code hotPotatoBook} -> {@code HOT_POTATO_BOOK}, {@code overclocker3000} -> {@code OVERCLOCKER_3000}. */
    private static String constantName(String camel) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < camel.length(); i++) {
            char c = camel.charAt(i);
            boolean digitStart = Character.isDigit(c) && i > 0 && !Character.isDigit(camel.charAt(i - 1));
            if (Character.isUpperCase(c) || digitStart) {
                out.append('_');
            }
            out.append(c);
        }
        return out.toString().toUpperCase(Locale.ROOT);
    }

    private static Object staticField(Class<?> type, String name) throws IllegalAccessException {
        try {
            return type.getField(name).get(null);
        } catch (NoSuchFieldException e) {
            throw new AssertionError(type.getSimpleName() + " has no constant " + name, e);
        }
    }

    /** Numbers as doubles, maps sorted, sets sorted, arrays as lists. */
    private static Object canonical(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof long[] array) {
            List<Object> list = new ArrayList<>();
            for (long l : array) {
                list.add((double) l);
            }
            return list;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((k, v) -> sorted.put(k.toString(), canonical(v)));
            return sorted;
        }
        if (value instanceof Set<?> set) {
            return sortedStrings(set);
        }
        if (value instanceof Collection<?> collection) {
            List<Object> list = new ArrayList<>();
            collection.forEach(element -> list.add(canonical(element)));
            return list;
        }
        return value;
    }

    /** A set's elements as sorted strings (sets have no order). */
    private static Set<String> sortedStrings(Object value) {
        Set<String> out = new TreeSet<>();
        ((Collection<?>) value).forEach(element -> out.add(canonical(element).toString()));
        return out;
    }
}
