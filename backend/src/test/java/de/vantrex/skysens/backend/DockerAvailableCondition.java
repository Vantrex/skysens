package de.vantrex.skysens.backend;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.platform.commons.support.AnnotationSupport;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.DockerClientFactory;

/**
 * Database tests run against PostgreSQL in a Testcontainers container, so they need Docker. On a developer machine
 * without Docker they are skipped (with this reason in the report) so the rest of the build still runs; in CI
 * (environment variable {@code CI} set, as on GitHub Actions) they always run, and fail if Docker is missing.
 * Registered for every test class through {@code META-INF/services} and JUnit's extension autodetection.
 */
public class DockerAvailableCondition implements ExecutionCondition {

    private static volatile Boolean dockerAvailable;

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        boolean needsDocker = context.getTestClass()
                .map(type -> AnnotationSupport.isAnnotated(type, SpringBootTest.class)
                        || AnnotationSupport.isAnnotated(type, RequiresDocker.class))
                .orElse(false);
        if (!needsDocker || System.getenv("CI") != null || dockerAvailable()) {
            return ConditionEvaluationResult.enabled("Docker available or not needed");
        }
        return ConditionEvaluationResult.disabled("Docker is not available: database tests need it (see docs/testing.md)");
    }

    private static boolean dockerAvailable() {
        if (dockerAvailable == null) {
            dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        }
        return dockerAvailable;
    }
}
