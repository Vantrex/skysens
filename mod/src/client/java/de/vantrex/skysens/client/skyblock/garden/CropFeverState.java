package de.vantrex.skysens.client.skyblock.garden;

import de.vantrex.skysens.client.SkysensClient;
import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.RawGameMessageListeningFeature;
import de.vantrex.skysens.client.skyblock.event.CropFeverChangeEvent;
import de.vantrex.skysens.client.skyblock.event.LocationChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockQuitEvent;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.regex.Pattern;

/**
 * Whether a Crop Fever is active (T038), from its two announcements (user's logs, June 2026, SkyHanni's regexes):
 * "WOAH! You caught a case of the CROP FEVER for 60 seconds!" and "GONE! Your CROP FEVER has been cured!". The drop
 * pipeline reads the bonus crops only while this is active. Fires a {@link CropFeverChangeEvent} on each change.
 * Client thread.
 */
public final class CropFeverState implements RawGameMessageListeningFeature, AfterTickFeature {

    @Getter
    private static final CropFeverState instance = new CropFeverState();

    private static final Pattern START = Pattern.compile("^WOAH! You caught a case of the CROP FEVER for (\\d+) seconds!");
    private static final Pattern END = Pattern.compile("^GONE! Your CROP FEVER has been cured!");
    /** A fever lasts 60 s (61-62 s between the two lines in the logs); this long without "GONE!" ends it as lost. */
    static final long TIMEOUT_MS = 150_000L;

    private long startedAtMs;
    private boolean active;

    CropFeverState() {
        EventListenerRegistry.REGISTRY.registerListener(this::onLocationChange, LocationChangeEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(e -> this.end(System.currentTimeMillis(), false),
                SkyblockQuitEvent.class);
    }

    public boolean isFeverActive() {
        return this.active;
    }

    @Override
    public void onRawGameMessage(Component message, boolean overlay) {
        if (overlay || !SkysensClient.getInstance().isOnSkyBlock()) {
            return;
        }
        this.onLine(ChatFormatting.stripFormatting(message.getString()), System.currentTimeMillis());
    }

    /** Package-visible for tests: one stripped chat line at {@code now}. */
    void onLine(String text, long now) {
        if (text == null) {
            return;
        }
        final String line = text.trim();
        if (START.matcher(line).find()) {
            if (this.active) {
                // a second fever while the first has no end line: the first one ended unnoticed
                this.end(now, false);
            }
            this.active = true;
            this.startedAtMs = now;
            EventListenerRegistry.REGISTRY.fireEvent(new CropFeverChangeEvent(true, now, 0L, true));
        } else if (END.matcher(line).find()) {
            this.end(now, true);
        }
    }

    private void end(long now, boolean complete) {
        if (!this.active) {
            return;
        }
        this.active = false;
        EventListenerRegistry.REGISTRY.fireEvent(new CropFeverChangeEvent(false, this.startedAtMs, now, complete));
    }

    private void onLocationChange(LocationChangeEvent event) {
        this.end(System.currentTimeMillis(), false);
    }

    @Override
    public void afterTick() {
        if (this.active && System.currentTimeMillis() - this.startedAtMs > TIMEOUT_MS) {
            this.end(System.currentTimeMillis(), false);
        }
    }

    @Override
    public boolean isActive() {
        return true;
    }

}
