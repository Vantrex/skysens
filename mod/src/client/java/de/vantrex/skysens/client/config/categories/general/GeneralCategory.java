package de.vantrex.skysens.client.config.categories.general;

import de.vantrex.skysens.client.skyblock.profit.config.ProfitTrackerAccordion;
import de.vantrex.skysens.client.update.config.UpdatesAccordion;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.notification.NotificationDisplayTypeEnum;
import io.github.notenoughupdates.moulconfig.annotations.Accordion;
import de.vantrex.skysens.client.ui.HudEditorScreen;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorButton;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class GeneralCategory {

    @ConfigOption(name = "Edit HUD Positions", desc = "Move and scale every SkySens HUD: drag to move (snaps, hold Shift to move freely), arrow keys nudge, Ctrl + scroll to scale, right click to reset, Ctrl + Z to undo. Also /skysens hud")
    @ConfigEditorButton(buttonText = "Edit HUD")
    public Runnable editHudPositions = HudEditorScreen::open;

    @ConfigOption(name = "Notification Display Type", desc = "The type of display to use for notifications")
    @ConfigEditorDropdown
    @Expose
    public NotificationDisplayTypeEnum notificationDisplayType = NotificationDisplayTypeEnum.TITLE;

    @ConfigOption(name = "Notification Sound", desc = "Play a sound when a notification is displayed")
    @ConfigEditorBoolean
    @Expose
    public boolean playSound;

    @ConfigOption(name = "Hold Notifications While AFK", desc = "Keep notifications back while you have not moved for a minute, and show them once you move again")
    @ConfigEditorBoolean
    @Expose
    public boolean holdNotificationsWhileAfk = true;

    @ConfigOption(name = "Hold Notifications In Combat", desc = "Keep notifications back while you are fighting, and show them once you stopped")
    @ConfigEditorBoolean
    @Expose
    public boolean holdNotificationsInCombat;

    @ConfigOption(name = "Out of Combat After (seconds)", desc = "Seconds without taking or dealing damage until held notifications are shown")
    @ConfigEditorSlider(minValue = 3f, maxValue = 60f, minStep = 1f)
    @Expose
    public float notificationOutOfCombatSeconds = 10f;

    @ConfigOption(name = "Hold Notifications In Dungeons and Kuudra", desc = "Keep notifications back during a dungeon or Kuudra run, and show them once you left it")
    @ConfigEditorBoolean
    @Expose
    public boolean holdNotificationsInInstances;

    @ConfigOption(name = "Hold Notifications During Slayer Quests", desc = "Keep notifications back while a slayer quest is active, and show them once it is completed, failed or cancelled")
    @ConfigEditorBoolean
    @Expose
    public boolean holdNotificationsDuringSlayerQuest;

    @ConfigOption(name = "Wait for Transfer Cooldown", desc = "Hypixel blocks /warp, /hub and similar commands for a few seconds after a server switch. When on, a macro command like that is held until the cooldown is over and then sent. Other commands, chat messages and client-side actions are never delayed")
    @ConfigEditorBoolean
    @Expose
    public boolean waitForTransferCooldown;

    @ConfigOption(name = "Transfer Cooldown Queue", desc = "What happens when a macro command comes in while another one waits for the transfer cooldown: keep only the newest, or queue up to 3 and send them one by one, each after the previous one is done")
    @ConfigEditorDropdown
    @Expose
    public TransferCooldownQueueMode transferCooldownQueueMode = TransferCooldownQueueMode.KEEP_NEWEST;

    @ConfigOption(name = "Profit Tracker", desc = "Session and all-time profit of drops and reward chests, shown by !profit")
    @Accordion
    @Expose
    public ProfitTrackerAccordion profitTracker = new ProfitTrackerAccordion();

    @ConfigOption(name = "Updates", desc = "Automatic updates to SkySens development builds")
    @Accordion
    @Expose
    public UpdatesAccordion updates = new UpdatesAccordion();

}
