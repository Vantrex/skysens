package de.vantrex.skysens.client.features.dungeon;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.bi.BiEvent;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import de.vantrex.skysens.shared.bi.event.EventTypes;
import de.vantrex.skysens.client.chatcommand.ChatChannel;
import de.vantrex.skysens.client.chatcommand.ChatCommandService;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.dungeon.config.ChestLootShareAccordion;
import de.vantrex.skysens.client.features.dungeon.config.DungeonCategory;
import de.vantrex.skysens.client.skyblock.crimson.CrimsonBonuses;
import de.vantrex.skysens.client.skyblock.crimson.CrimsonTracker;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.GameMessageListeningFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.skyblock.profit.ProfitService;
import de.vantrex.skysens.client.skyblock.profit.ProfitRepository;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.ItemUtil;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import de.vantrex.skysens.client.util.NumberUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks and shares the loot of opened dungeon and Kuudra reward chests.
 * <p>
 * Hypixel announces an opened chest in chat, one message with the chest type and the rewards:
 * <pre>
 *   BEDROCK CHEST REWARDS
 *     RARE REWARD! Recombobulator 3000
 *     Enchanted Book (Wisdom II)
 *     Undead Essence x102
 * </pre>
 * The message has no cost, so the cost is read from the "Open Reward Chest" button (slot 31) while the
 * chest is open, like SkyHanni and Odin do: "100,000 Coins", "FREE" and/or a key.
 * <p>
 * The profit of a dungeon chest also counts for its floor in {@link DungeonRunStats}: the floor of the instance
 * for chests opened in the run, or the floor of the run opened at Croesus ("Master Catacombs - Floor VII").
 */
@SkySensFeature
public class RewardChestFeature implements GameMessageListeningFeature, AfterTickFeature {

    private static final Pattern REWARDS_HEADER = Pattern.compile("^\\s*(\\w+) CHEST REWARDS\\s*$");
    /** Boss room and Croesus chests ("Bedrock Chest", "Bedrock"), Kuudra chests ("Paid Chest Chest"). */
    private static final Pattern CHEST_SCREEN = Pattern.compile("^(Wood|Iron|Gold|Diamond|Emerald|Obsidian|Bedrock|Free|Paid)(?: Chest){0,2}$");
    /** A run's chests at Croesus. */
    private static final Pattern CROESUS_RUN_SCREEN = Pattern.compile("^(Master )?Catacombs - Floor ([IVX]+)$");
    private static final int OPEN_BUTTON_SLOT = 31;
    /** The info item of a Kuudra chest, its lore names the tier. */
    private static final int INFO_SLOT = 49;
    /** A cost seen longer ago than this belongs to another chest. */
    private static final long COST_MAX_AGE_MS = 2 * 60 * 1000;
    private static final int MAX_SHARE_LENGTH = 200;

    private static final Pattern RARE_REWARD = Pattern.compile("^RARE REWARD! ");
    private static final Pattern COINS = Pattern.compile("^([\\d,]+) Coins$");
    private static final Pattern BOOK = Pattern.compile("^Enchanted Book \\((.+) ([IVXLC]+)\\)$");
    private static final Pattern SHARD = Pattern.compile("^(.+) Shard(?: x([\\d,]+))?$");
    private static final Pattern AMOUNT = Pattern.compile("^(.+?) x([\\d,]+)$");

    private final Map<String, SeenCost> costByChest = new HashMap<>();
    private final Map<String, KuudraTier> infoTierByChest = new HashMap<>();
    private final Map<String, SeenFloor> floorByChest = new HashMap<>();
    /** The floor of the run last opened at Croesus. */
    private @Nullable SeenFloor croesusFloor;
    /** The tier of the Kuudra run the player entered last, for free chests (they show no key). */
    private @Nullable KuudraTier enteredTier;
    private final ProfitRepository.DungeonChestStats session = new ProfitRepository.DungeonChestStats();

    /** Cost parts seen on the open button: coins, and keys that are priced once the chest is opened. */
    record SeenCost(double coins, List<String> keys, long seenAt) {
    }

