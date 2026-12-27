package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.bi.BiQueryService;
import de.vantrex.skysens.client.bi.BiQueryService.Scope;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chips;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Kpi;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.KpiRow;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Note;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.NoteKind;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Row;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Skeleton;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Table;
import de.vantrex.skysens.client.features.bi.dashboard.NetworthTab.Settings;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.api.NetworthApiCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiPetDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiResponse;
import de.vantrex.skysens.shared.bi.api.NetworthCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthLatestResponse;
import de.vantrex.skysens.shared.bi.api.NetworthMemberDto;
import de.vantrex.skysens.shared.bi.api.NetworthValues;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * The Networth (API) sub-view of the Networth tab (T085): the networth the backend computes now from the Hypixel
 * profile API, next to what the tracker recorded, per category, so gaps in the recording show at once.
 * <p>
 * The backend answers {@code PENDING} while it asks Hypixel; this view then shows skeleton cards and asks again after
 * the answer's {@code retryAfter}. Nothing of the answer is stored or sent anywhere: it is only drawn.
 */
final class NetworthApiView {

    /** A category is "behind" when the API shows this much more than the tracker: at least 1M coins and 10 %. */
    private static final double GAP_MIN_COINS = 1_000_000;
    private static final double GAP_MIN_SHARE = 0.10;
    /** Reasons after which the view asks again by itself (after {@code retryAfter}). */
    private static final List<String> TRANSIENT = List.of(NetworthApi.REASON_THROTTLED, NetworthApi.REASON_DOWN,
            NetworthApi.REASON_NO_PRICES);
    private static final long MIN_POLL_MS = 1_000;
    private static final int PET_ROWS = 30;
    /** The ready view is rebuilt this often from the same answer (ages, the refresh chip); no new request. */
    private static final long REBUILD_MS = 5_000;

    private NetworthApiView() {
    }

    /** The requests of the view for one profile and member; polls the backend while it computes. */
    static final class Load {
        private final String profileId;
        private final @Nullable String member;
        private final Settings settings = Settings.current();
        private final CompletableFuture<NetworthLatestResponse> tracked;
        private CompletableFuture<NetworthApiResponse> api;
        private long nextPollAt;
        private @Nullable NetworthApiResponse lastSeen;
        private @Nullable NetworthTab.Result result;
        private long builtAt;

        Load(BiQueryService queries, String profileId, @Nullable String member) {
            this.profileId = profileId;
            this.member = member;
            this.tracked = queries.networthLatest(new Scope(profileId, null, null, member));
            this.api = queries.networthHypixel(profileId);
        }

        boolean matches(String profile, @Nullable String selectedMember) {
            return profileId.equals(profile) && Objects.equals(member, selectedMember);
        }

        /** Never blocks; the same result object until something changed. */
        NetworthTab.Result poll(BiQueryService queries, long now) {
            if (!api.isDone()) {
                return cached(lastSeen == null ? skeleton() : result);
            }
            if (api.isCompletedExceptionally()) {
                return new NetworthTab.Result(null, problem(api));
            }
            final NetworthApiResponse response = api.join();
            if (response != lastSeen) {
                lastSeen = response;
                result = null;
                final int retry = response.retryAfter() == null ? 2 : Math.max(1, response.retryAfter());
                nextPollAt = now + Math.max(MIN_POLL_MS, retry * 1000L);
            }
            final boolean pending = NetworthApi.PENDING.equals(response.status());
            final boolean transientFailure = NetworthApi.UNAVAILABLE.equals(response.status())
                    && TRANSIENT.contains(response.reason());
            if ((pending || transientFailure) && now >= nextPollAt) {
                api = queries.networthHypixel(profileId);
            }
            if (pending) {
                return cached(skeleton());
            }
            if (NetworthApi.UNAVAILABLE.equals(response.status())) {
                return cached(unavailable(response, now));
            }
            if (!tracked.isDone()) {
                return cached(skeleton());
            }
            // the tracked side may fail (no data yet is not a failure): the API side still shows
            final NetworthLatestResponse trackedResponse = tracked.isCompletedExceptionally() ? null : tracked.join();
            if (result == null || now - builtAt >= REBUILD_MS) {
                result = ready(response, trackedResponse, now);
                builtAt = now;
            }
            return result;
        }

        private NetworthTab.Result cached(@Nullable NetworthTab.Result fresh) {
            if (result == null && fresh != null) {
                result = fresh;
            }
            return result == null ? new NetworthTab.Result(null, null) : result;
        }

