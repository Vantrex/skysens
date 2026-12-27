package de.vantrex.skysens.client.skyblock.crimson;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.GameMessageListeningFeature;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.location.SkyblockLocationEnum;
import de.vantrex.skysens.client.skyblock.pet.Pet;
import de.vantrex.skysens.client.skyblock.pet.PetTracker;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.util.ChatUtil;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.ItemUtil;
import de.vantrex.skysens.client.util.TabListUtil;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reads, read-only, what a Kuudra chest's value depends on: the Emissary reputation (Crimson Isle tab list widget
 * "Barbarian Reputation:") and the levels of the Essence of Crimson, Echo of Essence and Echo of Echoes attributes (the
 * Attribute Menu, {@code /am}, and the syphon chat lines), saved per profile in {@link CrimsonRepository}. It never
 * opens a menu itself; it tells the user once which one to open.
 */
public final class CrimsonTracker implements AfterTickFeature, GameMessageListeningFeature {

    @Getter
    private static final CrimsonTracker instance = new CrimsonTracker();

    private static final Pattern ATTRIBUTE_MENU = Pattern.compile("^(?:\\(\\d+/\\d+\\) )?Attribute Menu$");
    private static final int TAB_EVERY_TICKS = 40;
    private static final int MENU_EVERY_TICKS = 10;

    private int ticks;

    private CrimsonTracker() {
    }

    @Override
    public boolean isActive() {
        return true;
    }

    /** The reputation of the current faction if known, else the highest seen of both factions; 0 if never seen. */
    public int reputation() {
        final CrimsonRepository.ProfileData data = this.data();
        if (data == null) {
            return 0;
        }
        final Integer own = data.faction == null ? null : data.reputation.get(data.faction);
        return own != null ? own : data.reputation.values().stream().mapToInt(Integer::intValue).max().orElse(0);
    }

    /** The faction ("Barbarian" / "Mage") last seen in the Crimson Isle tab list widget, null if never seen. */
    public @Nullable String faction() {
        final CrimsonRepository.ProfileData data = this.data();
        return data == null ? null : data.faction;
    }

    public boolean reputationKnown() {
        final CrimsonRepository.ProfileData data = this.data();
        return data != null && !data.reputation.isEmpty();
    }

    /** Whether attribute levels were seen (menu or syphon line) for this profile. */
    public boolean attributesKnown() {
        final CrimsonRepository.ProfileData data = this.data();
        return data != null && (data.menuSeen || !data.attributeLevels.isEmpty());
    }

    /** The extra Crimson Essence from the attributes as a fraction, 0 if unknown. */
    public double shardBonus() {
        final CrimsonRepository.ProfileData data = this.data();
        if (data == null) {
            return 0;
        }
        return CrimsonBonuses.shardBonus(level(data, CrimsonBonuses.ESSENCE_OF_CRIMSON),
                level(data, CrimsonBonuses.ECHO_OF_ESSENCE), level(data, CrimsonBonuses.ECHO_OF_ECHOES));
    }

    /** The extra Crimson Essence from the active pet (only a Kuudra pet counts) as a fraction. */
    public double petBonus() {
        final Pet pet = PetTracker.getInstance().getActivePet().orElse(null);
        return pet == null || !pet.type().equals("KUUDRA") ? 0 : CrimsonBonuses.petBonus(pet.rarity(), pet.level());
    }

    /** Tells the user once how to teach SkySens the reputation, when a key price needed it. */
    public void hintReputation() {
        if (!this.reputationKnown() && !RepositoryRegistry.CRIMSON_REPOSITORY.reputationHintShown) {
            RepositoryRegistry.CRIMSON_REPOSITORY.reputationHintShown = true;
            this.save();
            ClientUtil.sendPrefixed("§7Kuudra key prices use no Emissary discount yet. Enable the Reputation widget in the tab list "
                    + "(§f/tab§7, Crimson Isle) and stay on the Crimson Isle for a moment so SkySens can read your reputation.");
        }
    }

