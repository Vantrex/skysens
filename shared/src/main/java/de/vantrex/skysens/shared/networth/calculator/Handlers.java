/*
 * Ported from SkyHelper-Networth calculators/helpers/handlers.js
 * (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier.
 * See META-INF/licenses/SkyHelper-Networth-LICENSE.
 */
package de.vantrex.skysens.shared.networth.calculator;

import de.vantrex.skysens.shared.networth.calculator.handlers.AbilityScrollsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.ArtOfPeaceHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.ArtOfWarHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.AvariceCoinsCollectedHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.BoosterHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.DivanPowderCoatingHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.DrillPartsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.DroneModsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.DyeHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.EnchantedBookHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.EnrichmentHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.EssenceStarsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.EtherwarpConduitHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.FarmingForDummiesHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.GemstonePowerScrollHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.GemstonesHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.ItemEnchantmentsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.JalapenoBookHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.ManaDisintegratorHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.MasterStarsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.MidasWeaponHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.NewYearCakeBagHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.Overclocker3000Handler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PetCandyHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PetItemHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PickonimbusHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PocketSackInASackHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PolarvoidBookHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PotatoBooksHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PrestigeHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.PulseRingThunderHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.RecombobulatorHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.ReforgeHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.RodPartsHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.RuneHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.ShensAuctionHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.SoulboundPetSkinHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.SoulboundSkinHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.TransmissionTunerHandler;
import de.vantrex.skysens.shared.networth.calculator.handlers.WoodSingularityHandler;

import java.util.List;

/** The handler lists, in SkyHelper's order (the order matters: some handlers read or replace the base price). */
public final class Handlers {

    /** Item handlers, in order. */
    public static final List<ItemHandler> ITEM_HANDLERS = List.of(
            new PickonimbusHandler(),
            new PrestigeHandler(),
            new ShensAuctionHandler(),
            new MidasWeaponHandler(),
            new AvariceCoinsCollectedHandler(),
            new EnchantedBookHandler(),
            new ItemEnchantmentsHandler(),
            new PocketSackInASackHandler(),
            new WoodSingularityHandler(),
            new JalapenoBookHandler(),
            new TransmissionTunerHandler(),
            new ManaDisintegratorHandler(),
            new PulseRingThunderHandler(),
            new RuneHandler(),
            new PotatoBooksHandler(),
            new DyeHandler(),
            new ArtOfWarHandler(),
            new ArtOfPeaceHandler(),
            new FarmingForDummiesHandler(),
            new PolarvoidBookHandler(),
            new DivanPowderCoatingHandler(),
            new EnrichmentHandler(),
            new RecombobulatorHandler(),
            new GemstonesHandler(),
            new GemstonePowerScrollHandler(),
            new ReforgeHandler(),
            new MasterStarsHandler(),
            new EssenceStarsHandler(),
            new AbilityScrollsHandler(),
            new DrillPartsHandler(),
            new EtherwarpConduitHandler(),
            new NewYearCakeBagHandler(),
            new SoulboundSkinHandler(),
            new RodPartsHandler(),
            new BoosterHandler(),
            new Overclocker3000Handler());

    /** Pet handlers, in order ({@code PetCandy} last, as in {@code PetNetworthCalculator.js}). */
    public static final List<PetHandler> PET_HANDLERS = List.of(
            new PetItemHandler(),
            new SoulboundPetSkinHandler(),
            new DroneModsHandler(),
            new PetCandyHandler());

    private Handlers() {
    }
}