    /** The floor ("M7") a chest belongs to. */
    private record SeenFloor(String floor, long seenAt) {
    }

    /** A reward line with its value; {@code source} is the price provider, null if the line is coins or unpriced. */
    private record Reward(String name, double value, @Nullable String source, boolean priced) {
    }

    /** The price of a key and where it came from. */
    private record KeyPrice(double price, @Nullable String source, @Nullable String keyCost) {
    }

    /** A rewards message still receiving reward lines. */
    private record PendingChest(String chest, List<Reward> rewards, long startedAt) {
    }

    /** All lines arrive at once; if the closing separator never comes, finish after this. */
    private static final long PENDING_TIMEOUT_MS = 1000;
    private @Nullable PendingChest pending;

    @Override
    public boolean isActive() {
        final DungeonCategory config = SkysensConfig.getInstance().dungeonCategory;
        return config.chestProfit.enabled || config.chestLootShare.enabled;
    }

    // --- cost from the open chest GUI ---

    @Override
    public void afterTick() {
        if (this.pending != null && System.currentTimeMillis() - this.pending.startedAt() > PENDING_TIMEOUT_MS) {
            this.finishPending();
        }
        final Screen screen = Minecraft.getInstance().gui.screen();
        final String screenTitle = screen == null ? null : screen.getTitle().getString().trim();
        final Matcher croesusRun = screenTitle == null ? null : CROESUS_RUN_SCREEN.matcher(screenTitle);
        if (croesusRun != null && croesusRun.matches()) {
            this.croesusFloor = new SeenFloor((croesusRun.group(1) == null ? "F" : "M")
                    + ItemIdUtil.romanToInt(croesusRun.group(2)), System.currentTimeMillis());
        }
        final Matcher title = screenTitle == null ? null : CHEST_SCREEN.matcher(screenTitle);
        final boolean chestOpen = title != null && title.matches();
        if (chestOpen || isNearRewardChests()) {
            // load prices before the first chest is opened; only here, not everywhere on SkyBlock
            ItemPriceService.getInstance().prefetch();
            ItemPriceService.getInstance().prefetchOwn();
        }
        if (chestOpen) {
            final SeenFloor floor = this.currentChestFloor();
            if (floor != null) {
                this.floorByChest.put(title.group(1).toUpperCase(Locale.ROOT), floor);
            }
        }
        if (!chestOpen || !(screen instanceof AbstractContainerScreen<?> container)
                || container.getMenu().slots.size() <= OPEN_BUTTON_SLOT) {
            return;
        }
        final Slot button = container.getMenu().slots.get(OPEN_BUTTON_SLOT);
        final SeenCost cost = readCost(button.getItem());
        if (cost != null) {
            this.costByChest.put(title.group(1).toUpperCase(Locale.ROOT), cost);
        }
        if (container.getMenu().slots.size() > INFO_SLOT) {
            final KuudraTier infoTier = KuudraTier.ofInfoLore(
                    ItemUtil.strippedLore(container.getMenu().slots.get(INFO_SLOT).getItem()));
            if (infoTier != null) {
                this.infoTierByChest.put(title.group(1).toUpperCase(Locale.ROOT), infoTier);
            }
        }
    }

    private static boolean isNearRewardChests() {
        final SkyblockLocationEnum location = LocationService.getInstance().getCurrentLocation();
        // dungeon and Kuudra runs, the Dungeon Hub (Croesus) and the Crimson Isle
        return location != null && location.isInstance()
                || location == SkyblockLocationEnum.DUNGEON_HUB || location == SkyblockLocationEnum.CRIMSON_ISLE;
    }

    /** The floor of a chest open right now: the instance's floor in a run, else the run last opened at Croesus. */
    private @Nullable SeenFloor currentChestFloor() {
        if (LocationService.getInstance().getCurrentLocation() == SkyblockLocationEnum.CATACOMBS) {
            final String floor = DungeonRunStats.getInstance().getCurrentFloor();
            return floor == null ? null : new SeenFloor(floor, System.currentTimeMillis());
        }
        final SeenFloor croesus = this.croesusFloor;
        return croesus != null && System.currentTimeMillis() - croesus.seenAt() <= COST_MAX_AGE_MS ? croesus : null;
    }