    /** Tells the user once how to teach SkySens the attribute levels, when a chest had Crimson Essence. */
    public void hintAttributes() {
        if (!this.attributesKnown() && !RepositoryRegistry.CRIMSON_REPOSITORY.attributeHintShown) {
            RepositoryRegistry.CRIMSON_REPOSITORY.attributeHintShown = true;
            this.save();
            ClientUtil.sendPrefixed("§7Crimson Essence bonus from your attributes is not known yet. Open §f/am§7 and scroll through "
                    + "all the pages once so SkySens can read your Essence of Crimson, Echo of Essence and Echo of Echoes levels.");
        }
    }

    private static int level(CrimsonRepository.ProfileData data, String attribute) {
        final Boolean enabled = data.attributeEnabled.get(attribute);
        return enabled != null && !enabled ? 0 : data.attributeLevels.getOrDefault(attribute, 0);
    }

    private @Nullable CrimsonRepository.ProfileData data() {
        final String profile = ProfileService.getInstance().getCurrentProfileId();
        return profile == null ? null : RepositoryRegistry.CRIMSON_REPOSITORY.profile(profile);
    }

    private void save() {
        RepositoryRegistry.saveRepository(RepositoryRegistry.CRIMSON_REPOSITORY);
    }

    // --- reading ---

    @Override
    public void onGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        final CrimsonRepository.ProfileData data = this.data();
        final String text = ChatFormatting.stripFormatting(message.getString());
        if (data == null || text == null) {
            return;
        }
        final CrimsonBonuses.AttributeLevel syphon = CrimsonBonuses.parseSyphon(text);
        if (syphon != null) {
            data.attributeLevels.put(syphon.attribute(), syphon.level());
            this.save();
            return;
        }
        final CrimsonBonuses.AttributeLevel toggle = CrimsonBonuses.parseToggle(text);
        if (toggle != null) {
            data.attributeEnabled.put(toggle.attribute(), toggle.enabled());
            this.save();
        }
    }

    @Override
    public void afterTick() {
        if (!SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        this.ticks++;
        final CrimsonRepository.ProfileData data = this.data();
        if (data == null) {
            return;
        }
        if (this.ticks % TAB_EVERY_TICKS == 0
                && LocationService.getInstance().getCurrentLocation() == SkyblockLocationEnum.CRIMSON_ISLE) {
            final CrimsonBonuses.Reputation reputation = CrimsonBonuses.parseReputation(TabListUtil.lines());
            if (reputation != null) {
                boolean changed = !Integer.valueOf(reputation.value()).equals(data.reputation.put(reputation.faction(), reputation.value()));
                changed |= !reputation.faction().equals(data.faction);
                data.faction = reputation.faction();
                if (changed) {
                    this.save();
                }
            }
        }
        if (this.ticks % MENU_EVERY_TICKS == 0) {
            this.readAttributeMenu(data);
        }
    }

    private void readAttributeMenu(CrimsonRepository.ProfileData data) {
        final Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)
                || !ATTRIBUTE_MENU.matcher(screen.getTitle().getString().trim()).matches()) {
            return;
        }
        boolean changed = !data.menuSeen;
        data.menuSeen = true;
        for (final Slot slot : container.getMenu().slots) {
            if (slot.getItem().isEmpty()) {
                continue;
            }
            final CrimsonBonuses.AttributeLevel item = CrimsonBonuses.parseMenuItem(
                    ChatUtil.strip(slot.getItem().getHoverName().getString()),
                    ItemUtil.strippedLore(slot.getItem()));
            if (item == null) {
                continue;
            }
            changed |= !Integer.valueOf(item.level()).equals(data.attributeLevels.put(item.attribute(), item.level()));
            if (item.enabled() != null) {
                changed |= !item.enabled().equals(data.attributeEnabled.put(item.attribute(), item.enabled()));
            }
        }
        if (changed) {
            this.save();
        }
    }

    /** For the debug output. */
    public Map<String, Integer> levels() {
        final CrimsonRepository.ProfileData data = this.data();
        return data == null ? Map.of() : Map.copyOf(data.attributeLevels);
    }
}
