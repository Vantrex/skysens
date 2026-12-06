package de.vantrex.skysens.backend.networth.application.service;

import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.application.port.in.NetworthQueryUseCase;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthItemStore;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthSyncStore;
import de.vantrex.skysens.backend.networth.domain.ItemFilter;
import de.vantrex.skysens.backend.networth.domain.NetworthLedger;
import de.vantrex.skysens.backend.networth.domain.NetworthLedger.CategoryTotal;
import de.vantrex.skysens.backend.networth.domain.Reading;
import de.vantrex.skysens.backend.networth.domain.StoredItem;
import de.vantrex.skysens.backend.networth.domain.SyncState;
import de.vantrex.skysens.backend.player.application.port.in.PlayerNamesQuery;
import de.vantrex.skysens.backend.query.application.port.in.ResolveScopeUseCase;
import de.vantrex.skysens.backend.query.application.port.in.ScopeRequest;
import de.vantrex.skysens.backend.query.application.port.in.SnapshotReadingsQuery;
import de.vantrex.skysens.backend.query.domain.EventScope;
import de.vantrex.skysens.backend.query.domain.MemberSelector;
import de.vantrex.skysens.backend.query.domain.SnapshotReading;
import de.vantrex.skysens.backend.query.domain.TimeBuckets;
import de.vantrex.skysens.shared.bi.api.NetworthCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthContainerDto;
import de.vantrex.skysens.shared.bi.api.NetworthItemDto;
import de.vantrex.skysens.shared.bi.api.NetworthItemsResponse;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesPoint;
import de.vantrex.skysens.shared.bi.api.NetworthSeriesResponse;
import de.vantrex.skysens.shared.bi.api.NetworthSyncState;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SeriesBucket;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The networth read endpoints. {@code member} goes through query's {@link ResolveScopeUseCase}, the only access
 * decision (same 403 rules and co-op grants as the stats endpoints); its owners filter every read. Category totals
 * come from the {@code event} table through query's {@link SnapshotReadingsQuery}, the item set from
 * {@code networth_item}. The combination rules (coin categories, co-op bank once) are {@link NetworthLedger}'s.
 */
@Service
@Transactional(readOnly = true)
public class NetworthQueryService implements NetworthQueryUseCase {

    /** Most entries of the separate unpriced list of {@code GET /networth/items}. */
    static final int MAX_UNPRICED = 100;

    private static final String CATEGORY_TYPES = String.join(",", NetworthLedger.CATEGORY_TYPES);
    private static final String LATEST_TYPES = CATEGORY_TYPES + "," + EventTypes.NETWORTH_CONTAINER;

    private final ResolveScopeUseCase scopes;
    private final SnapshotReadingsQuery readings;
    private final NetworthItemStore items;
    private final NetworthSyncStore sync;
    private final PlayerNamesQuery names;

    NetworthQueryService(ResolveScopeUseCase scopes, SnapshotReadingsQuery readings, NetworthItemStore items,
            NetworthSyncStore sync, PlayerNamesQuery names) {
        this.scopes = scopes;
        this.readings = readings;
        this.items = items;
        this.sync = sync;
        this.names = names;
    }

    @Override
    public NetworthLatestResponse latest(AuthenticatedPlayer caller, UUID profile, MemberSelector member, Instant to) {
        EventScope scope = scopes.scope(caller,
                new ScopeRequest(new ProfileFilter.Id(profile), null, to, LATEST_TYPES, member, null));
        List<UUID> owners = scope.owners();
        boolean coop = member instanceof MemberSelector.All;
        NetworthLedger ledger = new NetworthLedger();
        readings.newest(scope).forEach(r -> ledger.add(reading(r)));

        List<CategoryTotal> categories = coop ? ledger.combined(owners) : ledger.categories(owners.getFirst());
        List<NetworthContainerDto> containers = new ArrayList<>();
        for (UUID owner : owners) {
            ledger.containers(owner).forEach(c -> containers.add(new NetworthContainerDto(c.container(), c.items(),
                    c.value(), c.lastSeen(), c.source(), coop ? owner.toString() : null)));
        }

        Instant outOfSyncSince = null;
        for (SyncState state : sync.find(owners, profile).values()) {
            if (state.outOfSync() && (outOfSyncSince == null || state.outOfSyncSince().isBefore(outOfSyncSince))) {
                outOfSyncSince = state.outOfSyncSince();
            }
        }

        List<NetworthMemberDto> members = null;
        if (coop) {
            Map<UUID, String> known = names.names(owners);
            members = owners.stream()
                    .map(owner -> new NetworthMemberDto(owner.toString(), known.get(owner),
                            NetworthLedger.sum(ledger.categories(owner))))
                    .toList();
        }
        return new NetworthLatestResponse(profile.toString(), memberName(caller, member),
                categories.stream().map(NetworthQueryService::latestDto).toList(), containers,
                NetworthLedger.sum(categories),
                outOfSyncSince == null ? NetworthSyncState.IN_SYNC : NetworthSyncState.OUT_OF_SYNC,
                outOfSyncSince == null ? null : outOfSyncSince.toEpochMilli(), members,
                coop ? owners.size() : null, null);
    }