    /** Cost parts from the lore of the open button, or null if the lore has no cost (yet). Runs every tick, so no pricing here. */
    static @Nullable SeenCost readCost(ItemStack button) {
        return readCost(ItemUtil.strippedLore(button));
    }

    static @Nullable SeenCost readCost(List<String> lore) {
        boolean found = false;
        double coins = 0;
        final List<String> keys = new ArrayList<>();
        for (final String text : lore) {
            final Matcher coinsLine = COINS.matcher(text);
            if (coinsLine.matches()) {
                coins += NumberUtil.parseNumber(coinsLine.group(1));
                found = true;
            } else if (text.equalsIgnoreCase("FREE")) {
                found = true;
            } else if (text.endsWith(" Key") && !text.startsWith("Requires")) {
                // Dungeon Chest Key, Kuudra keys
                keys.add(text);
                found = true;
            }
        }
        return found ? new SeenCost(coins, keys, System.currentTimeMillis()) : null;
    }

    // --- the rewards message ---

    @Override
    public void onGameMessage(Component message, boolean overlay) {
        if (overlay || !this.isActive() || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (text != null && text.contains("entered Kuudra's Hollow")) {
            final KuudraTier tier = KuudraTier.ofEnteredLine(text, Minecraft.getInstance().getUser().getName());
            if (tier != null) {
                this.enteredTier = tier;
            }
        }
        if (text == null || (this.pending == null && !text.contains("CHEST REWARDS"))) {
            return;
        }
        // Hypixel sends the header and every reward as separate messages, closed by a separator line
        for (final String rawLine : text.split("\n")) {
            this.handleLine(rawLine);
        }
    }

    private void handleLine(String rawLine) {
        final Matcher header = REWARDS_HEADER.matcher(rawLine);
        if (header.matches()) {
            this.finishPending();
            this.pending = new PendingChest(header.group(1).toUpperCase(Locale.ROOT), new ArrayList<>(), System.currentTimeMillis());
            return;
        }
        if (this.pending == null) {
            return;
        }
        // drop "RARE REWARD!", the separator, dungeon stars ("Terror Leggings ✪✪") and chat-mod repeat counters (" (2)")
        final String name = RARE_REWARD.matcher(rawLine.trim()).replaceFirst("")
                .replaceAll("[^\\x20-\\x7E]", "")
                .replaceAll("(?:^| )\\(\\d+\\)$", "")
                .trim();
        // rewards are indented; the separator or any other message ends the list
        if (name.isEmpty() || name.startsWith("---") || !rawLine.startsWith("  ")) {
            this.finishPending();
            return;
        }
        final PendingChest chest = this.pending;
        chest.rewards().add(value(name));
    }

    private void finishPending() {
        final PendingChest chest = this.pending;
        this.pending = null;
        if (chest != null) {
            this.onChestOpened(chest.chest(), chest.rewards());
        }
    }

    private void onChestOpened(String chest, List<Reward> shown) {
        final SeenCost seen = this.costByChest.remove(chest);
        final boolean costSeen = seen != null && System.currentTimeMillis() - seen.seenAt() <= COST_MAX_AGE_MS;
        final Set<String> sources = new TreeSet<>();
        String keyCost = null;
        double cost = 0;
        boolean costKnown = costSeen;
        final KuudraTier infoTier = this.infoTierByChest.remove(chest);
        KuudraTier tier = isKuudra(chest) ? (infoTier != null ? infoTier : this.enteredTier) : null;
        if (costSeen) {
            cost = seen.coins();
            for (final String key : seen.keys()) {
                final KeyPrice price = keyPrice(key);
                if (price == null) {
                    // no price for the key: counts as 0 in the totals, but the chest is marked costKnown=false
                    costKnown = false;
                } else {
                    cost += price.price();
                    if (price.keyCost() != null) {
                        keyCost = price.keyCost();
                    }
                    if (price.source() != null) {
                        sources.add(price.source());
                    }
                }
                final KuudraTier keyTier = KuudraTier.ofKey(key);
                if (keyTier != null) {
                    tier = keyTier;
                }
            }
        }
        // Crimson Essence is credited with the Kuudra pet's and the attributes' bonus on top of the shown amount
        String essenceBonus = null;
        double bonus = 0;
        if (shown.stream().anyMatch(reward -> {
            final ChestEssence essence = ChestEssence.parse(reward.name());
            return essence != null && essence.type().equals("CRIMSON");
        })) {
            final CrimsonTracker crimson = CrimsonTracker.getInstance();
            if (!crimson.attributesKnown()) {
                crimson.hintAttributes();
            }
            final double pet = crimson.petBonus();
            final double shard = crimson.shardBonus();
            bonus = pet + shard;
            essenceBonus = "pet=" + percent(pet) + ",shard=" + (crimson.attributesKnown() ? percent(shard) : "unknown");
        }
        final List<Reward> rewards = new ArrayList<>();
        for (final Reward reward : shown) {
            final ChestEssence essence = ChestEssence.parse(reward.name());
            rewards.add(essence != null && essence.type().equals("CRIMSON") && bonus > 0
                    ? new Reward(reward.name(), reward.value() * (1 + bonus), reward.source(), reward.priced()) : reward);
        }
        double revenue = 0;
        int unpriced = 0;
        for (final Reward reward : rewards) {
            revenue += reward.value();
            if (!reward.priced()) {
                unpriced++;
            }
            if (reward.source() != null) {
                sources.add(reward.source());
            }
        }
        final double profit = revenue - cost;
        final String chestName = displayName(chest);
        ClientUtil.sendDebug("Opened " + chestName + ": revenue " + revenue + ", cost " + (costKnown ? cost : "unknown") + ", " + rewards);

        final DungeonCategory config = SkysensConfig.getInstance().dungeonCategory;
        if (config.chestProfit.enabled) {
            final SeenFloor floor = this.floorByChest.remove(chest);
            final String key = chestKey(chest, floor, tier);
            {
                this.session.add(revenue, cost);
                RepositoryRegistry.PROFIT_REPOSITORY.dungeonChests.add(revenue, cost);
                this.session.addTo(key, revenue, cost);
                RepositoryRegistry.PROFIT_REPOSITORY.dungeonChests.addTo(key, revenue, cost);
                // the total stays tracked as "Dungeons", the floor's share comes on top for the run stats
                ProfitService.getInstance().record(isKuudra(chest) ? ProfitService.KUUDRA : ProfitService.DUNGEONS, profit);
                if (!isKuudra(chest) && floor != null && System.currentTimeMillis() - floor.seenAt() <= COST_MAX_AGE_MS
                        && config.runStats.enabled) {
                    DungeonRunStats.getInstance().recordChest(floor.floor(), profit);
                }
            }
            final List<String> names = rewards.stream().map(Reward::name).toList();
            final double essenceValue = rewards.stream().filter(r -> ChestEssence.parse(r.name()) != null)
                    .mapToDouble(Reward::value).sum();
            this.recordBi(key, chestName, revenue, cost, profit, costKnown, unpriced, sources,
                    ChestEssence.summarise(names), essenceValue, keyCost, essenceBonus);
            if (config.chestProfit.chatSummary) {
                ClientUtil.sendPrefixed("§7" + chestName + ": " + (costKnown ? coins(profit) : "§7?")
                        + " §8(" + NumberUtil.formatCoins(revenue) + " - " + (costKnown ? NumberUtil.formatCoins(cost) : "? cost") + ")"
                        + " §7| Session: " + coins(this.session.profit()) + " §7over §f" + this.session.chests + " §7chests");
            }
        }
        if (config.chestLootShare.enabled) {
            this.share(chestName, rewards, profit, config.chestLootShare);
        }
    }

    private void share(String chestName, List<Reward> rewards, double profit, ChestLootShareAccordion config) {
        if (profit < config.minimumProfitMillions * 1_000_000.0) {
            return;
        }
        final String suffix = config.showProfit ? " - " + NumberUtil.formatCoins(profit) + " profit" : "";
        final List<Reward> sorted = new ArrayList<>(rewards);
        sorted.sort(Comparator.comparingDouble(Reward::value).reversed());
        final StringBuilder message = new StringBuilder(chestName).append(':');
        int shown = 0;
        for (final Reward reward : sorted) {
            final String name = reward.name().replaceAll("^Enchanted Book \\((.+)\\)$", "$1");
            if (message.length() + name.length() + suffix.length() + 12 > MAX_SHARE_LENGTH) {
                break;
            }
            message.append(shown == 0 ? " " : ", ").append(name);
            shown++;
        }
        if (shown < sorted.size()) {
            message.append(" +").append(sorted.size() - shown).append(" more");
        }
        message.append(suffix);
        for (final ChatChannel channel : config.channel.getChannels()) {
            ChatCommandService.getInstance().send(channel, message.toString());
        }
    }

    // --- pricing ---

    /** Value of one reward line; 0 and not {@code priced} if unknown. */
    private static Reward value(String reward) {
        final ItemPriceService prices = ItemPriceService.getInstance();
        final String idSource = prices.getIdPriceSource();
        final Matcher coins = COINS.matcher(reward);
        if (coins.matches()) {
            return new Reward(reward, NumberUtil.parseNumber(coins.group(1)), null, true);
        }
        final ChestEssence essence = ChestEssence.parse(reward);
        if (essence != null) {
            final OptionalDouble price = prices.getPriceById(essence.priceId());
            return new Reward(reward, price.orElse(0) * essence.amount(), idSource, price.isPresent());
        }
        final Matcher book = BOOK.matcher(reward);
        if (book.matches()) {
            final OptionalDouble price = prices.getBookPrice(book.group(1), ItemIdUtil.romanToInt(book.group(2)));
            return new Reward(reward, price.orElse(0), idSource, price.isPresent());
        }
        final Matcher shard = SHARD.matcher(reward);
        if (shard.matches()) {
            final double amount = shard.group(2) == null ? 1 : NumberUtil.parseNumber(shard.group(2));
            final OptionalDouble price = prices.getPriceById("SHARD_" + ItemIdUtil.toId(shard.group(1)));
            if (price.isPresent()) {
                return new Reward(reward, price.getAsDouble() * amount, idSource, true);
            }
        }
        final Matcher amount = AMOUNT.matcher(reward);
        if (amount.matches()) {
            final OptionalDouble price = prices.getPrice(amount.group(1));
            return new Reward(reward, price.orElse(0) * NumberUtil.parseNumber(amount.group(2)),
                    prices.getPriceSource(amount.group(1)), price.isPresent());
        }
        final OptionalDouble price = prices.getPrice(reward);
        return new Reward(reward, price.orElse(0), prices.getPriceSource(reward), price.isPresent());
    }

    /** A key's price by name ("Fiery Kuudra Key"), for Kuudra keys also by bazaar id; never 0, null if unknown. */
    private static @Nullable KeyPrice keyPrice(String key) {
        final ItemPriceService prices = ItemPriceService.getInstance();
        final OptionalDouble byName = prices.getPrice(key);
        if (byName.isPresent() && byName.getAsDouble() > 0) {
            return new KeyPrice(byName.getAsDouble(), prices.getPriceSource(key), null);
        }
        final KuudraTier tier = KuudraTier.ofKey(key);
        if (tier != null) {
            final OptionalDouble byId = prices.getPriceById(tier.keyId());
            if (byId.isPresent() && byId.getAsDouble() > 0) {
                return new KeyPrice(byId.getAsDouble(), prices.getIdPriceSource(), null);
            }
            // Kuudra keys are an Emissary purchase and in no price feed: price the recipe
            final OptionalDouble sand = prices.getPriceById("ENCHANTED_RED_SAND");
            final OptionalDouble mycelium = prices.getPriceById("ENCHANTED_MYCELIUM");
            final OptionalDouble star = prices.getPriceById("CORRUPTED_NETHER_STAR");
            if (sand.isPresent() && mycelium.isPresent() && star.isPresent()) {
                final CrimsonTracker crimson = CrimsonTracker.getInstance();
                if (!crimson.reputationKnown()) {
                    crimson.hintReputation();
                }
                return new KeyPrice(CrimsonBonuses.keyCost(tier, crimson.reputation(), crimson.faction(), sand.getAsDouble(),
                        mycelium.getAsDouble(), star.getAsDouble()), prices.getIdPriceSource(),
                        crimson.reputationKnown() && crimson.faction() != null ? "recipe" : "estimate");
            }
        }
        return null;
    }

    // --- tracker output ---

    public ProfitRepository.DungeonChestStats getSession() {
        return this.session;
    }

    public static @NotNull String summary(String label, ProfitRepository.DungeonChestStats stats) {
        return "§7Chest profit (" + label + "): " + coins(stats.profit())
                + " §7over §f" + stats.chests + " §7chests §8(revenue " + NumberUtil.formatCoins(stats.revenue)
                + ", cost " + NumberUtil.formatCoins(stats.cost) + ")";
    }

    /**
     * The BI key of a chest: {@code DUNGEON_F7} / {@code DUNGEON_M7} (floor known), {@code DUNGEON}, {@code KUUDRA_T5}
     * (tier known from the key or the run entered) or {@code KUUDRA}.
     */
    private static String chestKey(String chest, @Nullable SeenFloor floor, @Nullable KuudraTier tier) {
        if (isKuudra(chest)) {
            return tier == null ? "KUUDRA" : tier.biKey();
        }
        final boolean floorKnown = floor != null && System.currentTimeMillis() - floor.seenAt() <= COST_MAX_AGE_MS;
        return floorKnown ? "DUNGEON_" + floor.floor() : "DUNGEON";
    }

    /**
     * One {@code drop.chest} per opened chest. {@code coins} = revenue - cost. If a key had no price (or the cost was
     * not seen) the cost only holds what is known and {@code costKnown=false} marks the chest "cost unknown".
     */
    private void recordBi(String key, String chestName, double revenue, double cost, double profit, boolean costKnown,
                          int unpriced, Set<String> sources, @Nullable String essence, double essenceValue,
                          @Nullable String keyCost, @Nullable String essenceBonus) {
        final BiEvent event = BiEvent.delta(EventTypes.DROP_CHEST).key(key).amount(1)
                .attribute(AttributeKeys.REVENUE, String.valueOf(Math.round(revenue)))
                .attribute(AttributeKeys.COST, String.valueOf(Math.round(cost)))
                .attribute(AttributeKeys.CHEST, chestName)
                .attribute(AttributeKeys.UNPRICED, String.valueOf(unpriced));
        event.coins(profit);
        if (!costKnown) {
            event.attribute(AttributeKeys.COST_KNOWN, "false");
        }
        if (keyCost != null) {
            event.attribute(AttributeKeys.KEY_COST, keyCost);
        }
        if (essenceBonus != null) {
            event.attribute(AttributeKeys.ESSENCE_BONUS, essenceBonus);
        }
        if (essence != null) {
            event.attribute(AttributeKeys.ESSENCE, essence);
            event.attribute(AttributeKeys.ESSENCE_VALUE, String.valueOf(Math.round(essenceValue)));
        }
        if (!sources.isEmpty()) {
            event.attribute(AttributeKeys.PRICE_SOURCE, String.join(",", sources));
        }
        BiRecorder.getInstance().record(event);
    }

    private static String percent(double fraction) {
        return String.format(Locale.ROOT, "%.2f", fraction * 100);
    }

    private static String coins(double amount) {
        return (amount >= 0 ? "§a+" : "§c-") + NumberUtil.formatCoins(Math.abs(amount));
    }

    private static boolean isKuudra(String chest) {
        return chest.equals("FREE") || chest.equals("PAID");
    }

    private static String displayName(String chest) {
        return chest.charAt(0) + chest.substring(1).toLowerCase(Locale.ROOT) + " Chest";
    }
}
