package de.vantrex.skysens.client.skyblock.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The one download of the NotEnoughUpdates item repo (GitHub zip of the master branch, about 22 MB) that feeds both
 * {@link CompactionRecipeService} and {@link MinionRecipeService}: a single pass over the archive reads both kinds of
 * recipes. The last download is kept in memory for {@value #SHARE_MS} ms, so when one service downloads, the other one
 * needing a refresh shortly after uses the same result instead of downloading again. Only runs when a service asks.
 */
final class NeuRepoDownloader {

    private static final String REPO_ZIP_URL = "https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO/archive/refs/heads/master.zip";
    private static final long SHARE_MS = 60L * 60 * 1000;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static @Nullable Repo last;
    private static long lastAt;

    /** What the archive holds. {@code etag}: the archive's ETag, null if the server sent none. */
    record Repo(@NotNull CompactionRecipes compaction, @NotNull MinionRecipes minions, @Nullable String etag) {
    }

    private NeuRepoDownloader() {
    }

    /**
     * The repo's recipes, from the download of the last hour if there was one, else downloaded now (blocking).
     * Returns null if the server says the archive is unchanged since {@code knownEtag}.
     */
    static synchronized @Nullable Repo fetch(@Nullable String knownEtag) throws Exception {
        if (last != null && System.currentTimeMillis() - lastAt < SHARE_MS) {
            return last;
        }
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(REPO_ZIP_URL))
                .timeout(Duration.ofMinutes(5)).header("User-Agent", "SkySens").GET();
        if (knownEtag != null) {
            request.header("If-None-Match", knownEtag);
        }
        final HttpResponse<InputStream> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() == 304) {
                return null;
            }
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
            final Repo repo = read(body, response.headers().firstValue("ETag").orElse(null));
            last = repo;
            lastAt = System.currentTimeMillis();
            return repo;
        }
    }

    private static Repo read(InputStream in, @Nullable String etag) throws IOException {
        final List<JsonObject> items = new ArrayList<>();
        final Map<String, List<MinionRecipes.Material>> minions = new LinkedHashMap<>();
        final ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (entry.isDirectory() || !CompactionRecipes.isItemFile(entry.getName())) {
                continue;
            }
            final byte[] bytes = CompactionRecipes.readLimited(zip);
            if (bytes == null) {
                continue;
            }
            MinionRecipes.collect(entry.getName(), bytes, minions);
            try {
                final JsonElement json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
                if (json.isJsonObject()) {
                    items.add(CompactionRecipes.slim(json.getAsJsonObject()));
                }
            } catch (RuntimeException ignored) {
                // one broken item file must not cost the rest
            }
        }
        return new Repo(CompactionRecipes.fromItems(items), MinionRecipes.of(minions), etag);
    }

}