    /**
     * Points only for buckets with a reading (plus the bucket of {@code from} with the state carried in from before
     * it); each point holds the full state at the end of its bucket, so between points the value stays as it was.
     */
    @Override
    public NetworthSeriesResponse series(AuthenticatedPlayer caller, UUID profile, MemberSelector member,
            Instant from, Instant to, SeriesBucket bucket, ZoneId zone) {
        EventScope scope = scopes.scope(caller,
                new ScopeRequest(new ProfileFilter.Id(profile), from, to, CATEGORY_TYPES, member, null));
        List<UUID> owners = scope.owners();
        boolean coop = member instanceof MemberSelector.All;
        NetworthLedger ledger = new NetworthLedger();
        TreeMap<Long, NetworthSeriesPoint> points = new TreeMap<>();
        if (from != null) {
            EventScope before = new EventScope(owners, scope.profile(), null, from, scope.types());
            readings.newest(before).forEach(r -> ledger.add(reading(r)));
            if (!ledger.hasNoCategories()) {
                long start = TimeBuckets.bucketStart(from, bucket, zone);
                points.put(start, point(start, ledger, owners, coop));
            }
        }
        TreeMap<Long, List<Reading>> buckets = new TreeMap<>();
        for (SnapshotReading r : readings.newestPerSlice(scope)) {
            buckets.computeIfAbsent(TimeBuckets.bucketStart(r.at(), bucket, zone), b -> new ArrayList<>())
                    .add(reading(r));
        }
        buckets.forEach((start, inBucket) -> {
            inBucket.forEach(ledger::add);
            points.put(start, point(start, ledger, owners, coop));
        });
        return new NetworthSeriesResponse(profile.toString(), memberName(caller, member), bucket.name(),
                List.copyOf(points.values()), zone.getId());
    }

    @Override
    public NetworthItemsResponse items(AuthenticatedPlayer caller, UUID profile, MemberSelector member,
            ItemFilter filter, int limit, int offset) {
        EventScope scope = scopes.scope(caller,
                new ScopeRequest(new ProfileFilter.Id(profile), null, null, null, member, null));
        List<UUID> owners = scope.owners();
        boolean coop = member instanceof MemberSelector.All;
        return new NetworthItemsResponse(
                items.page(owners, profile, filter, limit, offset).stream().map(i -> itemDto(i, coop)).toList(),
                items.count(owners, profile, filter),
                items.unpriced(owners, profile, filter, MAX_UNPRICED).stream().map(i -> itemDto(i, coop)).toList());
    }

    private static NetworthSeriesPoint point(long start, NetworthLedger ledger, List<UUID> owners, boolean coop) {
        List<CategoryTotal> totals = coop ? ledger.combined(owners) : ledger.categories(owners.getFirst());
        // Readings inside a range are read without attributes, so the series carries only the values and readAt.
        return new NetworthSeriesPoint(start, totals.stream()
                .map(t -> new NetworthCategoryDto(t.category(), t.values(), null, null, t.readAt().toEpochMilli(),
                        null))
                .toList());
    }

    private static NetworthCategoryDto latestDto(CategoryTotal total) {
        return new NetworthCategoryDto(total.category(), total.values(), total.items(), total.unpriced(),
                total.readAt().toEpochMilli(), total.lastSeen());
    }

    private static NetworthItemDto itemDto(StoredItem item, boolean coop) {
        return new NetworthItemDto(item.identity(), item.itemId(), item.name(), item.container(), item.count(),
                item.valueBo(), item.valueIb(), item.ncBo(), item.ncIb(), item.soulboundBo(), item.soulboundIb(),
                item.soulbound(), item.cosmetic(), item.unpriced(), item.level(), coop ? item.owner().toString() : null);
    }

    private static Reading reading(SnapshotReading r) {
        return new Reading(r.member(), r.type(), r.key(), r.at(), r.eventId(), r.amount(), r.coins(), r.attributes());
    }

    /** The {@code member} of the response: {@code ALL}, or the UUID of the player shown. */
    private static String memberName(AuthenticatedPlayer caller, MemberSelector member) {
        return switch (member) {
            case MemberSelector.All all -> QueryParams.MEMBER_ALL;
            case MemberSelector.Caller c -> caller.uuid().toString();
            case MemberSelector.Player p -> p.uuid().toString();
        };
    }
}