        private static BiQueryService.QueryException problem(CompletableFuture<?> future) {
            try {
                future.join();
            } catch (RuntimeException e) {
                final BiQueryService.QueryException problem = BiQueryService.problemOf(e);
                if (problem != null) {
                    return problem;
                }
            }
            return new BiQueryService.QueryException(BiQueryService.Problem.UNREACHABLE, "request failed");
        }

        // ---------------------------------------------------------------- states

        private NetworthTab.Result skeleton() {
            final List<Block> out = new ArrayList<>();
            out.add(NetworthTab.viewChips());
            out.add(new Note("Asking Hypixel...", "The backend is reading this profile from the Hypixel API and "
                    + "valuing it. This takes a few seconds.", NoteKind.INFO));
            out.add(new Skeleton("", 4, true));
            out.add(new Skeleton("By category: API and tracked", 10, false));
            return new NetworthTab.Result(out, null);
        }

        private NetworthTab.Result unavailable(NetworthApiResponse response, long now) {
            final List<Block> out = new ArrayList<>();
            out.add(NetworthTab.viewChips());
            final String reason = response.reason() == null ? NetworthApi.REASON_ERROR : response.reason();
            final String retry = response.retryAfter() == null ? ""
                    : " SkySens asks again in about " + Format.duration(Math.max(1, nextPollAt - now)) + ".";
            final Note note = switch (reason) {
                case NetworthApi.REASON_DISABLED -> new Note("Networth (API) is off on this backend",
                        "The backend has no Hypixel API key, so it can't read profiles from the Hypixel API. The "
                                + "tracked networth still works.", NoteKind.INFO);
                case NetworthApi.REASON_KEY_INVALID -> new Note("Hypixel refused the backend's key",
                        "The backend's Hypixel API key doesn't work right now. Try again later.", NoteKind.WARNING);
                case NetworthApi.REASON_THROTTLED -> new Note("Hypixel API busy",
                        "The backend has used its share of Hypixel API requests for the moment." + retry,
                        NoteKind.WARNING);
                case NetworthApi.REASON_DOWN -> new Note("Hypixel API not reachable",
                        "The backend can't reach the Hypixel API right now." + retry, NoteKind.WARNING);
                case NetworthApi.REASON_NO_PRICES -> new Note("Prices not loaded yet",
                        "The backend has just started and has no prices yet." + retry, NoteKind.INFO);
                case NetworthApi.REASON_NOT_FOUND -> new Note("Profile not found",
                        "Hypixel doesn't list you on this profile. If you just created or joined it, try again in "
                                + "a few minutes.", NoteKind.WARNING);
                default -> new Note("Couldn't compute the networth",
                        "Something went wrong while reading or valuing this profile. Try again in a moment.",
                        NoteKind.WARNING);
            };
            out.add(note);
            if (!TRANSIENT.contains(reason) && !NetworthApi.REASON_DISABLED.equals(reason)) {
                out.add(new Chips("", List.of(new Chip("Try again", false, NetworthTab::bump))));
            }
            return new NetworthTab.Result(out, null);
        }

        // ---------------------------------------------------------------- ready

