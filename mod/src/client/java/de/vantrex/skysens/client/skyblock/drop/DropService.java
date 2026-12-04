package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.garden.CropFeverState;
import de.vantrex.skysens.client.skyblock.event.SackSummaryEvent;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.compactor.CompactorSettings;
import de.vantrex.skysens.client.skyblock.compactor.CompactorTracker;
import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipeService;
import de.vantrex.skysens.client.skyblock.recipe.CompactionRecipes;
import de.vantrex.skysens.client.skyblock.sack.SackItem;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * The shared drop pipeline: turns every way Hypixel reports a drop into exactly one {@link ItemDropEvent} per physical
 * drop. See {@code docs/architecture/bi.md#drops-t027}.
 * <ul>
 *     <li>Chat drops ("RARE DROP!", "PET DROP!", the Compact enchantment's "COMPACT! You found ...", "PRISTINE!", a
 *     pest's "You received ... for killing a ...!", the bonus crops of an active Crop Fever) are read from the
 *     raw message, before chat stacking mods merge repeated lines. Each line is one drop event and is remembered.</li>
 *     <li>"[Sacks]" summaries ({@link SackSummaryEvent}): the added items minus the remembered chat drops, minus
 *     compaction output ({@link SackDropResolver}). Summaries that overlap a deposit into the sacks are skipped.</li>
 * </ul>
 * Only on SkyBlock. Client thread.
 */
public final class DropService implements RawGameMessageListeningFeature, AfterTickFeature {

    @Getter
    private static final DropService instance = new DropService();

    /** Hypixel's line after "/pickupstash" moved stashed items into the sacks. */
    private static final String STASH_TRANSFER = "You have successfully transferred your items from this stash to your sacks!";
    /** Summaries come a moment after their window ends, so a deposit just before the window still belongs to it. */
    private static final long DEPOSIT_SLACK_MS = 3_000L;
    /**
     * Whether items deposited into the sacks (a sack menu was open, or the stash was moved into the sacks) count as
     * drops. They don't: they were picked up earlier, some already counted. Flip here if that ever changes.
     */
    private static final boolean DEPOSITS_ARE_DROPS = false;

    private final DropMemory memory = new DropMemory();
    /** When a deposit into the sacks was last possible; 0 = never. */
    private long lastDepositMs;

    private DropService() {
        EventListenerRegistry.REGISTRY.registerListener(this::onSackSummary, SackSummaryEvent.class);
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text == null) {
            return;
        }
        if (text.trim().equals(STASH_TRANSFER)) {
            this.lastDepositMs = System.currentTimeMillis();
            return;
        }
        // while a Crop Fever is active its bonus crops (any rarity) are a drop signal of their own
        final Optional<ChatDrop> fever = CropFeverState.getInstance().isFeverActive()
                ? ChatDropParser.parseCropFever(text) : Optional.empty();
        (fever.isPresent() ? fever : ChatDropParser.parse(text)).ifPresent(this::onChatDrop);
    }

    private void onChatDrop(ChatDrop chat) {
        final OptionalDouble value = DropValues.value(chat.item());
        final ItemDrop drop = new ItemDrop(chat.id(), chat.name(), chat.amount(),
                value.isPresent() ? value.getAsDouble() : null, chat.signal(), chat.tier(), chat.magicFind());
        if (chat.signal() == DropSignal.PRISTINE || chat.signal() == DropSignal.PEST) {
            // unverified whether these go into a sack: only a summary covering the line may be used up by it
            this.memory.rememberInWindow(chat.id(), chat.amount(), System.currentTimeMillis());
        } else {
            this.memory.remember(chat.id(), chat.amount(), System.currentTimeMillis());
        }
        EventListenerRegistry.REGISTRY.fireEvent(new ItemDropEvent(List.of(drop), 0, activityOf(chat), chat));
    }

    /**
     * The activity of a chat drop: a fishing treasure is fishing and a pest's loot (its kill line, or a rare drop with
     * a farming bonus such as "(+2,070☘)") is "Pests", whichever listener sees the message first; else what the player
     * is doing.
     */
    static String activityOf(ChatDrop chat) {
        if (chat.signal() == DropSignal.TREASURE) {
            return ProfitService.FISHING;
        }
        if (chat.signal() == DropSignal.CROP_FEVER) {
            return ProfitService.CROP_FEVER;
        }
        if (chat.signal() == DropSignal.PEST
                || (chat.signal() != DropSignal.COMPACT && chat.signal() != DropSignal.PRISTINE
                && ChatDropParser.hasFarmingBonus(chat.text()))) {
            return ProfitService.PESTS;
        }
        return ProfitService.detectActivity();
    }

    /**
     * Another tracker saw items arrive by a chat line of its own (the Magmafish of a trophy fish fillet): the next
     * "[Sacks]" summary that lists them is not a new drop. The tracker counts the value itself.
     */
    public void expectInSacks(String name, int amount) {
        this.memory.remember(DropItemIds.id(name), amount, System.currentTimeMillis());
    }

    /**
     * As {@link #expectInSacks}, for items that may or may not go into a sack (reward blocks of mining chests, corpses
     * and visitors, not verified yet): only a "[Sacks]" summary whose window contains this moment is used up by them,
     * so the same item mined later still counts.
     */
    public void expectInSacksInWindow(String name, int amount) {
        this.memory.rememberInWindow(DropItemIds.id(name), amount, System.currentTimeMillis());
    }

    private void onSackSummary(SackSummaryEvent event) {
        if (event.getAdded().isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        // chat drops are used up by their sack entry also in a skipped summary, so they don't eat a later one
        final List<SackItem> unreported = new ArrayList<>();
        for (final SackItem item : event.getAdded()) {
            final int left = this.memory.subtract(DropItemIds.id(item.name()), item.amount(), now, event.getWindowMs());
            if (left > 0) {
                unreported.add(new SackItem(item.name(), left, item.sack()));
            }
        }
        if (!DEPOSITS_ARE_DROPS && this.lastDepositMs >= now - event.getWindowMs() - DEPOSIT_SLACK_MS) {
            ClientUtil.sendDebug("Drops: sack summary skipped, items were deposited into the sacks");
            return;
        }
        final List<ItemDrop> drops = new ArrayList<>();
        // the compactor menu's settings and recipes (read when the player opens it) over the NEU recipes
        final CompactorSettings compactor = CompactorTracker.getInstance().settings();
        final CompactionRecipes recipes = compactor.applyTo(CompactionRecipeService.getInstance().getRecipes());
        final Set<String> stale = SackDropResolver.contradictedSettings(unreported, event.getRemoved(), recipes, compactor);
        if (!stale.isEmpty()) {
            ClientUtil.sendDebug("Drops: compactor menu said " + stale + " are not compacted, but the summary compacted them; "
                    + "setting not used for this summary");
        }
        for (final SackDropResolver.SackDrop sackDrop : SackDropResolver.resolve(unreported, event.getRemoved(), DropValues::unitPrice,
                recipes, compactor)) {
            final OptionalDouble value = DropValues.value(sackDrop.name(), sackDrop.amount());
            drops.add(new ItemDrop(DropItemIds.id(sackDrop.name()), sackDrop.name(), sackDrop.amount(),
                    value.isPresent() ? value.getAsDouble() : null, DropSignal.SACK, null, null));
        }
        if (!drops.isEmpty()) {
            EventListenerRegistry.REGISTRY.fireEvent(new ItemDropEvent(List.copyOf(drops), event.getWindowMs(),
                    ProfitService.detectActivity(), null));
        }
    }

    @Override
    public void afterTick() {
        if (!SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        // drop values and the compaction check need prices, also when neither loot share nor !profit is on
        ItemPriceService.getInstance().prefetch();
        ItemPriceService.getInstance().prefetchOwn();
        // the compaction check uses the recipes (cache file, NEU repo); loads in the background
        CompactionRecipeService.getInstance().refreshIfNeeded();
        // "Insert inventory" and dragging items into a sack happen in the sack menus ("Mining Sack", "Sack of Sacks")
        final Screen screen = Minecraft.getInstance().gui.screen();
        if (screen != null && screen.getTitle().getString().contains("Sack")) {
            this.lastDepositMs = System.currentTimeMillis();
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
