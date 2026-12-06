package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import de.vantrex.skysens.backend.event.domain.ProfileFilter;
import de.vantrex.skysens.backend.networth.application.port.out.NetworthItemStore;
import de.vantrex.skysens.backend.networth.domain.ItemChange;
import de.vantrex.skysens.backend.networth.domain.ItemFilter;
import de.vantrex.skysens.backend.networth.domain.StoredItem;
import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code networth_item} table. The projection's writes are native: the upsert because JPA has no atomic
 * insert-or-update, and all of them because they run under a savepoint in the ingest's transaction, where managed
 * entities would not be rolled back with it. Pages, counts and deletes are JPQL.
 */
@Repository
class NetworthItemPersistenceAdapter implements NetworthItemStore {

    private final NetworthItemJpaRepository rows;
    private final EntityManager em;
    private final JdbcClient jdbc;

    NetworthItemPersistenceAdapter(NetworthItemJpaRepository rows, EntityManager em, JdbcClient jdbc) {
        this.rows = rows;
        this.em = em;
        this.jdbc = jdbc;
    }

    @Override
    public void upsert(UUID player, UUID profile, ItemChange change, Instant at) {
        Map<String, Object> params = new HashMap<>();
        params.put("player", player);
        params.put("profile", profile);
        params.put("identity", change.identity());
        params.put("item_id", change.itemId());
        params.put("name", change.name());
        params.put("container", change.container());
        params.put("count", change.count());
        params.put("value_bo", change.valueBo());
        params.put("value_ib", change.valueIb());
        params.put("value_nc_bo", change.ncBo());
        params.put("value_nc_ib", change.ncIb());
        params.put("soulbound_bo", change.soulboundBo());
        params.put("soulbound_ib", change.soulboundIb());
        params.put("soulbound", change.soulbound());
        params.put("cosmetic", change.cosmetic());
        params.put("unpriced", change.unpriced());
        params.put("level", change.level());
        params.put("last_seq", change.reading());
        params.put("updated_at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC));
        jdbc.sql("INSERT INTO networth_item (player_uuid, profile_id, identity, item_id, name, container, count, "
                        + "value_bo, value_ib, value_nc_bo, value_nc_ib, soulbound_bo, soulbound_ib, soulbound, cosmetic, "
                        + "unpriced, level, last_seq, updated_at) VALUES (:player, :profile, :identity, :item_id, :name, "
                        + ":container, :count, :value_bo, :value_ib, :value_nc_bo, :value_nc_ib, :soulbound_bo, "
                        + ":soulbound_ib, :soulbound, :cosmetic, :unpriced, :level, :last_seq, :updated_at) "
                        + "ON CONFLICT (player_uuid, profile_id, identity) DO UPDATE SET item_id = EXCLUDED.item_id, "
                        + "name = EXCLUDED.name, container = EXCLUDED.container, count = EXCLUDED.count, "
                        + "value_bo = EXCLUDED.value_bo, value_ib = EXCLUDED.value_ib, "
                        + "value_nc_bo = EXCLUDED.value_nc_bo, value_nc_ib = EXCLUDED.value_nc_ib, "
                        + "soulbound_bo = EXCLUDED.soulbound_bo, soulbound_ib = EXCLUDED.soulbound_ib, "
                        + "soulbound = EXCLUDED.soulbound, cosmetic = EXCLUDED.cosmetic, unpriced = EXCLUDED.unpriced, "
                        + "level = EXCLUDED.level, last_seq = EXCLUDED.last_seq, updated_at = EXCLUDED.updated_at")
                .params(params)
                .update();
    }

    @Override
    public void remove(UUID player, UUID profile, String identity) {
        jdbc.sql("DELETE FROM networth_item WHERE player_uuid = :player AND profile_id = :profile "
                        + "AND identity = :identity")
                .param("player", player)
                .param("profile", profile)
                .param("identity", identity)
                .update();
    }

    @Override
    public int retainReading(UUID player, UUID profile, long seq) {
        return jdbc.sql("DELETE FROM networth_item WHERE player_uuid = :player AND profile_id = :profile "
                        + "AND last_seq <> :seq")
                .param("player", player)
                .param("profile", profile)
                .param("seq", seq)
                .update();
    }

    @Override
    public List<StoredItem> page(List<UUID> owners, UUID profile, ItemFilter filter, int limit, int offset) {
        Map<String, Object> params = new HashMap<>();
        String where = where(owners, profile, filter, false, params);
        TypedQuery<NetworthItemEntity> query = em.createQuery("SELECT i FROM NetworthItemEntity i WHERE " + where
                        + " ORDER BY " + sortValue(filter) + " DESC, i.id.identity, i.id.playerUuid",
                        NetworthItemEntity.class)
                .setFirstResult(offset)
                .setMaxResults(limit);
        params.forEach(query::setParameter);
        return query.getResultList().stream().map(NetworthItemPersistenceAdapter::item).toList();
    }

    @Override
    public long count(List<UUID> owners, UUID profile, ItemFilter filter) {
        Map<String, Object> params = new HashMap<>();
        String where = where(owners, profile, filter, false, params);
        TypedQuery<Long> query = em.createQuery("SELECT COUNT(i) FROM NetworthItemEntity i WHERE " + where,
                Long.class);
        params.forEach(query::setParameter);
        return query.getSingleResult();
    }

    @Override
    public List<StoredItem> unpriced(List<UUID> owners, UUID profile, ItemFilter filter, int limit) {
        Map<String, Object> params = new HashMap<>();
        String where = where(owners, profile, new ItemFilter(filter.mode(), false, false, filter.container()), true,
                params);
        TypedQuery<NetworthItemEntity> query = em.createQuery("SELECT i FROM NetworthItemEntity i WHERE " + where
                        + " ORDER BY i.name, i.id.identity, i.id.playerUuid", NetworthItemEntity.class)
                .setMaxResults(limit);
        params.forEach(query::setParameter);
        return query.getResultList().stream().map(NetworthItemPersistenceAdapter::item).toList();
    }

    @Override
    public void delete(UUID player, ProfileFilter filter) {
        switch (filter) {
            case ProfileFilter.Any any -> rows.deleteByPlayer(player);
            case ProfileFilter.Id id -> rows.deleteByPlayerAndProfile(player, id.profileId());
            case ProfileFilter.Unknown unknown -> {
            }
        }
    }

    /**
     * The owner filter (owners resolved by query's {@code ResolveScopeUseCase}, the only access decision), the profile,
     * priced or unpriced items, the container and, with {@code noSoulbound}, no soulbound items.
     */
    private static String where(List<UUID> owners, UUID profile, ItemFilter filter, boolean unpriced,
            Map<String, Object> params) {
        StringBuilder where = new StringBuilder("i.id.playerUuid IN :owners AND i.id.profileId = :profile "
                + "AND i.unpriced = :unpriced");
        params.put("owners", owners);
        params.put("profile", profile);
        params.put("unpriced", unpriced);
        if (filter.container() != null) {
            where.append(" AND i.container = :container");
            params.put("container", filter.container());
        }
        if (filter.noSoulbound()) {
            where.append(" AND i.soulbound = false");
        }
        return where.toString();
    }

    /**
     * The sort value, chosen from fixed expressions only. With {@code noSoulbound} the soulbound portion is
     * subtracted; in the non-cosmetic run it is scaled by non-cosmetic / value (see {@link ItemFilter}).
     */
    static String sortValue(ItemFilter filter) {
        boolean bo = filter.mode() == NetworthPriceMode.BO;
        String value = bo ? "i.valueBo" : "i.valueIb";
        String nonCosmetic = bo ? "i.valueNcBo" : "i.valueNcIb";
        String soulbound = bo ? "i.soulboundBo" : "i.soulboundIb";
        if (!filter.noSoulbound()) {
            return filter.nonCosmetic() ? nonCosmetic : value;
        }
        if (!filter.nonCosmetic()) {
            return "(" + value + " - " + soulbound + ")";
        }
        return "(" + nonCosmetic + " - CASE WHEN " + value + " > 0 THEN " + soulbound + " * " + nonCosmetic + " / "
                + value + " ELSE 0.0 END)";
    }

    private static StoredItem item(NetworthItemEntity e) {
        return new StoredItem(e.id().playerUuid(), e.id().identity(), e.itemId(), e.name(), e.container(), e.count(),
                e.valueBo(), e.valueIb(), e.valueNcBo(), e.valueNcIb(), e.soulboundBo(), e.soulboundIb(),
                e.soulbound(), e.cosmetic(), e.unpriced(), e.level());
    }
}
