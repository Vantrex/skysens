package de.vantrex.skysens.backend.networth.domain;

import de.vantrex.skysens.shared.bi.api.NetworthValues;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The newest networth readings per owner, category and type, and per owner and container: the state a series point
 * or {@code GET /networth/latest} shows. Readings can be added in any order; per slot the newest wins, so a reading
 * carried forward from before a range is simply added first.
 *
 * <p>A category has up to 4 readings: {@code networth.value}, {@code .value.noncosmetic}, {@code networth.soulbound},
 * {@code .soulbound.noncosmetic}. They become the 8 {@link NetworthValues} like this:
 * <ul>
 *     <li>coin categories ({@code PURSE}, {@code BANK_*}) only have {@code networth.value}: non-cosmetic = value,
 *     soulbound = 0</li>
 *     <li>a missing non-cosmetic reading means no cosmetics: non-cosmetic = value (and its soulbound part = the
 *     soulbound part of the value)</li>
 *     <li>a missing soulbound reading is 0</li>
 *     <li>a missing insta buy ({@code coins}) is the buy order value</li>
 * </ul>
 * In a co-op total ({@link #combined}) every category is summed over the owners, except {@code BANK_COOP}: one balance
 * per profile, the newest reading of any owner.
 */
public final class NetworthLedger {

    private static final int VALUE = 0;
    private static final int NON_COSMETIC = 1;
    private static final int SOULBOUND = 2;
    private static final int NON_COSMETIC_SOULBOUND = 3;

    private final Map<UUID, Map<String, Reading[]>> categories = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Reading>> containers = new LinkedHashMap<>();

    /**
     * The networth types that carry category totals, in slot order.
     */
    public static final List<String> CATEGORY_TYPES = List.of(EventTypes.NETWORTH_VALUE,
            EventTypes.NETWORTH_VALUE_NONCOSMETIC, EventTypes.NETWORTH_SOULBOUND,
            EventTypes.NETWORTH_SOULBOUND_NONCOSMETIC);

    /**
     * One category of one owner, or of a co-op total.
     *
     * @param category the category
     * @param values   the 8 numbers
     * @param readAt   time of the newest reading
     * @param items    the {@code items} attribute (summed in a co-op total), or {@code null}
     * @param unpriced the {@code unpriced} attribute (summed), or {@code null}
     * @param lastSeen the {@code lastSeen} attribute (the oldest in a co-op total), or {@code null}
     */
    public record CategoryTotal(String category, NetworthValues values, Instant readAt, Long items, Long unpriced,
            Long lastSeen) {
    }

    /**
     * The newest {@code networth.container} reading of one owner and container.
     *
     * @param owner     who recorded it
     * @param container container key
     * @param items     item count, or {@code null}
     * @param value     buy order value, or {@code null}
     * @param lastSeen  the {@code readAt} attribute, else the reading time (epoch millis)
     * @param source    the {@code source} attribute, or {@code null}
     */
    public record ContainerState(UUID owner, String container, Long items, Double value, long lastSeen,
            String source) {
    }

    /** Adds a reading; readings of other types and unknown categories are ignored. */
    public void add(Reading reading) {
        if (reading.key() == null) {
            return;
        }
        if (EventTypes.NETWORTH_CONTAINER.equals(reading.type())) {
            containers.computeIfAbsent(reading.owner(), o -> new HashMap<>())
                    .merge(reading.key(), reading, (old, now) -> now.newerThan(old) ? now : old);
            return;
        }
        int slot = CATEGORY_TYPES.indexOf(reading.type());
        if (slot < 0 || !NetworthCategories.isCategory(reading.key())) {
            return;
        }
        Reading[] slots = categories.computeIfAbsent(reading.owner(), o -> new HashMap<>())
                .computeIfAbsent(reading.key(), k -> new Reading[CATEGORY_TYPES.size()]);
        if (slots[slot] == null || reading.newerThan(slots[slot])) {
            slots[slot] = reading;
        }
    }

    /** Whether no category reading was added. */
    public boolean hasNoCategories() {
        return categories.isEmpty();
    }

    /** The owner's categories in display order. */
    public List<CategoryTotal> categories(UUID owner) {
        Map<String, Reading[]> own = categories.getOrDefault(owner, Map.of());
        List<CategoryTotal> out = new ArrayList<>();
        for (String category : NetworthCategories.ALL) {
            Reading[] slots = own.get(category);
            if (slots != null) {
                out.add(total(category, slots));
            }
        }
        return out;
    }

    /** The co-op total of the owners in display order: summed, {@code BANK_COOP} once (the newest reading). */
    public List<CategoryTotal> combined(Collection<UUID> owners) {
        Map<String, List<CategoryTotal>> perCategory = new HashMap<>();
        for (UUID owner : owners) {
            for (CategoryTotal total : categories(owner)) {
                perCategory.computeIfAbsent(total.category(), c -> new ArrayList<>()).add(total);
            }
        }
        List<CategoryTotal> out = new ArrayList<>();
        for (String category : NetworthCategories.ALL) {
            List<CategoryTotal> totals = perCategory.get(category);
            if (totals == null) {
                continue;
            }
            if (NetworthCategories.BANK_COOP.equals(category)) {
                out.add(totals.stream().max(Comparator.comparing(CategoryTotal::readAt)).orElseThrow());
            } else {
                out.add(totals.stream().reduce(NetworthLedger::add).orElseThrow());
            }
        }
        return out;
    }

    /** The owner's containers, by key. */
    public List<ContainerState> containers(UUID owner) {
        return containers.getOrDefault(owner, Map.of()).values().stream()
                .sorted(Comparator.comparing(Reading::key))
                .map(r -> new ContainerState(r.owner(), r.key(), r.amount() == null ? null : Math.round(r.amount()),
                        r.coins(), lastSeen(r), r.attributes() == null ? null : r.attributes().get(AttributeKeys.NW_SOURCE)))
                .toList();
    }

    /** The sum of the categories' values. */
    public static NetworthValues sum(Collection<CategoryTotal> totals) {
        NetworthValues sum = ZERO;
        for (CategoryTotal total : totals) {
            sum = add(sum, total.values());
        }
        return sum;
    }

    public static final NetworthValues ZERO = new NetworthValues(0, 0, 0, 0, 0, 0, 0, 0);

    private static CategoryTotal total(String category, Reading[] slots) {
        Reading value = slots[VALUE];
        double valueBo = bo(value);
        double valueIb = ib(value);
        NetworthValues values;
        if (NetworthCategories.COIN_CATEGORIES.contains(category)) {
            values = new NetworthValues(valueBo, valueIb, valueBo, valueIb, 0, 0, 0, 0);
        } else {
            Reading nc = slots[NON_COSMETIC];
            double sbBo = bo(slots[SOULBOUND]);
            double sbIb = ib(slots[SOULBOUND]);
            Reading ncSb = slots[NON_COSMETIC_SOULBOUND];
            double ncSbBo = ncSb != null ? bo(ncSb) : nc == null ? sbBo : 0;
            double ncSbIb = ncSb != null ? ib(ncSb) : nc == null ? sbIb : 0;
            values = new NetworthValues(valueBo, valueIb, nc == null ? valueBo : bo(nc), nc == null ? valueIb : ib(nc),
                    sbBo, sbIb, ncSbBo, ncSbIb);
        }
        Instant readAt = null;
        for (Reading slot : slots) {
            if (slot != null && (readAt == null || slot.at().isAfter(readAt))) {
                readAt = slot.at();
            }
        }
        Map<String, String> attributes = value == null ? null : value.attributes();
        return new CategoryTotal(category, values, readAt, Attributes.longOrNull(attributes, AttributeKeys.NW_ITEMS),
                Attributes.longOrNull(attributes, AttributeKeys.UNPRICED),
                Attributes.longOrNull(attributes, AttributeKeys.NW_LAST_SEEN));
    }

    private static double bo(Reading reading) {
        return reading == null || reading.amount() == null ? 0 : reading.amount();
    }

    private static double ib(Reading reading) {
        if (reading == null) {
            return 0;
        }
        return reading.coins() != null ? reading.coins() : bo(reading);
    }

    private static long lastSeen(Reading reading) {
        Long readAt = Attributes.longOrNull(reading.attributes(), AttributeKeys.NW_READ_AT);
        return readAt != null ? readAt : reading.at().toEpochMilli();
    }

    private static CategoryTotal add(CategoryTotal a, CategoryTotal b) {
        return new CategoryTotal(a.category(), add(a.values(), b.values()),
                a.readAt().isAfter(b.readAt()) ? a.readAt() : b.readAt(), sum(a.items(), b.items()),
                sum(a.unpriced(), b.unpriced()), min(a.lastSeen(), b.lastSeen()));
    }

    private static NetworthValues add(NetworthValues a, NetworthValues b) {
        return new NetworthValues(a.valueBo() + b.valueBo(), a.valueIb() + b.valueIb(), a.ncBo() + b.ncBo(),
                a.ncIb() + b.ncIb(), a.sbBo() + b.sbBo(), a.sbIb() + b.sbIb(), a.ncSbBo() + b.ncSbBo(),
                a.ncSbIb() + b.ncSbIb());
    }

    private static Long sum(Long a, Long b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : a + b;
    }

    private static Long min(Long a, Long b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : Math.min(a, b);
    }
}
