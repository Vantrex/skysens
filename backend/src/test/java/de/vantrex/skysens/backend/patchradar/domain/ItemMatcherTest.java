package de.vantrex.skysens.backend.patchradar.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ItemMatcherTest {

    private static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("ENCHANTED_COPPER_BLOCK", "Enchanted Copper Block");
        NAMES.put("ENCHANTED_COPPER", "Enchanted Copper");
        NAMES.put("COPPER_INGOT", "Copper Ingot");
        NAMES.put("POCKET_LIGHTNING_ROD", "Pocket Lightning Rod");
        NAMES.put("GORDIAN_KNOT", "Gordian Knot");
        NAMES.put("BLADE_OIL", "Blade Oil");
        NAMES.put("SLIMERALD", "Slimerald");
        NAMES.put("STONE", "Stone");
        NAMES.put("EGG", "Egg");
        NAMES.put("PET", "Pet");
        NAMES.put("GEMSTONE_COLLECTION", "Gemstone");
        NAMES.put("GREATER_BACKPACK", "Greater Backpack");
        NAMES.put("RED_GREATER_BACKPACK", "Greater Backpack");
        NAMES.put("STARRED_ADAPTIVE_BOOTS", "Adaptive Boots");
        NAMES.put("ADAPTIVE_BOOTS", "Adaptive Boots");
        NAMES.put("CENTURY_MEMENTO_RED", "Cake Slice of the Century");
        NAMES.put("CENTURY_MEMENTO_BLUE", "Cake Slice of the Century");
        NAMES.put("GOLEMHEART_LANTERN", "§6Golemheart Lantern");
        NAMES.put("ANDESITE_WHETSTONE", "Andesite Whetstone");
        NAMES.put("POTATO_ITEM", "Potato");
        NAMES.put("ENCHANTED_POTATO", "Enchanted Potato");
    }

    private final ItemMatcher matcher = ItemMatcher.of(NAMES);

    @Test
    void longestNameWinsAndMatchingContinuesAfterIt() {
        assertThat(matcher.match("Reworked the recipe of the Pocket Lightning Rod so that it no longer asks for an "
                + "Enchanted Copper Block")).containsExactly("POCKET_LIGHTNING_ROD", "ENCHANTED_COPPER_BLOCK");
    }

    @Test
    void ignoresCaseOfMultiWordNamesPluralsAndPossessives() {
        assertThat(matcher.match("Blade Oil and Gordian Knot's curse has been turned back into a bonus"))
                .containsExactly("BLADE_OIL", "GORDIAN_KNOT");
        assertThat(matcher.match("Significantly reduced the cost of Andesite Whetstones"))
                .containsExactly("ANDESITE_WHETSTONE");
        assertThat(matcher.match("now costs 64x COPPER Ingots and 3x Enchanted Potatoes"))
                .containsExactly("COPPER_INGOT", "ENCHANTED_POTATO");
        assertThat(matcher.match("Gordian Knot’s curse")).containsExactly("GORDIAN_KNOT");
    }

    @Test
    void capitalisedWordsOfANameMustBeCapitalisedInTheText() {
        assertThat(matcher.match("now costs 64x copper ingots")).isEmpty();
        assertThat(matcher.match("the blade oil curse")).isEmpty();
        assertThat(matcher.match("A Cake Slice of The Century")).hasSize(2);
    }

    @Test
    void oneWordNamesOnlyWhenCapitalisedAndNotFirst() {
        assertThat(matcher.match("Added 1x Slimerald as a reward")).containsExactly("SLIMERALD");
        assertThat(matcher.match("Slimerald now drops more often")).isEmpty();
        assertThat(matcher.match("Fixed blocks turning into stone")).isEmpty();
        assertThat(matcher.match("Players can now sell Stone to NPCs")).containsExactly("STONE");
        // Plural of a one-word name, written as the item is named.
        assertThat(matcher.match("Increased drops of Potatoes")).containsExactly("POTATO_ITEM");
    }

    @Test
    void skipsShortOneWordNamesAndConceptIds() {
        assertThat(matcher.match("Gives an Egg to every Pet with a Gemstone slot")).isEmpty();
    }

    @Test
    void sameNamePrefersTheIdThatIsTheNameElseKeepsAll() {
        assertThat(matcher.match("Added more slots to the Greater Backpack")).containsExactly("GREATER_BACKPACK");
        assertThat(matcher.match("Fixed Adaptive Boots stats")).containsExactly("ADAPTIVE_BOOTS");
        assertThat(matcher.match("A Cake Slice of the Century for everyone"))
                .containsExactly("CENTURY_MEMENTO_BLUE", "CENTURY_MEMENTO_RED");
    }

    @Test
    void formattingCodesInNamesAndTextAreIgnored() {
        assertThat(matcher.match("Changed the recipe of the §6Golemheart Lantern"))
                .containsExactly("GOLEMHEART_LANTERN");
        assertThat(matcher.name("GOLEMHEART_LANTERN")).isEqualTo("Golemheart Lantern");
    }

    @Test
    void eachIdOnceInOrderOfAppearance() {
        assertThat(matcher.match("Copper Ingot, Blade Oil, Copper Ingot")).containsExactly("COPPER_INGOT",
                "BLADE_OIL");
    }

    @Test
    void wordsKeepInnerJoinersAndDropTrailingPossessive() {
        assertThat(ItemMatcher.words("Moby-Duck's (Brewing+) Rhys' 'quoted'"))
                .containsExactly("Moby-Duck", "Brewing+", "Rhys", "quoted");
    }

    @Test
    void emptyMatcherFindsNothing() {
        assertThat(ItemMatcher.empty().match("Enchanted Copper Block")).isEmpty();
        assertThat(ItemMatcher.empty().isEmpty()).isTrue();
    }
}
