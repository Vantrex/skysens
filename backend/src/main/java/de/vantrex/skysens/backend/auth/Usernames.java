package de.vantrex.skysens.backend.auth;

import de.vantrex.skysens.backend.web.ApiException;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/** Minecraft username rules. */
final class Usernames {

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private Usernames() {
    }

    /** Returns the username unchanged, or throws 400 if it can't be a Minecraft username. */
    static String requireValid(String username) {
        if (username == null || !VALID.matcher(username).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ApiErrorCodes.INVALID_REQUEST,
                    "username must be 1-16 characters of A-Z, a-z, 0-9 and _");
        }
        return username;
    }

    /** Key for per-username rate limits; usernames are case-insensitive. */
    static String key(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    /** The UUID Minecraft gives an offline-mode player with this name (what the dev client uses). */
    static UUID offlineUuid(String username) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8));
    }
}