        private NetworthTab.Result ready(NetworthApiResponse response, @Nullable NetworthLatestResponse trackedNow,
                                         long now) {
            final List<Block> out = new ArrayList<>();
            out.add(NetworthTab.viewChips());
            out.add(NetworthTab.priceChips(settings));
            out.add(NetworthTab.cosmeticChips(settings));
            out.add(NetworthTab.soulboundChips(settings));

            final List<NetworthApiMemberDto> members = response.members() == null ? List.of() : response.members();
            final boolean coop = QueryParams.MEMBER_ALL.equals(member);
            final List<NetworthApiMemberDto> chosen = chosen(members);
            if (chosen.isEmpty()) {
                out.add(new Note("Member not on this profile", "Hypixel's API doesn't list this member on the "
                        + "profile any more.", NoteKind.INFO));
                return new NetworthTab.Result(out, null);
            }
            // the comparison with the tracker: own values always, another member's only if they share with you
            final List<NetworthApiMemberDto> compared = chosen.stream().filter(NetworthApiMemberDto::shared).toList();
            final boolean compare = !compared.isEmpty();
            final boolean partly = compare && compared.size() < chosen.size();
            final Map<String, ApiCategory> api = combine(chosen);
            final Map<String, ApiCategory> apiCompared = partly ? combine(compared) : api;
            final Map<String, NetworthValues> trackedValues = new LinkedHashMap<>();
            if (compare && trackedNow != null && trackedNow.categories() != null) {
                for (NetworthCategoryDto c : trackedNow.categories()) {
                    if (c.values() != null) {
                        trackedValues.put(c.category(), c.values());
                    }
                }
            }

            final double apiTotal = total(api);
            final double comparedTotal = total(apiCompared);
            double trackedTotal = 0;
            for (NetworthValues v : trackedValues.values()) {
                trackedTotal += settings.pick(v);
            }
            final long fetchedAt = response.fetchedAt() == null ? now : response.fetchedAt();
            final List<Kpi> kpis = new ArrayList<>();
            kpis.add(new Kpi("Networth (API)", Format.compact(apiTotal), settings.insta() ? "insta buy" : "buy order"));
            if (compare) {
                kpis.add(new Kpi("Tracked", trackedValues.isEmpty() ? "-" : Format.compact(trackedTotal),
                        trackedValues.isEmpty() ? "nothing recorded yet" : partly ? "members who share" : "last readings"));
                kpis.add(new Kpi("Not tracked", trackedValues.isEmpty() ? "-"
                        : Format.signedCoins(comparedTotal - trackedTotal), "API minus tracked"));
            }
            kpis.add(new Kpi("Hypixel data", NetworthTab.age(now, fetchedAt) + " ago",
                    response.profileName() == null ? null : "profile " + response.profileName()));
            out.add(new KpiRow(kpis));
            if (!compare) {
                out.add(new Note("API values only", "This member doesn't share this profile with you in SkySens, so "
                        + "only Hypixel's API values are shown, without the tracker comparison.", NoteKind.INFO));
            }

            final List<Row> rows = new ArrayList<>();
            final List<String> hints = new ArrayList<>();
            final List<String> apiOff = new ArrayList<>();
            double max = 1;
            for (ApiCategory c : api.values()) {
                if (c.values() != null) {
                    max = Math.max(max, settings.pick(c.values()));
                }
            }
            for (Map.Entry<String, ApiCategory> e : api.entrySet()) {
                final String category = e.getKey();
                final ApiCategory c = e.getValue();
                final boolean other = NetworthApi.CATEGORY_OTHER.equals(category);
                final List<String> cells = new ArrayList<>();
                cells.add(NetworthTab.pretty(category));
                if (c.values() == null) {
                    final boolean off = NetworthApi.STATE_API_OFF.equals(c.state());
                    if (off) {
                        apiOff.add(NetworthTab.pretty(category));
                    }
                    cells.add(off ? "API off" : "not fetched");
                    if (partly) {
                        cells.add("-");
                    }
                    if (compare) {
                        final NetworthValues t = trackedValues.get(category);
                        cells.add(other ? "not tracked" : t == null ? "-" : Format.compact(settings.pick(t)));
                        cells.add("-");
                    }
                    rows.add(new Row(cells, -1f));
                    continue;
                }
                final double apiValue = settings.pick(c.values());
                cells.add(Format.compact(apiValue));
                if (compare) {
                    final ApiCategory cc = apiCompared.get(category);
                    final double comparedValue = cc == null || cc.values() == null ? 0 : settings.pick(cc.values());
                    if (partly) {
                        cells.add(Format.compact(comparedValue));
                    }
                    final NetworthValues t = trackedValues.get(category);
                    final double trackedValue = t == null ? 0 : settings.pick(t);
                    cells.add(other ? "not tracked" : t == null ? "-" : Format.compact(trackedValue));
                    final double gap = comparedValue - trackedValue;
                    cells.add(other ? "-" : Format.signedCoins(gap));
                    if (!other && gap >= GAP_MIN_COINS && gap >= GAP_MIN_SHARE * comparedValue) {
                        hints.add(NetworthTab.pretty(category) + ": " + Format.compact(gap) + " more in the API. "
                                + hint(category));
                    }
                }
                rows.add(new Row(cells, (float) Math.min(1, apiValue / max)));
            }
            final List<String> headers = new ArrayList<>(List.of("Category", partly ? "API (all)" : "API"));
            if (partly) {
                headers.add("API (sharing)");
            }
            if (compare) {
                headers.add("Tracked");
                headers.add("Gap");
            }
            out.add(new Table(compare ? "By category: API and tracked" : "By category (API)", headers, rows,
                    "Nothing to show"));
            if (compare && !hints.isEmpty()) {
                out.add(new Note("Where the tracker is behind", String.join("  ", hints), NoteKind.WARNING));
            } else if (compare && !trackedValues.isEmpty()) {
                out.add(new Note("The tracker is complete", "No category is far below the API's value.",
                        NoteKind.INFO));
            }
            if (!apiOff.isEmpty()) {
                out.add(new Note("Hidden by API settings", String.join(", ", apiOff) + ": "
                        + (coop || chosen.size() > 1 || !chosen.getFirst().self() ? "a member's" : "your")
                        + " SkyBlock API settings hide this (SkyBlock Menu, Settings, API Settings). It is not "
                        + "counted above.", NoteKind.INFO));
            }
            if (coop) {
                membersTable(out, members, trackedNow);
            }
            petsTable(out, chosen, coop);
            // before expiresAt the backend answers the same values again, after it Hypixel is asked anew
            out.add(new Chips("", List.of(new Chip(response.expiresAt() != null && now >= response.expiresAt()
                    ? "Ask Hypixel again" : "Reload", false, NetworthTab::bump))));
            out.add(new Note("About these numbers", "Computed by SkySens' backend from the Hypixel API with the same "
                    + "prices and rules as the tracker; nothing of it is stored. Hypixel's data is its last save of "
                    + "the profile (it can lag behind what you see in game), and the backend reuses an answer for 2 "
                    + "minutes. The tracked side is the last reading of each container; it is compared only for you "
                    + "and members who share the profile with you.", NoteKind.INFO));
            return new NetworthTab.Result(out, null);
        }

