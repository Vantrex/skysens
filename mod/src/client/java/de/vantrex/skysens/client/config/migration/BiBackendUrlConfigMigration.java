package de.vantrex.skysens.client.config.migration;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.vantrex.skysens.client.bi.config.BiCategory;
import de.vantrex.skysens.client.config.SkysensConfig;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The BI backend URL used to default to {@code http://localhost:8080}. Everyone who still has that saved is moved to
 * the production backend. Not in the development environment, where the dev client stays on its local backend. Any
 * other saved address is left alone. Queued events are keyed by account, not by address, so they upload to the new one.
 */
public class BiBackendUrlConfigMigration implements ConfigMigration {

    @Override
    public boolean shouldMigrate(JsonObject root) {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return false;
        }
        if (!(root.get("biCategory") instanceof JsonObject bi) || !(bi.get("backendUrl") instanceof JsonPrimitive url)
                || !url.isString()) {
            return false;
        }
        String value = url.getAsString().trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value.equalsIgnoreCase(BiCategory.LOCAL_URL);
    }

    @Override
    public void migrate(JsonObject root, SkysensConfig config) {
        config.biCategory.backendUrl = BiCategory.PRODUCTION_URL;
    }
}
