// SkySens backend: Spring Boot server. Not published to Maven; the backend-prod branch builds its image (docs/hosting.md).
// Run locally with `sh ./gradlew :backend:bootRun` (profile "local", H2 file database in backend/data/).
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
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    // JWT signing/verification (HS256). Not managed by the Spring Boot BOM, so the version is pinned here.
    implementation("com.nimbusds:nimbus-jose-jwt:10.9.1")
    runtimeOnly("com.h2database:h2")
    // prod profile: PostgreSQL. Flyway needs its PostgreSQL module since Flyway 10.
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    // Layering rules of the hexagonal packages (ArchitectureTest). Not managed by the Spring Boot BOM.
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.bootRun {
    systemProperty("spring.profiles.active", System.getProperty("spring.profiles.active") ?: "local")
}
