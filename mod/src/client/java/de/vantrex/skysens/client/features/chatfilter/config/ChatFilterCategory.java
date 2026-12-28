package de.vantrex.skysens.client.features.chatfilter.config;

import de.vantrex.skysens.client.config.annotation.ConfigMasterToggle;
import de.vantrex.skysens.client.core.hud.HudPosition;
import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.annotations.Accordion;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

/**
 * Hides spammy chat messages, one toggle per message type. Hidden messages are only removed from the chat,
 * other SkySens features still see them. All filters are off by default; the drop feed and summary options only matter
 * once cheap drops are moved out of the chat.
 */
public class ChatFilterCategory {

    @ConfigOption(name = "Enabled", desc = "Master switch. Messages are only hidden while this is on and their own option is on")
    @ConfigEditorBoolean
    @ConfigMasterToggle
    @Expose
    public boolean enabled = true;

    // the field name dates from when these drops went to the second action bar; renaming it would reset the setting
    @ConfigOption(name = "Collect Cheap Drops", desc = "Take drops worth less than the limit below out of the chat and show them in the drop feed and the chat summary. Drops with an unknown price, boss drops (slayer, dungeons, Kuudra, dragons, Diana) and drops worth more stay in the chat. Trackers and loot share still see every drop")
    @ConfigEditorBoolean
    @Expose
    public boolean cheapDropsToActionBar = false;

    @ConfigOption(name = "Cheap Drop Limit (thousands)", desc = "Drops worth less than this many thousand coins count as cheap. 500 = 500,000 coins")
    @ConfigEditorSlider(minValue = 0f, maxValue = 100000f, minStep = 10f)
    @Expose
    public float cheapDropLimitThousands = 500f;

    @ConfigOption(name = "Drop Feed", desc = "Show collected cheap drops on the HUD, one line per item and drop rarity with amount and coins. Every Pristine proc and Compact find gets its own line below them. Move it with /skysens hud")
    @ConfigEditorBoolean
    @Expose
    public boolean dropFeed = true;

    @ConfigOption(name = "Drop Feed Duration (seconds)", desc = "How long a drop feed line stays after its last drop")
    @ConfigEditorSlider(minValue = 2f, maxValue = 30f, minStep = 1f)
    @Expose
    public float dropFeedSeconds = 5f;

    @ConfigOption(name = "Cheap Drop Summary", desc = "Sum up collected cheap drops in a chat line only you see")
    @ConfigEditorBoolean
    @Expose
    public boolean dropSummary = true;

    @ConfigOption(name = "Summary Interval (minutes)", desc = "How often the cheap drop summary is shown. Nothing is shown without new drops")
    @ConfigEditorSlider(minValue = 1f, maxValue = 30f, minStep = 1f)
    @Expose
    public float dropSummaryMinutes = 1f;

    /** Saved in the config, but only the HUD editor changes it: there is no option for it in the config screen. */
    @Expose
    public HudPosition dropFeedPosition = new HudPosition();

    @ConfigOption(name = "Abilities", desc = "Ability damage and ready messages")
    @Accordion
    @Expose
    public AbilitiesAccordion abilities = new AbilitiesAccordion();

    @ConfigOption(name = "Combat / Kill Combo", desc = "Kill Combo, blessings and radio")
    @Accordion
    @Expose
    public CombatAccordion combat = new CombatAccordion();

    @ConfigOption(name = "Stash / Inventory", desc = "Stash and full inventory messages")
    @Accordion
    @Expose
    public StashAccordion stash = new StashAccordion();

    @ConfigOption(name = "Dungeons / Damage Taken", desc = "Messages about damage you take")
    @Accordion
    @Expose
    public DamageAccordion dungeons = new DamageAccordion();

    @ConfigOption(name = "Misc", desc = "Other spammy messages")
    @Accordion
    @Expose
    public MiscAccordion misc = new MiscAccordion();

    public static class AbilitiesAccordion {

