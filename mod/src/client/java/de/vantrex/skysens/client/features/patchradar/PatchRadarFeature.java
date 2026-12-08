package de.vantrex.skysens.client.features.patchradar;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import de.vantrex.skysens.client.backend.BackendPush;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.patchradar.config.PatchRadarAlertStyle;
import de.vantrex.skysens.client.features.patchradar.config.PatchRadarCategory;
import de.vantrex.skysens.client.notification.Notification;
import de.vantrex.skysens.client.notification.NotificationDisplayTypeEnum;
import de.vantrex.skysens.client.notification.NotificationService;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.persistence.SimpleKeyValueRepository;
import de.vantrex.skysens.client.skyblock.patchnotes.PatchNotesFeed;
import de.vantrex.skysens.client.util.Brand;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.shared.bi.api.PatchNoteDto;
import de.vantrex.skysens.shared.bi.api.PatchNoteLineDto;
import de.vantrex.skysens.shared.bi.api.PatchNotePush;
import de.vantrex.skysens.shared.bi.api.PatchSuggestionDto;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

/**
 * The patch radar alert (T087, docs/architecture/patch-radar.md): while in a world, keeps the backend's push
 * channel ({@link BackendPush}) open; the backend pushes a new SkyBlock alpha or patch note the moment it finds it.
 * The notes are fetched when the channel (re)connects and, while it is down, every {@link #FALLBACK_POLL_MS}. The
 * player is told about notes newer than the newest one they were told about (a chat line with the title, the number
 * of items, the order suggestions on hover, the thread link and the Patch radar tab; and/or a title). Nothing is
 * bought or sold: the player decides.
 *
 * <p>The newest thread id seen is kept on disk ({@code SimpleKeyValueRepository}, key {@link #LAST_SEEN_KEY}); the
 * first answer ever only sets it, so installing the mod doesn't alert about old notes.
 */
@SkySensFeature
public class PatchRadarFeature implements AfterTickFeature {

    /** Fetch interval while the push channel is down (e.g. the backend or its proxy refuses WebSockets). */
    static final long FALLBACK_POLL_MS = 10 * 60_000L;
    private static final Gson GSON = new Gson();
    /** Persisted key: the newest thread id the player was told about (or that was there when the radar started). */
    static final String LAST_SEEN_KEY = "patchRadar.lastSeenThread";
    /** More new notes at once than this (after a long break) become one summary line. */
    static final int MAX_ALERTS = 3;

    private long nextPollAt;
    private int handledVersion = -1;

    public PatchRadarFeature() {
        final BackendPush push = BackendPush.getInstance();
        push.addConnectListener(() -> {
            if (isActive()) {
                PatchNotesFeed.getInstance().requestNow();
            }
        });
        push.addListener(PatchRadarFeature::onPush);
    }

    /** A push message (WebSocket thread): a new patch note goes into the feed; the tick alerts. */
    static void onPush(String text) {
        try {
            final JsonObject message = JsonParser.parseString(text).getAsJsonObject();
            if (message.has("type") && PatchNotePush.TYPE.equals(message.get("type").getAsString())) {
                final PatchNotePush push = GSON.fromJson(message, PatchNotePush.class);
                if (push != null && push.note() != null) {
                    PatchNotesFeed.getInstance().pushed(push);
                }
            }
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException e) {
            // not for us, or broken: the next fetch catches up
        }
    }

    @Override
    public boolean isActive() {
        return config().enabled;
    }

    private static PatchRadarCategory config() {
        return SkysensConfig.getInstance().patchRadarCategory;
    }

    /** Opens the dashboard on the Patch radar tab. */
    public static void openDashboard() {
        BiRecorder.getInstance().openDashboardTab(BiRecorder.TAB_PATCH_RADAR);
    }

    @Override
    public void afterTick() {
        if (!isActive() || Minecraft.getInstance().player == null) {
            return;
        }
        final long now = System.currentTimeMillis();
        final PatchNotesFeed feed = PatchNotesFeed.getInstance();
        final BackendPush push = BackendPush.getInstance();
        push.keepOpen(now);
        if (now >= nextPollAt) {
            // the first tick in a world, then only while the push channel is down
            nextPollAt = now + FALLBACK_POLL_MS;
            if (!push.isOpen()) {
                feed.request(now);
            }
        }
        final PatchNotesFeed.Snapshot snapshot = feed.snapshot();
        if (snapshot != null && snapshot.version() != handledVersion) {
            handledVersion = snapshot.version();
            alertNew(snapshot.notes());
        }
    }

    private void alertNew(List<PatchNoteDto> notes) {
        final SimpleKeyValueRepository store = RepositoryRegistry.KEY_VALUE_REPOSITORY;
        if (store == null || notes.isEmpty()) {
            return;
        }
        final long newest = notes.stream().mapToLong(PatchNoteDto::id).max().orElse(0L);
        final Long lastSeen = parse(store.get(LAST_SEEN_KEY));
        if (lastSeen == null || newest > lastSeen) {
            store.put(LAST_SEEN_KEY, Long.toString(Math.max(newest, lastSeen == null ? 0L : lastSeen)));
        }
        if (lastSeen == null) {
            return; // first answer: the baseline
        }
        final PatchRadarCategory config = config();
        final List<PatchNoteDto> fresh = new ArrayList<>();
        for (PatchNoteDto note : notes) {
            final boolean wanted = PatchNoteDto.ALPHA.equals(note.source()) ? config.alphaNotes : config.liveNotes;
            if (note.id() > lastSeen && wanted) {
                fresh.add(note);
            }
        }
        if (fresh.isEmpty()) {
            return;
        }
        fresh.sort(Comparator.comparingLong(PatchNoteDto::publishedAt));
        final PatchRadarAlertStyle style = config.alertStyle;
        if (fresh.size() > MAX_ALERTS) {
            if (style.chat()) {
                ClientUtil.sendMessage(Brand.prefix().append(Component.literal("§e" + fresh.size()
                        + " new SkyBlock patch notes. ")).append(radarLink()));
            }
            if (style.title()) {
                title(Component.literal("§e" + fresh.size() + " new patch notes"), null);
            }
            return;
        }
        for (PatchNoteDto note : fresh) {
            final int items = itemCount(note);
            if (style.chat()) {
                ClientUtil.sendMessage(chatLine(note, items, snapshotNames()));
            }
            if (style.title()) {
                title(Component.literal("§e" + label(note)), Component.literal("§f" + note.title()
                        + (items > 0 ? " §7(" + items + " items)" : "")));
            }
        }
    }

