package de.vantrex.skysens.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts the real {@code prod} profile (with an in-memory H2 standing in for PostgreSQL) to check its startup guards.
 */
class ProdProfileTest {

    private static ConfigurableApplicationContext startProd(String publicOrigin) {
        return new SpringApplicationBuilder(SkysensBackendApplication.class)
                .profiles("prod")
                .properties(Map.of(
                        "SKYSENS_DB_URL", "jdbc:h2:mem:prod-test-" + System.nanoTime() + ";MODE=PostgreSQL",
                        "SKYSENS_DB_USERNAME", "sa",
                        "SKYSENS_DB_PASSWORD", "",
                        "SKYSENS_PUBLIC_ORIGIN", publicOrigin,
                        "SKYSENS_JWT_SECRET", "prod-test-secret-0123456789abcdef0123456789",
                        "server.port", "0"))
                .run();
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
            assertThat(context.getBeanNamesForType(de.vantrex.skysens.backend.auth.adapter.in.web.DevLoginController.class)).isEmpty();
        }
    }
}
