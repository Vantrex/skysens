package de.vantrex.skysens.backend.prices.adapter.out.persistence;

import de.vantrex.skysens.backend.prices.application.port.out.PriceFeedStore;
import de.vantrex.skysens.backend.prices.domain.PriceFeed;
import de.vantrex.skysens.backend.prices.domain.PriceFeedName;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code price_feed}: read through JPA, the upsert as native SQL. */
@Repository
class PriceFeedPersistenceAdapter implements PriceFeedStore {

    private final PriceFeedJpaRepository rows;
    private final JdbcClient jdbc;

    PriceFeedPersistenceAdapter(PriceFeedJpaRepository rows, JdbcClient jdbc) {
        this.rows = rows;
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PriceFeed> load(PriceFeedName name) {
        return rows.findById(name.key())
                .filter(row -> row.data() != null && row.data().length > 0 && row.etag() != null)
                .map(row -> new PriceFeed(name, row.fetchedAt(), row.etag(), row.data()));
    }

    @Override
    public void save(PriceFeed feed) {
        jdbc.sql("INSERT INTO price_feed (name, fetched_at, etag, data) VALUES (:name, :at, :etag, :data) "
                        + "ON CONFLICT (name) DO UPDATE SET fetched_at = EXCLUDED.fetched_at, etag = EXCLUDED.etag, "
                        + "data = EXCLUDED.data")
                .param("name", feed.name().key())
                .param("at", OffsetDateTime.ofInstant(feed.fetchedAt(), ZoneOffset.UTC))
                .param("etag", feed.etag())
                .param("data", feed.gzip())
                .update();
    }
}
