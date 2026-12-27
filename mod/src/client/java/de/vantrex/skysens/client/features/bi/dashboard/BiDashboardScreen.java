package de.vantrex.skysens.client.features.bi.dashboard;

import de.vantrex.skysens.client.bi.BiQueryService;
import de.vantrex.skysens.client.bi.BiQueryService.Problem;
import de.vantrex.skysens.client.bi.BiQueryService.QueryException;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.bi.BiStatus;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Block;
import de.vantrex.skysens.client.features.bi.dashboard.Blocks.Chip;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.coop.CoopMemberTracker;
import de.vantrex.skysens.client.skyblock.coop.CoopRepository;
import de.vantrex.skysens.client.skyblock.patchnotes.PatchNotesFeed;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.ui.SkysensConfigScreen;
import de.vantrex.skysens.client.ui.render.RenderUtil;
import de.vantrex.skysens.client.ui.render.Theme;
import de.vantrex.skysens.client.ui.render.UiScale;
import de.vantrex.skysens.client.ui.render.UiText;
import de.vantrex.skysens.client.ui.widget.ConfirmButtons;
import de.vantrex.skysens.client.ui.widget.OptionWidget;
import de.vantrex.skysens.shared.bi.api.CoopMemberDto;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.ProfileDto;
import de.vantrex.skysens.shared.bi.api.QueryParams;
import de.vantrex.skysens.shared.bi.event.EventValidator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * The in-game BI dashboard ({@code /skysens bi}). Same window, sidebar and theme as the config screen: the tabs in
 * the sidebar, the upload status and "Delete my data..." in its footer, range, member and profile above the content.
 * The member selector (own data, co-op total, each member who shares) appears on a single profile that someone shares
 * with the player; the Co-op tab shows who shares and one row per member.
 * <p>
 * Every number comes from the backend through {@link BiQueryService} (requests run off the client thread; this
 * screen only polls futures), except the "Session" range, which reads the local {@code BiSessionCache} and says so.
 * The screen never blocks: with BI off, the backend down or no login it shows that state instead of data.
 * The one exception to "BI off = no network" is the Collections tab ({@link CollectionsTab}): it logs in and asks the
 * backend, which reads the Hypixel API. The mod itself never talks to Hypixel.
 */
public final class BiDashboardScreen extends Screen {

    private static final int NAV_ITEM_H = 20;
    private static final int NAV_TOP_OFFSET = 46;
    private static final int FOOTER_H = 56;
    private static final int NAV_GAP = 2;
    private static final int NAV_FADE_H = 10;
    private static final int TOOLBAR_H = DashboardLayout.LINE_H;
    private static final int PROFILE_W = DashboardLayout.PROFILE_W;
    private static final int MEMBER_W = DashboardLayout.MEMBER_W;
    private static final String LOCAL_NOTE = "Local, this session";
    private static final int SCROLLBAR_W = 3;
    /** Width of the centred cards: the states (loading, problem) and a page with only a message. */
    private static final int MESSAGE_W = 320;
    private static final int DIALOG_W = 280;
    private static final int DIALOG_PAD = 12;
    private static final int DIALOG_BTN_H = 18;
    private static final long DELETE_DELAY_MS = 5_000L;
    /** How often the session view re-reads the local cache. */
    private static final long LOCAL_REFRESH_MS = 1_000L;
    /** How often a state that needs no network (BI off, no login, bad URL) is checked again. */
    private static final long CHEAP_RETRY_MS = 2_000L;
    /** How often an unreachable backend is asked again on its own (Retry asks at once). */
    private static final long UNREACHABLE_RETRY_MS = 30_000L;

    // remembered across openings
    private static DashboardTabs lastTab = DashboardTabs.OVERVIEW;
    private static DashboardRange lastRange = DashboardRange.WEEK;
    /** The last applied custom range, to fill the custom range popover while a preset is selected. */
    private static @Nullable DashboardRange lastCustom;
    /** Selected profile: a profile UUID, {@code "unknown"}, or null = all profiles. */
    private static @Nullable String lastProfile;
    private static boolean profileChosen;
    /** Selected member: null = own data, {@code "ALL"} = co-op total, or a member UUID. Only on a single profile. */
    private static @Nullable String lastMember;

    private final @Nullable Screen parent;
    private final BlockRenderer.Tooltip tooltip = new BlockRenderer.Tooltip();
    private final List<Hit> hits = new ArrayList<>();

    private DashboardTabs tab = lastTab;
    private DashboardRange range = lastRange;
    private @Nullable String profile = profileChosen ? lastProfile : null;
    /** The current-profile default is applied at most once per opened screen. */
    private boolean profileDefaultApplied;
    private @Nullable String member = lastMember;

    private @Nullable CompletableFuture<List<ProfileDto>> profiles;
    private long profilesAskedAt;
    private @Nullable DashboardData.Load load;
    private @Nullable CoopTab.Load coopLoad;
    private @Nullable NetworthTab.Load networthLoad;
    private @Nullable NetworthApiView.Load networthApiLoad;
    /** The {@link NetworthTab#version()} the shown Networth blocks were loaded for. */
    private int networthVersion = NetworthTab.version();
    /** Sharing state of {@link #coopStateProfile}, for the member selector. */
    private @Nullable CompletableFuture<CoopStateDto> coopState;
    private @Nullable String coopStateProfile;
    private long loadStartedAt;
    /** The {@link TrackersTab#version()} the shown Trackers data was loaded for. */
    private int trackerVersion = TrackersTab.version();
    private @Nullable List<Block> blocks;
    private long blocksBuiltAt;
    private @Nullable QueryException problem;
    /** Collections tab: ask the backend if the last answer allows it (tab opened, screen opened, Refresh). */
    private boolean collectionsWanted = true;
    /** The {@link CollectionsTab.State#version()} the shown blocks were built from, -1 = none. */
    private int collectionsVersion = -1;
    /** The {@link PatchRadarTab#version()} and feed version the shown Patch radar blocks were built from. */
    private int patchRadarVersion = -1;
    private int patchRadarFeedVersion = -1;
    private int collectionsCostVersion = CollectionsTab.costVersion();
    private @Nullable CollectionsTab.State collections;

    private boolean profileMenuOpen;
    private boolean memberMenuOpen;
    private boolean customOpen;
    private final CustomRangeEditor customEditor = new CustomRangeEditor(this::applyCustom, () -> customOpen = false);
    /** Top left of the range bar's "Custom" segment in the last frame (the popover opens below it). */
    private int customSegX;
    private int customSegY;
    /** The toolbar of this frame, null on the tabs without a range. */
    private @Nullable DashboardLayout.Toolbar toolbar;
    /** The selectors as drawn last frame, null when not shown; their menus open below them. */
    private @Nullable Box profileBox;
    private @Nullable Box memberBox;
    /** The sidebar's tab list, scrolled when the window is too low for all tabs. */
    private float navScroll;
    private float navScrollTarget;
    private boolean deleteOpen;
    private long deleteOpenedAt;
    private @Nullable CompletableFuture<Long> deleting;
    private @Nullable String deleteResult;
    private boolean deleteFailed;

    // geometry (virtual units, see UiScale)
    private int sw, sh;
    private int winX, winY, winW, winH;
    private int sidebarW;
    private int vx, vy, vw, vh;
    private int toolbarY;

    private float scroll;
    private float scrollTarget;
    private float maxScroll;
    private long lastFrame = -1;
    private boolean draggingBar;
    /** Where inside the thumb the scrollbar was grabbed. */
    private double barGrabOffset;

    /** Where a toolbar dropdown was drawn. */
    private record Box(int x, int y, int w) {
    }

