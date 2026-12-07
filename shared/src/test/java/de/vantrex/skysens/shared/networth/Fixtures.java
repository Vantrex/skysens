package de.vantrex.skysens.shared.networth;

import de.vantrex.skysens.shared.networth.catalog.CatalogItem;
import de.vantrex.skysens.shared.networth.catalog.GemstoneSlot;
import de.vantrex.skysens.shared.networth.catalog.ItemCost;
import de.vantrex.skysens.shared.networth.util.Js;
import de.vantrex.skysens.shared.networth.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Test helpers: reading JSON resources and turning Hypixel items-resource JSON into catalog entries. */
public final class Fixtures {

    public static Map<String, Object> resource(String path) {
        try (InputStream in = Fixtures.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("Missing test resource " + path);
            }
            return Js.map(Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One item of Hypixel's items resource (snake_case keys) as a catalog entry. */
    public static CatalogItem catalogItem(String id, Map<String, Object> json) {
        List<GemstoneSlot> gemstoneSlots = null;
        List<Object> slots = Js.list(json.get("gemstone_slots"));
        if (slots != null) {
            gemstoneSlots = new ArrayList<>();
            for (Object slot : slots) {
                Map<String, Object> slotMap = Js.map(slot);
                gemstoneSlots.add(new GemstoneSlot(Js.str(slotMap.get("slot_type")), costs(slotMap.get("costs"))));
            }
        }

        List<List<ItemCost>> upgradeCosts = null;
        List<Object> upgrades = Js.list(json.get("upgrade_costs"));
        if (upgrades != null) {
            upgradeCosts = new ArrayList<>();
            for (Object star : upgrades) {
                upgradeCosts.add(costs(star));
            }
        }

        Map<String, Object> prestige = Js.map(json.get("prestige"));
        Object npc = json.get("npc_sell_price");
        return new CatalogItem(
                json.containsKey("id") ? Js.str(json.get("id")) : id,
                (String) json.get("name"),
                (String) json.get("category"),
                (String) json.get("tier"),
                npc == null ? null : Js.num(npc),
                Js.truthy(json.get("soulbound")),
                gemstoneSlots,
                upgradeCosts,
                prestige == null ? null : (String) prestige.get("item_id"),
                prestige == null ? null : costs(prestige.get("costs")));
    }

    private static List<ItemCost> costs(Object value) {
        List<Object> list = Js.list(value);
        if (list == null) {
            return null;
        }
        List<ItemCost> costs = new ArrayList<>();
        for (Object cost : list) {
            Map<String, Object> c = Js.map(cost);
            costs.add(new ItemCost((String) c.get("type"), (String) c.get("essence_type"), (String) c.get("item_id"),
                    Js.numOrZero(c.get("amount")), Js.numOrZero(c.get("coins"))));
        }
        return costs;
    }

    private Fixtures() {
    }
}
