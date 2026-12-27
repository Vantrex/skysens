package de.vantrex.skysens.client.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

/**
 * Standalone program that swaps the SkySens jar after the game has exited. {@link UpdateInstaller} copies this
 * class file into a temp directory and starts it in its own JVM, so it never runs from (and locks) the mod jar.
 * <p>
 * It must stay self-contained: only JDK classes, no nested/anonymous classes, no Minecraft, Fabric or SkySens types.
 * <p>
 * It starts when the game is already closing and blocks on the game's process handle (no polling), so it costs
 * nothing while the game runs.
 * <p>
 * Arguments: {@code <game pid> <current jar> <staged jar> <target jar> <approval marker>}.
 */
public final class UpdateHelperMain {

    private static final int ATTEMPTS = 40;
    private static final long RETRY_DELAY_MS = 500;

    private UpdateHelperMain() {
    }

    public static void main(String[] args) {
        if (args.length != 5) {
            log("expected 5 arguments, got " + args.length);
            return;
        }
        try {
            run(Long.parseLong(args[0]), Path.of(args[1]), Path.of(args[2]), Path.of(args[3]), Path.of(args[4]));
        } catch (Exception e) {
            log("update failed: " + e);
        }
        deleteOwnClassFiles();
    }

    /** Best effort: removes the temp directory this class was copied into by {@link UpdateInstaller}. */
    private static void deleteOwnClassFiles() {
        try {
            Path root = Path.of(UpdateHelperMain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (!root.getFileName().toString().startsWith("skysens-updater")) {
                return;
            }
            try (Stream<Path> files = Files.walk(root)) {
                // deepest first, so directories are empty when they are deleted
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (Exception e) {
            // the OS cleans its temp folder eventually
        }
    }

    private static void run(long pid, Path currentJar, Path stagedJar, Path targetJar, Path marker) throws Exception {
        log("waiting for game process " + pid + " to exit");
        Optional<ProcessHandle> game = ProcessHandle.of(pid);
        if (game.isPresent()) {
            try {
                game.get().onExit().get(30, TimeUnit.MINUTES);
            } catch (TimeoutException e) {
                log("game did not exit within 30 minutes, giving up");
                return;
            }
        }
        // give the OS a moment to release file handles (Windows, antivirus scanners)
        Thread.sleep(1000);

        if (!Files.isRegularFile(stagedJar)) {
            log("staged jar " + stagedJar + " is missing, nothing to do");
            return;
        }
        Path backup = currentJar.resolveSibling(currentJar.getFileName() + ".old");
        if (Files.isRegularFile(currentJar)) {
            if (!move(currentJar, backup)) {
                log("could not move " + currentJar + " out of the way, keeping the current version");
                return;
            }
        }
        if (!move(stagedJar, targetJar)) {
            log("could not move the new jar into " + targetJar + ", restoring the previous version");
            if (Files.isRegularFile(backup) && !move(backup, currentJar)) {
                log("RESTORE FAILED: rename " + backup + " back to " + currentJar + " by hand");
            }
            return;
        }
        if (Files.exists(backup) && !delete(backup)) {
            // not loaded by Fabric (it only loads *.jar), so a leftover is harmless
            log("could not delete " + backup);
        }
        delete(marker);
        log("installed " + targetJar);
    }

    private static boolean move(Path from, Path to) throws InterruptedException {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException e) {
                if (attempt == ATTEMPTS) {
                    log("moving " + from + " to " + to + " failed: " + e);
                }
                Thread.sleep(RETRY_DELAY_MS);
            }
        }
        return false;
    }

    private static boolean delete(Path path) throws InterruptedException {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                Files.deleteIfExists(path);
                return true;
            } catch (IOException e) {
                Thread.sleep(RETRY_DELAY_MS);
            }
        }
        return false;
    }

    private static void log(String message) {
        System.out.println("[" + LocalDateTime.now() + "] [SkySens updater] " + message);
    }
}
