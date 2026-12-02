package de.vantrex.skysens.client.skyblock.crimson;

import com.google.gson.annotations.Expose;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * What SkySens last saw of the Crimson Isle reputation and the Crimson Essence attributes per SkyBlock profile, saved to
 * config/skysens/repositories/CrimsonRepository.json. Don't rename the class or its fields, they are the file name and
 * the JSON keys.
 */
@NoArgsConstructor
public class CrimsonRepository {

    /** Profile id to its data. */
    @Expose
    public Map<String, ProfileData> profiles = new HashMap<>();
    /** The one-time chat notes were shown. */
    @Expose
    public boolean reputationHintShown;
    @Expose
    public boolean attributeHintShown;

    @NoArgsConstructor
    public static class ProfileData {
        /** "Barbarian" / "Mage" to the reputation last seen in the tab list. */
        @Expose
        public Map<String, Integer> reputation = new HashMap<>();
        /** {@link CrimsonBonuses#ESSENCE_OF_CRIMSON} etc. to the level last seen. */
        @Expose
        public Map<String, Integer> attributeLevels = new HashMap<>();
        /** Attribute key to whether it is enabled; absent = not known, counts as enabled. */
        @Expose
        public Map<String, Boolean> attributeEnabled = new HashMap<>();
        /** Whether the Attribute Menu was read at all (a level of 0 for the three attributes then means "none"). */
        @Expose
        public boolean menuSeen;
        /** The faction ("Barbarian" / "Mage") whose reputation widget was seen last; null = never seen. Added later, absent in old files. */
        @Expose
        public String faction;
    }

    public synchronized ProfileData profile(String profileId) {
        return this.profiles.computeIfAbsent(profileId, id -> new ProfileData());
    }
}
