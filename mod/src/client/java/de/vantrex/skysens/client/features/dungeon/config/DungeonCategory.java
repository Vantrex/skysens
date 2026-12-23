package de.vantrex.skysens.client.features.dungeon.config;

import com.google.gson.annotations.Expose;
import io.github.notenoughupdates.moulconfig.annotations.Accordion;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class DungeonCategory {

    @ConfigOption(name = "Chest Profit Tracker", desc = "Track the profit of opened reward chests (dungeons and Kuudra)")
    @Accordion
    @Expose
    public ChestProfitAccordion chestProfit = new ChestProfitAccordion();

    @ConfigOption(name = "Chest Loot Share", desc = "Share the loot of opened reward chests in party or co-op chat")
    @Accordion
    @Expose
    public ChestLootShareAccordion chestLootShare = new ChestLootShareAccordion();

    @ConfigOption(name = "Run Stats", desc = "Average time, score and deaths of your dungeon runs this session")
    @Accordion
    @Expose
    public RunStatsAccordion runStats = new RunStatsAccordion();

    @ConfigOption(name = "Lag Report", desc = "Time lost to server lag in dungeon and Kuudra runs, sent after the run")
    @Accordion
    @Expose
    public LagReportAccordion lagReport = new LagReportAccordion();
    @ConfigOption(name = "Kismet Reroll Advisor", desc = "Shows whether rerolling a reward chest with a Kismet Feather is worth it")
    @Accordion
    @Expose
    public KismetAdvisorAccordion kismetAdvisor = new KismetAdvisorAccordion();

    @ConfigOption(name = "Last Room Alert", desc = "Shows \"Last Room!\" in the room next to the blood door while blood isn't open")
    @Accordion
    @Expose
    public LastRoomAlertAccordion lastRoomAlert = new LastRoomAlertAccordion();

}
