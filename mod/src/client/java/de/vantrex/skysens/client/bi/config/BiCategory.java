package de.vantrex.skysens.client.bi.config;

import de.vantrex.skysens.client.config.annotation.ConfigDangerButton;
import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.config.annotation.ConfirmEnable;
import de.vantrex.skysens.client.config.annotation.LiveDescription;
import net.fabricmc.loader.api.FabricLoader;
import io.github.notenoughupdates.moulconfig.annotations.Accordion;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

/**
 * BI options ({@code biCategory} in {@code config.json}). Field names are JSON keys and persisted names, see
 * {@code docs/architecture/bi.md#options}: never rename them.
 */
public class BiCategory {

    @ConfigOption(name = "Enable BI", desc = "Record what you do on SkyBlock (drops, profit, bazaar, time played) and "
            + "upload it to the SkySens backend for the BI dashboard. Off: nothing is saved for upload and nothing is "
            + "sent. !profit and the bazaar overlay work the same either way")
    @ConfigEditorBoolean
    @ConfirmEnable(title = "Enable SkySens BI?",
            message = "While you play SkyBlock, SkySens records your own drops, profit, bazaar orders and time played "
                    + "and uploads them to the SkySens backend set below, for your BI dashboard.\n\n"
                    + "Login works like joining a server: Mojang confirms your account, your Minecraft login token is "
                    + "never sent to SkySens. Nothing about other players is recorded.\n\n"
                    + "BI only reads what you already see. It never clicks, sends commands or talks to Hypixel. "
                    + "You can turn it off at any time.",
            confirmText = "Enable BI")
    @Expose
    public boolean enabled = false;

    /** The production backend. Its origin is part of the Mojang login hash and must equal the server's public origin. */
    public static final String PRODUCTION_URL = "https://backend.skysens.vantrex.de";

    /** What a dev client talks to: {@code :backend:bootRun}. Also the old default of every install. */
    public static final String LOCAL_URL = "http://localhost:8080";

    /**
     * Backend address. Not shown in the config screen (only editable in {@code config.json}); a release jar uses the
     * production backend, the dev client a local one. Persisted name, never rename.
     */
    @Expose
    public String backendUrl = FabricLoader.getInstance().isDevelopmentEnvironment() ? LOCAL_URL : PRODUCTION_URL;

    /** Share with co-op members (T011, bi.md#co-op-sharing). Persisted name, never rename. */
    @ConfigOption(name = "Share with Co-op", desc = "Let your co-op members see your BI data in their dashboard "
            + "(Co-op tab, co-op total and per member). Only members of your own co-op, read from the tab list on "
            + "your island, and only on that profile. Each member decides for themselves. Turn it off to stop "
            + "sharing; your own data stays")
    @ConfigEditorBoolean
    @ConfirmEnable(title = "Share your BI data with your co-op?",
            message = "Your co-op members who also use SkySens BI can then see everything you recorded on your "
                    + "co-op profile: profit, drops, trading, coins, time played and more, as a co-op total and "
                    + "per member.\n\n"
                    + "Only the members SkySens reads from the co-op list in your tab list (on your private island) "
                    + "get access, nobody else. Their names are sent to the SkySens backend to find their accounts. "
                    + "Members who don't share are never shown to you or the others.\n\n"
                    + "Turning this off removes their access right away. Your own data is kept.",
            confirmText = "Share with Co-op")
    @Expose
    public boolean shareWithCoop = false;

    /**
     * Collections tab: price minion upgrade costs at the instant buy price (lowest sell offer) instead of the buy order
     * price (highest buy order). Set by the switch in the tab, not shown in the config screen. Persisted name, never
     * rename.
     */
    @Expose
    public boolean minionCostInstaBuy = false;

    /**
     * Networth tab: bazaar items at the instant buy price instead of the buy order price. Set by the chips in the tab,
     * not shown in the config screen; separate from {@link #minionCostInstaBuy}. Persisted name, never rename.
     */
    @Expose
    public boolean networthInstaBuy = false;

    /** Networth tab: count cosmetic items. Set by the chips in the tab. Persisted name, never rename. */
    @Expose
    public boolean networthCosmetics = true;

    /** Networth tab: count soulbound items. Set by the chips in the tab. Persisted name, never rename. */
    @Expose
    public boolean networthSoulbound = true;

    @ConfigOption(name = "Queue Size Limit (MB)", desc = "Events wait on disk until they are uploaded (e.g. while the "
            + "backend is down). Above this size the oldest are dropped, with one warning in chat")
    @ConfigEditorSlider(minValue = 5f, maxValue = 500f, minStep = 5f)
    @Expose
    public float queueLimitMb = 50f;

    /** The live session graph HUD (T033). Persisted name, never rename. */
    @Accordion
    @ConfigOption(name = "Session Graph", desc = "A HUD graph of this session's profit and purse, counted locally")
    @Expose
    public SessionGraphAccordion sessionGraph = new SessionGraphAccordion();

    @ConfigOption(name = "Upload Status", desc = "Login, upload queue and last error")
    @ConfigEditorButton(buttonText = "Retry Now")
    public Runnable uploadStatus = new StatusButton();

    @ConfigOption(name = "Dashboard", desc = "Your BI history: profit, drops, trading, coins, time and more. "
            + "Also /skysens bi")
    @ConfigEditorButton(buttonText = "Open")
    public Runnable openDashboard = () -> BiRecorder.getInstance().openDashboard(false);

    @ConfigOption(name = "Delete My Data", desc = "Deletes all your BI data on the backend and the local upload "
            + "queue, after a confirmation. Also /skysens bi delete")
    @ConfigEditorButton(buttonText = "Delete...")
    @ConfigDangerButton
    public Runnable deleteData = () -> BiRecorder.getInstance().openDashboard(true);

    /** The status line is the button's description; clicking it retries at once instead of waiting for the backoff. */
    private static final class StatusButton implements Runnable, LiveDescription {
        @Override
        public void run() {
            BiRecorder.getInstance().retryNow();
        }

        @Override
        public String liveDescription() {
            return BiRecorder.getInstance().status().describe();
        }
    }
}
