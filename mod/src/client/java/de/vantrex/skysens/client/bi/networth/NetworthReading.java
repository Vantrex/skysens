package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.client.skyblock.networth.ContainerSnapshot;
import de.vantrex.skysens.client.skyblock.networth.ItemSnapshot;
import de.vantrex.skysens.shared.networth.model.CategoryValue;
import de.vantrex.skysens.shared.networth.model.ItemValue;
import de.vantrex.skysens.shared.networth.model.NetworthResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One networth reading: the four engine runs ({buy order, insta buy} x {all, non-cosmetic}) joined per item identity
 * and per category (design T074 3.2/3.3). Items with the same identity (identical stacks in one container) are summed.
 * Pure, unit tested.
 *
 * @param items      per identity, the current item
 * @param categories per category key, the 8 values
 * @param containers per container, what {@code networth.container} reports
 * @param totalBo    buy order total of everything (all run)
 * @param totalIb    insta buy total of everything (all run)
 * @param unpriced   unpriced items in the all run
 */
public record NetworthReading(@NotNull Map<String, ItemState> items, @NotNull Map<String, CategoryState> categories,
                              @NotNull List<ContainerState> containers, double totalBo, double totalIb, int unpriced) {

    /**
     * One item as the {@code networth.item} event describes it; also what the sent set keeps (field names persisted).
     *
     * @param uid       identity
     * @param key       event key (Hypixel id, pets {@code TYPE;tier})
     * @param container container key
     * @param name      display name without formatting
     * @param count     stack size (summed over identical stacks)
     * @param bo        buy order value (all run)
     * @param ib        insta buy value (all run)
     * @param nc        buy order value of the non-cosmetic run (0 if the run left the item out)
     * @param ncib      insta buy value of the non-cosmetic run
     * @param sbv       soulbound portion of a tradeable item, buy order (0 for a soulbound item)
     * @param sbib      the same, insta buy
     * @param sb        the whole item is soulbound
     * @param cos       cosmetic
     * @param unpriced  no price at all
     * @param lvl       pet level, or null
     */
    public record ItemState(@NotNull String uid, @NotNull String key, @NotNull String container, @NotNull String name,
                            long count, double bo, double ib, double nc, double ncib, double sbv, double sbib,
                            boolean sb, boolean cos, boolean unpriced, @Nullable Integer lvl) {
    }

    /**
     * One category's 8 numbers (as the 4 SNAPSHOT types x 2 prices) plus display attributes. Field names persisted
     * (sent set).
     */
    public record CategoryState(@NotNull String category, double valueBo, double valueIb, double ncBo, double ncIb,
                                double sbBo, double sbIb, double ncSbBo, double ncSbIb, int items, int unpriced,
                                long lastSeen) {

        /** The 8 numbers, in a fixed order. */
        double[] values() {
            return new double[]{valueBo, valueIb, ncBo, ncIb, sbBo, sbIb, ncSbBo, ncSbIb};
        }

        static CategoryState zero(String category) {
            return new CategoryState(category, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
    }

    /**
     * What {@code networth.container} reports about one container.
     *
     * @param hash a hash of its content (items, counts, data): a change is sent at once
     */
    public record ContainerState(@NotNull String key, int items, double bo, long readAt, @NotNull String source,
                                 @NotNull String hash) {
    }

    /**
     * Joins the four runs.
     *
     * @param prepared the engine input the runs were made from
     */
    public static @NotNull NetworthReading of(@NotNull NetworthInputs.Prepared prepared, @NotNull NetworthResult bo,
                                              @NotNull NetworthResult ib, @NotNull NetworthResult ncBo,
                                              @NotNull NetworthResult ncIb) {
        final Map<String, Agg> boItems = aggregate(bo);
        final Map<String, Agg> ibItems = aggregate(ib);
        final Map<String, Agg> ncBoItems = aggregate(ncBo);
        final Map<String, Agg> ncIbItems = aggregate(ncIb);

        final Map<String, ItemState> items = new LinkedHashMap<>();
        final Map<String, Double> containerBo = new HashMap<>();
        int unpriced = 0;
        for (final Map.Entry<String, Agg> entry : boItems.entrySet()) {
            final String uid = entry.getKey();
            final NetworthInputs.ItemMeta meta = prepared.meta().get(uid);
            if (meta == null) {
                continue;
            }
            final Agg b = entry.getValue();
            final Agg i = ibItems.getOrDefault(uid, Agg.EMPTY);
            final Agg nb = ncBoItems.getOrDefault(uid, Agg.EMPTY);
            final Agg ni = ncIbItems.getOrDefault(uid, Agg.EMPTY);
            final ItemState state = new ItemState(uid, meta.key(), meta.container(), meta.name(), b.count, b.price,
                    i.price, nb.price, ni.price, b.soulbound ? 0 : b.portion, b.soulbound ? 0 : i.portion,
                    b.soulbound, b.cosmetic, b.unpriced, b.level);
            items.put(uid, state);
            containerBo.merge(meta.container(), b.price, Double::sum);
            if (b.unpriced) {
                unpriced++;
            }
        }

        final Map<String, Long> oldestReadAt = new HashMap<>();
        final List<ContainerState> containers = new ArrayList<>();
        for (final ContainerSnapshot container : prepared.containers()) {
            oldestReadAt.merge(container.kind().category(), container.readAt(), Math::min);
            containers.add(new ContainerState(container.key(), container.items().size(),
                    containerBo.getOrDefault(container.key(), 0.0), container.readAt(), container.source(),
                    contentHash(container)));
        }
        oldestReadAt.putAll(prepared.scalarReadAt());

        final Map<String, CategoryState> categories = new LinkedHashMap<>();
        for (final Map.Entry<String, CategoryValue> entry : bo.categories().entrySet()) {
            final String category = entry.getKey();
            final CategoryValue b = entry.getValue();
            final CategoryValue i = ib.categories().get(category);
            final CategoryValue nb = ncBo.categories().get(category);
            final CategoryValue ni = ncIb.categories().get(category);
            categories.put(category, new CategoryState(category, b.total(), total(i), total(nb), total(ni),
                    b.soulboundTotal(), soulbound(i), soulbound(nb), soulbound(ni), b.items().size(),
                    b.unpricedCount(), oldestReadAt.getOrDefault(category, 0L)));
        }
        return new NetworthReading(items, categories, containers, bo.total(), ib.total(), unpriced);
    }

    private static double total(@Nullable CategoryValue value) {
        return value == null ? 0 : value.total();
    }

    private static double soulbound(@Nullable CategoryValue value) {
        return value == null ? 0 : value.soulboundTotal();
    }

    /** Per identity, the run's items summed (identical stacks share an identity). */
    private static Map<String, Agg> aggregate(NetworthResult result) {
        final Map<String, Agg> out = new LinkedHashMap<>();
        for (final CategoryValue category : result.categories().values()) {
            for (final ItemValue item : category.items()) {
                if (item.identity() == null) {
                    continue;
                }
                out.merge(item.identity(), Agg.of(item), Agg::plus);
            }
        }
        return out;
    }

    /** A hash of a container's content; stable across game starts. */
    static @NotNull String contentHash(@NotNull ContainerSnapshot container) {
        final StringBuilder text = new StringBuilder();
        for (final ItemSnapshot item : container.items()) {
            text.append(item.itemId()).append('\u0001').append(item.count()).append('\u0001')
                    .append(Objects.requireNonNullElse(item.uuid(), "")).append('\u0001').append(item.data())
                    .append('\u0002');
        }
        return NetworthIdentity.sha256Hex(text.toString(), 16);
    }

    private record Agg(long count, double price, double portion, boolean soulbound, boolean cosmetic, boolean unpriced,
                       @Nullable Integer level) {

        static final Agg EMPTY = new Agg(0, 0, 0, false, false, false, null);

        static Agg of(ItemValue value) {
            return new Agg(value.count(), finite(value.price()), finite(value.soulboundPortion()), value.soulbound(),
                    value.cosmetic(), value.unpriced(), value.petLevel());
        }

        Agg plus(Agg other) {
            return new Agg(count + other.count, price + other.price, portion + other.portion,
                    soulbound || other.soulbound, cosmetic || other.cosmetic, unpriced && other.unpriced,
                    level != null ? level : other.level);
        }

        private static double finite(double value) {
            return Double.isFinite(value) ? value : 0;
        }
    }
}
