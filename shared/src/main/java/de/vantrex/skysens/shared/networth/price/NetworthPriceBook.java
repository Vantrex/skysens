package de.vantrex.skysens.shared.networth.price;

import de.vantrex.skysens.shared.bi.api.NetworthPriceMode;

import java.util.Objects;
import java.util.OptionalDouble;

/**
 * The networth price order (design T074 2.4): bazaar by the price mode, then SkyHelper's market price, then the lowest
 * BIN fallback. The first source with a positive price wins.
 *
 * <p>The NPC sell price is deliberately not part of this book: several SkyHelper rules treat "has a price" as a
 * signal (prestige expansion, fragged starred items, skins, Midas weapons) and must not see NPC prices. The engine
 * uses the NPC sell price from the {@link de.vantrex.skysens.shared.networth.catalog.ItemCatalog} only for an item's
 * base when nothing else priced it, and marks the item unpriced when that is missing too.
 *
 * <p>The mode only changes bazaar items. One book per mode; build both from the same sources.
 */
public final class NetworthPriceBook implements PriceBook {

    private final BazaarPrices bazaar;
    private final NetworthPriceMode mode;
    private final PriceBook market;
    private final PriceBook lowestBin;

    private NetworthPriceBook(Builder builder) {
        this.bazaar = builder.bazaar;
        this.mode = builder.mode;
        this.market = builder.market;
        this.lowestBin = builder.lowestBin;
    }

    public static Builder builder() {
        return new Builder();
    }

    public NetworthPriceMode mode() {
        return mode;
    }

    @Override
    public OptionalDouble price(String id) {
        OptionalDouble bazaarPrice = bazaarPrice(id);
        if (bazaarPrice.isPresent()) {
            return bazaarPrice;
        }
        OptionalDouble marketPrice = positive(market.price(id));
        if (marketPrice.isPresent()) {
            return marketPrice;
        }
        return positive(lowestBin.price(id));
    }

    /** Which source {@link #price(String)} takes the price from. */
    public PriceSource source(String id) {
        if (bazaarPrice(id).isPresent()) {
            return PriceSource.BAZAAR;
        }
        if (positive(market.price(id)).isPresent()) {
            return PriceSource.MARKET;
        }
        if (positive(lowestBin.price(id)).isPresent()) {
            return PriceSource.LOWEST_BIN;
        }
        return PriceSource.NONE;
    }

    private OptionalDouble bazaarPrice(String id) {
        return positive(mode == NetworthPriceMode.IB ? bazaar.instaBuy(id) : bazaar.buyOrder(id));
    }

    private static OptionalDouble positive(OptionalDouble price) {
        if (price.isPresent() && price.getAsDouble() > 0 && Double.isFinite(price.getAsDouble())) {
            return price;
        }
        return OptionalDouble.empty();
    }

    public static final class Builder {
        private BazaarPrices bazaar = BazaarPrices.EMPTY;
        private NetworthPriceMode mode = NetworthPriceMode.BO;
        private PriceBook market = PriceBook.EMPTY;
        private PriceBook lowestBin = PriceBook.EMPTY;

        private Builder() {
        }

        /** Bazaar prices and which side to use (default: none, buy order). */
        public Builder bazaar(BazaarPrices bazaar, NetworthPriceMode mode) {
            this.bazaar = Objects.requireNonNull(bazaar);
            this.mode = Objects.requireNonNull(mode);
            return this;
        }

        /** SkyHelper's market prices (default: none). */
        public Builder market(PriceBook market) {
            this.market = Objects.requireNonNull(market);
            return this;
        }

        /** Lowest BIN fallback (default: none). */
        public Builder lowestBin(PriceBook lowestBin) {
            this.lowestBin = Objects.requireNonNull(lowestBin);
            return this;
        }

        public NetworthPriceBook build() {
            return new NetworthPriceBook(this);
        }
    }
}