        private double total(Map<String, ApiCategory> categories) {
            double sum = 0;
            for (ApiCategory c : categories.values()) {
                if (c.values() != null) {
                    sum += settings.pick(c.values());
                }
            }
            return sum;
        }

        /** Co-op: every member's API networth, and their tracked total if they share (or it is you). */
        private void membersTable(List<Block> out, List<NetworthApiMemberDto> members,
                                  @Nullable NetworthLatestResponse trackedNow) {
            final Map<String, NetworthValues> tracked = new LinkedHashMap<>();
            if (trackedNow != null && trackedNow.members() != null) {
                for (NetworthMemberDto m : trackedNow.members()) {
                    if (m.member() != null && m.totals() != null) {
                        tracked.put(m.member().toLowerCase(Locale.ROOT), m.totals());
                    }
                }
            }
            double max = 1;
            for (NetworthApiMemberDto m : members) {
                if (m.totals() != null) {
                    max = Math.max(max, settings.pick(m.totals()));
                }
            }
            final List<Row> rows = new ArrayList<>();
            for (NetworthApiMemberDto m : members) {
                final double value = m.totals() == null ? 0 : settings.pick(m.totals());
                final NetworthValues t = tracked.get(m.member().toLowerCase(Locale.ROOT));
                final String trackedCell = !m.shared() ? "not shared" : t == null ? "-" : Format.compact(settings.pick(t));
                final String name = (m.name() == null ? NetworthTab.shortId(m.member()) : m.name())
                        + (m.self() ? " (you)" : "");
                rows.add(new Row(List.of(name, Format.compact(value), trackedCell), (float) (value / max)));
            }
            out.add(new Table("Co-op members", List.of("Member", "API", "Tracked"), rows, "No members"));
        }

        /** The pets of the chosen members, most valuable first (under the current switches). */
        private void petsTable(List<Block> out, List<NetworthApiMemberDto> chosen, boolean coop) {
            record OwnedPet(NetworthApiPetDto pet, String owner) {
            }
            final List<OwnedPet> pets = new ArrayList<>();
            for (NetworthApiMemberDto m : chosen) {
                final String owner = m.name() == null ? NetworthTab.shortId(m.member()) : m.name();
                for (NetworthApiPetDto pet : m.pets() == null ? List.<NetworthApiPetDto>of() : m.pets()) {
                    pets.add(new OwnedPet(pet, owner));
                }
            }
            pets.sort(Comparator.comparingDouble((OwnedPet p) -> petValue(p.pet())).reversed());
            final double max = pets.isEmpty() ? 1 : Math.max(1, petValue(pets.getFirst().pet()));
            final List<Row> rows = new ArrayList<>();
            for (int i = 0; i < Math.min(PET_ROWS, pets.size()); i++) {
                final NetworthApiPetDto pet = pets.get(i).pet();
                final double value = petValue(pet);
                final List<String> cells = new ArrayList<>();
                cells.add(petLabel(pet));
                if (coop) {
                    cells.add(pets.get(i).owner());
                }
                cells.add(pet.heldItem() == null ? "-" : NetworthTab.pretty(pet.heldItem()));
                cells.add(pet.skin() == null ? "-" : NetworthTab.pretty(pet.skin()));
                cells.add(pet.unpriced() ? "?" : Format.compact(value));
                rows.add(new Row(cells, (float) Math.min(1, value / max)));
            }
            if (pets.size() > PET_ROWS) {
                rows.add(new Row(List.of("+" + (pets.size() - PET_ROWS) + " more"), -2f));
            }
            out.add(new Table("Pets (API)", coop ? List.of("Pet", "Owner", "Held item", "Skin", "Value")
                    : List.of("Pet", "Held item", "Skin", "Value"), rows, "No pets"));
        }

