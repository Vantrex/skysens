// Plain Java library shared by the mod (shaded into its jar) and the backend.
// No Minecraft, Fabric or Spring dependencies may be added here: the mod and the backend both depend on it.
plugins {
    `java-library`
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

// Test-only dependencies; the library itself still depends on nothing.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
