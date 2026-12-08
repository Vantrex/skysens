package de.vantrex.skysens.client.skyblock.bazaar;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.util.ChatUtil;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.ItemUtil;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Remembers the player's bazaar tax rate (the Bazaar Flipper upgrade lowers it), read-only, from the Community Shop menu
 * while it is open. It never clicks or sends anything. The rate is saved per account in {@link BazaarTaxRepository} and
 * updated whenever the menu shows a different one.
 */
public final class BazaarTaxTracker implements AfterTickFeature {

    @Getter
    private static final BazaarTaxTracker instance = new BazaarTaxTracker();

    private static final int MENU_EVERY_TICKS = 10;

    private int ticks;

    private BazaarTaxTracker() {
    }

    /** The tax rate to use: what was read, or the base rate if the Community Shop hasn't been opened yet. */
    public record Rate(double percent, boolean known) {
        /** As a fraction: 0.01125 for 1.125%. */
        public double fraction() {
            return this.percent / 100;
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

    /** The saved rate of this account, or the base rate (not known) if it was never read. */
    public Rate rate() {
        final BazaarTaxRepository repository = RepositoryRegistry.BAZAAR_TAX_REPOSITORY;
        final String account = account();
        if (repository != null && account != null) {
            synchronized (repository) {
                final BazaarTaxRepository.AccountTax tax = repository.accounts.get(account);
                if (tax != null && tax.percent > 0) {
                    return new Rate(tax.percent, true);
                }
            }
        }
        return new Rate(BazaarTaxMenu.BASE_PERCENT, false);
    }

    @Override
    public void afterTick() {
        if (++this.ticks % MENU_EVERY_TICKS != 0 || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        final String title = ChatUtil.strip(screen.getTitle().getString());
        if (!BazaarTaxMenu.TITLE.equals(title)) {
            return;
        }
        final List<BazaarTaxMenu.Slot> slots = new ArrayList<>();
        for (final Slot slot : container.getMenu().slots) {
            if (slot.container instanceof Inventory || slot.getItem().isEmpty()) {
                continue;
            }
            slots.add(new BazaarTaxMenu.Slot(ChatUtil.strip(slot.getItem().getHoverName().getString()),
                    ItemUtil.strippedLore(slot.getItem())));
        }
        final OptionalDouble percent = BazaarTaxMenu.read(title, slots);
        final String account = account();
        final BazaarTaxRepository repository = RepositoryRegistry.BAZAAR_TAX_REPOSITORY;
        if (percent.isEmpty() || account == null || repository == null) {
            return;
        }
        boolean changed;
        synchronized (repository) {
            final BazaarTaxRepository.AccountTax tax = repository.accounts.computeIfAbsent(account, key -> new BazaarTaxRepository.AccountTax());
            changed = tax.percent != percent.getAsDouble();
            if (changed) {
                tax.percent = percent.getAsDouble();
                tax.seenAt = System.currentTimeMillis();
            }
        }
        if (changed) {
            RepositoryRegistry.saveRepository(repository);
            ClientUtil.sendDebug("Bazaar tax: " + percent.getAsDouble() + "% read from the Community Shop");
        }
    }

    private static @Nullable String account() {
        final UUID id = Minecraft.getInstance().getUser().getProfileId();
        return id == null ? null : id.toString();
    }

}
