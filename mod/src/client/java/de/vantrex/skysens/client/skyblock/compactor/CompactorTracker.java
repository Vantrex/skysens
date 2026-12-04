package de.vantrex.skysens.client.skyblock.compactor;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.util.ChatUtil;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.ItemUtil;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Reads the player's Personal Compactor settings, read-only, while a compactor menu is open ({@code /compactor <skill>}
 * or a right click on the compactor): which outputs are compacted, their recipes and the 25% threshold. It never
 * clicks, sends commands or packets; toggling happens in that menu, so the state is read again whenever the player
 * changes it. Saved per SkyBlock profile in {@link CompactorRepository}; the sack drop check reads it through
 * {@link #settings()}.
 */
public final class CompactorTracker implements AfterTickFeature {

    @Getter
    private static final CompactorTracker instance = new CompactorTracker();

    private static final int MENU_EVERY_TICKS = 10;

    private int ticks;
    private volatile @NotNull CompactorSettings settings = CompactorSettings.UNKNOWN;
    private String settingsProfile;
    private boolean settingsBuilt;

    private CompactorTracker() {
    }

    @Override
    public boolean isActive() {
        return true;
    }

    /** What the compactor menus said for the current profile; {@link CompactorSettings#UNKNOWN} if nothing was read. */
    public @NotNull CompactorSettings settings() {
        final String profile = ProfileService.getInstance().getCurrentProfileId();
        if (!this.settingsBuilt || !Objects.equals(profile, this.settingsProfile)) {
            this.rebuild(profile);
        }
        return this.settings;
    }

    @Override
    public void afterTick() {
        if (!SkysensClient.getInstance().isOnSkyBlock() || ++this.ticks % MENU_EVERY_TICKS != 0) {
            return;
        }
        final Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        final String title = ChatUtil.strip(screen.getTitle().getString()).trim();
        if (CompactorMenu.compactor(title) == null) {
            return;
        }
        final String profile = ProfileService.getInstance().getCurrentProfileId();
        if (profile == null) {
            return;
        }
        final List<CompactorMenu.Slot> slots = new ArrayList<>();
        for (final Slot slot : container.getMenu().slots) {
            if (slot.container instanceof Inventory || slot.getItem().isEmpty()) {
                continue;
            }
            slots.add(new CompactorMenu.Slot(ChatUtil.strip(slot.getItem().getHoverName().getString()),
                    ItemUtil.strippedLore(slot.getItem())));
        }
        final CompactorMenu.Reading reading = CompactorMenu.read(title, slots);
        if (reading != null && this.store(profile, reading)) {
            RepositoryRegistry.saveRepository(RepositoryRegistry.COMPACTOR_REPOSITORY);
            this.rebuild(profile);
            ClientUtil.sendDebug("Compactor: " + reading.compactor() + " read, " + reading.items().size() + " items, "
                    + reading.items().stream().filter(item -> item.state() == CompactorMenu.State.ENABLED).count()
                    + " enabled, threshold " + reading.threshold());
        }
    }

    /** Puts what the menu shows into the repository; true if anything changed. Items not shown are kept as they were. */
    private boolean store(String profile, CompactorMenu.Reading reading) {
        final CompactorRepository.ProfileData data = RepositoryRegistry.COMPACTOR_REPOSITORY.profile(profile);
        final CompactorRepository.CompactorData compactor = data.compactors.computeIfAbsent(reading.compactor(),
                key -> new CompactorRepository.CompactorData());
        final long now = System.currentTimeMillis();
        boolean changed = false;
        if (reading.threshold() != CompactorMenu.State.UNKNOWN) {
            final Boolean threshold = reading.threshold() == CompactorMenu.State.ENABLED;
            changed |= !threshold.equals(compactor.threshold);
            compactor.threshold = threshold;
        }
        for (final CompactorMenu.Item item : reading.items()) {
            final CompactorRepository.ItemData stored = compactor.items.computeIfAbsent(item.output(),
                    key -> new CompactorRepository.ItemData());
            // a lore that names no state keeps the state read before
            final Boolean enabled = item.state() == CompactorMenu.State.UNKNOWN ? stored.enabled : item.state() == CompactorMenu.State.ENABLED;
            changed |= !item.input().equals(stored.input) || item.amount() != stored.amount || !Objects.equals(enabled, stored.enabled);
            stored.input = item.input();
            stored.amount = item.amount();
            stored.enabled = enabled;
            stored.seenAt = now;
        }
        if (changed) {
            compactor.seenAt = now;
        }
        return changed;
    }

    private synchronized void rebuild(String profile) {
        final CompactorRepository repository = RepositoryRegistry.COMPACTOR_REPOSITORY;
        if (repository == null) {
            return;
        }
        synchronized (repository) {
            this.settings = CompactorSettings.of(profile == null ? null : repository.profiles.get(profile),
                    List.copyOf(repository.profiles.values()));
        }
        this.settingsProfile = profile;
        this.settingsBuilt = true;
    }

}
