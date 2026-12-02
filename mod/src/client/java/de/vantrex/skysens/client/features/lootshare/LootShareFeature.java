package de.vantrex.skysens.client.features.lootshare;

import de.vantrex.skysens.client.chatcommand.ChatChannel;
import de.vantrex.skysens.client.chatcommand.ChatCommandService;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.event.SkysensListener;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.features.lootshare.config.LootShareAccordion;
import de.vantrex.skysens.client.skyblock.drop.ChatDrop;
import de.vantrex.skysens.client.skyblock.drop.ChatDropParser;
import de.vantrex.skysens.client.skyblock.drop.DropSignal;
import de.vantrex.skysens.client.skyblock.drop.DropTierEnum;
import de.vantrex.skysens.client.skyblock.drop.ItemDrop;
import de.vantrex.skysens.client.skyblock.event.ItemDropEvent;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.util.NumberUtil;

import java.util.regex.Pattern;

/**
 * Posts our rare drops to co-op chat, e.g. "RARE DROP! Judgement Core (+250% Magic Find)". Reads the drops from the
 * {@link ItemDropEvent} of {@code DropService} (raw chat, before chat stacking mods); recording their value for the
 * profit tracker and BI happens there and in {@link DropProfitFeature}, not here.
 */
@SkySensFeature
public class LootShareFeature implements AfterTickFeature, SkysensListener<ItemDropEvent> {

    private static final Pattern RUNE_PATTERN = Pattern.compile("^(.+) Rune ([IVXLC]+)$");
    private static final String PET_DROP = "PET DROP!";

    public LootShareFeature() {
        EventListenerRegistry.REGISTRY.registerListener(this, ItemDropEvent.class);
    }

    @Override
    public void handle(ItemDropEvent event) {
        final ChatDrop chat = event.getChat();
        // Compact finds, treasure, Pristine gems and pest loot are no rare drops to share
        if (chat == null || chat.signal() == DropSignal.COMPACT || chat.signal() == DropSignal.TREASURE
                || chat.signal() == DropSignal.PRISTINE || chat.signal() == DropSignal.PEST || chat.signal() == DropSignal.CROP_FEVER || event.getDrops().isEmpty()) {
            return;
        }
        final LootShareAccordion config = SkysensConfig.getInstance().chatCommandsCategory.lootShare;
        if (!config.enabled) {
            return;
        }
        final ItemDrop drop = event.getDrops().getFirst();
        final String item = chat.item();
        final Double value = drop.coins();
        final boolean worthSharing = value != null ? isWorthEnough(value, config) : shouldShareUnknownPrice(config);
        if (!this.shouldShareTier(chat.prefix()) || !worthSharing
                || (!config.shareRunes && RUNE_PATTERN.matcher(item).matches())) {
            return;
        }
        String text = ChatDropParser.asciiOnly(config.includeMagicFind ? chat.text() : ChatDropParser.withoutMagicFind(chat.text()));
        if (config.showPrice && value != null) {
            text += " - " + NumberUtil.formatCoins(value) + " coins";
        }
        ChatCommandService.getInstance().send(ChatChannel.COOP, chat.prefix() + " " + text);
    }

    @Override
    public void afterTick() {
        if (needsPrices(SkysensConfig.getInstance().chatCommandsCategory.lootShare)) {
            ItemPriceService.getInstance().prefetch();
            // enchanted books and runes are priced by id from SkySens' own data, also while SkyHanni is installed
            ItemPriceService.getInstance().prefetchOwn();
        }
    }

    private static boolean needsPrices(LootShareAccordion config) {
        // sharing always needs the price, worthless drops are never shared
        return isTrackingProfit() || config.enabled;
    }

    private static boolean isTrackingProfit() {
        return SkysensConfig.getInstance().generalCategory.profitTracker.enabled;
    }

    private boolean shouldShareTier(String prefix) {
        final LootShareAccordion config = SkysensConfig.getInstance().chatCommandsCategory.lootShare;
        if (prefix.equals(PET_DROP)) {
            return config.petDrops;
        }
        final DropTierEnum tier = DropTierEnum.fromPrefix(prefix);
        return tier != null && tier.ordinal() >= config.minimumTier.ordinal();
    }

    private static boolean isWorthEnough(double value, LootShareAccordion config) {
        // e.g. a bazaar item without sell offers has an insta-buy price of 0
        return value > 0 && value >= config.minimumPriceMillions * 1_000_000.0;
    }

    private static boolean shouldShareUnknownPrice(LootShareAccordion config) {
        return config.minimumPriceMillions <= 0 || config.shareUnknownPrice;
    }

    @Override
    public boolean isActive() {
        // also without sharing: keeps the prices loaded for the profit tracker
        return SkysensConfig.getInstance().chatCommandsCategory.lootShare.enabled || isTrackingProfit();
    }

}