        /** A pet's value under the switches (a soulbound pet is 0 with soulbound items left out). */
        private double petValue(NetworthApiPetDto pet) {
            if (!settings.soulbound() && pet.soulbound()) {
                return 0;
            }
            return settings.cosmetics() ? (settings.insta() ? pet.valueIb() : pet.valueBo())
                    : (settings.insta() ? pet.ncIb() : pet.ncBo());
        }

        private static String petLabel(NetworthApiPetDto pet) {
            final String name = pet.name() != null ? pet.name()
                    : NetworthTab.pretty(pet.tier() == null ? pet.type() : pet.tier() + "_" + pet.type());
            final StringBuilder out = new StringBuilder();
            if (pet.level() != null) {
                out.append("[Lvl ").append(pet.level()).append("] ");
            }
            out.append(name);
            if (pet.active()) {
                out.append(" (active)");
            }
            return out.toString();
        }

        /** The members the selector picks: me, one member, or all shown (co-op). */
        private List<NetworthApiMemberDto> chosen(List<NetworthApiMemberDto> members) {
            if (member == null) {
                return members.stream().filter(NetworthApiMemberDto::self).toList();
            }
            if (QueryParams.MEMBER_ALL.equals(member)) {
                return members;
            }
            return members.stream().filter(m -> member.equalsIgnoreCase(m.member())).toList();
        }
    }

    /** One category over the chosen members: values summed (the co-op bank once), or why there are none. */
    private record ApiCategory(String state, @Nullable NetworthValues values) {
    }

    /** Sums the members' categories; a category hidden for a member is "API off" in the sum only if none has it. */
    private static Map<String, ApiCategory> combine(List<NetworthApiMemberDto> members) {
        final Map<String, ApiCategory> out = new LinkedHashMap<>();
        for (NetworthApiMemberDto m : members) {
            for (NetworthApiCategoryDto c : m.categories() == null ? List.<NetworthApiCategoryDto>of()
                    : m.categories()) {
                final ApiCategory current = out.get(c.category());
                if (c.values() == null) {
                    if (current == null) {
                        out.put(c.category(), new ApiCategory(c.state(), null));
                    }
                    continue;
                }
                if (current == null || current.values() == null) {
                    out.put(c.category(), new ApiCategory(NetworthApi.STATE_OK, c.values()));
                } else if (!NetworthCategories.BANK_COOP.equals(c.category())) {
                    out.put(c.category(), new ApiCategory(NetworthApi.STATE_OK, add(current.values(), c.values())));
                }
            }
        }
        return out;
    }

    private static NetworthValues add(NetworthValues a, NetworthValues b) {
        return new NetworthValues(a.valueBo() + b.valueBo(), a.valueIb() + b.valueIb(), a.ncBo() + b.ncBo(),
                a.ncIb() + b.ncIb(), a.sbBo() + b.sbBo(), a.sbIb() + b.sbIb(), a.ncSbBo() + b.ncSbBo(),
                a.ncSbIb() + b.ncSbIb());
    }

    /** What to do so the tracker sees a category. */
    private static String hint(String category) {
        return switch (category) {
            case NetworthCategories.ACCESSORIES -> "Open your accessory bag (every page).";
            case NetworthCategories.ENDER_CHEST -> "Open every ender chest page.";
            case NetworthCategories.BACKPACKS -> "Open each backpack.";
            case NetworthCategories.WARDROBE -> "Open the wardrobe (every page).";
            case NetworthCategories.PETS -> "Open the pets menu (every page).";
            case NetworthCategories.SACKS -> "Open your sacks.";
            case NetworthCategories.MUSEUM -> "Open the museum categories.";
            case NetworthCategories.PERSONAL_VAULT -> "Open the personal vault.";
            case NetworthCategories.QUIVER -> "Open the quiver.";
            case NetworthCategories.EQUIPMENT -> "Open Your Equipment and Stats.";
            case NetworthCategories.FISHING_BAG, NetworthCategories.POTION_BAG, NetworthCategories.ESSENCE,
                 NetworthCategories.BANK_COOP, NetworthCategories.BANK_PERSONAL ->
                    "SkySens doesn't read this yet.";
            default -> "It updates by itself while you play; Hypixel's copy may be older or newer.";
        };
    }
}
