package de.vantrex.skysens.client.skyblock.recipe;

import lombok.Getter;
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
 * Keeps {@link CompactionRecipes} loaded: from the cache file {@code config/skysens/cache/compaction-recipes.json},
 * and from the NotEnoughUpdates item repo (GitHub zip of the master branch, about 22 MB) when the cache is missing or
 * older than {@link #REFRESH_INTERVAL_MS}. Everything runs on a background thread; consumers call
 * {@link #refreshIfNeeded()} (time-guarded) and read {@link #getRecipes()}, which is empty until something is loaded.
 * Offline or on errors the cache stays in use and the download is retried after {@link #RETRY_INTERVAL_MS}.
 *
 * <p>Persisted: the cache file name and its keys ({@code fetchedAt}, {@code etag}, {@code recipes} with
 * {@code output}, {@code input}, {@code amount}). It is only a cache; deleting it downloads again.
 */
public final class CompactionRecipeService {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");
    private static final String REPO_ZIP_URL = "https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO/archive/refs/heads/master.zip";
    /** Recipes change with SkyBlock updates only; the archive is big. */
    static final long REFRESH_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000;
    static final long RETRY_INTERVAL_MS = 30L * 60 * 1000;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    @Getter
    private static final CompactionRecipeService instance = new CompactionRecipeService();

    private final AtomicBoolean working = new AtomicBoolean();
    private final Path cacheFile = FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("cache")
            .resolve("compaction-recipes.json");
    @Getter
    private volatile @NotNull CompactionRecipes recipes = CompactionRecipes.EMPTY;
    private volatile boolean cacheRead;
    private volatile long fetchedAt;
    private volatile @Nullable String etag;
    private volatile long nextCheckAt;

    private CompactionRecipeService() {
    }

    /** Loads the cache once, and downloads the repo when the recipes are missing or old. Never blocks. */
    public void refreshIfNeeded() {
        final long now = System.currentTimeMillis();
        if (now < this.nextCheckAt || !this.working.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(this::refresh).whenComplete((nothing, error) -> {
            if (error != null) {
                LOGGER.warn("Compaction recipes: refresh failed", error);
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
            LOGGER.warn("Compaction recipes: download failed, {} cached recipes stay in use: {}", this.recipes.size(), e.toString());
            this.nextCheckAt = System.currentTimeMillis() + RETRY_INTERVAL_MS;
        }
    }

    private void readCache() {
        try {
            if (Files.isRegularFile(this.cacheFile)) {
                final CompactionRecipeCache cache = CompactionRecipeCache.parse(Files.readString(this.cacheFile, StandardCharsets.UTF_8));
                this.recipes = cache.recipes();
                this.fetchedAt = cache.fetchedAt();
                this.etag = cache.etag();
            }
        } catch (Exception e) {
            LOGGER.warn("Compaction recipes: cache file unreadable, downloading again: {}", e.toString());
        }
    }

    private void download() throws Exception {
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(REPO_ZIP_URL))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "SkySens")
                .GET();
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
            final CompactionRecipes fresh = CompactionRecipes.readRepoZip(body);
            if (fresh.isEmpty()) {
                throw new IllegalStateException("no recipes in the archive");
            }
            this.recipes = fresh;
            this.fetchedAt = System.currentTimeMillis();
            this.etag = response.headers().firstValue("ETag").orElse(null);
            this.writeCache();
            LOGGER.info("Compaction recipes: {} loaded from the NEU repo", fresh.size());
        }
    }

    private void writeCache() {
        try {
            Files.createDirectories(this.cacheFile.getParent());
            final Path temp = this.cacheFile.resolveSibling(this.cacheFile.getFileName() + ".tmp");
            Files.writeString(temp, new CompactionRecipeCache(this.fetchedAt, this.etag, this.recipes).toJson(), StandardCharsets.UTF_8);
            Files.move(temp, this.cacheFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            LOGGER.warn("Compaction recipes: could not write the cache file: {}", e.toString());
        }
    }

}
