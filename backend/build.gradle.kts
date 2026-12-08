// SkySens backend: Spring Boot server. Not published to Maven; pushes to development build its image automatically (docs/hosting.md).
// Run locally with `sh ./gradlew :backend:bootRun` (profile "local", PostgreSQL from scripts/dev-postgres.sh).
plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "de.vantrex"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    // Push channel to logged-in mods (plain WebSocket, no STOMP): docs/architecture/patch-radar.md#push
    implementation("org.springframework.boot:spring-boot-starter-websocket")
    // Spring Data JPA (Hibernate) with JPQL; native SQL through JdbcClient where JPQL can't (upserts, aggregates).
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    // JWT signing/verification (HS256). Not managed by the Spring Boot BOM, so the version is pinned here.
    implementation("com.nimbusds:nimbus-jose-jwt:10.9.1")
    // HTML of forum posts (patch radar: thread pages and the feeds' post copies). Not managed by the Boot BOM.
    implementation("org.jsoup:jsoup:1.24.1")
    // PostgreSQL in every profile. Flyway needs its PostgreSQL module since Flyway 10.
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    // Tests run against PostgreSQL in Docker (jdbc:tc: URL in application-test.yml). Versions from the Boot BOM.
    testImplementation("org.testcontainers:testcontainers-postgresql")
    // Layering rules of the hexagonal packages (ArchitectureTest). Not managed by the Spring Boot BOM.
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // One summary line, so a build log shows whether the database tests ran or were skipped (no Docker).
    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) {}
        override fun beforeTest(testDescriptor: TestDescriptor) {}
        override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {}
        override fun afterSuite(suite: TestDescriptor, result: TestResult) {
            if (suite.parent == null) {
                println("Backend tests: ${result.testCount} run, ${result.skippedTestCount} skipped, " +
                        "${result.failedTestCount} failed")
            }
        }
    })
}

tasks.bootRun {
    systemProperty("spring.profiles.active", System.getProperty("spring.profiles.active") ?: "local")
}
