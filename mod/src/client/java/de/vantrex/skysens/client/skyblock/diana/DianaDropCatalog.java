package de.vantrex.skysens.client.skyblock.diana;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Which Diana mob (or treasure) an item comes from, for the "mobs since the last drop" counters and the drop rates,
 * as SBO groups them: Chimera per Inquisitor, Core and Stinger per Manticore, Brain Food and the Looting book per
 * Sphinx, Shimmering Wool per King Minos. Everything else counts against all mobs.
 * <p>
 * Keys are the item id or name with only letters and digits, upper case ({@link #normalise}), so the lookup does not
 * depend on how a name was spelled ("Manti-core" and {@code MANTI_CORE} are both {@code MANTICORE}).
 */
public final class DianaDropCatalog {

    /** Where a drop comes from. */
    public enum Source {
        /** Dug out of a burrow (Griffin Feather, Mythos Fragment). */
        TREASURE(null),
        INQUISITOR(MythologicalMob.MINOS_INQUISITOR),
        MANTICORE(MythologicalMob.MANTICORE),
        SPHINX(MythologicalMob.SPHINX),
        KING_MINOS(MythologicalMob.KING_MINOS),
        /** Any mythological mob. */
        ANY_MOB(null),
        /** Enchanted Gold, Ancient Claw: stackable drops of every mob. */
        STACKABLE(null);

        private final @Nullable MythologicalMob mob;

        Source(@Nullable MythologicalMob mob) {
            this.mob = mob;
        }

        /** The one rare mob this source is tied to, null for the others. */
        public @Nullable MythologicalMob mob() {
            return this.mob;
        }
    }

    /** An item the "since" counters and rates follow. {@code key} is the normalised id. */
    public record Entry(@NotNull String key, @NotNull String displayName, @NotNull Source source) {
    }

    private static final List<Entry> ENTRIES = List.of(
            new Entry("GRIFFINFEATHER", "Griffin Feather", Source.TREASURE),
            new Entry("MYTHOSFRAGMENT", "Mythos Fragment", Source.TREASURE),
            new Entry("BRAIDEDGRIFFINFEATHER", "Braided Griffin Feather", Source.TREASURE),
            new Entry("ENCHANTMENTCHIMERA1", "Chimera I", Source.INQUISITOR),
            new Entry("MANTICORE", "Manti-core", Source.MANTICORE),
            new Entry("FATEFULSTINGER", "Fateful Stinger", Source.MANTICORE),
            new Entry("BRAINFOOD", "Brain Food", Source.SPHINX),
            new Entry("ENCHANTMENTLOOTING7", "Looting VII", Source.SPHINX),
            new Entry("SHIMMERINGWOOL", "Shimmering Wool", Source.KING_MINOS),
            new Entry("DAEDALUSSTICK", "Daedalus Stick", Source.ANY_MOB),
            new Entry("MINOSRELIC", "Minos Relic", Source.ANY_MOB),
            new Entry("HILTOFREVELATIONS", "Hilt of Revelations", Source.ANY_MOB),
            new Entry("WASHEDUPSOUVENIR", "Washed-up Souvenir", Source.ANY_MOB),
            new Entry("DWARFTURTLESHELMET", "Dwarf Turtle Shelmet", Source.ANY_MOB),
            new Entry("CROCHETTIGERPLUSHIE", "Crochet Tiger Plushie", Source.ANY_MOB),
            new Entry("ANTIQUEREMEDIES", "Antique Remedies", Source.ANY_MOB),
            new Entry("CRETANURN", "Cretan Urn", Source.ANY_MOB),
            new Entry("ANCIENTCLAW", "Ancient Claw", Source.STACKABLE),
            new Entry("ENCHANTEDANCIENTCLAW", "Enchanted Ancient Claw", Source.STACKABLE),
            new Entry("ENCHANTEDGOLD", "Enchanted Gold", Source.STACKABLE),
            new Entry("ENCHANTEDGOLDINGOT", "Enchanted Gold Ingot", Source.STACKABLE));

    private static final Map<String, Entry> BY_KEY = ENTRIES.stream()
            .collect(Collectors.toUnmodifiableMap(Entry::key, entry -> entry));

    private DianaDropCatalog() {
    }

    /** Letters and digits of an item id or name, upper case: "ENCHANTMENT_CHIMERA_1" -> "ENCHANTMENTCHIMERA1". */
    public static @NotNull String normalise(@NotNull String idOrName) {
        return idOrName.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    /** The catalog entry of an item id or name, null for items it doesn't follow. */
    public static @Nullable Entry find(@NotNull String idOrName) {
        return BY_KEY.get(normalise(idOrName));
    }

    /** All entries. */
    public static @NotNull List<Entry> entries() {
        return ENTRIES;
    }

}
