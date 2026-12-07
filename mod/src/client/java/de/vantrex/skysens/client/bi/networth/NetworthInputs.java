package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.client.skyblock.networth.ContainerKind;
import de.vantrex.skysens.client.skyblock.networth.ContainerSnapshot;
import de.vantrex.skysens.client.skyblock.networth.ItemSnapshot;
import de.vantrex.skysens.client.skyblock.networth.ScalarReading;
import de.vantrex.skysens.shared.networth.constants.PetConstants;
import de.vantrex.skysens.shared.networth.model.NetworthInput;
import de.vantrex.skysens.shared.networth.model.NwItem;
import de.vantrex.skysens.shared.networth.util.Json;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Turns the snapshot store's view into the valuation engine's input (design T074 3.1): one {@link NwItem} per stored
 * item with its {@link NetworthIdentity}, the purse and banks as coins, and per identity what the item events need
 * besides the values ({@link ItemMeta}). Pure (no Minecraft types), unit tested.
 */
public final class NetworthInputs {

    /** Lore lines the engine reads for "soulbound" (it compares them without formatting). */
    static final String SOULBOUND_LINE = "* Soulbound *";
    static final String COOP_SOULBOUND_LINE = "* Co-op Soulbound *";

    private NetworthInputs() {
    }

    /**
     * What a {@code networth.item} event says about an item besides its values.
     *
     * @param identity  the {@code uid}
     * @param key       the event key: Hypixel id, pets {@code TYPE;<tier index>}
     * @param container the container key the item is in
     * @param name      display name without formatting
     */
    public record ItemMeta(@NotNull String identity, @NotNull String key, @NotNull String container,
                           @NotNull String name) {
    }

    /**
     * The engine input of one reading.
     *
     * @param input          items per category and coins per coin category
     * @param meta           per identity, the event fields besides the values
     * @param containers     the containers that went into it (not the scalars)
     * @param scalarReadAt   per coin category, when its balance was read
     */
    public record Prepared(@NotNull NetworthInput input, @NotNull Map<String, ItemMeta> meta,
                           @NotNull List<ContainerSnapshot> containers, @NotNull Map<String, Long> scalarReadAt) {
    }

    /**
     * @param account    the Minecraft account (salt of the uuid identities)
     * @param containers the store's containers, uuid items already counted once
     * @param scalars    purse and bank readings
     */
    public static @NotNull Prepared prepare(@NotNull UUID account, @NotNull List<ContainerSnapshot> containers,
                                            @NotNull List<ScalarReading> scalars) {
        final Map<String, List<NwItem>> items = new LinkedHashMap<>();
        final Map<String, ItemMeta> meta = new HashMap<>();
        for (final ContainerSnapshot container : containers) {
            final List<NwItem> list = items.computeIfAbsent(container.kind().category(), c -> new ArrayList<>());
            for (final ItemSnapshot item : container.items()) {
                if (item.count() <= 0) {
                    continue;
                }
                final Map<String, Object> extra = container.kind() == ContainerKind.SACK ? Map.of() : extra(item.data());
                final String identity = item.uuid() != null && !item.uuid().isBlank()
                        ? NetworthIdentity.ofUuid(account, item.uuid())
                        : NetworthIdentity.ofStack(container.key(), item.itemId(), canonical(extra));
                list.add(new NwItem(item.itemId(), item.count(), item.name(), lore(item), extra, identity));
                meta.putIfAbsent(identity, new ItemMeta(identity, eventKey(item.itemId(), extra), container.key(),
                        item.name()));
            }
        }
        final Map<String, Double> coins = new LinkedHashMap<>();
        final Map<String, Long> readAt = new HashMap<>();
        for (final ScalarReading scalar : scalars) {
            if (Double.isFinite(scalar.value())) {
                coins.put(scalar.kind().category(), scalar.value());
                readAt.put(scalar.kind().category(), scalar.readAt());
            }
        }
        return new Prepared(new NetworthInput(items, coins), meta, List.copyOf(containers), readAt);
    }

    /** The custom data as the engine's tree; the {@code ExtraAttributes} compound if the data is wrapped in one. */
    static @NotNull Map<String, Object> extra(@Nullable String data) {
        if (data == null || data.isBlank()) {
            return Map.of();
        }
        try {
            final Map<String, Object> root = Snbt.parseCompound(data);
            if (root.get("ExtraAttributes") instanceof Map<?, ?> wrapped) {
                @SuppressWarnings("unchecked") final Map<String, Object> inner = (Map<String, Object>) wrapped;
                return inner;
            }
            return root;
        } catch (IllegalArgumentException e) {
            return Map.of();
        }
    }

    /**
     * Lore for the engine: it only reads the soulbound lines and the last line (rarity and type, "COSMETIC"); the store
     * keeps exactly that.
     */
    static @NotNull List<String> lore(@NotNull ItemSnapshot item) {
        final List<String> lore = new ArrayList<>(2);
        if (item.coopSoulbound()) {
            lore.add(COOP_SOULBOUND_LINE);
        } else if (item.soulbound()) {
            lore.add(SOULBOUND_LINE);
        }
        if (!item.lastLoreLine().isEmpty()) {
            lore.add(item.lastLoreLine());
        }
        return lore;
    }

    /** The event key: the Hypixel id; a pet {@code TYPE;<tier index>} ({@code ENDER_DRAGON;4}) as the lowest BIN ids. */
    static @NotNull String eventKey(@NotNull String itemId, @NotNull Map<String, Object> extra) {
        Object petInfo = extra.get("petInfo");
        if (petInfo instanceof String json) {
            try {
                petInfo = Json.parse(json);
            } catch (IllegalArgumentException e) {
                petInfo = null;
            }
        }
        if (petInfo instanceof Map<?, ?> pet && pet.get("type") instanceof String type && !type.isEmpty()) {
            final int tier = pet.get("tier") instanceof String name ? PetConstants.TIERS.indexOf(name) : -1;
            return tier >= 0 ? type + ";" + tier : type;
        }
        return itemId;
    }

    /** A stable text form of a tree (keys sorted at every level), for the stack variant hash. */
    static @NotNull String canonical(@Nullable Object value) {
        final StringBuilder out = new StringBuilder();
        canonical(value, out);
        return out.toString();
    }

    private static void canonical(@Nullable Object value, StringBuilder out) {
        if (value instanceof Map<?, ?> map) {
            final TreeMap<String, Object> sorted = new TreeMap<>();
            map.forEach((k, v) -> sorted.put(String.valueOf(k), v));
            out.append('{');
            boolean first = true;
            for (final Map.Entry<String, Object> entry : sorted.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                out.append(quote(entry.getKey())).append(':');
                canonical(entry.getValue(), out);
            }
            out.append('}');
        } else if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                canonical(list.get(i), out);
            }
            out.append(']');
        } else if (value instanceof String text) {
            out.append(quote(text));
        } else {
            out.append(value);
        }
    }

    private static String quote(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
