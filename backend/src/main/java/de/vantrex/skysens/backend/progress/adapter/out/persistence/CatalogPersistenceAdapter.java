package de.vantrex.skysens.backend.progress.adapter.out.persistence;

import de.vantrex.skysens.backend.progress.application.port.out.CatalogStore;
import de.vantrex.skysens.backend.progress.domain.Catalogs;
import de.vantrex.skysens.backend.progress.domain.StoredCatalogs;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The {@code catalogs} row of {@code hypixel_resource_cache}: read through JPA, the upsert as native SQL. */
@Repository
class CatalogPersistenceAdapter implements CatalogStore {

    static final String NAME = "catalogs";

    private final ResourceCacheJpaRepository rows;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    CatalogPersistenceAdapter(ResourceCacheJpaRepository rows, JdbcClient jdbc, JsonMapper json) {
        this.rows = rows;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<StoredCatalogs> load() {
        return rows.findById(NAME).flatMap(row -> {
            try {
                CatalogsJson stored = json.readValue(row.data(), CatalogsJson.class);
                if (stored == null || stored.v() != CatalogsJson.VERSION || stored.catalogs() == null) {
                    return Optional.empty();
                }
                return Optional.of(new StoredCatalogs(stored.catalogs(), row.fetchedAt()));
            } catch (JacksonException e) {
                return Optional.empty();
            }
        });
    }

    @Override
    public void save(Catalogs catalogs, Instant fetchedAt) {
        jdbc.sql("INSERT INTO hypixel_resource_cache (name, fetched_at, data) VALUES (:name, :at, CAST(:data AS jsonb)) "
                        + "ON CONFLICT (name) DO UPDATE SET fetched_at = EXCLUDED.fetched_at, data = EXCLUDED.data")
                .param("name", NAME)
                .param("at", OffsetDateTime.ofInstant(fetchedAt, ZoneOffset.UTC))
                .param("data", json.writeValueAsString(new CatalogsJson(CatalogsJson.VERSION, catalogs)))
                .update();
    }
}