    /** A clickable rectangle of the last frame. */
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return RenderUtil.inside(mx, my, x, y, w, h);
        }
    }

    private BiDashboardScreen(@Nullable Screen parent, boolean confirmDelete) {
        super(Component.literal("SkySens BI"));
        this.parent = parent;
        Theme.loadFromConfig();
        UiText.loadFromConfig();
        if (confirmDelete) {
            openDelete();
        }
    }

    /** Opens the dashboard on the client thread; {@code confirmDelete} opens the delete confirmation right away. */
    /** Opens the dashboard on the Patch radar tab (the patch radar alert's link, {@code /skysens bi patchradar}). */
    public static void openPatchRadar() {
        final Minecraft client = Minecraft.getInstance();
        client.schedule(() -> {
            lastTab = DashboardTabs.PATCH_RADAR;
            final Screen current = client.gui.screen();
            if (current instanceof BiDashboardScreen dashboard) {
                dashboard.selectTab(DashboardTabs.PATCH_RADAR);
                return;
            }
            final Screen parent = current instanceof ChatScreen ? null : current;
            client.gui.setScreen(new BiDashboardScreen(parent, false));
        });
    }

    public static void open(boolean confirmDelete) {
        final Minecraft client = Minecraft.getInstance();
        client.schedule(() -> {
            final Screen current = client.gui.screen();
            if (current instanceof BiDashboardScreen dashboard) {
                if (confirmDelete) {
                    dashboard.openDelete();
                }
                return;
            }
            final Screen parent = current instanceof ChatScreen ? null : current;
            client.gui.setScreen(new BiDashboardScreen(parent, confirmDelete));
        });
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void init() {
        UiScale.begin();
        sw = UiScale.width();
        sh = UiScale.height();
        winW = Math.min(sw - 32, 820);
        winH = Math.min(sh - 32, 460);
        winX = (sw - winW) / 2;
        winY = (sh - winH) / 2;
        sidebarW = Mth.clamp(winW / 4, 100, Theme.SIDEBAR_WIDTH);
        vx = winX + 2 + sidebarW;
        toolbarY = winY + Theme.HEADER_HEIGHT + 9;
        vy = toolbarY + TOOLBAR_H + 8;
        vw = winX + winW - 1 - vx;
        vh = winY + winH - 1 - vy;
        revealTab();
        navScroll = navScrollTarget;
        // also runs when coming back from the BI options: BI or the backend URL may have changed (results are
        // cached, so this costs no request when nothing changed)
        load = null;
        coopLoad = null;
        networthLoad = null;
        networthApiLoad = null;
        blocks = null;
        profiles = null;
        coopState = null;
        collectionsWanted = true;
        collectionsVersion = -1;
        draggingBar = false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        lastTab = tab;
        lastRange = range;
        lastProfile = profile;
        lastMember = member;
        UiScale.end();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Theme.update();
        super.extractBackground(g, mouseX, mouseY, partialTick);
        g.fill(0, 0, width, height, Theme.BACKDROP);
    }

    // ------------------------------------------------------------------ data

    private @Nullable BiQueryService queries() {
        return BiRecorder.getInstance().queries();
    }

    /** Starts (or keeps) the requests for the current tab, range and profile; never waits. */
    private void updateData() {
        final long now = System.currentTimeMillis();
        applyDefaultProfile();
        if (tab == DashboardTabs.TRACKERS && trackerVersion != TrackersTab.version()) {
            // another tracker or key was picked: its own requests
            trackerVersion = TrackersTab.version();
            reload();
        }
        if (tab == DashboardTabs.COLLECTIONS) {
            updateCollectionsTab(now);
            return;
        }
        if (tab == DashboardTabs.PATCH_RADAR) {
            updatePatchRadarTab(now);
            return;
        }
        if (tab == DashboardTabs.NETWORTH && networthVersion != NetworthTab.version()) {
            // a switch changed: the item list is asked again, the rest comes from the cache
            networthVersion = NetworthTab.version();
            networthLoad = null;
            networthApiLoad = null;
            blocks = null;
            problem = null;
        }
        if (tab == DashboardTabs.NETWORTH && range.local()) {
            blocks = NetworthTab.noSession();
            problem = null;
            return;
        }
        if (tab == DashboardTabs.COOP && range.local()) {
            if (blocks == null) {
                blocks = tab.blocks(new DashboardData.LocalView(BiRecorder.getInstance().cache()), range);
                problem = null;
            }
            return;
        }
        if (range.local()) {
            if (blocks == null || now - blocksBuiltAt > LOCAL_REFRESH_MS) {
                blocks = tab.blocks(new DashboardData.LocalView(BiRecorder.getInstance().cache()), range);
                blocksBuiltAt = now;
                problem = null;
            }
            return;
        }
        final BiQueryService queries = queries();
        if (queries == null) {
            return;
        }
        if (profilesDue(now)) {
            profiles = queries.profiles();
            profilesAskedAt = now;
        }
        if (tab == DashboardTabs.COOP) {
            updateCoopTab(queries, now);
            return;
        }
        if (tab == DashboardTabs.NETWORTH) {
            updateNetworthTab(queries, now);
            return;
        }
        if (load == null) {
            load = new DashboardData.Load(queries, range, profile, effectiveMember(), tab.needs(), now);
            loadStartedAt = now;
        }
        final DashboardData.State state = load.poll();
        if (state.loading()) {
            return;
        }
        if (state.problem() != null) {
            problem = state.problem();
            blocks = null;
            final long wait = problem.problem() == Problem.UNREACHABLE || problem.problem() == Problem.REFUSED
                    ? UNREACHABLE_RETRY_MS : CHEAP_RETRY_MS;
            if (now - loadStartedAt > wait) {
                load = null; // failures are not cached: the next frame asks again
            }
            return;
        }
        if (blocks == null || problem != null) {
            problem = null;
            blocks = tab.blocks(Objects.requireNonNull(state.view()), range);
        }
    }

    /** Whether the profile list has to be asked for: never asked, or failed long enough ago. */
    private boolean profilesDue(long now) {
        final CompletableFuture<List<ProfileDto>> future = profiles;
        if (future == null) {
            return true;
        }
        if (!future.isCompletedExceptionally()) {
            return false;
        }
        final Problem failed = DashboardData.Load.problemOf(future).problem();
        final long wait = failed == Problem.UNREACHABLE || failed == Problem.REFUSED
                ? UNREACHABLE_RETRY_MS : CHEAP_RETRY_MS;
        return now - profilesAskedAt > wait;
    }

    /**
     * No single profile is selected on a tab that needs one: a button per known profile, or the loading or problem
     * state of the profile list.
     */
    private void showProfileChoice(Function<List<Chip>, List<Block>> pickProfile) {
        final CompletableFuture<List<ProfileDto>> future = profiles;
        blocks = null;
        if (future == null || !future.isDone()) {
            return; // the first load shows the loading state; a retry keeps showing the last problem
        }
        if (future.isCompletedExceptionally()) {
            problem = DashboardData.Load.problemOf(future);
            return;
        }
        problem = null;
        final List<Chip> choices = new ArrayList<>();
        for (ProfileDto dto : profileList()) {
            final String id = dto.profileId();
            if (isProfileId(id)) {
                choices.add(new Chip(profileLabel(id), false, () -> selectProfile(id)));
            }
        }
        blocks = pickProfile.apply(choices);
    }

    /** The Networth tab: its own requests for the selected profile and member ({@link NetworthTab}). */
    private void updateNetworthTab(BiQueryService queries, long now) {
        if (!isProfileId(profile)) {
            showProfileChoice(NetworthTab::pickProfile);
            return;
        }
        if (NetworthTab.apiView()) {
            updateNetworthApiView(queries, now);
            return;
        }
        if (networthLoad == null) {
            networthLoad = new NetworthTab.Load(queries, range, profile, effectiveMember(), coopSize(profile), now);
            loadStartedAt = now;
        }
        final NetworthTab.Result result = networthLoad.poll();
        if (result.loading()) {
            return;
        }
        if (result.problem() != null) {
            problem = result.problem();
            blocks = null;
            final long wait = problem.problem() == Problem.UNREACHABLE || problem.problem() == Problem.REFUSED
                    ? UNREACHABLE_RETRY_MS : CHEAP_RETRY_MS;
            if (now - loadStartedAt > wait) {
                networthLoad = null;
            }
            return;
        }
        if (blocks == null || problem != null) {
            problem = null;
            blocks = result.blocks();
        }
    }

    /** The Networth (API) sub-view ({@link NetworthApiView}): polls the backend while it computes. */
    private void updateNetworthApiView(BiQueryService queries, long now) {
        final String selectedProfile = Objects.requireNonNull(profile);
        if (networthApiLoad == null || !networthApiLoad.matches(selectedProfile, effectiveMember())) {
            networthApiLoad = new NetworthApiView.Load(queries, selectedProfile, effectiveMember());
            loadStartedAt = now;
        }
        final NetworthTab.Result result = networthApiLoad.poll(queries, now);
        if (result.loading()) {
            return;
        }
        if (result.problem() != null) {
            problem = result.problem();
            blocks = null;
            final long wait = problem.problem() == Problem.UNREACHABLE || problem.problem() == Problem.REFUSED
                    ? UNREACHABLE_RETRY_MS : CHEAP_RETRY_MS;
            if (now - loadStartedAt > wait) {
                networthApiLoad = null;
            }
            return;
        }
        problem = null;
        blocks = result.blocks();
    }

    /** The Co-op tab: its own requests for the selected profile ({@link CoopTab}). */
    private void updateCoopTab(BiQueryService queries, long now) {
        if (!isProfileId(profile)) {
            showProfileChoice(CoopTab::pickProfile);
            return;
        }
        if (coopLoad == null) {
            final User user = Minecraft.getInstance().getUser();
            coopLoad = new CoopTab.Load(queries, range, profile, user == null ? null : user.getProfileId(),
                    coopSize(profile), now);
            loadStartedAt = now;
        }
        final CoopTab.Result result = coopLoad.poll();
        if (result.loading()) {
            return;
        }
        if (result.problem() != null) {
            problem = result.problem();
            blocks = null;
            final long wait = problem.problem() == Problem.UNREACHABLE || problem.problem() == Problem.REFUSED
                    ? UNREACHABLE_RETRY_MS : CHEAP_RETRY_MS;
            if (now - loadStartedAt > wait) {
                coopLoad = null;
            }
            return;
        }
        if (blocks == null || problem != null) {
            problem = null;
            blocks = result.blocks();
        }
    }

    /**
     * The Collections tab: its own request through the shared backend login, also with BI off ({@link CollectionsTab}).
     * Range and member don't apply; the profile list (for the dropdown) only loads with BI on.
     */
    private void updateCollectionsTab(long now) {
        final BiQueryService queries = queries();
        if (queries != null && SkysensConfig.getInstance().biCategory.enabled && profilesDue(now)) {
            profiles = queries.profiles();
            profilesAskedAt = now;
        }
        final CollectionsTab.State state = CollectionsTab.poll(collectionsProfile(), collectionsWanted, now);
        collectionsWanted = false;
        collections = state;
        problem = null;
        // rebuilt every second too: the notes count down to the next ask
        if (state.version() != collectionsVersion || collectionsCostVersion != CollectionsTab.costVersion()
                || now - blocksBuiltAt > LOCAL_REFRESH_MS) {
            collectionsVersion = state.version();
            collectionsCostVersion = CollectionsTab.costVersion();
            blocks = CollectionsTab.build(state, SkysensConfig.getInstance().biCategory.enabled, now);
            blocksBuiltAt = now;
        }
    }

    /**
     * The Patch radar tab: the notes from {@link PatchNotesFeed} through
     * the shared backend login, also with BI off. Range and profile don't apply. Rebuilt every second (prices move).
     */
    private void updatePatchRadarTab(long now) {
        PatchRadarTab.poll(now);
        problem = null;
        final var snapshot = PatchNotesFeed.getInstance().snapshot();
        final int feedVersion = snapshot == null ? -1 : snapshot.version();
        if (blocks == null || PatchRadarTab.version() != patchRadarVersion || feedVersion != patchRadarFeedVersion
                || now - blocksBuiltAt > LOCAL_REFRESH_MS) {
            patchRadarVersion = PatchRadarTab.version();
            patchRadarFeedVersion = feedVersion;
            blocks = PatchRadarTab.build(now);
            blocksBuiltAt = now;
        }
    }

    /** The profile the Collections tab asks for: the selected one, else the one played now, else Hypixel's selected. */
    private @Nullable String collectionsProfile() {
        if (isProfileId(profile)) {
            return profile;
        }
        final String current = ProfileService.getInstance().getCurrentProfileId();
        return isProfileId(current) ? current : null;
    }

    private static boolean isProfileId(@Nullable String id) {
        return id != null && EventValidator.isUuid(id);
    }

    /**
     * Members of the profile's co-op including the player, as last read from the tab list on the private island, or
     * -1 if never read. Only for the "2 of 4 members share" line; nothing of it is sent anywhere.
     */
    private static int coopSize(String profileId) {
        CoopRepository.Coop coop = null;
        if (profileId.equalsIgnoreCase(ProfileService.getInstance().getCurrentProfileId())) {
            coop = CoopMemberTracker.getInstance().getCoop();
        } else if (RepositoryRegistry.COOP_REPOSITORY != null) {
            for (Map.Entry<String, CoopRepository.Coop> entry
                    : RepositoryRegistry.COOP_REPOSITORY.profiles.entrySet()) {
                if (profileId.equalsIgnoreCase(entry.getKey())) {
                    coop = entry.getValue();
                }
            }
        }
        return coop == null || coop.lastSeenAt <= 0 ? -1 : coop.members.size() + 1;
    }

    /** The member the queries use: only on a single profile, and never in the local session view. */
    private @Nullable String effectiveMember() {
        return range.local() || !isProfileId(profile) ? null : member;
    }

    /** Who shares the selected profile with the player (empty while unknown or on no single profile). */
    private List<CoopMemberDto> sharers() {
        final BiQueryService queries = queries();
        if (queries == null || !isProfileId(profile)) {
            return List.of();
        }
        if (coopState == null || !Objects.equals(coopStateProfile, profile)
                || (coopState.isCompletedExceptionally() && System.currentTimeMillis() - loadStartedAt > CHEAP_RETRY_MS)) {
            coopState = queries.coopState(profile);
            coopStateProfile = profile;
        }
        if (!coopState.isDone() || coopState.isCompletedExceptionally()) {
            return List.of();
        }
        final List<CoopMemberDto> list = coopState.join().sharedWithMe();
        return list == null ? List.of() : list;
    }

    private String memberLabel(@Nullable String id) {
        if (id == null) {
            return "Only me";
        }
        if (QueryParams.MEMBER_ALL.equals(id)) {
            return "Co-op total";
        }
        for (CoopMemberDto dto : sharers()) {
            if (id.equalsIgnoreCase(dto.uuid())) {
                return dto.name();
            }
        }
        return id.substring(0, Math.min(8, id.length()));
    }

    /** Forget the shown data and load again (tab, range, profile or member changed, or Refresh). */
    private void reload() {
        load = null;
        coopLoad = null;
        networthLoad = null; // the profile, member or range changed
        networthApiLoad = null;
        blocks = null;
        problem = null;
        collectionsVersion = -1;
        scroll = scrollTarget = 0;
    }

    private void refresh() {
        if (tab == DashboardTabs.COLLECTIONS) {
            collectionsWanted = true; // asks only if the last answer allows it
            return;
        }
        if (tab == DashboardTabs.PATCH_RADAR) {
            PatchRadarTab.poll(System.currentTimeMillis()); // at most every 30 s
            return;
        }
        final BiQueryService queries = queries();
        if (queries != null) {
            queries.refresh();
            queries.retryLogin();
        }
        profiles = null;
        coopState = null;
        reload();
    }

    private List<ProfileDto> profileList() {
        final CompletableFuture<List<ProfileDto>> future = profiles;
        if (future == null || !future.isDone() || future.isCompletedExceptionally()) {
            return List.of();
        }
        final List<ProfileDto> list = future.join();
        return list == null ? List.of() : list;
    }

    /**
     * Until the player picks a profile themselves: select the one they are on, as soon as the profile list has loaded
     * and the current profile id is known (retried every tick until then).
     */
    private void applyDefaultProfile() {
        if (profileChosen || profileDefaultApplied) {
            return;
        }
        final CompletableFuture<List<ProfileDto>> future = profiles;
        if (future == null || !future.isDone() || future.isCompletedExceptionally()) {
            return;
        }
        final List<ProfileDto> list = future.join();
        final String current = ProfileService.getInstance().getCurrentProfileId();
        if (list == null || current == null) {
            return;
        }
        profileDefaultApplied = true;
        for (ProfileDto dto : list) {
            if (current.equalsIgnoreCase(dto.profileId())) {
                profile = dto.profileId();
                member = null;
                reload();
                break;
            }
        }
    }

    private String profileLabel(@Nullable String id) {
        if (tab == DashboardTabs.COLLECTIONS && !isProfileId(id)) {
            return "Current profile";
        }
        if (id == null) {
            return "All profiles";
        }
        if (QueryParams.PROFILE_UNKNOWN.equals(id)) {
            return "Unknown profile";
        }
        for (ProfileDto dto : profileList()) {
            if (id.equals(dto.profileId())) {
                return dto.name() != null ? dto.name() : id.substring(0, 8);
            }
        }
        return id.substring(0, Math.min(8, id.length()));
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int rawMouseX, int rawMouseY, float partialTick) {
        final float f = UiScale.factor();
        final int realX = (int) (rawMouseX / f);
        final int realY = (int) (rawMouseY / f);
        final boolean modal = deleteOpen || profileMenuOpen || memberMenuOpen || customOpen;
        final int mouseX = modal ? -10000 : realX;
        final int mouseY = modal ? -10000 : realY;
        Theme.update();
        updateData();
        layoutToolbar();
        updateScroll();
        hits.clear();
        tooltip.clear();

        g.pose().pushMatrix();
        g.pose().scale(f, f);
        RenderUtil.shadow(g, winX, winY, winW, winH, Theme.WINDOW_RADIUS);
        RenderUtil.roundedRectWithBorder(g, winX, winY, winW, winH, Theme.WINDOW_RADIUS, Theme.PANEL, Theme.BORDER);
        renderSidebar(g, mouseX, mouseY);
        renderHeader(g, mouseX, mouseY);
        renderToolbar(g, mouseX, mouseY);
        renderContent(g, mouseX, mouseY);
        renderScrollbar(g, mouseX, mouseY);
        g.pose().popMatrix();

        g.nextStratum();
        g.pose().pushMatrix();
        g.pose().scale(f, f);
        if (!tooltip.lines.isEmpty()) {
            renderTooltip(g);
        }
        if (profileMenuOpen) {
            hits.clear(); // only the menu reacts
            renderProfileMenu(g, realX, realY);
        }
        if (memberMenuOpen) {
            hits.clear();
            renderMemberMenu(g, realX, realY);
        }
        if (customOpen) {
            hits.clear(); // the popover handles its own clicks
            final int px = Mth.clamp(customSegX, winX + 8, winX + winW - 8 - CustomRangeEditor.WIDTH);
            // never so tall that popupY would move it over the first toolbar line, where the selectors are
            customEditor.limitHeight(sh - 4 - (toolbarY + TOOLBAR_H + 3));
            customEditor.render(g, px, popupY(customSegY, customEditor.height()), realX, realY);
        }
        if (deleteOpen) {
            hits.clear();
            renderDeleteDialog(g, realX, realY);
        }
        g.pose().popMatrix();
    }

    private void updateScroll() {
        final long now = Util.getMillis();
        final float dt = lastFrame < 0 ? 16f : Math.min(100f, now - lastFrame);
        lastFrame = now;
        // the "No data" card replaces the blocks: nothing to scroll then
        final int contentH = blocks == null || (isEmpty() && !range.local()) ? 0
                : BlockRenderer.heightOf(blocks, blockWidth()) + 2 * Theme.CONTENT_PADDING;
        maxScroll = Math.max(0, contentH - vh);
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll);
        final float k = 1f - (float) Math.pow(0.001, dt / 250f);
        scroll += (scrollTarget - scroll) * k;
        if (Math.abs(scrollTarget - scroll) < 0.5f) {
            scroll = scrollTarget;
        }
        navScrollTarget = Mth.clamp(navScrollTarget, 0f, navMaxScroll());
        navScroll += (navScrollTarget - navScroll) * k;
        if (Math.abs(navScrollTarget - navScroll) < 0.5f) {
            navScroll = navScrollTarget;
        }
        navScroll = Mth.clamp(navScroll, 0f, navMaxScroll());
    }

    private int navTop() {
        return winY + NAV_TOP_OFFSET;
    }

    /** The room of the tab list: between the sidebar's title and its footer. */
    private int navViewHeight() {
        return winY + winH - 1 - FOOTER_H - navTop();
    }

    private int navContentHeight() {
        return DashboardLayout.listHeight(DashboardTabs.values().length, NAV_ITEM_H, NAV_GAP);
    }

    private int navMaxScroll() {
        return Math.max(0, navContentHeight() - navViewHeight());
    }

    private boolean overNav(double mx, double my) {
        return RenderUtil.inside(mx, my, winX + 1, navTop(), sidebarW, navViewHeight());
    }

    /** Scrolls the tab list so that the selected tab is in view. */
    private void revealTab() {
        navScrollTarget = DashboardLayout.reveal(Math.round(navScrollTarget), tab.ordinal(),
                DashboardTabs.values().length, NAV_ITEM_H, NAV_GAP, navViewHeight(), NAV_FADE_H);
    }

    private void renderSidebar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final int sx = winX + 1;
        if (Theme.style().sidebarBlock()) {
            RenderUtil.roundedRect(g, sx, winY + 1, sidebarW, winH - 2, Math.max(0, Theme.WINDOW_RADIUS - 1),
                    Theme.SIDEBAR, true, false, true, false);
        }
        RenderUtil.rect(g, sx + sidebarW, winY + 1, 1, winH - 2, lineColour());
        UiText.drawBrand(g, "SkySens", sx + 12, winY + 11, UiText.Weight.DISPLAY);
        UiText.draw(g, "BI Dashboard", sx + 12, winY + 28, Theme.TEXT_FAINT);

        final int navX = sx + 6;
        final int navW = sidebarW - 12;
        final int top = navTop();
        final int avail = navViewHeight();
        final int scrollPx = Math.round(navScroll);
        final boolean navHover = overNav(mouseX, mouseY);
        RenderUtil.scissor(g, sx, top, sidebarW, avail);
        int iy = top - scrollPx;
        for (DashboardTabs t : DashboardTabs.values()) {
            final boolean active = t == tab;
            final boolean hover = navHover && RenderUtil.inside(mouseX, mouseY, navX, iy, navW, NAV_ITEM_H);
            if (active) {
                RenderUtil.roundedRect(g, navX, iy, navW, NAV_ITEM_H, 4, Theme.ACCENT_SOFT);
                RenderUtil.roundedRect(g, navX, iy + 3, 2, NAV_ITEM_H - 6, 1, Theme.ACCENT);
            } else if (hover) {
                RenderUtil.roundedRect(g, navX, iy, navW, NAV_ITEM_H, 4, Theme.HOVER_OVERLAY);
            }
            final UiText.Weight weight = active ? UiText.Weight.SEMIBOLD : UiText.Weight.REGULAR;
            UiText.draw(g, UiText.ellipsize(t.title(), navW - 14, weight), navX + 8,
                    iy + (NAV_ITEM_H - UiText.lineHeight()) / 2 + 1, active || hover ? Theme.TEXT : Theme.TEXT_MUTED,
                    weight);
            // clickable only where it is visible, so a scrolled out tab never takes the footer's clicks
            final int hitTop = Math.max(iy, top);
            final int hitH = Math.min(iy + NAV_ITEM_H, top + avail) - hitTop;
            if (hitH > 0) {
                hits.add(new Hit(navX, hitTop, navW, hitH, () -> selectTab(t)));
            }
            iy += NAV_ITEM_H + NAV_GAP;
        }
        RenderUtil.unscissor(g);
        renderNavScroll(g, mouseX, mouseY);

        // footer: upload status, then "Delete my data..."
        final int fy = winY + winH - 1 - FOOTER_H;
        RenderUtil.rect(g, sx + 8, fy, sidebarW - 16, 1, lineColour());
        final BiStatus status = BiRecorder.getInstance().status();
        final BiStatus.State state = status.state();
        RenderUtil.circle(g, sx + 15, fy + 11, 3, statusColour(state));
        UiText.draw(g, UiText.ellipsize(state.label(), sidebarW - 34), sx + 22, fy + 7, Theme.TEXT_MUTED);
        String detail = "Queue " + BiStatus.bytes(status.queueBytes());
        if (state == BiStatus.State.UNREACHABLE || state == BiStatus.State.LOGIN_FAILED) {
            final long retry = status.nextRetryAt() - System.currentTimeMillis();
            if (retry > 0) {
                detail += ", retry " + Format.duration(retry + 999);
            }
        } else if (status.lastUploadAt() > 0) {
            detail += ", sent " + Format.duration(System.currentTimeMillis() - status.lastUploadAt()) + " ago";
        }
        UiText.draw(g, UiText.ellipsize(detail, sidebarW - 26), sx + 12, fy + 20, Theme.TEXT_FAINT);
        final String delete = "Delete my data...";
        final int dw = UiText.width(delete);
        final int dx = sx + (sidebarW - dw) / 2;
        final int dy = fy + 38;
        final boolean hover = RenderUtil.inside(mouseX, mouseY, dx - 4, dy - 3, dw + 8, 14);
        UiText.draw(g, delete, dx, dy, hover ? Theme.DANGER : Theme.TEXT_FAINT);
        hits.add(new Hit(dx - 4, dy - 3, dw + 8, 14, this::openDelete));
    }

    /** Fades where the tab list continues and its scrollbar; nothing when all tabs fit. */
    private void renderNavScroll(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final int max = navMaxScroll();
        if (max <= 0) {
            return;
        }
        final int sx = winX + 1;
        final int top = navTop();
        final int avail = navViewHeight();
        final int scrollPx = Math.round(navScroll);
        final int fade = (Theme.style().sidebarBlock() ? Theme.SIDEBAR : Theme.PANEL) | 0xFF000000;
        final int clear = fade & 0x00FFFFFF;
        if (scrollPx > 0) {
            g.fillGradient(sx, top, sx + sidebarW, top + NAV_FADE_H, fade, clear);
        }
        if (scrollPx < max) {
            g.fillGradient(sx, top + avail - NAV_FADE_H, sx + sidebarW, top + avail, clear, fade);
        }
        final int th = Math.max(14, (int) ((float) avail * avail / navContentHeight()));
        final int ty = top + (int) ((avail - th) * (scrollPx / (float) max));
        final boolean hot = RenderUtil.inside(mouseX, mouseY, sx + sidebarW - SCROLLBAR_W - 4, top, SCROLLBAR_W + 4,
                avail);
        RenderUtil.roundedRect(g, sx + sidebarW - SCROLLBAR_W - 2, ty, SCROLLBAR_W, th, 1,
                hot ? Theme.TEXT_FAINT : Theme.TRACK);
    }

    private static int statusColour(BiStatus.State state) {
        return switch (state) {
            case UP_TO_DATE, UPLOADING -> 0xFF4CC38A;
            case UNREACHABLE, LOGIN_FAILED, INVALID_URL -> Theme.DANGER;
            case OFF -> Theme.TEXT_FAINT;
            case STARTING, LOGGING_IN -> 0xFFE0B04A;
        };
    }

    private void renderHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final int hx = vx + Theme.CONTENT_PADDING;
        final String refresh = "Refresh";
        final int bw = UiText.width(refresh) + 16;
        final int bx = winX + winW - 12 - bw;
        final int by = winY + (Theme.HEADER_HEIGHT - 18) / 2;
        final int maxText = Math.max(40, bx - 12 - hx);
        UiText.draw(g, UiText.ellipsize(tab.title(), maxText, UiText.Weight.DISPLAY), hx, winY + 8, Theme.TEXT,
                UiText.Weight.DISPLAY);
        UiText.draw(g, UiText.ellipsize(tab.description(), maxText), hx, winY + 26, Theme.TEXT_MUTED);
        if (!range.local() || tab == DashboardTabs.COLLECTIONS || tab == DashboardTabs.PATCH_RADAR) {
            button(g, bx, by, bw, 18, refresh, false, mouseX, mouseY, this::refresh);
        }
        RenderUtil.rect(g, vx, winY + Theme.HEADER_HEIGHT, vw, 1, lineColour());
    }

    /**
     * Places the toolbar for this frame and, from its height, the content below it. The Collections and Patch radar
     * tabs have a single line without a range.
     */
    private void layoutToolbar() {
        int height = DashboardLayout.LINE_H;
        toolbar = null;
        if (tab != DashboardTabs.COLLECTIONS && tab != DashboardTabs.PATCH_RADAR) {
            final List<String> labels = rangeLabels();
            final int[] widths = new int[labels.size()];
            for (int i = 0; i < widths.length; i++) {
                widths[i] = UiText.width(labels.get(i));
            }
            // the member selector: only when someone shares this profile with the player
            final boolean withMember = !range.local() && tab != DashboardTabs.COOP
                    && !(sharers().isEmpty() && member == null);
            toolbar = DashboardLayout.toolbar(vw - 2 * Theme.CONTENT_PADDING, widths, !range.local(), withMember,
                    range.local() ? UiText.width(LOCAL_NOTE) : 0);
            height = toolbar.height();
        }
        vy = toolbarY + height + 8;
        vh = winY + winH - 1 - vy;
    }

    /** The presets, then the custom segment: the applied custom range ("Last 14 days", a from - to), else "Custom...". */
    private List<String> rangeLabels() {
        final List<String> labels = new ArrayList<>();
        for (DashboardRange r : DashboardRange.PRESETS) {
            labels.add(r.label());
        }
        labels.add(range.custom() ? range.label() : "Custom...");
        return labels;
    }

    /**
     * Range segments (the presets, then "Custom") on the left, the member and profile dropdowns on the right, or above
     * the range when the window is too narrow for one line ({@link DashboardLayout}).
     */
    private void renderToolbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        profileBox = null;
        memberBox = null;
        if (tab == DashboardTabs.COLLECTIONS) {
            renderCollectionsToolbar(g, mouseX, mouseY);
            return;
        }
        if (tab == DashboardTabs.PATCH_RADAR) {
            final int textY = toolbarY + (TOOLBAR_H - UiText.lineHeight()) / 2 + 1;
            final int left = vx + Theme.CONTENT_PADDING;
            final int right = vx + vw - Theme.CONTENT_PADDING;
            UiText.draw(g, UiText.ellipsize(PatchRadarTab.statusLine(System.currentTimeMillis()),
                    Math.max(20, right - left)), left, textY, Theme.TEXT_FAINT);
            return;
        }
        final DashboardLayout.Toolbar layout = toolbar;
        if (layout == null) {
            return;
        }
        final int left = vx + Theme.CONTENT_PADDING;
        for (DashboardLayout.Span bar : layout.bars()) {
            RenderUtil.roundedRect(g, left + bar.x(), toolbarY + bar.y(), bar.w(), TOOLBAR_H, 5, Theme.INPUT);
        }
        final List<String> labels = rangeLabels();
        final List<DashboardRange> ranges = DashboardRange.PRESETS;
        for (int i = 0; i < layout.segments().size(); i++) {
            final DashboardLayout.Span span = layout.segments().get(i);
            final int sx = left + span.x();
            final int sy = toolbarY + span.y();
            final String label = UiText.ellipsize(labels.get(i), span.w() - 4);
            if (i < ranges.size()) {
                final DashboardRange r = ranges.get(i);
                segment(g, sx, sy, span.w(), label, r.equals(range), false, mouseX, mouseY, () -> selectRange(r));
            } else {
                customSegX = sx;
                customSegY = sy;
                // while its popover is open the applied range stays the only selected one
                segment(g, sx, sy, span.w(), label, range.custom(), customOpen, mouseX, mouseY, this::openCustom);
            }
        }
        final DashboardLayout.Span note = layout.note();
        if (note != null) {
            UiText.draw(g, UiText.ellipsize(LOCAL_NOTE, note.w()), left + note.x(),
                    toolbarY + note.y() + (TOOLBAR_H - UiText.lineHeight()) / 2 + 1, Theme.TEXT_FAINT);
        }
        final DashboardLayout.Span profileSpan = layout.profile();
        if (profileSpan != null) {
            profileBox = selector(g, left + profileSpan.x(), toolbarY + profileSpan.y(), profileSpan.w(),
                    profileLabel(profile), Theme.TEXT, profileMenuOpen, mouseX, mouseY, () -> profileMenuOpen = true);
        }
        final DashboardLayout.Span memberSpan = layout.member();
        if (memberSpan != null) {
            memberBox = selector(g, left + memberSpan.x(), toolbarY + memberSpan.y(), memberSpan.w(),
                    memberLabel(member), member == null ? Theme.TEXT : Theme.ACCENT, memberMenuOpen, mouseX, mouseY,
                    () -> memberMenuOpen = true);
        }
    }

    /** A dropdown of the toolbar; returns its bounds, which its menu is anchored to. */
    private Box selector(GuiGraphicsExtractor g, int x, int y, int w, String label, int colour, boolean open,
                         int mouseX, int mouseY, Runnable action) {
        final boolean hover = RenderUtil.inside(mouseX, mouseY, x, y, w, TOOLBAR_H);
        RenderUtil.inputBox(g, x, y, w, TOOLBAR_H, 5, open || hover, open ? Theme.ACCENT : Theme.TEXT_FAINT,
                Theme.BORDER);
        UiText.draw(g, UiText.ellipsize(label, w - 22), x + 7, y + (TOOLBAR_H - UiText.lineHeight()) / 2 + 1, colour);
        UiText.drawRight(g, "v", x + w - 7, y + (TOOLBAR_H - UiText.lineHeight()) / 2, Theme.TEXT_MUTED);
        hits.add(new Hit(x, y, w, TOOLBAR_H, action));
        return new Box(x, y, w);
    }

    /**
     * Collections tab: no range (current state only); when the data is from on the left, the profile on the right
     * (a dropdown with BI on, else the name from the answer).
     */
    private void renderCollectionsToolbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final int textY = toolbarY + (TOOLBAR_H - UiText.lineHeight()) / 2 + 1;
        final int left = vx + Theme.CONTENT_PADDING;
        final int right = vx + vw - Theme.CONTENT_PADDING;
        final CollectionsTab.State state = collections;
        int pw = 0;
        if (SkysensConfig.getInstance().biCategory.enabled) {
            pw = Math.min(PROFILE_W, (right - left) / 2);
            profileBox = selector(g, right - pw, toolbarY, pw, profileLabel(profile), Theme.TEXT, profileMenuOpen,
                    mouseX, mouseY, () -> profileMenuOpen = true);
        } else if (state != null && CollectionsTab.profileName(state) != null) {
            final String name = "Profile: " + CollectionsTab.profileName(state);
            pw = Math.min(UiText.width(name), (right - left) / 2);
            UiText.drawRight(g, UiText.ellipsize(name, pw), right, textY, Theme.TEXT_MUTED);
        }
        if (state != null) {
            final String line = CollectionsTab.statusLine(state, System.currentTimeMillis());
            UiText.draw(g, UiText.ellipsize(line, Math.max(20, right - left - pw - 12)), left, textY,
                    Theme.TEXT_FAINT);
        }
    }

    /** One segment of the range bar. {@code open}: its popover is showing, drawn like a hovered one. */
    private void segment(GuiGraphicsExtractor g, int sx, int sy, int w, String label, boolean active,
                         boolean open, int mouseX, int mouseY, Runnable action) {
        final boolean hover = open || RenderUtil.inside(mouseX, mouseY, sx, sy + 2, w, TOOLBAR_H - 4);
        if (active) {
            RenderUtil.roundedRect(g, sx, sy + 2, w, TOOLBAR_H - 4, 4, Theme.ACCENT_SOFT);
        } else if (hover) {
            RenderUtil.roundedRect(g, sx, sy + 2, w, TOOLBAR_H - 4, 4, Theme.HOVER_OVERLAY);
        }
        UiText.drawCentered(g, label, sx + w / 2, sy + (TOOLBAR_H - UiText.lineHeight()) / 2 + 1,
                active ? Theme.ACCENT : hover ? Theme.TEXT : Theme.TEXT_MUTED,
                active ? UiText.Weight.SEMIBOLD : UiText.Weight.REGULAR);
        hits.add(new Hit(sx, sy, w, TOOLBAR_H, action));
    }

    /** The width of the content's blocks: all of it, or that of a state card for a page with only a message. */
    private int blockWidth() {
        final int full = vw - 2 * Theme.CONTENT_PADDING;
        return blocks != null && Blocks.isLoneMessage(blocks) ? Math.min(full, MESSAGE_W) : full;
    }

    private void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final boolean inside = RenderUtil.inside(mouseX, mouseY, vx, vy, vw, vh);
        final int mx = inside ? mouseX : -10000;
        final int my = inside ? mouseY : -10000;
        RenderUtil.scissor(g, vx, vy, vw, vh);
        final int cw = blockWidth();
        final int cx = vx + (vw - cw) / 2;
        if (blocks != null && isEmpty() && !range.local()) {
            renderState(g, mx, my, "No data in this range", "Nothing was tracked for "
                    + profileLabel(profile).toLowerCase(Locale.ROOT)
                    + (effectiveMember() == null ? "" : " (" + memberLabel(member) + ")") + " in "
                    + range.phrase() + ". Play with BI on, or pick a longer "
                    + "range. Events are uploaded about once a minute.", false, "Refresh");
        } else if (blocks != null) {
            // a lone message sits where the state cards do, not stuck to the top of an empty page
            int y = Blocks.isLoneMessage(blocks)
                    ? vy + Math.max(Theme.CONTENT_PADDING, (vh - BlockRenderer.heightOf(blocks, cw)) / 3)
                    : vy + Theme.CONTENT_PADDING;
            y -= Math.round(scroll);
            for (Block block : blocks) {
                final int h = BlockRenderer.height(block, cw);
                if (y + h >= vy && y <= vy + vh) {
                    BlockRenderer.render(g, block, cx, y, cw, mx, my, tooltip);
                }
                y += h + BlockRenderer.GAP;
            }
            // a tooltip's area: only the part of its plot that is scrolled into view
            if (tooltip.areaW > 0) {
                final int top = Math.max(tooltip.areaY, vy);
                tooltip.areaH = Math.max(0, Math.min(tooltip.areaY + tooltip.areaH, vy + vh) - top);
                tooltip.areaY = top;
            }
            // chips the blocks drew: clickable where they are visible
            for (BlockRenderer.Click click : tooltip.clicks) {
                final int top = Math.max(click.y(), vy);
                final int bottom = Math.min(click.y() + click.h(), vy + vh);
                if (bottom > top) {
                    hits.add(new Hit(click.x(), top, click.w(), bottom - top, click.action()));
                }
            }
        } else if (problem != null) {
            renderProblem(g, mx, my, problem);
        } else {
            renderLoading(g, cx, cw);
        }
        RenderUtil.unscissor(g);
    }

    private int barThumbHeight() {
        return Math.max(20, (int) ((float) vh * vh / (vh + maxScroll)));
    }

    private int barThumbY() {
        return vy + (int) ((vh - barThumbHeight()) * (maxScroll <= 0 ? 0f : scroll / maxScroll));
    }

    private boolean overBar(double mx, double my) {
        return maxScroll > 0 && RenderUtil.inside(mx, my, vx + vw - SCROLLBAR_W - 3, vy, SCROLLBAR_W + 4, vh);
    }

    private void renderScrollbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (maxScroll <= 0) {
            return;
        }
        final boolean hot = draggingBar || overBar(mouseX, mouseY);
        RenderUtil.roundedRect(g, vx + vw - SCROLLBAR_W - 2, barThumbY(), SCROLLBAR_W, barThumbHeight(), 1,
                hot ? Theme.TEXT_FAINT : Theme.TRACK);
    }

    private void dragBarTo(double my) {
        final double track = Math.max(1, vh - barThumbHeight());
        final double frac = Mth.clamp((my - barGrabOffset - vy) / track, 0.0, 1.0);
        scrollTarget = (float) (frac * maxScroll);
        scroll = scrollTarget;
    }

    /** Loaded, but the range holds nothing at all (no events, nothing tracked). */
    private boolean isEmpty() {
        final DashboardData.Load current = load;
        if (current == null || tab == DashboardTabs.COOP || tab == DashboardTabs.NETWORTH) {
            return false;
        }
        final DashboardData.State state = current.poll();
        final DataView view = state.view();
        return view != null && view.totalsByType().isEmpty() && view.trackedMs() <= 0 && view.beforeBi() == null;
    }

    private void renderLoading(GuiGraphicsExtractor g, int x, int w) {
        final float pulse = 0.5f + 0.5f * (float) Math.sin(Util.getMillis() / 260.0);
        final int colour = RenderUtil.withAlpha(Theme.CARD, 0.55f + 0.45f * pulse);
        int y = vy + Theme.CONTENT_PADDING;
        final int kw = (w - 3 * BlockRenderer.GAP) / 4;
        for (int i = 0; i < 4; i++) {
            RenderUtil.roundedRect(g, x + i * (kw + BlockRenderer.GAP), y, kw, 50, Theme.CARD_RADIUS, colour);
        }
        y += 50 + BlockRenderer.GAP;
        RenderUtil.roundedRect(g, x, y, w, 140, Theme.CARD_RADIUS, colour);
        UiText.drawCentered(g, "Loading from the backend...", x + w / 2, y + 66, Theme.TEXT_MUTED);
    }

    private void renderProblem(GuiGraphicsExtractor g, int mx, int my, QueryException problem) {
        final BiStatus status = BiRecorder.getInstance().status();
        switch (problem.problem()) {
            case BI_OFF -> renderState(g, mx, my, "BI is off",
                    "Turn on BI in the options to record your SkyBlock economy and time and see the history here. "
                            + "While BI is off nothing is uploaded. The Session range still shows this session's "
                            + "totals, counted locally.", true);
            case INVALID_URL -> renderState(g, mx, my, "Backend URL not valid",
                    "The Backend URL in the BI options is not a valid http(s) URL.", true);
            case NOT_LOGGED_IN -> {
                final String text = switch (status.state()) {
                    case LOGIN_FAILED -> "The login failed: " + Objects.requireNonNullElse(status.lastError(),
                            "unknown reason") + ". It is tried again later, or now with Retry.";
                    case UNREACHABLE -> "The backend can't be reached ("
                            + Objects.requireNonNullElse(status.lastError(), "no answer")
                            + "). Your events stay queued on this PC and are uploaded once it is back.";
                    default -> "Logging in to the backend. This takes a few seconds.";
                };
                renderState(g, mx, my, status.state() == BiStatus.State.UNREACHABLE ? "Backend unreachable"
                        : status.state() == BiStatus.State.LOGIN_FAILED ? "Not logged in" : "Logging in...",
                        text, false);
            }
            case UNREACHABLE -> renderState(g, mx, my, "Backend unreachable",
                    "The dashboard could not load (" + problem.getMessage() + "). Recording goes on: events stay "
                            + "queued on this PC and are uploaded once the backend is back.", false);
            case REFUSED -> renderState(g, mx, my, "The backend refused the request",
                    problem.getMessage() + ". The backend may be older or newer than this mod.", false);
        }
    }

    /** A centred card with a title, a text and buttons (Retry / BI options / Session view). */
    private void renderState(GuiGraphicsExtractor g, int mx, int my, String title, String text, boolean options) {
        renderState(g, mx, my, title, text, options, "Retry");
    }

    private void renderState(GuiGraphicsExtractor g, int mx, int my, String title, String text, boolean options,
                             String retryLabel) {
        final int w = Math.min(vw - 40, MESSAGE_W);
        final List<FormattedCharSequence> lines = UiText.wrap(text, w - 2 * DIALOG_PAD);
        final int h = DIALOG_PAD + 14 + lines.size() * 10 + 10 + DIALOG_BTN_H + DIALOG_PAD;
        final int x = vx + (vw - w) / 2;
        final int y = vy + Math.max(Theme.CONTENT_PADDING, (vh - h) / 3);
        BlockRenderer.card(g, x, y, w, h);
        UiText.draw(g, title, x + DIALOG_PAD, y + DIALOG_PAD, Theme.TEXT, UiText.Weight.SEMIBOLD);
        int ly = y + DIALOG_PAD + 14;
        for (FormattedCharSequence line : lines) {
            UiText.drawLine(g, line, x + DIALOG_PAD, ly, Theme.TEXT_MUTED);
            ly += 10;
        }
        final int by = y + h - DIALOG_PAD - DIALOG_BTN_H;
        int bx = x + DIALOG_PAD;
        if (options) {
            bx += button(g, bx, by, -1, DIALOG_BTN_H, "Open BI options", true, mx, my, this::openOptions) + 6;
        } else {
            bx += button(g, bx, by, -1, DIALOG_BTN_H, retryLabel, true, mx, my, this::refresh) + 6;
        }
        button(g, bx, by, -1, DIALOG_BTN_H, "Show this session (local)", false, mx, my,
                () -> selectRange(DashboardRange.SESSION));
    }

    private void renderTooltip(GuiGraphicsExtractor g) {
        int w = 0;
        for (String line : tooltip.lines) {
            w = Math.max(w, UiText.width(line));
        }
        w += 12;
        final int h = tooltip.lines.size() * 10 + 8;
        // the plot the tooltip belongs to (or the screen): right of and above the mouse, flipped left / down near
        // the area's edges, then pushed inside it, so it never covers the card's title or legend
        final boolean area = tooltip.areaW > 0;
        final int left = area ? tooltip.areaX : 4;
        final int top = area ? tooltip.areaY : 4;
        final int right = area ? tooltip.areaX + tooltip.areaW : sw - 4;
        final int bottom = area ? tooltip.areaY + tooltip.areaH : sh - 4;
        int x = tooltip.x + 10;
        int y = tooltip.y - h - 4;
        if (x + w > right) {
            x = tooltip.x - w - 10;
        }
        if (x < left) {
            x = Math.max(left, right - w);
        }
        if (y < top) {
            y = tooltip.y + 14;
        }
        if (y + h > bottom) {
            y = Math.max(top, bottom - h);
        }
        x = Math.clamp(x, 4, Math.max(4, sw - 4 - w));
        y = Math.clamp(y, 4, Math.max(4, sh - 4 - h));
        RenderUtil.roundedRectWithBorder(g, x, y, w, h, 4, Theme.POPOVER, Theme.POPOVER_BORDER);
        int ly = y + 5;
        for (int i = 0; i < tooltip.lines.size(); i++) {
            UiText.draw(g, tooltip.lines.get(i), x + 6, ly, i == 0 ? Theme.TEXT : Theme.TEXT_MUTED,
                    i == 0 ? UiText.Weight.SEMIBOLD : UiText.Weight.REGULAR);
            ly += 10;
        }
    }

    private void renderProfileMenu(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final List<String> ids = new ArrayList<>();
        ids.add(null);
        for (ProfileDto dto : profileList()) {
            ids.add(dto.profileId());
        }
        if (tab != DashboardTabs.COLLECTIONS) {
            ids.add(QueryParams.PROFILE_UNKNOWN); // imported events; the Hypixel API has no such profile
        }
        final int itemH = 16;
        final int w = PROFILE_W + 60;
        final int h = ids.size() * itemH + 6;
        final Box box = profileBox;
        if (box == null) {
            profileMenuOpen = false;
            return;
        }
        final int x = menuX(box, w);
        final int y = popupY(box.y(), h);
        RenderUtil.shadow(g, x, y, w, h, 5);
        RenderUtil.roundedRectWithBorder(g, x, y, w, h, 5, Theme.POPOVER, Theme.POPOVER_BORDER);
        int iy = y + 3;
        for (String id : ids) {
            final boolean hover = RenderUtil.inside(mouseX, mouseY, x + 3, iy, w - 6, itemH);
            final boolean selected = Objects.equals(id, profile);
            if (hover) {
                RenderUtil.roundedRect(g, x + 3, iy, w - 6, itemH, 3, Theme.HOVER_OVERLAY);
            }
            String label = profileLabel(id);
            if (QueryParams.PROFILE_UNKNOWN.equals(id)) {
                label += " (imported, no profile)";
            }
            UiText.draw(g, UiText.ellipsize(label, w - 16), x + 9, iy + (itemH - UiText.lineHeight()) / 2 + 1,
                    selected ? Theme.ACCENT : Theme.TEXT, selected ? UiText.Weight.SEMIBOLD : UiText.Weight.REGULAR);
            hits.add(new Hit(x + 3, iy, w - 6, itemH, () -> selectProfile(id)));
            iy += itemH;
        }
        if (profiles != null && !profiles.isDone()) {
            UiText.drawRight(g, "loading...", x + w - 8, y + 3 + (itemH - UiText.lineHeight()) / 2 + 1,
                    Theme.TEXT_FAINT);
        }
    }

    private void renderMemberMenu(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        final List<String> ids = new ArrayList<>();
        ids.add(null);
        ids.add(QueryParams.MEMBER_ALL);
        for (CoopMemberDto dto : sharers()) {
            ids.add(dto.uuid());
        }
        final int itemH = 16;
        final int w = MEMBER_W + 40;
        final int h = ids.size() * itemH + 6;
        final Box box = memberBox;
        if (box == null) {
            memberMenuOpen = false;
            return;
        }
        final int x = menuX(box, w);
        final int y = popupY(box.y(), h);
        RenderUtil.shadow(g, x, y, w, h, 5);
        RenderUtil.roundedRectWithBorder(g, x, y, w, h, 5, Theme.POPOVER, Theme.POPOVER_BORDER);
        int iy = y + 3;
        for (String id : ids) {
            final boolean hover = RenderUtil.inside(mouseX, mouseY, x + 3, iy, w - 6, itemH);
            final boolean selected = Objects.equals(id, member);
            if (hover) {
                RenderUtil.roundedRect(g, x + 3, iy, w - 6, itemH, 3, Theme.HOVER_OVERLAY);
            }
            UiText.draw(g, UiText.ellipsize(memberLabel(id), w - 16), x + 9, iy + (itemH - UiText.lineHeight()) / 2 + 1,
                    selected ? Theme.ACCENT : Theme.TEXT, selected ? UiText.Weight.SEMIBOLD : UiText.Weight.REGULAR);
            hits.add(new Hit(x + 3, iy, w - 6, itemH, () -> selectMember(id)));
            iy += itemH;
        }
    }

    /** A menu's left edge: right aligned with its selector, inside the window. */
    private int menuX(Box box, int w) {
        return Math.max(winX + 4, box.x() + box.w() - w);
    }

    /** A popup's top: below the toolbar line at {@code lineY}, moved up if it would leave the screen. */
    private int popupY(int lineY, int h) {
        return Math.max(4, Math.min(lineY + TOOLBAR_H + 3, sh - 4 - h));
    }

    private void renderDeleteDialog(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.fill(0, 0, sw, sh, 0x66000000);
        final String origin = Objects.requireNonNullElse(SkysensConfig.getInstance().biCategory.backendUrl, "");
        final String text;
        if (deleting != null && !deleting.isDone()) {
            text = "Deleting your data on " + origin + "...";
        } else if (deleteResult != null) {
            text = deleteResult;
        } else {
            text = "This deletes all your BI data on " + origin + ": every profile, all history. Events still "
                    + "waiting in the upload queue on this PC are deleted too, so they are not uploaded later. "
                    + "This can't be undone.\n\n!profit, the bazaar overlay and other local stats are not affected. "
                    + (SkysensConfig.getInstance().biCategory.enabled
                    ? "BI stays on and records from now on."
                    : "BI is off: SkySens logs in once to send the delete request.");
        }
        final int w = Math.min(DIALOG_W, sw - 40);
        final List<FormattedCharSequence> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            lines.addAll(paragraph.isEmpty() ? List.of(FormattedCharSequence.EMPTY)
                    : UiText.wrap(paragraph, w - 2 * DIALOG_PAD));
        }
        final int h = DIALOG_PAD + 16 + lines.size() * 10 + 12 + DIALOG_BTN_H + DIALOG_PAD;
        final int x = (sw - w) / 2;
        final int y = (sh - h) / 2;
        final int[] panel = {x, y, w, h};
        RenderUtil.shadow(g, x, y, w, h, Theme.WINDOW_RADIUS);
        RenderUtil.roundedRectWithBorder(g, x, y, w, h, Theme.WINDOW_RADIUS, Theme.POPOVER, Theme.POPOVER_BORDER);
        UiText.draw(g, "Delete my BI data?", x + DIALOG_PAD, y + DIALOG_PAD, Theme.TEXT, UiText.Weight.SEMIBOLD);
        int ly = y + DIALOG_PAD + 16;
        for (FormattedCharSequence line : lines) {
            UiText.drawLine(g, line, x + DIALOG_PAD, ly, deleteFailed ? Theme.DANGER : Theme.TEXT_MUTED);
            ly += 10;
        }
        final int[] cancel = ConfirmButtons.button(panel, 0, DIALOG_PAD, DIALOG_BTN_H, 8);
        final int[] confirm = ConfirmButtons.button(panel, 1, DIALOG_PAD, DIALOG_BTN_H, 8);
        if (deleting != null && !deleting.isDone()) {
            ConfirmButtons.draw(g, new int[]{x + DIALOG_PAD, cancel[1], w - 2 * DIALOG_PAD, DIALOG_BTN_H},
                    "Deleting...", Theme.TRACK, Theme.TRACK, Theme.TEXT_MUTED, -1, -1);
            return;
        }
        if (deleteResult != null) {
            final int[] close = {x + DIALOG_PAD, cancel[1], w - 2 * DIALOG_PAD, DIALOG_BTN_H};
            ConfirmButtons.drawNeutral(g, close, "Close", mouseX, mouseY);
            hits.add(new Hit(close[0], close[1], close[2], close[3], this::closeDelete));
            return;
        }
        final long remaining = ConfirmButtons.remainingMs(deleteOpenedAt, DELETE_DELAY_MS);
        ConfirmButtons.drawCancel(g, cancel, mouseX, mouseY);
        ConfirmButtons.drawDanger(g, confirm, "Delete", remaining, mouseX, mouseY);
        hits.add(new Hit(cancel[0], cancel[1], cancel[2], cancel[3], this::closeDelete));
        if (remaining == 0) {
            hits.add(new Hit(confirm[0], confirm[1], confirm[2], confirm[3], this::runDelete));
        }
    }

    /** Draws a button and registers it; {@code w = -1} fits the label. Returns the width. */
    private int button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean primary,
                       int mouseX, int mouseY, Runnable action) {
        final int width = w < 0 ? UiText.width(label) + 16 : w;
        final boolean hover = RenderUtil.inside(mouseX, mouseY, x, y, width, h);
        final int textColour;
        if (primary) {
            textColour = 0xFFFFFFFF;
            RenderUtil.roundedRect(g, x, y, width, h, 4, hover ? Theme.ACCENT_HOVER : Theme.ACCENT);
        } else {
            textColour = RenderUtil.neutralButton(g, x, y, width, h, 4, hover);
        }
        UiText.drawCentered(g, label, x + width / 2, y + (h - UiText.lineHeight()) / 2 + 1, textColour,
                UiText.Weight.SEMIBOLD);
        hits.add(new Hit(x, y, width, h, action));
        return width;
    }

    private static int lineColour() {
        return Theme.style().cards() ? Theme.BORDER : Theme.DIVIDER;
    }

    // ------------------------------------------------------------------ actions

    private void selectTab(DashboardTabs t) {
        if (t != tab) {
            tab = t;
            collectionsWanted = true;
            reload();
        }
        revealTab();
    }

    private void selectRange(DashboardRange r) {
        customOpen = false;
        if (!r.equals(range)) {
            range = r;
            reload();
        }
    }

    private void openCustom() {
        profileMenuOpen = false;
        memberMenuOpen = false;
        customEditor.open(range, lastCustom);
        customOpen = true;
    }

    /** Apply in the custom range popover: a valid custom range. */
    private void applyCustom(DashboardRange r) {
        lastCustom = r;
        RecentRanges.record(r);
        selectRange(r);
    }

    private void selectProfile(@Nullable String id) {
        profileMenuOpen = false;
        profileChosen = true;
        if (!Objects.equals(id, profile)) {
            profile = id;
            member = null; // members share per profile
            reload();
        }
    }

    private void selectMember(@Nullable String id) {
        memberMenuOpen = false;
        if (!Objects.equals(id, member)) {
            member = id;
            reload();
        }
    }

    private void openOptions() {
        SkysensConfigScreen.openOnCategory("biCategory");
        minecraft.gui.setScreen(new SkysensConfigScreen(this));
    }

    private void openDelete() {
        if (deleting != null && !deleting.isDone()) {
            deleteOpen = true;
            return;
        }
        deleteOpen = true;
        draggingBar = false;
        deleteOpenedAt = Util.getMillis();
        deleteResult = null;
        deleteFailed = false;
        profileMenuOpen = false;
        memberMenuOpen = false;
        customOpen = false;
    }

    private void closeDelete() {
        deleteOpen = false;
        if (deleteResult != null && !deleteFailed) {
            refresh();
        }
        deleteResult = null;
    }

    private void runDelete() {
        final BiQueryService queries = queries();
        if (queries == null) {
            return;
        }
        final CompletableFuture<Long> future = queries.deleteMyData();
        deleting = future;
        future.whenComplete((count, error) -> minecraft.execute(() -> {
            if (error == null) {
                deleteFailed = false;
                deleteResult = "Deleted " + Format.count(count) + " event" + (count == 1 ? "" : "s")
                        + " on the backend and the local upload queue.";
            } else {
                deleteFailed = true;
                final Throwable cause = error.getCause() != null ? error.getCause() : error;
                deleteResult = "Deleting failed: " + Objects.requireNonNullElse(cause.getMessage(),
                        cause.getClass().getSimpleName()) + ". Nothing was deleted. Try again later.";
            }
        }));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        final double mx = e.x() / UiScale.factor();
        final double my = e.y() / UiScale.factor();
        if (e.button() != 0) {
            return true;
        }
        if (customOpen && !deleteOpen) {
            if (customEditor.contains(mx, my)) {
                if (customEditor.mouseClicked(mx, my)) {
                    OptionWidget.playClick();
                }
            } else {
                customOpen = false; // a click outside closes the popover without applying
            }
            return true;
        }
        if (!deleteOpen && !profileMenuOpen && !memberMenuOpen && overBar(mx, my)) {
            final int ty = barThumbY();
            final int th = barThumbHeight();
            if (my >= ty && my < ty + th) {
                barGrabOffset = my - ty;
            } else {
                barGrabOffset = th / 2.0;
                dragBarTo(my);
            }
            draggingBar = true;
            return true;
        }
        for (Hit hit : List.copyOf(hits)) {
            if (hit.contains(mx, my)) {
                hit.action().run();
                OptionWidget.playClick();
                return true;
            }
        }
        profileMenuOpen = false;
        memberMenuOpen = false;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        draggingBar = false;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dragX, double dragY) {
        if (draggingBar) {
            dragBarTo(e.y() / UiScale.factor());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double rawX, double rawY, double scrollX, double scrollY) {
        if (deleteOpen || profileMenuOpen || memberMenuOpen || customOpen) {
            return true;
        }
        final double mx = rawX / UiScale.factor();
        final double my = rawY / UiScale.factor();
        if (overNav(mx, my)) {
            navScrollTarget = Mth.clamp(navScrollTarget - (float) scrollY * 24f, 0f, navMaxScroll());
            return true;
        }
        if (RenderUtil.inside(mx, my, vx, vy, vw, vh)) {
            scrollTarget = Mth.clamp(scrollTarget - (float) scrollY * 24f, 0f, maxScroll);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.isEscape()) {
            if (deleteOpen) {
                if (deleting == null || deleting.isDone()) {
                    closeDelete();
                }
                return true;
            }
            if (profileMenuOpen || memberMenuOpen || customOpen) {
                profileMenuOpen = false;
                memberMenuOpen = false;
                customOpen = false;
                return true;
            }
            onClose();
            return true;
        }
        if (customOpen && !deleteOpen) {
            customEditor.keyPressed(e);
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (customOpen && !deleteOpen) {
            customEditor.charTyped(e);
            return true;
        }
        return super.charTyped(e);
    }
}
