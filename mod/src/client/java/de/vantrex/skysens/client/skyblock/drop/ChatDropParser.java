package de.vantrex.skysens.client.skyblock.drop;

import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Hypixel's drop chat lines (colour codes already stripped): the rare drop tiers, "PET DROP!" and the Compact
 * enchantment's "COMPACT! You found an Enchanted Hard Stone!". Pure, unit tested with lines from real logs.
 *
 * <p>Meant for the raw message (see {@code RawGameMessageListeningFeature}): chat stacking mods add " (2)" to
 * repeated lines after that point, and every raw line is a drop of its own, so identical lines are never merged.
 */
public final class ChatDropParser {

    /**
     * Anchored at the start, so chat messages (i.e. "Co-op/Party > X: RARE DROP! ...") never match. Leaves out the " (2)"
     * that chat stacking appends to repeated messages, in case a line comes from a stacked source.
     */
    private static final Pattern DROP_PATTERN = Pattern.compile(
            "^((?:VERY |CRAZY )?RARE DROP!|INSANE DROP!|PRAY TO RNGESUS DROP!|PET DROP!) (.+?)(?: \\(\\d+\\))?$");
    /** The Compact enchantment: "COMPACT! You found an Enchanted Glacite!". */
    private static final Pattern COMPACT_PATTERN = Pattern.compile("^(COMPACT!) You found (?:an? )?(.+?)!(?: \\(\\d+\\))?$");
    /**
     * A fishing treasure: "GOOD CATCH! You caught a Raw Cod x16!", "GREAT JUNK CATCH! You caught a Busted Belt Buckle!".
     * Hypixel puts an icon glyph (private use area) and a space in front, which is skipped; anything that starts with a
     * letter first (a chat message "Party > X: GOOD CATCH! ...", "[Lvl 3] ...") doesn't match.
     */
    private static final Pattern TREASURE_PATTERN = Pattern.compile(
            "^[^A-Za-z]*((?:GOOD|GREAT|OUTSTANDING)(?: JUNK)?) CATCH! You caught (.+?)!(?: \\(\\d+\\))?$");
    /** A Pristine gemstone while mining: "PRISTINE! You found  Flawed Peridot Gemstone x21!" (a gem glyph before the name). */
    private static final Pattern PRISTINE_PATTERN = Pattern.compile("^(PRISTINE!) You found (.+?)!(?: \\(\\d+\\))?$");
    /**
     * A pest's loot: "You received 39x Enchanted Red Mushroom for killing a Slug!" (user's logs up to June 2026, same as
     * SkyHanni's current regex). Group 3 is the pest.
     */
    private static final Pattern PEST_PATTERN = Pattern.compile(
            "^You received (\\d+)x (.+?) for killing an? (.+?)!(?: \\(\\d+\\))?$");
    /** The prefix of a pest loot {@link ChatDrop}; its {@code text} is the pest's name. */
    public static final String PEST_PREFIX = "PEST";
    /**
     * A Crop Fever bonus crop: "UNCOMMON DROP! You dropped 24x Enchanted Melon Slice!", also "RARE DROP!" and
     * "CRAZY RARE DROP!" (user's logs, June 2026; SkyHanni's CropFeverTracker regex). Any rarity word; only read while
     * a fever is active, see {@link #parseCropFever}.
     */
    private static final Pattern CROP_FEVER_PATTERN = Pattern.compile(
            "^([A-Z][A-Z ]*? DROP!) You dropped (\\d+)x (.+?)!(?: \\(\\d+\\))?$");
    /** A pet as a treasure: "[Lvl 1] COMMON Squid". */
    private static final Pattern PET_TREASURE_PATTERN = Pattern.compile(
            "^\\[Lvl \\d+\\] (COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC) (.+)$");
    private static final List<String> PET_RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");
    /** "(+323% ✯ Magic Find)", some drops leave out the "%": "(+309 ✯ Magic Find)". */
    private static final Pattern MAGIC_FIND_PATTERN = Pattern.compile("\\s*\\(\\+[\\d,.]+%?[^)]*Magic Find\\)", Pattern.CASE_INSENSITIVE);
    /** The number in "(+323% ✯ Magic Find)". */
    private static final Pattern MAGIC_FIND_VALUE_PATTERN = Pattern.compile("\\(\\+([\\d,.]+)%?[^)]*Magic Find\\)", Pattern.CASE_INSENSITIVE);
    /**
     * The farming bonus Hypixel appends to Garden drops instead of Magic Find: "(+2,070☘)", "(+130☀)" (older), or
     * "(Cocoaleech)" (SkyHanni's pest drop regex). Pest drops carry it, so it also marks a drop as a pest drop.
     */
    private static final Pattern FARMING_BONUS_PATTERN = Pattern.compile("\\s*\\((?:\\+[\\d,.]+%?[^)A-Za-z]*|Cocoaleech)\\)\\s*$");
    /** "RARE DROP! You dug out a Griffin Feather!" (Diana), "RARE DROP! You dropped 48x Enchanted Melon Slice!" (Garden). */
    private static final Pattern YOU_PATTERN = Pattern.compile("^You (?:dug out|dropped|found) (?:an? )?(.+?)!?$");
    /** Dug-out coins ("10,000 coins") are not an item drop; Diana coin accounting is T025/T009's. */
    private static final Pattern COINS_PATTERN = Pattern.compile("^[\\d,.]+[kKmM]? [Cc]oins$");
    private static final String PET_DROP = "PET DROP!";

    private ChatDropParser() {
    }

