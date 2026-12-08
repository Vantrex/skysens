package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventKind;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.bi.event.NetworthItemOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Decides what one reading sends (design T074 3.2/3.3, matched to the backend projection T079): category SNAPSHOTs by
 * the 0.5 % / 100k / 6 h rule, {@code networth.container} on a change or hourly, {@code networth.item} changes against
 * the sent set, and the closing {@code networth.reading} marker. Pure: takes the last sent state and the reading,
 * returns the events and the state after them. Unit tested.
 * <ul>
 *     <li><b>Full list</b> (every item as {@code ADD}, marker {@code full=true}, no {@code base}): when nothing was sent
 *     yet, after a gap in the upload queue ({@code gapAt} after the last full list), for another backend origin, and
 *     every {@link EventLimits#NETWORTH_FULL_LIST_DAYS} days. The backend then deletes every row whose
 *     {@code last_seq} is not the marker's seq, so all items of a full list carry its seq.</li>
 *     <li><b>Changes</b>: {@code ADD}/{@code REMOVE} by identity, {@code UPDATE} when count, container, name, flags or
 *     pet level changed, or a value moved by at least 5 % and 10k coins. The marker's {@code base} is the previous
 *     marker's seq, which the backend checks against the last seq it applied.</li>
 *     <li>Every reading that sends anything ends with a marker (also with 0 item changes), so the backend's chain and
 *     {@code last_reading_at} follow every reading. A reading that sends nothing keeps the seq.</li>
 *     <li>No item list at all (and no full list) while the store has no containers yet: an empty full list would empty
 *     the backend's item set.</li>
 *     <li>Category totals: all 4 types together when any of the category's 8 numbers moved by 0.5 % or 100k coins, or
 *     after 6 hours (the backend takes the newest per type, so they must not drift apart). Purse and banks only send
 *     {@code networth.value}. A category that is gone is recorded once as 0. With a full list every category and
 *     container is sent too (a new backend or a queue gap may lack them).</li>
 * </ul>
 */
public final class NetworthDiff {

    static final long FULL_LIST_MS = EventLimits.NETWORTH_FULL_LIST_DAYS * 24L * 60 * 60 * 1000;
    static final long CATEGORY_INTERVAL_MS = EventLimits.NETWORTH_RECORD_INTERVAL_HOURS * 60L * 60 * 1000;
    /** A container read again without a change is sent at most this often ("last seen"). */
    static final long CONTAINER_INTERVAL_MS = 60L * 60 * 1000;
    /** Width of the backend's {@code networth_item.container} column. */
    static final int MAX_CONTAINER_LENGTH = 64;

    private NetworthDiff() {
    }

    /**
     * One event without its envelope (id, time, session, profile are added when it is queued).
     *
     * @param attributes in insertion order, values already formatted
     */
    public record Draft(@NotNull String type, @NotNull EventKind kind, @Nullable String key, @Nullable Double amount,
                        @Nullable Double coins, @NotNull Map<String, String> attributes) {
    }

    /**
     * The outcome of a reading.
     *
     * @param events  what to queue, in order: categories, containers, items, marker
     * @param next    the sent state once they are queued
     * @param full    whether the item list is a full list
     * @param changes how many {@code networth.item} events
     */
    public record Plan(@NotNull List<Draft> events, @NotNull SentState next, boolean full, int changes) {
    }

    /**
     * @param previous         the last sent state
     * @param reading          the current reading
     * @param hasItemContainers whether the store has any container (else no item list is sent)
     * @param now              reading time, epoch millis
     * @param origin           the backend origin the events will go to
     * @param gapAt            the last time queue segments were dropped (0 if never)
     */
    public static @NotNull Plan plan(@NotNull SentState previous, @NotNull NetworthReading reading,
                                     boolean hasItemContainers, long now, @NotNull String origin, long gapAt) {
        final List<Draft> itemEvents = new ArrayList<>();
        final Map<String, NetworthReading.ItemState> nextItems = new LinkedHashMap<>(previous.items());
        final boolean full = hasItemContainers && needsFull(previous, now, origin, gapAt);
        final long newSeq = nextSeq(previous, now);
        if (full) {
            nextItems.clear();
            for (final NetworthReading.ItemState item : reading.items().values()) {
                itemEvents.add(item(NetworthItemOps.ADD, item, newSeq));
                nextItems.put(item.uid(), item);
            }
        } else if (hasItemContainers) {
            for (final NetworthReading.ItemState item : reading.items().values()) {
                final NetworthReading.ItemState sent = previous.items().get(item.uid());
                if (sent == null) {
                    itemEvents.add(item(NetworthItemOps.ADD, item, newSeq));
                    nextItems.put(item.uid(), item);
                } else if (changed(sent, item)) {
                    itemEvents.add(item(NetworthItemOps.UPDATE, item, newSeq));
                    nextItems.put(item.uid(), item);
                }
            }
            for (final NetworthReading.ItemState sent : previous.items().values()) {
                if (!reading.items().containsKey(sent.uid())) {
                    itemEvents.add(remove(sent, newSeq));
                    nextItems.remove(sent.uid());
                }
            }
        }
        final int changes = itemEvents.size();

        // categories and containers: all of them with a full list (a new backend, or a queue gap, may lack them)
        final Map<String, SentState.SentCategory> nextCategories = new LinkedHashMap<>(previous.categories());
        final List<NetworthReading.CategoryState> dueCategories = new ArrayList<>();
        final Set<String> categories = new LinkedHashSet<>(reading.categories().keySet());
        categories.addAll(previous.categories().keySet());
        for (final String category : categories) {
            final NetworthReading.CategoryState current = reading.categories().get(category);
            final NetworthReading.CategoryState values = current != null ? current
                    : NetworthReading.CategoryState.zero(category);
            if (!full && !categoryDue(previous.categories().get(category), values, now)) {
                continue;
            }
            dueCategories.add(values);
            if (current != null) {
                nextCategories.put(category, new SentState.SentCategory(values, now));
            } else {
                nextCategories.remove(category); // recorded once as 0
            }
        }
        final Map<String, SentState.SentContainer> nextContainers = new LinkedHashMap<>(previous.containers());
        final List<Draft> containerEvents = new ArrayList<>();
        for (final NetworthReading.ContainerState container : reading.containers()) {
            if (container.key().length() > EventLimits.MAX_KEY_LENGTH
                    || !full && !containerDue(previous.containers().get(container.key()), container, now)) {
                continue;
            }
            containerEvents.add(container(container));
            nextContainers.put(container.key(), new SentState.SentContainer(container.hash(), container.readAt(), now));
        }

        // every reading that sends anything ends with a marker, once there is a baseline (a full list makes one)
        final boolean marker = hasItemContainers && (full || changes > 0 || !dueCategories.isEmpty()
                || !containerEvents.isEmpty());
        final Long readingSeq = marker ? newSeq : null;
        final List<Draft> events = new ArrayList<>();
        for (final NetworthReading.CategoryState values : dueCategories) {
            events.addAll(category(values, readingSeq));
        }
        events.addAll(containerEvents);
        events.addAll(itemEvents);
        long seq = previous.seq();
        long lastFullAt = previous.lastFullAt();
        String sentOrigin = previous.origin();
        if (marker) {
            events.add(marker(reading, newSeq, full ? null : previous.seq(), changes));
            seq = newSeq;
            sentOrigin = origin;
            if (full) {
                // queued after the gap was noticed, so it covers it even if the reading was taken before
                lastFullAt = Math.max(now, gapAt);
            }
        }
        final SentState next = new SentState(SentState.VERSION, sentOrigin, seq, lastFullAt, nextItems,
                nextCategories, nextContainers);
        return new Plan(events, next, full, changes);
    }

    // ------------------------------------------------------------------ rules

    /**
     * The seq of the next marker: +1, or, without a local baseline (first reading, damaged or deleted sent file), the
     * reading time in epoch seconds. A seq that started again at 1 could match rows the backend still has from an
     * older reading 1, which a full list would then keep.
     */
    static long nextSeq(@NotNull SentState previous, long now) {
        return previous.seq() > 0 ? previous.seq() + 1 : Math.max(1, now / 1000);
    }

    static boolean needsFull(@NotNull SentState previous, long now, @NotNull String origin, long gapAt) {
        return previous.seq() <= 0 || previous.lastFullAt() <= 0
                || !previous.origin().equals(origin)
                || gapAt > previous.lastFullAt()
                || now - previous.lastFullAt() >= FULL_LIST_MS;
    }

    /** UPDATE: anything but the values changed, or a value moved by at least 5 % and 10k coins. */
    static boolean changed(@NotNull NetworthReading.ItemState sent, @NotNull NetworthReading.ItemState now) {
        return sent.count() != now.count() || !sent.container().equals(now.container()) || !sent.key().equals(now.key())
                || !sent.name().equals(now.name()) || sent.sb() != now.sb() || sent.cos() != now.cos()
                || sent.unpriced() != now.unpriced() || !Objects.equals(sent.lvl(), now.lvl())
                || moved(sent.bo(), now.bo()) || moved(sent.ib(), now.ib()) || moved(sent.nc(), now.nc())
                || moved(sent.ncib(), now.ncib()) || moved(sent.sbv(), now.sbv()) || moved(sent.sbib(), now.sbib());
    }

    private static boolean moved(double sent, double now) {
        final double delta = Math.abs(now - sent);
        return delta >= EventLimits.NETWORTH_ITEM_UPDATE_MIN_COINS
                && delta >= EventLimits.NETWORTH_ITEM_UPDATE_FRACTION * Math.abs(sent);
    }

    static boolean categoryDue(@Nullable SentState.SentCategory sent, @NotNull NetworthReading.CategoryState now,
                               long time) {
        if (sent == null) {
            return true;
        }
        if (time - sent.at() >= CATEGORY_INTERVAL_MS) {
            return true;
        }
        final double[] before = sent.values().values();
        final double[] after = now.values();
        for (int i = 0; i < before.length; i++) {
            final double delta = Math.abs(after[i] - before[i]);
            if (delta >= EventLimits.NETWORTH_MIN_CHANGE_COINS) {
                return true;
            }
            if (delta > 0 && delta >= EventLimits.NETWORTH_MIN_CHANGE_FRACTION * Math.abs(before[i])) {
                return true;
            }
        }
        return false;
    }

    static boolean containerDue(@Nullable SentState.SentContainer sent, @NotNull NetworthReading.ContainerState now,
                                long time) {
        if (sent == null || !Objects.equals(sent.hash(), now.hash())) {
            return true;
        }
        return now.readAt() != sent.readAt() && time - sent.at() >= CONTAINER_INTERVAL_MS;
    }

    // ------------------------------------------------------------------ events

    private static List<Draft> category(NetworthReading.CategoryState values, @Nullable Long readingSeq) {
        final Map<String, String> attributes = new LinkedHashMap<>();
        final boolean coins = NetworthCategories.COIN_CATEGORIES.contains(values.category());
        if (!coins) {
            attributes.put(AttributeKeys.NW_ITEMS, Long.toString(values.items()));
            attributes.put(AttributeKeys.UNPRICED, Long.toString(values.unpriced()));
        }
        if (values.lastSeen() > 0) {
            attributes.put(AttributeKeys.NW_LAST_SEEN, Long.toString(values.lastSeen()));
        }
        if (readingSeq != null) {
            attributes.put(AttributeKeys.NW_READING, Long.toString(readingSeq));
        }
        final List<Draft> out = new ArrayList<>(4);
        out.add(snapshot(EventTypes.NETWORTH_VALUE, values.category(), values.valueBo(), values.valueIb(), attributes));
        if (!coins) {
            out.add(snapshot(EventTypes.NETWORTH_VALUE_NONCOSMETIC, values.category(), values.ncBo(), values.ncIb(),
                    Map.of()));
            out.add(snapshot(EventTypes.NETWORTH_SOULBOUND, values.category(), values.sbBo(), values.sbIb(), Map.of()));
            out.add(snapshot(EventTypes.NETWORTH_SOULBOUND_NONCOSMETIC, values.category(), values.ncSbBo(),
                    values.ncSbIb(), Map.of()));
        }
        return out;
    }

    private static Draft snapshot(String type, String key, double bo, double ib, Map<String, String> attributes) {
        return new Draft(type, EventKind.SNAPSHOT, key, round(bo), round(ib), attributes);
    }

    private static Draft container(NetworthReading.ContainerState container) {
        final Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(AttributeKeys.NW_READ_AT, Long.toString(container.readAt()));
        attributes.put(AttributeKeys.NW_SOURCE, container.source());
        return new Draft(EventTypes.NETWORTH_CONTAINER, EventKind.SNAPSHOT, container.key(), (double) container.items(),
                round(container.bo()), attributes);
    }

    private static Draft item(String op, NetworthReading.ItemState item, long seq) {
        final Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(AttributeKeys.NW_OP, op);
        attributes.put(AttributeKeys.NW_UID, item.uid());
        attributes.put(AttributeKeys.NW_CONTAINER, cut(item.container(), MAX_CONTAINER_LENGTH));
        if (!item.name().isEmpty()) {
            attributes.put(AttributeKeys.NW_NAME, cut(item.name(), EventLimits.MAX_ATTRIBUTE_VALUE_LENGTH));
        }
        attributes.put(AttributeKeys.NW_INSTA_BUY, number(item.ib()));
        // always sent: a missing nc means "same as the value" to the backend, but a cosmetic item's is 0
        attributes.put(AttributeKeys.NW_NON_COSMETIC, number(item.nc()));
        attributes.put(AttributeKeys.NW_NON_COSMETIC_INSTA_BUY, number(item.ncib()));
        if (item.sb()) {
            attributes.put(AttributeKeys.NW_SOULBOUND, "true");
        }
        if (round(item.sbv()) > 0) {
            attributes.put(AttributeKeys.NW_SOULBOUND_VALUE, number(item.sbv()));
        }
        if (round(item.sbib()) > 0) {
            attributes.put(AttributeKeys.NW_SOULBOUND_INSTA_BUY, number(item.sbib()));
        }
        if (item.cos()) {
            attributes.put(AttributeKeys.NW_COSMETIC, "true");
        }
        if (item.unpriced()) {
            attributes.put(AttributeKeys.UNPRICED, "true");
        }
        if (item.lvl() != null && item.lvl() >= 0) {
            attributes.put(AttributeKeys.NW_LEVEL, Integer.toString(item.lvl()));
        }
        attributes.put(AttributeKeys.NW_READING, Long.toString(seq));
        return new Draft(EventTypes.NETWORTH_ITEM, EventKind.MARK, cut(item.key(), EventLimits.MAX_KEY_LENGTH),
                (double) item.count(), round(item.bo()), attributes);
    }

    private static Draft remove(NetworthReading.ItemState sent, long seq) {
        final Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(AttributeKeys.NW_OP, NetworthItemOps.REMOVE);
        attributes.put(AttributeKeys.NW_UID, sent.uid());
        attributes.put(AttributeKeys.NW_CONTAINER, cut(sent.container(), MAX_CONTAINER_LENGTH));
        attributes.put(AttributeKeys.NW_READING, Long.toString(seq));
        return new Draft(EventTypes.NETWORTH_ITEM, EventKind.MARK, cut(sent.key(), EventLimits.MAX_KEY_LENGTH), 0.0,
                0.0, attributes);
    }

    private static Draft marker(NetworthReading reading, long seq, @Nullable Long base, int changes) {
        final Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(AttributeKeys.NW_SEQ, Long.toString(seq));
        if (base != null) {
            attributes.put(AttributeKeys.NW_BASE, Long.toString(base));
        } else {
            attributes.put(AttributeKeys.NW_FULL, "true");
        }
        attributes.put(AttributeKeys.NW_ITEMS, Long.toString(reading.items().size()));
        attributes.put(AttributeKeys.NW_CHANGES, Long.toString(changes));
        attributes.put(AttributeKeys.UNPRICED, Long.toString(reading.unpriced()));
        return new Draft(EventTypes.NETWORTH_READING, EventKind.MARK, null, round(reading.totalBo()),
                round(reading.totalIb()), attributes);
    }

    // ------------------------------------------------------------------ formatting

    /** Coins to 2 decimals, never NaN or infinite (the validator rejects those). */
    static double round(double value) {
        if (!Double.isFinite(value)) {
            return 0;
        }
        return Math.round(value * 100.0) / 100.0;
    }

    /** An attribute number: plain decimal (no exponent), at most 2 decimals. */
    static @NotNull String number(double value) {
        return BigDecimal.valueOf(round(value)).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