    static int itemCount(PatchNoteDto note) {
        final Set<String> ids = new HashSet<>();
        if (note.lines() != null) {
            for (PatchNoteLineDto line : note.lines()) {
                if (line.items() != null) {
                    ids.addAll(line.items());
                }
            }
        }
        return ids.size();
    }

    private static String label(PatchNoteDto note) {
        return PatchNoteDto.ALPHA.equals(note.source()) ? "New alpha patch notes" : "New SkyBlock patch notes";
    }

    private static Map<String, String> snapshotNames() {
        final PatchNotesFeed.Snapshot snapshot = PatchNotesFeed.getInstance().snapshot();
        return snapshot == null ? Map.of() : snapshot.itemNames();
    }

    private static Component chatLine(PatchNoteDto note, int items, Map<String, String> names) {
        final List<PatchSuggestionDto> ideas = note.suggestions() == null ? List.of() : note.suggestions();
        final MutableComponent line = Brand.prefix()
                .append(Component.literal("§e" + label(note) + ": §f" + note.title()))
                .append(Component.literal(items == 1 ? " §7(1 item) " : " §7(" + items + " items) "));
        if (!ideas.isEmpty()) {
            line.append(Component.literal("[" + ideas.size() + (ideas.size() == 1 ? " idea]" : " ideas]"))
                    .setStyle(Style.EMPTY
                            .withColor(ChatFormatting.GREEN)
                            .withClickEvent(new ClickEvent.RunCommand("/skysens bi patchradar"))
                            .withHoverEvent(new HoverEvent.ShowText(suggestionsHover(ideas, names)))));
            line.append(Component.literal(" "));
        }
        final URI uri = threadUri(note.url());
        if (uri != null) {
            line.append(Component.literal("[Open thread]").setStyle(Style.EMPTY
                    .withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent.OpenUrl(uri))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal(note.url())))));
            line.append(Component.literal(" "));
        }
        return line.append(radarLink());
    }

    /** Order suggestions for the hover, most confident first. Suggestions only: nothing is placed. */
    static Component suggestionsHover(List<PatchSuggestionDto> ideas, Map<String, String> names) {
        final MutableComponent text = Component.literal("§7Suggestions from this note (you decide, nothing is "
                + "placed):");
        final int shown = Math.min(5, ideas.size());
        for (int i = 0; i < shown; i++) {
            final PatchSuggestionDto idea = ideas.get(i);
            final boolean up = "UP".equals(idea.direction());
            text.append(Component.literal("\n" + (up ? "§a▲ " : "§c▼ ") + "§f"
                    + names.getOrDefault(idea.item(), idea.item()) + " §7" + action(idea.action()) + " "
                    + coins(idea.price()) + " §8(" + Math.round(idea.confidence() * 100) + "%, " + idea.reason()
                    + ")"));
        }
        if (ideas.size() > shown) {
            text.append(Component.literal("\n§7… and " + (ideas.size() - shown) + " more in the Patch radar"));
        }
        return text;
    }

    public static String action(String action) {
        return switch (action == null ? "" : action) {
            case "BUY_ORDER" -> "buy order at";
            case "INSTA_SELL" -> "sell now at";
            case "SELL_OFFER" -> "sell offer at";
            default -> "at";
        };
    }

    static String coins(double price) {
        if (price >= 1_000_000) {
            return String.format(Locale.ROOT, "%.2fM", price / 1_000_000);
        }
        if (price >= 10_000) {
            return String.format(Locale.ROOT, "%.1fk", price / 1_000);
        }
        return String.format(Locale.ROOT, "%,.1f", price);
    }

    private static Component radarLink() {
        return Component.literal("[Patch radar]").setStyle(Style.EMPTY
                .withColor(ChatFormatting.GOLD)
                .withClickEvent(new ClickEvent.RunCommand("/skysens bi patchradar"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(
                        "The items this note names, with their current prices"))));
    }

    /** Only hypixel.net thread links become clickable. */
    static @Nullable URI threadUri(@Nullable String url) {
        if (url == null || !url.startsWith("https://hypixel.net/threads/")) {
            return null;
        }
        try {
            return URI.create(url);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void title(Component text, @Nullable Component subtitle) {
        NotificationService.getInstance().sendNotification(Notification.builder()
                .text(text)
                .subtitle(subtitle)
                .displayType(NotificationDisplayTypeEnum.TITLE)
                .displayTime(Duration.ofSeconds(4))
                .build());
    }

    private static @Nullable Long parse(@Nullable Object stored) {
        if (stored == null) {
            return null;
        }
        try {
            return stored instanceof Number number ? number.longValue() : Long.parseLong(stored.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