        @ConfigOption(name = "Implosion Damage", desc = "Hide \"Your Implosion hit N enemies for N damage.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean implosion = false;

        @ConfigOption(name = "Guided Sheep Damage", desc = "Hide \"Your Guided Sheep hit N enemies for N damage.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean guidedSheep = false;

        @ConfigOption(name = "Witherborn Damage", desc = "Hide \"Your Witherborn hit N enemies for N damage.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean witherborn = false;

        @ConfigOption(name = "Other Ability Damage", desc = "Hide \"Your <ability> hit N enemies for N damage.\" for all other abilities (Spirit Pet, Thunderstorm, ...)")
        @ConfigEditorBoolean
        @Expose
        public boolean otherAbilityDamage = false;

        @ConfigOption(name = "Guided Sheep Available", desc = "Hide \"Guided Sheep is now available!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean sheepAvailable = false;

        @ConfigOption(name = "Thunderstorm Ready", desc = "Hide \"Thunderstorm is ready to use! Press DROP to activate it!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean thunderstormReady = false;

        @ConfigOption(name = "Ragnarok Ready", desc = "Hide \"Ragnarok is ready to use! Press DROP to activate it!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean ragnarokReady = false;

        @ConfigOption(name = "Castle of Stone Ready", desc = "Hide \"Castle of Stone is ready to use! Press DROP to activate it!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean castleOfStoneReady = false;

        @ConfigOption(name = "Rapid Fire Ready", desc = "Hide \"Rapid Fire is ready to use! Press DROP to activate it!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean rapidFireReady = false;

        @ConfigOption(name = "Wish Ready", desc = "Hide \"Wish is ready to use! Press DROP to activate it!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean wishReady = false;

        @ConfigOption(name = "Healing Circle Available", desc = "Hide \"Healing Circle is now available!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean healingCircleAvailable = false;

        @ConfigOption(name = "Maniac Miner Available", desc = "Hide \"Maniac Miner is now available!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean maniacMinerAvailable = false;

        @ConfigOption(name = "Throwing Axe Available", desc = "Hide \"Throwing Axe is now available!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean throwingAxeAvailable = false;

        @ConfigOption(name = "Ultimate Available", desc = "Hide \"Your <Class> ULTIMATE <ability> is now available!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean ultimateAvailable = false;

        @ConfigOption(name = "Other Ability Ready Messages", desc = "Hide all other \"<ability> is now available!\" and \"<ability> is ready to use! Press DROP to activate it!\" messages")
        @ConfigEditorBoolean
        @Expose
        public boolean abilityReady = false;

        @ConfigOption(name = "Ability on Cooldown", desc = "Hide \"This ability is on cooldown for N s.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean abilityCooldown = false;

    }

    public static class CombatAccordion {

        @ConfigOption(name = "Kill Combo Magic Find", desc = "Hide \"+N Kill Combo +N% Magic Find\"")
        @ConfigEditorBoolean
        @Expose
        public boolean killComboMagicFind = false;

        @ConfigOption(name = "Kill Combo Coins", desc = "Hide \"+N Kill Combo +N coins per kill\"")
        @ConfigEditorBoolean
        @Expose
        public boolean killComboCoins = false;

        @ConfigOption(name = "Kill Combo Combat Wisdom", desc = "Hide \"+N Kill Combo +N Combat Wisdom\"")
        @ConfigEditorBoolean
        @Expose
        public boolean killComboWisdom = false;

        @ConfigOption(name = "Kill Combo Expired", desc = "Hide \"Your Kill Combo has expired! You reached a N Kill Combo!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean killComboExpired = false;

        @ConfigOption(name = "Blessing: Granted You", desc = "Hide \"Granted you +...\" lines")
        @ConfigEditorBoolean
        @Expose
        public boolean blessingGranted = false;

        @ConfigOption(name = "Blessing: Also Granted You", desc = "Hide \"Also granted you +...\" lines")
        @ConfigEditorBoolean
        @Expose
        public boolean blessingAlsoGranted = false;

        @ConfigOption(name = "Weak Radio", desc = "Hide \"Your radio is weak. Find another enjoyer to boost it.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean radioWeak = false;

    }

    public static class StashAccordion {

        @ConfigOption(name = "Items Stashed", desc = "Hide \"You have N items stashed away!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean stashItems = false;

        @ConfigOption(name = "Materials Stashed", desc = "Hide \"You have N materials stashed away!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean stashMaterials = false;

        @ConfigOption(name = "Stash Material Types", desc = "Hide \"(This totals N types of materials stashed!)\"")
        @ConfigEditorBoolean
        @Expose
        public boolean stashTypes = false;

        @ConfigOption(name = "Pick Up Prompt", desc = "Hide \">>> CLICK HERE to pick them up! <<<\"")
        @ConfigEditorBoolean
        @Expose
        public boolean stashClick = false;

        @ConfigOption(name = "SkyHanni Stash Items", desc = "Hide SkyHanni's \"You have N items in stash...\" message")
        @ConfigEditorBoolean
        @Expose
        public boolean stashSkyHanniItems = false;

        @ConfigOption(name = "SkyHanni Stash Materials", desc = "Hide SkyHanni's \"You have N materials in stash, totalling N types...\" message")
        @ConfigEditorBoolean
        @Expose
        public boolean stashSkyHanniMaterials = false;

        @ConfigOption(name = "Inventory Full", desc = "Hide \"Your inventory is full!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean inventoryFull = false;

    }

    public static class DamageAccordion {

        @ConfigOption(name = "Crypt Wither Skull", desc = "Hide \"A Crypt Wither Skull exploded, hitting you for N damage.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean cryptWitherSkull = false;

        @ConfigOption(name = "Maxor's Frenzy", desc = "Hide \"Maxor's Frenzy hit you for N damage.\"")
        @ConfigEditorBoolean
        @Expose
        public boolean maxorFrenzy = false;

        @ConfigOption(name = "Other Damage Taken", desc = "Hide other \"<source> hit you for N damage.\" messages (traps, Noxious Ash Cloud, ...)")
        @ConfigEditorBoolean
        @Expose
        public boolean otherDamageTaken = false;

        @ConfigOption(name = "Odin Dragon Spawned", desc = "Hide Odin's \"<colour> dragon spawned\" message")
        @ConfigEditorBoolean
        @Expose
        public boolean odinDragonSpawned = false;

        @ConfigOption(name = "Odin Dragon Counts", desc = "Hide Odin's \"<colour> dragon counts.\" message")
        @ConfigEditorBoolean
        @Expose
        public boolean odinDragonCounts = false;

    }

    public static class MiscAccordion {

        @ConfigOption(name = "GEXP", desc = "Hide \"You earned N GEXP from playing SkyBlock!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean gexp = false;

        @ConfigOption(name = "NPC Sales", desc = "Hide \"You sold <item> xN for N Coins!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean npcSell = false;

        @ConfigOption(name = "Salvage Header", desc = "Hide \"You salvaged N items for:\"")
        @ConfigEditorBoolean
        @Expose
        public boolean salvage = false;

        @ConfigOption(name = "Blocks in the Way", desc = "Hide \"There are blocks in the way!\"")
        @ConfigEditorBoolean
        @Expose
        public boolean blocksInTheWay = false;

        @ConfigOption(name = "Odin Strength", desc = "Hide Odin's \"Gained strength: N\" message")
        @ConfigEditorBoolean
        @Expose
        public boolean odinStrength = false;

    }

}
