package de.vantrex.skysens.client.update;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import de.vantrex.skysens.client.config.SkysensConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Opt-in auto-updater for development builds (General → Updates → Auto-Update to Dev Builds).
 * <ol>
 *     <li>Once the game is running and the option is on, a background thread reads {@code version.json} from the
 *     rolling {@code dev-latest} GitHub prerelease and, if that build is newer and for this Minecraft version,
 *     downloads its jar to {@code config/skysens/updates/} (never into {@code mods/}, a second SkySens jar there
 *     would stop the game from starting).</li>
 *     <li>On the title screen the user is asked whether to install it ({@link DevUpdateScreen}, which also lists
 *     what changed since the installed build, from the {@code changes} list in version.json). If they decline,
 *     they are asked again when they quit the game (title screen Quit button or the window's close button).</li>
 *     <li>Once approved, a helper process ({@link UpdateInstaller}) swaps the jar after the game has exited, so the
 *     new version runs from the next launch. Approval is remembered in a marker file, so a swap that didn't happen
 *     (e.g. the launcher killed the helper) is retried on the next exit without asking again.</li>
 * </ol>
 * Disabled in the dev environment and whenever SkySens isn't loaded from a plain jar file.
 */
public final class DevUpdateService {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final DevUpdateService INSTANCE = new DevUpdateService();

    private static final String MOD_ID = "skysens";
    private static final String RELEASE_URL = "https://github.com/Vantrex/skysens/releases/download/dev-latest/";
    private static final String COMMIT_KEY = "skysens:commit";
    private static final String MARKER_FILE = "approved.txt";
    private static final String HELPER_LOG = "updater.log";
    private static final Pattern SAFE_JAR_NAME = Pattern.compile("[A-Za-z0-9._+-]+\\.jar");
    private static final Gson GSON = new Gson();

    private enum State { IDLE, CHECKING, UP_TO_DATE, READY, FAILED }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "SkySens Updater");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private volatile State state = State.IDLE;
    private volatile DevBuildInfo build;
    private volatile Path stagedJar;
    private volatile boolean approved;

    // render thread only
    private boolean promptedAtLaunch;
    private boolean askedOnQuit;
    private boolean installStarted;

    private DevUpdateService() {
    }

    public static DevUpdateService getInstance() {
        return INSTANCE;
    }

    public void init() {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> installIfApproved());
    }

    private static boolean isEnabled() {
        return SkysensConfig.getInstance().generalCategory.updates.autoUpdateDevBuilds;
    }

    private void onTick(Minecraft client) {
        if (!isEnabled()) {
            return;
        }
        if (state == State.IDLE) {
            if (ownJar().isEmpty()) {
                state = State.UP_TO_DATE;
                return;
            }
            state = State.CHECKING;
            worker.execute(this::checkAndDownload);
            return;
        }
        if (state == State.READY && !approved && !promptedAtLaunch
                && client.gui.screen() instanceof TitleScreen title && client.gui.overlay() == null) {
            promptedAtLaunch = true;
            client.gui.setScreen(new DevUpdateScreen(install -> {
                if (install) {
                    approve();
                }
                client.gui.setScreen(title);
            },
                    Component.literal("SkySens dev build available"),
                    Component.literal("Version " + build.version() + " has been downloaded (you have "
                            + ownVersion() + ").\n\nInstall it? It is installed when you close the game "
                            + "and runs from the next launch."),
                    Component.literal("Install on exit"),
                    Component.literal("Not now"),
                    changelog()));
        }
    }

    // ------------------------------------------------------------------ quitting

    /** Whether quitting right now would show the "install before quitting?" question. */
    public boolean wouldAskOnQuit() {
        return !askedOnQuit && state == State.READY && !approved && isEnabled();
    }

    /**
     * Called at the start of {@code Minecraft.stop()}. Shows the install question instead of quitting, once.
     * Returns true when the quit was held back; answering the question quits for real.
     */
    public boolean interceptQuit() {
        Minecraft client = Minecraft.getInstance();
        if (!wouldAskOnQuit() || !client.isSameThread() || client.gui.overlay() != null) {
            return false;
        }
        askedOnQuit = true;
        // the window's close button sets GLFW's close flag, which would quit again on the next frame
        GLFW.glfwSetWindowShouldClose(client.getWindow().handle(), false);
        client.gui.setScreen(new DevUpdateScreen(install -> {
            if (install) {
                approve();
            }
            client.stop();
        },
                Component.literal("Install the SkySens dev build?"),
                Component.literal("Version " + build.version() + " is downloaded (you have " + ownVersion()
                        + ").\n\nInstall it now? It is put in place after the game has closed and runs from "
                        + "the next launch."),
                Component.literal("Install and quit"),
                Component.literal("Just quit"),
                changelog()));
        return true;
    }

    /** What changed between the running build and the offered one, empty if version.json has no change list. */
    private DevChangelog changelog() {
        return DevChangelog.since(build.changes(), ownCommit());
    }

    private void installIfApproved() {
        if (installStarted || !approved || state != State.READY || !isEnabled()) {
            return;
        }
        installStarted = true;
        Optional<Path> current = ownJar();
        Path staged = stagedJar;
        if (current.isEmpty() || staged == null || !Files.isRegularFile(staged)) {
            return;
        }
        Path updatesDir = updatesDir();
        UpdateInstaller.launch(current.get(), staged, current.get().resolveSibling(build.file()),
                updatesDir.resolve(MARKER_FILE), updatesDir.resolve(HELPER_LOG));
    }

    private void approve() {
        approved = true;
        try {
            Files.writeString(updatesDir().resolve(MARKER_FILE), build.file(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("[SkySens] Could not remember the update approval", e);
        }
    }

    // ------------------------------------------------------------------ check and download (worker thread)

    private void checkAndDownload() {
        try (HttpClient http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build()) {
            DevBuildInfo info = fetchInfo(http);
            Path dir = updatesDir();
            if (!isUpdate(info)) {
                LOGGER.info("[SkySens] No newer dev build (latest is {}, running {})", info.version(), ownVersion());
                clearUpdatesDir(dir, null);
                state = State.UP_TO_DATE;
                return;
            }
            Files.createDirectories(dir);
            Path target = dir.resolve(info.file());
            if (!(Files.isRegularFile(target) && sha256(target).equalsIgnoreCase(info.sha256()))) {
                clearUpdatesDir(dir, null);
                download(http, info, target);
            }
            clearUpdatesDir(dir, target);
            build = info;
            stagedJar = target;
            approved = info.file().equals(readMarker(dir));
            LOGGER.info("[SkySens] Dev build {} downloaded{}", info.version(),
                    approved ? ", already approved, installs on exit" : "");
            state = State.READY;
        } catch (IOException | JsonParseException | VersionParsingException | IllegalStateException e) {
            LOGGER.warn("[SkySens] Dev build update check failed: {}", e.toString());
            state = State.FAILED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            state = State.FAILED;
        }
    }

    private static DevBuildInfo fetchInfo(HttpClient http) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(request(RELEASE_URL + "version.json"),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IOException("version.json returned HTTP " + response.statusCode());
        }
        DevBuildInfo info = GSON.fromJson(response.body(), DevBuildInfo.class);
        if (info == null || !info.isComplete() || !SAFE_JAR_NAME.matcher(info.file()).matches()) {
            throw new IllegalStateException("version.json is incomplete or invalid");
        }
        return info;
    }

    private static boolean isUpdate(DevBuildInfo info) throws VersionParsingException {
        String minecraft = FabricLoader.getInstance().getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
        if (!info.minecraft().equals(minecraft)) {
            LOGGER.info("[SkySens] Latest dev build is for Minecraft {}, not {}", info.minecraft(), minecraft);
            return false;
        }
        String commit = ownCommit();
        if (!commit.isEmpty() && commit.equalsIgnoreCase(info.commit())) {
            return false;
        }
        return SemanticVersion.parse(info.version()).compareTo(SemanticVersion.parse(ownVersion())) > 0;
    }

    private static void download(HttpClient http, DevBuildInfo info, Path target)
            throws IOException, InterruptedException {
        Path part = target.resolveSibling(target.getFileName() + ".part");
        HttpRequest request = HttpRequest.newBuilder(URI.create(RELEASE_URL + info.file()))
                .header("User-Agent", "SkySens-Updater")
                .timeout(Duration.ofMinutes(5))
                .build();
        HttpResponse<Path> response = http.send(request, HttpResponse.BodyHandlers.ofFile(part));
        try {
            if (response.statusCode() != 200) {
                throw new IOException("jar download returned HTTP " + response.statusCode());
            }
            String actual = sha256(part);
            if (!actual.equalsIgnoreCase(info.sha256())) {
                throw new IOException("checksum mismatch: expected " + info.sha256() + ", got " + actual);
            }
            verifyJar(part, info.version());
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /** Makes sure the download is a SkySens mod jar of the announced version before it can be installed. */
    private static void verifyJar(Path jar, String expectedVersion) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) {
                throw new IOException("downloaded jar has no fabric.mod.json");
            }
            try (InputStream in = zip.getInputStream(entry);
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                ModJson mod = GSON.fromJson(reader, ModJson.class);
                if (mod == null || !MOD_ID.equals(mod.id) || !expectedVersion.equals(mod.version)) {
                    throw new IOException("downloaded jar is not SkySens " + expectedVersion);
                }
            }
        }
    }

    /** The two fields of fabric.mod.json that {@link #verifyJar} checks. */
    private static final class ModJson {
        String id;
        String version;
    }

    // ------------------------------------------------------------------ helpers

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "SkySens-Updater")
                .timeout(Duration.ofSeconds(20))
                .build();
    }

    private static Path updatesDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("updates");
    }

    /** Deletes everything in the updates folder except {@code keep}, the approval marker (if kept) and the log. */
    private static void clearUpdatesDir(Path dir, Path keep) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                boolean kept = file.equals(keep) || (keep != null && name.equals(MARKER_FILE))
                        || name.equals(HELPER_LOG);
                if (!kept && Files.isRegularFile(file)) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    private static String readMarker(Path dir) {
        try {
            Path marker = dir.resolve(MARKER_FILE);
            return Files.isRegularFile(marker) ? Files.readString(marker, StandardCharsets.UTF_8).trim() : "";
        } catch (IOException e) {
            return "";
        }
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Optional<ModContainer> ownContainer() {
        return FabricLoader.getInstance().getModContainer(MOD_ID);
    }

    private static String ownVersion() {
        return ownContainer().map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("0.0.0");
    }

    private static String ownCommit() {
        return ownContainer()
                .map(c -> c.getMetadata().getCustomValue(COMMIT_KEY))
                .filter(v -> v.getType() == CustomValue.CvType.STRING)
                .map(CustomValue::getAsString)
                .orElse("");
    }

    /** The jar SkySens was loaded from, if it was loaded from a single plain .jar file (not nested, not a folder). */
    private static Optional<Path> ownJar() {
        return ownContainer()
                .map(ModContainer::getOrigin)
                .filter(origin -> origin.getKind() == ModOrigin.Kind.PATH)
                .map(ModOrigin::getPaths)
                .filter(paths -> paths.size() == 1)
                .map(List::getFirst)
                .filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".jar"));
    }
}
