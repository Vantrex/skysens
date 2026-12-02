package de.vantrex.skysens.client.skyblock;

import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.util.ClientUtil;
import org.jetbrains.annotations.NotNull;

/**
 * One-time chat hints that a tab list widget a tracker reads is turned off (T028). Each hint is shown once per
 * installation; the flag is kept in {@code SimpleKeyValueRepository} under {@code hint.<name>} (a persisted name).
 */
public final class TabWidgetHints {

    /** The Powders widget (Dwarven Mines, Crystal Hollows, Mineshaft), for {@code powder.gain}. */
    public static final String POWDERS = "powdersWidget";
    /** The Bestiary widget showing Ghost, for ghost kills. */
    public static final String BESTIARY = "bestiaryWidget";

    private TabWidgetHints() {
    }

    /** Shows {@code message} once ever for {@code name}. */
    public static void showOnce(@NotNull String name, @NotNull String message) {
        final String key = "hint." + name;
        // stored as a String like the other key-value entries, so it reads back the same after a reload
        if ("true".equals(String.valueOf((Object) RepositoryRegistry.KEY_VALUE_REPOSITORY.get(key)))) {
            return;
        }
        RepositoryRegistry.KEY_VALUE_REPOSITORY.put(key, "true");
        RepositoryRegistry.saveRepository(RepositoryRegistry.KEY_VALUE_REPOSITORY);
        ClientUtil.sendPrefixed(message);
    }

}
