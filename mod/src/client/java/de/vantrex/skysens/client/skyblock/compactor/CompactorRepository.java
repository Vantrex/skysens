package de.vantrex.skysens.client.skyblock.compactor;

import com.google.gson.annotations.Expose;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * The Personal Compactor settings SkySens last read from the compactor menus, per SkyBlock profile, saved to
 * config/skysens/repositories/CompactorRepository.json. Don't rename the class or its fields, they are the file name and
 * the JSON keys. Written only by {@link CompactorTracker} (read-only, from the open menu).
 */
@NoArgsConstructor
public class CompactorRepository {

    /** Profile id to its compactors. */
    @Expose
    public Map<String, ProfileData> profiles = new HashMap<>();

    @NoArgsConstructor
    public static class ProfileData {
        /** Compactor key from the menu title ("Combat", "Mining", "Husbandry") to what was read. */
        @Expose
        public Map<String, CompactorData> compactors = new HashMap<>();
    }

    @NoArgsConstructor
    public static class CompactorData {
        /** The 25% threshold button: true = on, false = off, null = not seen. */
        @Expose
        public Boolean threshold;
        /** When the menu was last read (epoch ms). */
        @Expose
        public long seenAt;
        /** Output display name ("Enchanted Ancient Claw") to the item. */
        @Expose
        public Map<String, ItemData> items = new HashMap<>();
    }

    @NoArgsConstructor
    public static class ItemData {
        /** The input display name from the lore ("Ancient Claw"). */
        @Expose
        public String input;
        /** How many inputs make one output. */
        @Expose
        public int amount;
        /** Whether the item is compacted: true = on, false = off, null = the lore said neither. */
        @Expose
        public Boolean enabled;
        /** When this item was last read (epoch ms). */
        @Expose
        public long seenAt;
    }

    public synchronized ProfileData profile(String profileId) {
        return this.profiles.computeIfAbsent(profileId, id -> new ProfileData());
    }
}
