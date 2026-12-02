package de.vantrex.skysens.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** Starts the application context with the default profile (in-memory H2) and checks Flyway created the schema. */
@SpringBootTest
@ActiveProfiles("test")
class SkysensBackendApplicationTests {

    @Autowired
    JdbcClient jdbc;

    @Test
    void contextLoads() {
    }

    @Test
    void flywayAppliedV1() {
        List<String> versions = jdbc.sql("SELECT \"version\" FROM \"flyway_schema_history\" WHERE \"success\" = TRUE")
                .query(String.class).list();
        assertThat(versions).contains("1");
        assertThat(jdbc.sql("SELECT COUNT(*) FROM player").query(Long.class).single()).isNotNull();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM profile").query(Long.class).single()).isNotNull();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM event").query(Long.class).single()).isNotNull();
    }
}
