package de.vantrex.skysens.backend.networth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ItemChangeTest {

    private static Map<String, String> attrs(String... pairs) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @Test
    void parsesAllFields() {
        ItemChange change = ItemChange.parse("HYPERION", 1.0, 900e6, attrs("op", "ADD", "uid", "u:0123456789abcdef",
                "reading", "7", "container", "ENDER_CHEST_3", "name", "Heroic Hyperion", "ib", "950000000",
                "nc", "880000000", "ncib", "930000000", "sbv", "20000000", "sbib", "21000000", "cos", "true",
                "lvl", "100"));
        assertThat(change).isEqualTo(new ItemChange(ItemChange.Op.ADD, "u:0123456789abcdef", 7, "HYPERION",
                "Heroic Hyperion", "ENDER_CHEST_3", 1, 900e6, 950e6, 880e6, 930e6, 20e6, 21e6, false, true, false,
                100));
    }

    @Test
    void missingValuesFallBack() {
        ItemChange change = ItemChange.parse("DIRT", 64.0, 128.0,
                attrs("op", "UPDATE", "uid", "s:INVENTORY|DIRT|00000000", "reading", "1", "sb", "true",
                        "unpriced", "true"));
        // ib = bo, nc = bo, ncib = ib, soulbound portions 0
        assertThat(change.valueIb()).isEqualTo(128.0);
        assertThat(change.ncBo()).isEqualTo(128.0);
        assertThat(change.ncIb()).isEqualTo(128.0);
        assertThat(change.soulboundBo()).isZero();
        assertThat(change.soulbound()).isTrue();
        assertThat(change.unpriced()).isTrue();
        assertThat(change.level()).isNull();

        ItemChange remove = ItemChange.parse("DIRT", 0.0, null, attrs("op", "REMOVE", "uid", "x", "reading", "2"));
        assertThat(remove.op()).isEqualTo(ItemChange.Op.REMOVE);
        assertThat(remove.valueBo()).isZero();
    }

    @Test
    void rejectsMalformedEvents() {
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("uid", "x", "reading", "1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "MOVE", "uid", "x", "reading", "1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "reading", "1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "uid", "x".repeat(65),
                "reading", "1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "uid", "x")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "uid", "x", "reading", "-1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "uid", "x", "reading", "1",
                "ib", "lots"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "uid", "x", "reading", "1",
                "container", "C".repeat(65)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, attrs("op", "ADD", "uid", "x", "reading", "1",
                "lvl", "high"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ItemChange.parse("A", 1.0, 1.0, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readingMarker() {
        assertThat(ReadingMarker.parse(attrs("seq", "5", "base", "4"))).isEqualTo(new ReadingMarker(5, 4L, false));
        assertThat(ReadingMarker.parse(attrs("seq", "6", "full", "true"))).isEqualTo(new ReadingMarker(6, null, true));
        assertThatThrownBy(() -> ReadingMarker.parse(attrs("base", "4"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReadingMarker.parse(attrs("seq", "5", "base", "x")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
