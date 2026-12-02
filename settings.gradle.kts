pluginManagement {
    repositories {
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net/")
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "skysens"

// mod: the Fabric client mod (release jar). shared: plain Java library shaded into the mod, also used by the
// backend. backend: Spring Boot server. Each module declares its own plugins; the root has no build script.
include("mod", "shared", "backend")
