package de.vantrex.skysens.client.bi.networth;

import de.vantrex.skysens.shared.bi.event.EventLimits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * The {@code uid} of a {@code networth.item} (design T074 3.4). Persisted: the backend keys its item rows by it and the
 * mod's sent set too, so a changed formula re-sends every item once (as a full list would). At most
 * {@link EventLimits#MAX_NETWORTH_IDENTITY_LENGTH} characters.
 * <ul>
 *     <li>Item with a SkyBlock uuid: {@code u:} + the first 16 hex chars of SHA-256({@code <account>|<item uuid>}),
 *     both lower case. Raw item uuids never leave the client.</li>
 *     <li>Without (stackables, sack entries, museum display items): {@code s:<container>|<item id>|<variant>}.
 *     {@code container} is the first 8 hex chars of SHA-256(container key): long sack keys would not fit otherwise.
 *     {@code variant} is the first 8 hex chars of SHA-256 of the item's custom data ("" for none), so two enchanted
 *     books with different enchants are two entries and identical stacks in one container are one. If the item id is
 *     so long that the whole does not fit, it is replaced by {@code #} + the first 16 hex chars of its SHA-256.</li>
 * </ul>
 * Pure and thread-safe.
 */
public final class NetworthIdentity {

    private static final HexFormat HEX = HexFormat.of();

    private NetworthIdentity() {
    }

    /** The identity of an item with a SkyBlock uuid. */
    public static @NotNull String ofUuid(@NotNull UUID account, @NotNull String itemUuid) {
        return "u:" + sha256Hex(account.toString().toLowerCase(Locale.ROOT) + "|" + itemUuid.toLowerCase(Locale.ROOT), 16);
    }

    /** The identity of an item without a uuid in a container. */
    public static @NotNull String ofStack(@NotNull String containerKey, @NotNull String itemId, @Nullable String data) {
        final String container = sha256Hex(containerKey, 8);
        final String variant = sha256Hex(data == null ? "" : data, 8);
        final String identity = "s:" + container + "|" + itemId + "|" + variant;
        if (identity.length() <= EventLimits.MAX_NETWORTH_IDENTITY_LENGTH) {
            return identity;
        }
        return "s:" + container + "|#" + sha256Hex(itemId, 16) + "|" + variant;
    }

    /** The first {@code chars} hex characters of the SHA-256 of {@code text} (UTF-8). */
    static String sha256Hex(String text, int chars) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(digest).substring(0, chars);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }
}
