package de.vantrex.skysens.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.auth.adapter.in.web.DevLoginController;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts the real {@code prod} profile (against the PostgreSQL test container, see application-test.yml) to check its
 * startup guards.
 */
@RequiresDocker
class ProdProfileTest {

    private static ConfigurableApplicationContext startProd(String publicOrigin) {
        return new SpringApplicationBuilder(SkysensBackendApplication.class)
                .profiles("prod")
                .properties(Map.of(
                        // The same container as the Spring tests: the Testcontainers JDBC driver keys it by URL.
                        "SKYSENS_DB_URL", "jdbc:tc:postgresql:17:///skysens?TC_DAEMON=true",
                        "spring.datasource.driver-class-name", "org.testcontainers.jdbc.ContainerDatabaseDriver",
                        "SKYSENS_DB_USERNAME", "test",
                        "SKYSENS_DB_PASSWORD", "test",
                        "SKYSENS_PUBLIC_ORIGIN", publicOrigin,
                        "SKYSENS_JWT_SECRET", "prod-test-secret-0123456789abcdef0123456789"))
                // A command-line argument, not a default property: application.yml sets server.port: 8080 and would
                // win over a default, so the test would collide with a local backend on that port.
                .run("--server.port=0");
    }

    @Test
    void refusesHttpPublicOrigin() {
        assertThatThrownBy(() -> startProd("http://bi.example.com"))
                .rootCause()
                .hasMessageContaining("must be https");
    }

    @Test
    void startsWithHttpsOriginAndHasNoDevLogin() {
        try (ConfigurableApplicationContext context = startProd("https://bi.example.com")) {
            assertThat(context.isRunning()).isTrue();
            assertThat(context.getBeanNamesForType(DevLoginController.class)).isEmpty();
        }
    }
}
