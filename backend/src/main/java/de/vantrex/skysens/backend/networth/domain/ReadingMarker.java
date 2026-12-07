package de.vantrex.skysens.backend.networth.domain;

import de.vantrex.skysens.shared.bi.event.AttributeKeys;
import java.util.Map;

/**
 * A {@code networth.reading} event: closes one reading of the item list.
 *
 * @param seq  the reading's sequence number (per account and profile)
 * @param base seq of the previous sent reading, or {@code null} (a full list)
 * @param full whether the reading is a full item list
 */
public record ReadingMarker(long seq, Long base, boolean full) {

    /** @throws IllegalArgumentException if {@code seq} is missing or a value is malformed */
    public static ReadingMarker parse(Map<String, String> attributes) {
        Map<String, String> attrs = attributes == null ? Map.of() : attributes;
        long seq = Attributes.requireLong(attrs, AttributeKeys.NW_SEQ);
        Long base = attrs.containsKey(AttributeKeys.NW_BASE) ? Attributes.requireLong(attrs, AttributeKeys.NW_BASE)
                : null;
        return new ReadingMarker(seq, base, Attributes.flag(attrs, AttributeKeys.NW_FULL));
    }
}
