package de.vantrex.skysens.client.skyblock.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps {@link MinionRecipes} loaded, like {@link CompactionRecipeService} does for compaction recipes: from the cache
 * file {@code config/skysens/cache/minion-recipes.json}, and from the NotEnoughUpdates item repo (GitHub zip) when the
 * cache is missing or older than a week. Only runs when {@link #refreshIfNeeded()} is called (the Collections tab),
 * on a background thread. Persisted: the cache file name and its keys ({@code fetchedAt}, {@code etag},
 * {@code recipes}); it is only a cache.
 */
public final class MinionRecipeService {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final String REPO_ZIP_URL = "https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO/archive/refs/heads/master.zip";
    private static final long REFRESH_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000;
    private static final long RETRY_INTERVAL_MS = 30L * 60 * 1000;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final MinionRecipeService INSTANCE = new MinionRecipeService();

    private final AtomicBoolean working = new AtomicBoolean();
    private final Path cacheFile = FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("cache")
            .resolve("minion-recipes.json");
    private volatile @NotNull MinionRecipes recipes = MinionRecipes.EMPTY;
    private volatile boolean cacheRead;
    private volatile long fetchedAt;
    private volatile @Nullable String etag;
    private volatile long nextCheckAt;

    private MinionRecipeService() {
    }

    public static MinionRecipeService getInstance() {
        return INSTANCE;
    }

    public @NotNull MinionRecipes getRecipes() {
        return this.recipes;
    }

    /** True while recipes are being loaded or downloaded and none are known yet. */
    public boolean isLoading() {
        return this.recipes.isEmpty() && this.working.get();
    }

    /** Loads the cache once, downloads the repo when the recipes are missing or old. Never blocks. */
    public void refreshIfNeeded() {
        if (System.currentTimeMillis() < this.nextCheckAt || !this.working.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(this::refresh).whenComplete((nothing, error) -> {
            if (error != null) {
                LOGGER.warn("Minion recipes: refresh failed", error);
                this.nextCheckAt = System.currentTimeMillis() + RETRY_INTERVAL_MS;
            }
            this.working.set(false);
        });
    }

    private void refresh() {
        if (!this.cacheRead) {
            this.readCache();
            this.cacheRead = true;
        }
        final long now = System.currentTimeMillis();
        if (!this.recipes.isEmpty() && now - this.fetchedAt < REFRESH_INTERVAL_MS) {
            this.nextCheckAt = this.fetchedAt + REFRESH_INTERVAL_MS;
            return;
        }
        try {
            this.download();
            this.nextCheckAt = System.currentTimeMillis() + REFRESH_INTERVAL_MS;
        } catch (Exception e) {
            LOGGER.warn("Minion recipes: download failed, {} cached recipes stay in use: {}", this.recipes.size(), e.toString());
            this.nextCheckAt = System.currentTimeMillis() + RETRY_INTERVAL_MS;
        }
    }

    private void readCache() {
        try {
            if (Files.isRegularFile(this.cacheFile)) {
                final JsonObject root = JsonParser.parseString(Files.readString(this.cacheFile, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                this.recipes = MinionRecipes.fromJson(root.getAsJsonObject("recipes"));
                this.fetchedAt = root.get("fetchedAt").getAsLong();
                this.etag = root.has("etag") ? root.get("etag").getAsString() : null;
            }
        } catch (Exception e) {
            LOGGER.warn("Minion recipes: cache file unreadable, downloading again: {}", e.toString());
        }
    }

    private void download() throws Exception {
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(REPO_ZIP_URL))
                .timeout(Duration.ofMinutes(5)).header("User-Agent", "SkySens").GET();
        final String knownEtag = this.etag;
        if (knownEtag != null && !this.recipes.isEmpty()) {
            request.header("If-None-Match", knownEtag);
        }
        final HttpResponse<InputStream> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() == 304) {
                this.fetchedAt = System.currentTimeMillis();
                this.writeCache();
                return;
            }
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
            final MinionRecipes fresh = MinionRecipes.readRepoZip(body);
            if (fresh.isEmpty()) {
                throw new IllegalStateException("no minion recipes in the archive");
            }
            this.recipes = fresh;
            this.fetchedAt = System.currentTimeMillis();
            this.etag = response.headers().firstValue("ETag").orElse(null);
            this.writeCache();
            LOGGER.info("Minion recipes: {} loaded from the NEU repo", fresh.size());
        }
    }

    private void writeCache() {
        try {
            Files.createDirectories(this.cacheFile.getParent());
            final JsonObject root = new JsonObject();
            root.addProperty("fetchedAt", this.fetchedAt);
            if (this.etag != null) {
                root.addProperty("etag", this.etag);
            }
            root.add("recipes", this.recipes.toJson());
            final Path temp = this.cacheFile.resolveSibling(this.cacheFile.getFileName() + ".tmp");
            Files.writeString(temp, root.toString(), StandardCharsets.UTF_8);
            Files.move(temp, this.cacheFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            LOGGER.warn("Minion recipes: could not write the cache file: {}", e.toString());
        }
    }

}
