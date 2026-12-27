package de.vantrex.skysens.client.features.gemstone;

import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.core.feature.TooltipFeature;
import de.vantrex.skysens.client.skyblock.bazaar.BazaarTaxTracker;
import de.vantrex.skysens.client.skyblock.gemstone.GemstoneSackLore;
import de.vantrex.skysens.client.skyblock.gemstone.GemstoneSellAdvisor;
import de.vantrex.skysens.client.skyblock.gemstone.GemstoneSellHint;
import de.vantrex.skysens.client.skyblock.item.HypixelExtraAttributes;
import de.vantrex.skysens.client.skyblock.price.BazaarQuote;
import de.vantrex.skysens.client.skyblock.price.ItemPriceService;
import de.vantrex.skysens.client.util.ChatUtil;
import de.vantrex.skysens.client.util.ItemUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Adds to the tooltip of a gem type in the {@code Gemstones Sack} menu how to get the most coins for it: which quality to
 * craft up to and whether to sell to the NPC or on the bazaar, per Rough gemstone and for the stored amounts. Tooltip text
 * only, nothing is clicked or sent. Prices: {@link ItemPriceService} (bazaar and NPC), the tax:
 * {@link BazaarTaxTracker}; the maths is in {@link GemstoneSellAdvisor}.
 */
@SkySensFeature
public class GemstoneSellHintFeature implements TooltipFeature {

    private static final String SACK_TITLE = "Gemstones Sack";

    private static final GemstoneSellAdvisor.Prices PRICES = new GemstoneSellAdvisor.Prices() {
        @Override
        public @NotNull OptionalDouble npc(@NotNull String id) {
            return ItemPriceService.getInstance().getNpcSellPrice(id);
        }

        @Override
        public @NotNull OptionalDouble instaSell(@NotNull String id) {
            final Optional<BazaarQuote> quote = ItemPriceService.getInstance().getBazaarQuote(id);
            return quote.isPresent() ? OptionalDouble.of(quote.get().instaSell()) : OptionalDouble.empty();
        }

        @Override
        public @NotNull OptionalDouble sellOffer(@NotNull String id) {
            final Optional<BazaarQuote> quote = ItemPriceService.getInstance().getBazaarQuote(id);
            return quote.isPresent() ? OptionalDouble.of(quote.get().sellOffer()) : OptionalDouble.empty();
        }

        /** The crystal of the Perfect forge recipe ({@code RUBY_CRYSTAL}): lowest BIN from the auction price data. */
        @Override
        public @NotNull OptionalDouble crystal(@NotNull String gem) {
            return ItemPriceService.getInstance().getLowestBin(gem.toUpperCase(Locale.ROOT) + "_CRYSTAL");
        }
    };

    @Override
    public boolean isActive() {
        return SkysensConfig.getInstance().qolCategory.gemstoneSackSellHint;
    }

    @Override
    public void appendTooltip(ItemStack stack, List<Component> lines) {
        final Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?>) || !SACK_TITLE.equals(ChatUtil.strip(screen.getTitle().getString()))) {
            return;
        }
        final String id = HypixelExtraAttributes.getExtraAttributes(stack).flatMap(tag -> tag.getString("id")).orElse(null);
        if (GemstoneSackLore.gem(id) == null) {
            return;
        }
        final GemstoneSackLore.Stock stock = GemstoneSackLore.read(id, ItemUtil.strippedLore(stack));
        if (stock == null) {
            return; // an item of the player's inventory with the same id
        }
        final BazaarTaxTracker.Rate tax = BazaarTaxTracker.getInstance().rate();
        for (final String line : GemstoneSellHint.lines(stock, PRICES, tax.percent(), tax.known())) {
            lines.add(Component.literal(line));
        }
    }

}
