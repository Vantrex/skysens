package de.vantrex.skysens.client.update;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Starts {@link UpdateHelperMain} in a separate, low-footprint JVM that replaces the mod jar once the game has exited.
 * A running jar can't be replaced in place: Windows locks it, and on Linux/macOS the JVM still reads classes from it
 * lazily. Doing it from a separate process after exit works the same on all three.
 */
final class UpdateInstaller {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final String HELPER_RESOURCE = UpdateHelperMain.class.getName().replace('.', '/') + ".class";

    private UpdateInstaller() {
    }

    /** Launches the helper; returns false if it could not be started. Called while the game is stopping. */
    static boolean launch(Path currentJar, Path stagedJar, Path targetJar, Path marker, Path logFile) {
        try {
            Path classesDir = Files.createTempDirectory("skysens-updater");
            Path classFile = classesDir.resolve(HELPER_RESOURCE);
            Files.createDirectories(classFile.getParent());
            try (InputStream in = UpdateInstaller.class.getClassLoader().getResourceAsStream(HELPER_RESOURCE)) {
                if (in == null) {
                    LOGGER.warn("[SkySens] Updater helper class {} not found, update not installed", HELPER_RESOURCE);
                    return false;
                }
                Files.copy(in, classFile);
            }
            List<String> command = List.of(
                    javaExecutable().toString(),
                    "-Xmx32m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true",
                    "-cp", classesDir.toString(),
                    UpdateHelperMain.class.getName(),
                    Long.toString(ProcessHandle.current().pid()),
                    currentJar.toAbsolutePath().toString(),
                    stagedJar.toAbsolutePath().toString(),
                    targetJar.toAbsolutePath().toString(),
                    marker.toAbsolutePath().toString());
            new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()))
                    .start();
            LOGGER.info("[SkySens] Update helper started, it installs {} after the game has closed (log: {})",
                    targetJar.getFileName(), logFile);
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[SkySens] Could not start the update helper, update not installed", e);
            return false;
        }
    }

    /** The running JVM's java binary; {@code javaw.exe} on Windows so no console window flashes up. */
    private static Path javaExecutable() {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            Path javaw = bin.resolve("javaw.exe");
            return Files.isRegularFile(javaw) ? javaw : bin.resolve("java.exe");
        }
        return bin.resolve("java");
    }
}
