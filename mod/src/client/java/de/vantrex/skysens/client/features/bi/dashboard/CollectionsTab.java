package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.backend.BackendAuth;
import de.vantrex.skysens.client.backend.BackendHttpException;
import de.vantrex.skysens.client.backend.SkysensBackend;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chips;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Heading;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.CollectionProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MemberAmountDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MinionProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MinionTypeDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.ProfileProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The Collections tab (T064): the player's collection tiers and crafted minions from the Hypixel API, through the
 * backend ({@code GET /me/skyblock/progress}, T063). The mod never talks to Hypixel.
 * <p>
 * Unlike the other tabs it works with BI off: it does not go through {@code BiQueryService} but logs in through the
 * shared {@link BackendAuth} itself (like the premium check) and runs its one request on the
 * {@link SkysensBackend#executor() backend worker}. The screen only polls ({@link #poll}), never waits.
 * <p>
 * When to ask (state is static, so reopening the screen or switching tabs doesn't ask again):
 * <ul>
 *     <li>the tab is opened, or Refresh: only once the last answer allows it ({@code nextRefreshAt} of fresh data,
 *     {@code retryAfterSeconds} / {@code Retry-After} otherwise)</li>
 *     <li>automatically only while the backend says a fetch is pending ({@code QUEUED}, {@code REFRESHING},
 *     {@code UNAVAILABLE} with a retry time) and only while the tab is shown, never faster than the backend's
 *     {@code retryAfterSeconds}</li>
 * </ul>
 */
final class CollectionsTab {

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    /** The backend's pending answers carry at least 2 s; never ask faster than this, whatever it says. */
    private static final long MIN_RETRY_MS = 2_000L;
    /** Backend unreachable, timeouts, 5xx, transient login failures. */
    private static final long ERROR_RETRY_MS = 30_000L;
    /** 429 without Retry-After. */
    private static final long RATE_LIMIT_RETRY_MS = 60_000L;
    /** 404: the profile is not in the player's fresh data; it can only appear with the next refresh. */
    private static final long NOT_FOUND_RETRY_MS = 10 * 60_000L;
    /** Rows of "Closest to the next tier". */
    private static final int CLOSEST_ROWS = 8;
    /** Per-member columns at most (table columns are narrow). */
    private static final int MEMBER_COLUMNS = 2;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("dd.MM. HH:mm", Locale.ROOT);

    /** Who and what the shown data is for: another account, backend or profile starts over. */
    private record Key(String origin, UUID account, @Nullable String profileId) {
    }

    /** Why the last request gave no new data. {@code fatal}: no automatic retry (only Refresh or reopening). */
    record Problem(String title, String text, boolean fatal) {
    }

    /**
     * What the tab shows. {@code data}: the last answer (kept across failures), {@code problem}: the last request's
     * failure (null after a success), {@code receivedAt}: when {@code data} arrived. {@code nextAskAt}: when the tab
     * asks on its own, or {@link Long#MAX_VALUE}. {@code version} changes with every finished request.
     */
    record State(@Nullable SkyblockProgressDto data, @Nullable Problem problem, boolean asking, long receivedAt,
                 long nextAskAt, long earliestAskAt, int version) {
        /** Nothing to show yet: the first request is running. */
        boolean loading() {
            return data == null && problem == null;
        }
    }

    // guarded by CollectionsTab.class
    private static @Nullable Key key;
    private static State state = new State(null, null, false, 0, 0, 0, 0);

    private CollectionsTab() {
    }

    /**
     * The tab's state for {@code profileId} (null = the profile selected in game), starting a request when one is
     * due. {@code wanted}: the tab was just opened or Refresh was pressed, so ask if the last answer allows it.
     * Never blocks.
     */
    static synchronized State poll(@Nullable String profileId, boolean wanted, long now) {
        final Minecraft minecraft = Minecraft.getInstance();
        final User user = minecraft.getUser();
        final String origin;
        try {
            origin = SkysensBackend.getInstance().origin();
        } catch (IllegalArgumentException e) {
            if (key == null && state.problem() != null) {
                return state; // already shown; a new version every frame would rebuild the blocks every frame
            }
            key = null;
            state = new State(null, new Problem("Backend URL not valid",
                    "The Backend URL in the BI options is not a valid http(s) URL.", true), false, 0,
                    Long.MAX_VALUE, now, state.version() + 1);
            return state;
        }
        final Key wantedKey = new Key(origin, user.getProfileId(), profileId);
        if (!wantedKey.equals(key)) {
            key = wantedKey;
            state = new State(null, null, false, 0, 0, 0, state.version() + 1);
        }
        if (!state.asking() && (now >= state.nextAskAt() || (wanted && now >= state.earliestAskAt()))) {
            state = new State(state.data(), state.problem(), true, state.receivedAt(), state.nextAskAt(),
                    state.earliestAskAt(), state.version());
            final Key asked = key;
            SkysensBackend.getInstance().executor().execute(() -> ask(asked));
        }
        return state;
    }

    /** On the backend worker: one request, then the next ask times from the answer. */
    private static void ask(Key asked) {
        SkyblockProgressDto data = null;
        Problem problem = null;
        long retryMs;
        long earliestMs;
        try {
            data = fetch(asked);
            final long now = System.currentTimeMillis();
            if (SkyblockProgressStatus.FRESH.equals(data.status())) {
                // nothing to ask before the backend would refresh; no automatic re-ask at all
                final long until = data.nextRefreshAt() == null ? now + NOT_FOUND_RETRY_MS : data.nextRefreshAt();
                retryMs = Long.MAX_VALUE;
                earliestMs = Math.max(0, until - now);
            } else if (data.retryAfterSeconds() != null) {
                retryMs = Math.max(MIN_RETRY_MS, data.retryAfterSeconds() * 1000L);
                earliestMs = retryMs;
            } else {
                // UNAVAILABLE without a retry time (no key on the backend): only Refresh asks again
                retryMs = Long.MAX_VALUE;
                earliestMs = ERROR_RETRY_MS;
            }
        } catch (BackendHttpException e) {
            if (e.status() == 429) {
                retryMs = e.retryAfterMs() > 0 ? Math.max(MIN_RETRY_MS, e.retryAfterMs()) : RATE_LIMIT_RETRY_MS;
                earliestMs = retryMs;
                problem = new Problem("Too many requests", "The backend is busy with requests to Hypixel.", false);
            } else if (e.status() == 404) {
                retryMs = earliestMs = NOT_FOUND_RETRY_MS;
                problem = new Problem("Profile not found", asked.profileId() == null
                        ? "Hypixel lists no SkyBlock profile of yours yet. New profiles appear with the next "
                        + "refresh (at most an hour)."
                        : "Hypixel's data from the last hour doesn't list you on this profile. New profiles appear "
                        + "with the next refresh (at most an hour).", false);
            } else if (e.isServerError()) {
                retryMs = earliestMs = ERROR_RETRY_MS;
                problem = new Problem("Backend error", "The backend answered " + e.shortText() + ".",
                        false);
            } else {
                retryMs = Long.MAX_VALUE;
                earliestMs = ERROR_RETRY_MS;
                problem = new Problem("The backend refused the request", e.shortText()
                        + ". The backend may be older or newer than this mod.", true);
            }
        } catch (BackendAuth.LoginException e) {
            retryMs = e.isTransient() ? ERROR_RETRY_MS : Long.MAX_VALUE;
            earliestMs = ERROR_RETRY_MS;
            problem = e.isMinecraftSessionInvalid()
                    ? new Problem("Minecraft session expired", e.getMessage() + ".", true)
                    : new Problem("Not logged in", "The login to the SkySens backend failed: " + e.getMessage()
                    + (e.isTransient() ? "." : ". Try again later with Refresh."), !e.isTransient());
        } catch (HttpTimeoutException e) {
            retryMs = earliestMs = ERROR_RETRY_MS;
            problem = new Problem("Backend unreachable", "The backend did not answer in time.", false);
        } catch (IOException | RuntimeException e) {
            retryMs = earliestMs = ERROR_RETRY_MS;
            final String reason = e instanceof ConnectException ? "connection refused"
                    : Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName());
            problem = new Problem("Backend unreachable", "The backend can't be reached (" + reason
                    + ").", false);
            if (e instanceof RuntimeException) {
                LOGGER.warn("[SkySens] Collections: request failed", e);
            }
        }
        final long now = System.currentTimeMillis();
        synchronized (CollectionsTab.class) {
            if (!asked.equals(key)) {
                return; // the player switched profile, account or backend meanwhile; that ask is already running
            }
            state = new State(data != null ? data : state.data(), problem, false,
                    data != null ? now : state.receivedAt(),
                    retryMs == Long.MAX_VALUE ? Long.MAX_VALUE : now + retryMs, now + earliestMs, state.version() + 1);
        }
    }

    private static SkyblockProgressDto fetch(Key asked) throws IOException, BackendAuth.LoginException {
        final SkysensBackend backend = SkysensBackend.getInstance();
        final String path = ApiPaths.ME_SKYBLOCK_PROGRESS
                + (asked.profileId() == null ? "" : "?" + QueryParams.PROFILE + "=" + asked.profileId());
        BackendAuth.Session session = backend.auth().session(asked.origin());
        try {
            return backend.client().get(asked.origin(), path, session.token(), SkyblockProgressDto.class);
        } catch (BackendHttpException e) {
            if (e.status() != 401) {
                throw e;
            }
            backend.auth().invalidate(session);
            session = backend.auth().session(asked.origin());
            return backend.client().get(asked.origin(), path, session.token(), SkyblockProgressDto.class);
        }
    }

    // ------------------------------------------------------------------ toolbar text

    /** The line left of the profile in the toolbar: when the data is from and when it is asked again. */
    static String statusLine(State state, long now) {
        final SkyblockProgressDto data = state.data();
        if (state.loading() || (state.asking() && data == null)) {
            return "Asking the backend...";
        }
        final StringBuilder out = new StringBuilder();
        if (data != null && data.fetchedAt() != null) {
            out.append("Hypixel data from ").append(time(data.fetchedAt(), now))
                    .append(" (").append(Format.duration(now - data.fetchedAt())).append(" ago)");
        } else if (data != null) {
            out.append("No data from Hypixel yet");
        }
        if (state.asking()) {
            out.append(out.isEmpty() ? "" : ", ").append("asking...");
        } else if (state.nextAskAt() != Long.MAX_VALUE) {
            out.append(out.isEmpty() ? "" : ", ").append("asking again in ")
                    .append(Format.duration(state.nextAskAt() - now + 999));
        } else if (data != null && data.nextRefreshAt() != null
                && SkyblockProgressStatus.FRESH.equals(data.status())) {
            out.append(out.isEmpty() ? "" : ", ").append(now >= data.nextRefreshAt() ? "Refresh updates it"
                    : "next update " + time(data.nextRefreshAt(), now));
        }
        return out.toString();
    }

    /** {@code 14:05} today, else {@code 03.12. 14:05}. */
    private static String time(long epochMs, long now) {
        final ZoneId zone = ZoneId.systemDefault();
        final ZonedDateTime at = Instant.ofEpochMilli(epochMs).atZone(zone);
        final LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        return at.toLocalDate().equals(today) ? TIME.format(at) : DAY_TIME.format(at);
    }

    /** The profile's name from the answer, for the toolbar when BI is off (no profile list). */
    static @Nullable String profileName(State state) {
        final SkyblockProgressDto data = state.data();
        return data == null || data.progress() == null ? null : data.progress().profileName();
    }

    // ------------------------------------------------------------------ blocks

    /** The tab's blocks; null while the first request runs (the screen shows its loading placeholder). */
    static @Nullable List<Block> build(State state, boolean biEnabled, long now) {
        if (state.loading()) {
            return null;
        }
        final List<Block> out = new ArrayList<>();
        final Note privacy = new Note("Collections work with BI off",
                "Opening this tab logs in to the SkySens backend and sends one request with your Minecraft UUID. The "
                        + "backend asks the Hypixel API at most once an hour and keeps only the latest state.",
                NoteKind.INFO);
        if (!biEnabled) {
            out.add(privacy);
        }
        final SkyblockProgressDto data = state.data();
        final Problem problem = state.problem();
        final boolean hasData = data != null && data.progress() != null;
        if (problem != null) {
            // the last answer's status is out of date now; its data is still shown
            out.add(new Note(problem.title(), problem.text() + (hasData ? " Shown below: the last data, from "
                    + ago(data, now) + "." : "") + retryText(state, now), NoteKind.WARNING));
        } else if (data != null) {
            statusNote(data, state, now, out);
        }
        if (data != null) {
            final ProfileProgressDto progress = data.progress();
            if (progress != null) {
                profile(progress, out);
            }
        }
        if (biEnabled) {
            out.add(privacy);
        }
        return out;
    }

    private static String retryText(State state, long now) {
        return state.nextAskAt() == Long.MAX_VALUE ? ""
                : " Asking again in " + Format.duration(Math.max(0, state.nextAskAt() - now) + 999) + ".";
    }

    private static void statusNote(SkyblockProgressDto data, State state, long now, List<Block> out) {
        final String retry = retryText(state, now);
        final boolean hasData = data.progress() != null;
        final String shown = hasData ? " Shown: the data from " + ago(data, now) + "." : "";
        final String status = Objects.requireNonNullElse(data.status(), "");
        switch (status) {
            case SkyblockProgressStatus.REFRESHING -> out.add(new Note("Updating from Hypixel",
                    "The backend is asking Hypixel for your current data." + shown + retry, NoteKind.INFO));
            case SkyblockProgressStatus.QUEUED -> out.add(new Note("Waiting for the Hypixel API",
                    "The backend asks Hypixel for your profiles; requests are queued to stay inside Hypixel's limits."
                            + shown + retry, NoteKind.INFO));
            case SkyblockProgressStatus.UNAVAILABLE -> out.add(new Note("Hypixel data not available",
                    unavailableText(data.unavailableReason()) + shown + retry, NoteKind.WARNING));
            case SkyblockProgressStatus.FRESH -> {
                if (!hasData) {
                    out.add(new Note("No profile", "The backend returned no profile.", NoteKind.INFO));
                }
            }
            default -> out.add(new Note("Unknown status", "The backend answered \"" + status
                    + "\". This mod may be older than the backend." + shown, NoteKind.WARNING));
        }
    }

    private static String unavailableText(@Nullable String reason) {
        if (reason == null) {
            return "The backend can't ask Hypixel right now.";
        }
        return switch (reason) {
            case SkyblockProgressStatus.REASON_DISABLED -> "This backend has no access to the Hypixel API.";
            case SkyblockProgressStatus.REASON_KEY_INVALID -> "Hypixel refused the backend's API access; requests "
                    + "are paused.";
            case SkyblockProgressStatus.REASON_DOWN -> "The Hypixel API is not answering. Your request stays queued.";
            case SkyblockProgressStatus.REASON_ERROR -> "Hypixel refused the last request for your data.";
            default -> "The backend can't ask Hypixel right now (" + reason + ").";
        };
    }

    private static String ago(SkyblockProgressDto data, long now) {
        return data.fetchedAt() == null ? "earlier" : Format.duration(now - data.fetchedAt()) + " ago";
    }

    private static void profile(ProfileProgressDto progress, List<Block> out) {
        final List<CollectionProgressDto> collections = progress.collections() == null ? List.of()
                : progress.collections();
        final int members = progress.members() == null ? 1 : progress.members();
        if (Boolean.FALSE.equals(progress.collectionsApiEnabled())) {
            out.add(new Note("Collections API is off",
                    "Your collection amounts are missing: turn on the Collections API in SkyBlock (SkyBlock Menu > "
                            + "Settings > API Settings). It is read again with the next refresh (about 10 minutes)."
                            + (members > 1 ? " Co-op totals below still count the other members." : ""),
                    NoteKind.WARNING));
        }
        final int without = progress.membersWithoutCollectionsApi() == null ? 0
                : progress.membersWithoutCollectionsApi();
        if (without > 0) {
            out.add(new Note("Co-op totals are incomplete", without + (without == 1 ? " co-op member has" :
                    " co-op members have") + " the Collections API off; their amounts are missing from the totals "
                    + "and tiers.", NoteKind.INFO));
        }

        // headline
        int maxed = 0;
        int known = 0;
        for (CollectionProgressDto c : collections) {
            if (c.maxTier() != null && c.tier() != null) {
                known++;
                if (c.tier() >= c.maxTier()) {
                    maxed++;
                }
            }
        }
        final MinionProgressDto minions = progress.minions();
        final List<Kpi> kpis = new ArrayList<>();
        kpis.add(new Kpi("Profile", Objects.requireNonNullElse(progress.profileName(), "?"),
                gameMode(progress.gameMode()) + (members > 1 ? ", co-op of " + members : ", solo")));
        kpis.add(new Kpi("Maxed collections", known == 0 ? "-" : maxed + " of " + known,
                known == 0 ? "no collection data" : Format.percent((double) maxed / known)));
        if (minions != null) {
            kpis.add(new Kpi("Unique minions", minions.uniqueCrafted() == null ? "-"
                    : Format.count(minions.uniqueCrafted()), members > 1 ? "all members" : "crafted tiers"));
            final String nextSlot = minions.nextSlotAt() == null ? "no further slot"
                    : minions.uniqueCrafted() == null ? "next at " + minions.nextSlotAt() + " uniques"
                    : "next in " + Math.max(0, minions.nextSlotAt() - minions.uniqueCrafted()) + " uniques";
            final String upgrades = minions.slotUpgrades() != null && minions.slotUpgrades() > 0
                    ? " (+" + minions.slotUpgrades() + ")" : "";
            kpis.add(new Kpi("Minion slots", minions.slots() == null ? "-" : minions.slots() + upgrades, nextSlot));
        }
        out.add(new KpiRow(kpis));

        if (!collections.isEmpty()) {
            closest(collections, out);
            byCategory(collections, members > 1, out);
        }
        if (minions != null && minions.types() != null && !minions.types().isEmpty()) {
            minionTable(minions.types(), out);
        }
    }

    private static String gameMode(@Nullable String mode) {
        if (mode == null || mode.isBlank()) {
            return "Classic";
        }
        return switch (mode) {
            case "ironman" -> "Ironman";
            case "island" -> "Stranded";
            case "bingo" -> "Bingo";
            default -> mode.substring(0, 1).toUpperCase(Locale.ROOT) + mode.substring(1);
        };
    }

    /** The collections with the next tier closest, by share of the way from zero. */
    private static void closest(List<CollectionProgressDto> collections, List<Block> out) {
        final List<CollectionProgressDto> open = new ArrayList<>();
        for (CollectionProgressDto c : collections) {
            if (c.nextTierAt() != null && c.nextTierAt() > 0 && c.total() != null && c.total() > 0) {
                open.add(c);
            }
        }
        open.sort(Comparator.comparingDouble(CollectionsTab::share).reversed());
        final List<Row> rows = new ArrayList<>();
        for (CollectionProgressDto c : open.subList(0, Math.min(CLOSEST_ROWS, open.size()))) {
            rows.add(new Row(List.of(name(c), tier(c), Format.compact(total(c)), Format.compact(c.nextTierAt()),
                    Format.compact(Math.max(0, c.nextTierAt() - total(c)))), share(c)));
        }
        out.add(new Table("Closest to the next tier", List.of("Collection", "Tier", "Total", "Next tier", "To go"),
                rows, "Every collection is maxed or not started."));
    }

    /** One table per category, in Hypixel's order (unknown collections last, as "Other"). */
    private static void byCategory(List<CollectionProgressDto> collections, boolean coop, List<Block> out) {
        final Map<String, List<CollectionProgressDto>> byCategory = new LinkedHashMap<>();
        for (CollectionProgressDto c : collections) {
            byCategory.computeIfAbsent(c.category() == null ? "Other" : pretty(c.category()), k -> new ArrayList<>())
                    .add(c);
        }
        out.add(new Heading("Collections"));
        for (Map.Entry<String, List<CollectionProgressDto>> entry : byCategory.entrySet()) {
            final List<CollectionProgressDto> list = entry.getValue();
            // members who share with the player (as many columns as fit), in order of first appearance
            final Map<String, String> sharing = new LinkedHashMap<>();
            for (CollectionProgressDto c : list) {
                if (c.members() != null) {
                    for (MemberAmountDto m : c.members()) {
                        if (m.uuid() != null && sharing.size() < MEMBER_COLUMNS) {
                            sharing.putIfAbsent(m.uuid(), m.name() == null ? m.uuid().substring(0, 8) : m.name());
                        }
                    }
                }
            }
            final List<String> headers = new ArrayList<>(List.of("Collection", "Tier", coop ? "Co-op" : "Total"));
            if (coop) {
                headers.add("You");
                headers.addAll(sharing.values());
            }
            headers.add("Next tier");
            int maxed = 0;
            final List<Row> rows = new ArrayList<>();
            for (CollectionProgressDto c : list) {
                if (c.tier() != null && c.maxTier() != null && c.tier() >= c.maxTier()) {
                    maxed++;
                }
                final List<String> cells = new ArrayList<>(List.of(name(c), tier(c), Format.compact(total(c))));
                if (coop) {
                    cells.add(c.own() == null ? "-" : Format.compact(c.own()));
                    for (String uuid : sharing.keySet()) {
                        cells.add(memberAmount(c, uuid));
                    }
                }
                cells.add(c.nextTierAt() == null ? (isMaxed(c) ? "maxed" : "-") : Format.compact(c.nextTierAt()));
                rows.add(new Row(cells, c.nextTierAt() == null ? (isMaxed(c) ? 1f : -1f) : share(c)));
            }
            out.add(new Table(entry.getKey() + "  (" + maxed + " of " + list.size() + " maxed)", headers, rows,
                    "No collections."));
        }
    }

    private static String memberAmount(CollectionProgressDto c, String uuid) {
        if (c.members() != null) {
            for (MemberAmountDto m : c.members()) {
                if (uuid.equals(m.uuid())) {
                    return m.amount() == null ? "-" : Format.compact(m.amount());
                }
            }
        }
        return "-";
    }

    /** Minion types with tiers still to craft, closest to complete first; complete types only counted. */
    private static void minionTable(List<MinionTypeDto> types, List<Block> out) {
        int complete = 0;
        int known = 0;
        final List<MinionTypeDto> open = new ArrayList<>();
        for (MinionTypeDto type : types) {
            if (type.maxTier() == null || type.maxTier() <= 0) {
                continue;
            }
            known++;
            if (missing(type).isEmpty()) {
                complete++;
            } else {
                open.add(type);
            }
        }
        open.sort(Comparator.comparingInt((MinionTypeDto t) -> missing(t).size())
                .thenComparing(t -> Objects.requireNonNullElse(t.name(), "")));
        MinionCosts.request();
        final boolean insta = SkysensConfig.getInstance().biCategory.minionCostInstaBuy;
        final List<Row> rows = new ArrayList<>();
        double total = 0;
        boolean totalPartial = false;
        boolean totalPending = false;
        final Set<String> unpriced = new TreeSet<>();
        for (MinionTypeDto type : open) {
            final List<Integer> missing = missing(type);
            final int crafted = type.maxTier() - missing.size();
            final MinionCosts.Cost next = MinionCosts.cost(type.id(), missing.subList(0, 1), insta);
            final MinionCosts.Cost all = MinionCosts.cost(type.id(), missing, insta);
            if (all == null) {
                totalPending = true;
            } else {
                total += all.coins();
                totalPartial |= all.partial();
                unpriced.addAll(all.unpriced());
            }
            rows.add(new Row(List.of(Objects.requireNonNullElse(type.name(), type.id()),
                    crafted + " / " + type.maxTier(), runs(missing), costText(next), costText(all)),
                    (float) crafted / type.maxTier()));
        }
        final String totalText = totalPending ? "..." : MinionCosts.format(new MinionCosts.Cost(total, totalPartial,
                unpriced));
        out.add(new Heading("Minions"));
        out.add(new Chips("Minion prices", List.of(
                new Chip("Buy order", !insta, () -> setInstaBuy(false)),
                new Chip("Insta buy", insta, () -> setInstaBuy(true)))));
        out.add(new Table("Tiers still to craft  (" + complete + " of " + known + " minions complete)  -  all missing: "
                + totalText, List.of("Minion", "Crafted", "Missing tiers", "Next tier", "All missing"), rows,
                "Every minion tier is crafted."));
        if (MinionCosts.recipesMissing()) {
            out.add(new Note("Minion costs", MinionCosts.recipesLoading()
                    ? "Loading the minion recipes from the NotEnoughUpdates item repo (a one-time download of about "
                    + "22 MB)..." : "The minion recipes could not be loaded yet (NotEnoughUpdates item repo "
                    + "unreachable); SkySens tries again.", NoteKind.INFO));
        } else if (!MinionCosts.pricesReady()) {
            out.add(new Note("Minion costs", "Loading bazaar prices...", NoteKind.INFO));
        } else {
            final String names = unpriced.size() > 8 ? String.join(", ", new ArrayList<>(unpriced).subList(0, 8))
                    + " and " + (unpriced.size() - 8) + " more" : String.join(", ", unpriced);
            out.add(new Note("Minion costs", "Recipe materials of the missing tiers only; the minion of the tier "
                    + "before is assumed in hand. " + (insta ? "Insta buy = lowest sell offer." : "Buy order = "
                    + "highest buy order.") + (unpriced.isEmpty() ? "" : " Costs marked ≥ or ? miss a price for: "
                    + names + "."), unpriced.isEmpty() ? NoteKind.INFO : NoteKind.WARNING));
        }
    }

    private static String costText(MinionCosts.@Nullable Cost cost) {
        return cost == null ? "..." : MinionCosts.format(cost);
    }

    private static int costVersion;

    /** Bumped when the price mode changes, so the screen rebuilds the blocks at once. */
    static int costVersion() {
        return costVersion;
    }

    private static void setInstaBuy(boolean insta) {
        final SkysensConfig config = SkysensConfig.getInstance();
        if (config.biCategory.minionCostInstaBuy != insta) {
            config.biCategory.minionCostInstaBuy = insta;
            config.saveNow();
            costVersion++;
        }
    }

    private static List<Integer> missing(MinionTypeDto type) {
        final List<Integer> missing = new ArrayList<>();
        final List<Integer> crafted = type.crafted() == null ? List.of() : type.crafted();
        for (int tier = 1; tier <= type.maxTier(); tier++) {
            if (!crafted.contains(tier)) {
                missing.add(tier);
            }
        }
        return missing;
    }

    /** {@code 1-3, 5, 9-11} from sorted tiers. */
    static String runs(List<Integer> tiers) {
        final StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < tiers.size()) {
            int j = i;
            while (j + 1 < tiers.size() && tiers.get(j + 1) == tiers.get(j) + 1) {
                j++;
            }
            if (!out.isEmpty()) {
                out.append(", ");
            }
            out.append(tiers.get(i));
            if (j > i) {
                out.append('-').append(tiers.get(j));
            }
            i = j + 1;
        }
        return out.toString();
    }

    private static boolean isMaxed(CollectionProgressDto c) {
        return c.tier() != null && c.maxTier() != null && c.tier() >= c.maxTier();
    }

    private static long total(CollectionProgressDto c) {
        return c.total() == null ? 0 : c.total();
    }

    /** Share of the way to the next tier, from zero (the DTO has no previous threshold). */
    private static float share(CollectionProgressDto c) {
        if (c.nextTierAt() == null || c.nextTierAt() <= 0) {
            return isMaxed(c) ? 1f : 0f;
        }
        return (float) Math.min(1.0, (double) total(c) / c.nextTierAt());
    }

    private static String name(CollectionProgressDto c) {
        return c.name() != null ? c.name() : pretty(Objects.requireNonNullElse(c.id(), "?"));
    }

    private static String tier(CollectionProgressDto c) {
        if (c.tier() == null) {
            return "-";
        }
        return c.maxTier() == null ? Integer.toString(c.tier()) : c.tier() + " / " + c.maxTier();
    }

    /** {@code FARMING} / {@code INK_SACK:3} to {@code Farming} / {@code Ink Sack:3}. */
    private static String pretty(String id) {
        final String[] words = id.toLowerCase(Locale.ROOT).split("_");
        final StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
