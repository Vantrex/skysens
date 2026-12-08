package de.vantrex.skysens.backend.networth.domain.api;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds Hypixel-shaped answers for tests: a JSON fixture whose item blobs are written as readable specs and encoded
 * here into base64 gzipped NBT, as Hypixel sends them. Placeholders:
 * <ul>
 *     <li>{@code {"$items": [spec, null, ...]}}: an inventory blob ({@code {i: [...]}}); a spec is
 *     {@code {id, name, lore, count, extra}} or {@code {vanilla: true, count}}; {@code null} is an empty slot</li>
 *     <li>{@code {"$extra": {...}}}: a blob whose root is the attributes themselves (toolkits)</li>
 *     <li>{@code {"$cakes": [year, ...]}}: a cake bag's {@code new_year_cake_bag_data}, a byte array of gzipped NBT</li>
 * </ul>
 */
public final class NbtFixtures {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private NbtFixtures() {
    }

    public static Map<String, Object> load(String resource) {
        try (InputStream in = NbtFixtures.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("no fixture " + resource);
            }
            Map<String, Object> tree = JSON.readValue(in, new TypeReference<LinkedHashMap<String, Object>>() {
            });
            return asMap(resolve(tree));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Base64 of gzipped NBT with the {@code i} list of these item specs. */
    static String items(List<?> specs) {
        List<Object> items = new ArrayList<>();
        for (Object spec : specs) {
            items.add(itemNbt(spec == null ? null : asMap(spec)));
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("i", items);
        return Base64.getEncoder().encodeToString(gzippedNbt(root));
    }

    private static Object resolve(Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey("$items")) {
                return items((List<?>) map.get("$items"));
            }
            if (map.containsKey("$extra")) {
                return Base64.getEncoder().encodeToString(gzippedNbt(asMap(resolve(map.get("$extra")))));
            }
            if (map.containsKey("$cakes")) {
                List<Object> cakes = new ArrayList<>();
                for (Object year : (List<?>) map.get("$cakes")) {
                    Map<String, Object> extra = new LinkedHashMap<>();
                    extra.put("id", "NEW_YEAR_CAKE");
                    extra.put("new_years_cake", year);
                    Map<String, Object> spec = new LinkedHashMap<>();
                    spec.put("id", "NEW_YEAR_CAKE");
                    spec.put("extra", extra);
                    cakes.add(itemNbt(spec));
                }
                Map<String, Object> root = new LinkedHashMap<>();
                root.put("i", cakes);
                return gzippedNbt(root);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put((String) k, resolve(v)));
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            list.forEach(v -> out.add(resolve(v)));
            return out;
        }
        return value;
    }

    private static Map<String, Object> itemNbt(Map<String, Object> spec) {
        Map<String, Object> item = new LinkedHashMap<>();
        if (spec == null) {
            return item; // an empty slot
        }
        item.put("id", (short) 1);
        item.put("Count", (byte) (spec.get("count") instanceof Number n ? n.intValue() : 1));
        if (!Boolean.TRUE.equals(spec.get("vanilla"))) {
            Map<String, Object> tag = new LinkedHashMap<>();
            Map<String, Object> display = new LinkedHashMap<>();
            display.put("Name", spec.getOrDefault("name", "§f" + spec.get("id")));
            display.put("Lore", spec.getOrDefault("lore", List.of()));
            tag.put("display", display);
            tag.put("ExtraAttributes", resolve(spec.get("extra")));
            item.put("tag", tag);
        }
        item.put("Damage", (short) 0);
        return item;
    }

    static byte[] gzippedNbt(Map<String, Object> root) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            compound(out, root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static void compound(DataOutputStream out, Map<String, Object> map) throws IOException {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            out.writeByte(type(entry.getValue()));
            out.writeUTF(entry.getKey());
            payload(out, entry.getValue());
        }
        out.writeByte(0);
    }

    private static int type(Object value) {
        return switch (value) {
            case Byte b -> 1;
            case Boolean b -> 1;
            case Short s -> 2;
            case Integer i -> 3;
            case Long l -> 4;
            case Float f -> 5;
            case Double d -> 6;
            case byte[] a -> 7;
            case String s -> 8;
            case List<?> l -> 9;
            case Map<?, ?> m -> 10;
            default -> throw new IllegalArgumentException("no NBT type for " + value.getClass());
        };
    }

    private static void payload(DataOutputStream out, Object value) throws IOException {
        switch (value) {
            case Byte b -> out.writeByte(b);
            case Boolean b -> out.writeByte(b ? 1 : 0);
            case Short s -> out.writeShort(s);
            case Integer i -> out.writeInt(i);
            case Long l -> out.writeLong(l);
            case Float f -> out.writeFloat(f);
            case Double d -> out.writeDouble(d);
            case byte[] a -> {
                out.writeInt(a.length);
                out.write(a);
            }
            case String s -> out.writeUTF(s);
            case List<?> list -> {
                out.writeByte(list.isEmpty() ? 0 : type(list.getFirst()));
                out.writeInt(list.size());
                for (Object element : list) {
                    payload(out, element);
                }
            }
            case Map<?, ?> map -> compound(out, asMap(map));
            default -> throw new IllegalArgumentException("no NBT type for " + value.getClass());
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }
}
