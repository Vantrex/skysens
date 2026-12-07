package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.networth.application.port.out.Savepoints;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The savepoints the networth projection runs under, inside the JPA transaction manager's transaction (Spring's
 * NESTED propagation is not available with Hibernate): a failed statement rolls back to the savepoint and the
 * transaction stays usable, as the ingest needs on PostgreSQL.
 */
class JdbcSavepointsTest extends BiApiTestSupport {

    @Autowired
    Savepoints savepoints;
    @Autowired
    PlatformTransactionManager transactions;
    @Autowired
    JdbcClient jdbc;

    private final UUID profile = UUID.randomUUID();

    private void insertSync() {
        jdbc.sql("INSERT INTO networth_sync (player_uuid, profile_id, seq) VALUES (:player, :profile, 1)")
                .param("player", player).param("profile", profile).update();
    }

    private int syncRows() {
        return jdbc.sql("SELECT COUNT(*) FROM networth_sync WHERE player_uuid = :player")
                .param("player", player).query(Integer.class).single();
    }

    @Test
    void aFailedStatementRollsBackToTheSavepointAndTheTransactionGoesOn() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.sql("INSERT INTO player (player_uuid, name, first_seen, last_seen) VALUES (:player, 'P', :at, :at)")
                    .param("player", player).param("at", OffsetDateTime.now()).update();
            assertThatThrownBy(() -> savepoints.run(() -> {
                insertSync();
                jdbc.sql("SELECT 1 / 0").query(Integer.class).single();
            })).isInstanceOf(DataAccessException.class);
            // the transaction is not aborted, and the work's insert is undone
            assertThat(syncRows()).isZero();
            savepoints.run(this::insertSync);
        });
        assertThat(syncRows()).isEqualTo(1);
    }
}
