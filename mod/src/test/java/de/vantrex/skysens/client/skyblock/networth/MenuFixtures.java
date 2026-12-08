package de.vantrex.skysens.client.skyblock.networth;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.vantrex.skysens.client.bi.networth.Snbt;
import de.vantrex.skysens.client.skyblock.networth.NetworthMenus.MenuSlot;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Menu fixtures from {@code /skysens networth dump} files (test resources {@code networth/menus/}): only the menu's own
 * slots, uuids hashed by the dump, player names replaced. Turned into {@link MenuSlot}s the way {@code ContainerReader}
 * does it for live stacks: formatting stripped, SkyBlock id, uuid and {@code petInfo} from the custom data.
 */
record MenuFixtures(String title, int menuSize, List<MenuSlot> slots) {

    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9a-fk-or]");

    static MenuFixtures load(String name) {
        final String path = "/networth/menus/" + name + ".json";
        try (InputStream in = MenuFixtures.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("no fixture " + path);
            }
            final JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            final List<MenuSlot> slots = new ArrayList<>();
            for (final JsonElement element : root.getAsJsonArray("slots")) {
                slots.add(slot(element.getAsJsonObject()));
            }
            return new MenuFixtures(root.get("title").getAsString(), root.get("menuSize").getAsInt(), slots);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    NetworthMenus.MenuMatch match() {
        return NetworthMenus.match(this.title);
    }

    NetworthMenus.MenuReading read() {
        return NetworthMenus.read(this.match(), this.slots, this.menuSize);
    }

    /** The fixture's slots up to (excluding) the given index: a menu whose later slots have not arrived yet. */
    List<MenuSlot> slotsBefore(int index) {
        return this.slots.stream().filter(slot -> slot.index() < index).toList();
    }

    private static MenuSlot slot(JsonObject json) {
        final List<String> lore = new ArrayList<>();
        final JsonArray lines = json.getAsJsonArray("lore");
        lines.forEach(line -> lore.add(strip(line.getAsString())));
        final String data = json.get("data").getAsString();
        String id = null;
        String uuid = null;
        boolean pet = false;
        if (!data.isEmpty()) {
            final Map<String, Object> root = Snbt.parseCompound(data);
            @SuppressWarnings("unchecked")
            final Map<String, Object> extra = root.containsKey("ExtraAttributes")
                    ? (Map<String, Object>) root.get("ExtraAttributes") : root;
            id = extra.get("id") instanceof String s ? s : null;
            uuid = extra.get("uuid") instanceof String s ? s : null;
            if (extra.get("petInfo") instanceof String info) {
                pet = true;
                if (uuid == null) {
                    final JsonObject petInfo = JsonParser.parseString(info).getAsJsonObject();
                    uuid = petInfo.has("uuid") ? petInfo.get("uuid").getAsString() : null;
                }
            }
        }
        return new MenuSlot(json.get("index").getAsInt(), json.get("id").getAsString(), json.get("count").getAsInt(),
                strip(json.get("name").getAsString()), List.copyOf(lore), id, pet, data, uuid);
    }

    private static String strip(String text) {
        return FORMATTING.matcher(text).replaceAll("").trim();
    }
}
