package de.vantrex.skysens.backend.status.adapter.out.persistence;

import de.vantrex.skysens.backend.status.application.port.out.DatabaseProbe;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code SELECT 1}. */
@Repository
class JdbcDatabaseProbe implements DatabaseProbe {

    private final JdbcClient jdbc;

    JdbcDatabaseProbe(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean ping() {
        Integer one = jdbc.sql("SELECT 1").query(Integer.class).single();
        return one != null && one == 1;
    }
}
