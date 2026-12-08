package de.vantrex.skysens.client.features.patchradar;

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
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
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
 * The patch radar alert (T087, docs/architecture/patch-radar.md): while in a world, asks the backend for the newest
 * SkyBlock alpha and patch notes every {@link #POLL_MS} and tells the player about notes newer than the newest one
 * they were told about (a chat line with the title, the number of items it names, the thread link and the Patch
 * radar tab; or a title). Nothing is bought or sold: the player decides.
 *
 * <p>The newest thread id seen is kept on disk ({@code SimpleKeyValueRepository}, key {@link #LAST_SEEN_KEY}); the
 * first answer ever only sets it, so installing the mod doesn't alert about old notes.
 */
@SkySensFeature
public class PatchRadarFeature implements AfterTickFeature {

    static final long POLL_MS = 3 * 60_000L;
    /** Persisted key: the newest thread id the player was told about (or that was there when the radar started). */
    static final String LAST_SEEN_KEY = "patchRadar.lastSeenThread";
    /** More new notes at once than this (after a long break) become one summary line. */
    static final int MAX_ALERTS = 3;

    private long nextPollAt;
    private int handledVersion = -1;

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
        if (now >= nextPollAt) {
            nextPollAt = now + POLL_MS;
            feed.request(now);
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
                ClientUtil.sendMessage(chatLine(note, items));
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

    private static Component chatLine(PatchNoteDto note, int items) {
        final MutableComponent line = Brand.prefix()
                .append(Component.literal("§e" + label(note) + ": §f" + note.title()))
                .append(Component.literal(items == 1 ? " §7(1 item) " : " §7(" + items + " items) "));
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
