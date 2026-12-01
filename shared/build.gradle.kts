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