    /** The drop of a stripped chat line, empty if the line isn't a drop message. */
    public static @NotNull Optional<ChatDrop> parse(@NotNull String line) {
        final String text = line.trim();
        final Matcher compact = COMPACT_PATTERN.matcher(text);
        if (compact.matches()) {
            final String item = asciiOnly(compact.group(2));
            final DropItemIds.ItemCount count = DropItemIds.parse(item);
            return Optional.of(new ChatDrop(DropSignal.COMPACT, compact.group(1), null, compact.group(2), item, null,
                    count.id(), count.amount()));
        }
        final Matcher pristine = PRISTINE_PATTERN.matcher(text);
        if (pristine.matches()) {
            final String item = asciiOnly(pristine.group(2));
            final DropItemIds.ItemCount count = DropItemIds.parse(item);
            return Optional.of(new ChatDrop(DropSignal.PRISTINE, pristine.group(1), null, pristine.group(2), item, null,
                    count.id(), count.amount()));
        }
        final Matcher pest = PEST_PATTERN.matcher(text);
        if (pest.matches()) {
            final String item = asciiOnly(pest.group(2));
            return Optional.of(new ChatDrop(DropSignal.PEST, PEST_PREFIX, null, pest.group(3), pest.group(1) + "x " + item,
                    null, DropItemIds.id(item), Integer.parseInt(pest.group(1))));
        }
        final Matcher treasure = TREASURE_PATTERN.matcher(text);
        if (treasure.matches()) {
            return parseTreasure(treasure.group(1) + " CATCH!", asciiOnly(treasure.group(2)));
        }
        final Matcher matcher = DROP_PATTERN.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final String prefix = matcher.group(1);
        final String dropText = matcher.group(2);
        final String item = itemName(withoutBonus(dropText));
        if (COINS_PATTERN.matcher(item).matches()) {
            return Optional.empty();
        }
        final Matcher magicFind = MAGIC_FIND_VALUE_PATTERN.matcher(dropText);
        final DropItemIds.ItemCount count = DropItemIds.parse(item);
        final boolean pet = prefix.equals(PET_DROP);
        return Optional.of(new ChatDrop(pet ? DropSignal.PET_DROP : DropSignal.RARE_DROP, prefix,
                pet ? null : DropTierEnum.fromPrefix(prefix), dropText, item,
                magicFind.find() ? magicFind.group(1).replace(",", "") : null, count.id(), count.amount()));
    }

    /**
     * The bonus crop of a stripped line while a Crop Fever is active, empty if the line is none. Not part of
     * {@link #parse}: the same words outside a fever are an ordinary drop.
     */
    public static @NotNull Optional<ChatDrop> parseCropFever(@NotNull String line) {
        final Matcher matcher = CROP_FEVER_PATTERN.matcher(line.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final String prefix = matcher.group(1);
        final String name = asciiOnly(matcher.group(3));
        final int amount = Integer.parseInt(matcher.group(2));
        return Optional.of(new ChatDrop(DropSignal.CROP_FEVER, prefix, DropTierEnum.fromPrefix(prefix),
                "You dropped " + amount + "x " + name, amount + "x " + name, null, DropItemIds.id(name), amount));
    }

    /** "a Raw Cod x16", "Fig Log x100", "an Azure Shard", "a 44,757 Coins" (coins are no item drop, T024 books them). */
    private static Optional<ChatDrop> parseTreasure(String prefix, String caught) {
        final String item = caught.replaceFirst("^(?:an?) ", "");
        if (COINS_PATTERN.matcher(item).matches()) {
            return Optional.empty();
        }
        final Matcher pet = PET_TREASURE_PATTERN.matcher(item);
        if (pet.matches()) {
            // Hypixel's pet id: SQUID;0 (COMMON) .. ;5 (MYTHIC)
            return Optional.of(new ChatDrop(DropSignal.TREASURE, prefix, null, caught, item, null,
                    ItemIdUtil.toId(pet.group(2)) + ";" + PET_RARITIES.indexOf(pet.group(1)), 1));
        }
        final DropItemIds.ItemCount count = DropItemIds.parse(item);
        return Optional.of(new ChatDrop(DropSignal.TREASURE, prefix, null, caught, item, null, count.id(), count.amount()));
    }

    /** Whether a drop text ends with a farming bonus ("(+2,070☘)", "(Cocoaleech)"), as pest drops do. */
    public static boolean hasFarmingBonus(@NotNull String dropText) {
        return FARMING_BONUS_PATTERN.matcher(dropText).find();
    }

    /** The drop text without Magic Find and farming bonus. */
    private static String withoutBonus(String dropText) {
        return FARMING_BONUS_PATTERN.matcher(MAGIC_FIND_PATTERN.matcher(dropText).replaceAll("")).replaceAll("").trim();
    }

    /** The drop text without the Magic Find part, e.g. "(◆ Lavatears Rune I)". */
    public static @NotNull String withoutMagicFind(@NotNull String dropText) {
        return MAGIC_FIND_PATTERN.matcher(dropText).replaceAll("").trim();
    }

    /** Hypixel rejects some symbols (e.g. the Magic Find star) in player messages, and they break price lookups. */
    public static @NotNull String asciiOnly(@NotNull String text) {
        return text.replaceAll("[^\\x20-\\x7E]", "").replaceAll("\\s{2,}", " ").trim();
    }

    /**
     * "(◆ Lavatears Rune I)" -> "Lavatears Rune I"; "Enchanted Book (Smoldering I)" stays as it is;
     * "You dug out a Griffin Feather!" -> "Griffin Feather", "You dropped 48x Enchanted Melon Slice!" -> "48x Enchanted Melon Slice".
     */
    private static String itemName(String drop) {
        final String name = asciiOnly(drop);
        final String unwrapped = name.startsWith("(") && name.endsWith(")") ? name.substring(1, name.length() - 1).trim() : name;
        final Matcher you = YOU_PATTERN.matcher(unwrapped);
        return you.matches() ? you.group(1) : unwrapped;
    }

}
