package de.vantrex.skysens.client.skyblock.networth;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.vantrex.skysens.client.skyblock.item.ItemIdUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure menu logic of the networth readers: which menu title is which container ({@link #match(String)}), and which
 * slots of it hold the player's items ({@link #read(MenuMatch, List, int)}). No Minecraft types, unit tested.
 * <p>
 * Titles and slot layouts are facts gathered from other mods' sources (SkyBlockAPI, SkyHanni, Skysoft; see the
 * networth doc) and must be confirmed against in-game dumps ({@code /skysens networth dump}). Items count only when
 * they carry a SkyBlock id; navigation, glass panes and menu buttons don't have one.
 */
public final class NetworthMenus {

    /** The number of slots in one menu row. */
    static final int ROW = 9;

    private static final Pattern ENDER_CHEST = Pattern.compile("^Ender Chest \\((\\d+)/\\d+\\)$");
    private static final Pattern BACKPACK = Pattern.compile("^.+ Backpack (?:✦ )?\\(Slot #(\\d+)\\)$");
    private static final Pattern WARDROBE = Pattern.compile("^\\((\\d+)/\\d+\\) Armor Sets$");
    /** The equipment wardrobe: the armor wardrobe's layout with necklace, cloak, belt and gloves per column. */
    private static final Pattern EQUIPMENT_WARDROBE = Pattern.compile("^\\((\\d+)/\\d+\\) Equipment Sets$");
    /** "Pets", "(2/3) Pets", "Pets (2/3)"; {@code Pets: "abc"} is a search: only part of the pets is shown. */
    private static final Pattern PETS = Pattern.compile("^(?:\\((\\d+)/\\d+\\) )?Pets(: \".*\")?(?: \\((\\d+)/\\d+\\))?$");
    private static final Pattern ACCESSORY_BAG = Pattern.compile("^(?:\\((\\d+)/\\d+\\) )?Accessory Bag(?: \\((\\d+)/\\d+\\))?$");
    private static final Pattern MUSEUM = Pattern.compile("^Museum ➜ (.+)$");
    private static final Pattern EQUIPMENT = Pattern.compile("^(?:Your Equipment and Stats|Stats & Equipment)$");
    // TODO(networth dump): titles below are guesses, their kinds are inactive
    private static final Pattern FISHING_BAG = Pattern.compile("^Fishing Bag(?: \\((\\d+)/\\d+\\))?$");
    private static final Pattern POTION_BAG = Pattern.compile("^Potion Bag(?: \\((\\d+)/\\d+\\))?$");
    private static final Pattern BANK = Pattern.compile("^(?:Co-op )?(?:Personal )?Bank Account$");

    /** "Stored: 28,183/60.5k". */
    private static final Pattern SACK_STORED = Pattern.compile("^Stored: ([\\d,.]+)/");
    /** Gemstones Sack: one display item per gem type, lines "Rough: 1,234 (...)", "Flawed: ...", "Fine: ...". */
    private static final Pattern GEM_LINE = Pattern.compile("^(Rough|Flawed|Fine): ([\\d,.]+)\\b");
    private static final String GEMSTONES_SACK = "Gemstones Sack";
    /** Lore of a museum armor set icon (the set, not its pieces). */
    private static final String MUSEUM_ARMOR_SET = "Right-click to view armor set!";

    private static final Set<String> NAVIGATION = Set.of("Go Back", "Close", "Next Page", "Previous Page");
    private static final String SKYBLOCK_MENU = "SKYBLOCK_MENU";

    private NetworthMenus() {
    }

    /**
     * One slot of an open menu, Minecraft-free.
     *
     * @param index      the slot index in the menu (0 = top left)
     * @param material   the Minecraft item id, e.g. {@code minecraft:gray_dye}
     * @param count      the stack size
     * @param name       the display name without formatting
     * @param lore       the lore lines without formatting, trimmed
     * @param skyblockId {@code ExtraAttributes.id}, null if the item has none
     * @param pet        the item has {@code petInfo}
     * @param data       the custom data as SNBT, "" if none
     * @param uuid       the SkyBlock uuid ({@code ExtraAttributes.uuid} or {@code petInfo.uuid}), null if none
     */
    public record MenuSlot(int index, @NotNull String material, int count, @NotNull String name,
                           @NotNull List<String> lore, @Nullable String skyblockId, boolean pet, @NotNull String data,
                           @Nullable String uuid) {
    }

    /**
     * A recognised menu.
     *
     * @param kind     the container kind
     * @param key      the container key (persisted), e.g. {@code ENDER_CHEST_2}
     * @param title    the stripped title
     * @param readable false if the menu must not be read: an inactive kind, or a filtered view (pet search) that shows
     *                 only part of the container
     */
    public record MenuMatch(@NotNull ContainerKind kind, @NotNull String key, @NotNull String title, boolean readable) {
    }

    /**
     * The items read from a menu.
     *
     * @param items         the items to keep
     * @param notInMuseum   museum only: names of items shown as donated but not stored, i.e. retrieved (lime dye); empty
     *                      for other kinds. Not donated items (gray dye) are left out: they can't be in the store
     */
    public record MenuReading(@NotNull List<ItemSnapshot> items, @NotNull List<String> notInMuseum) {
    }

    /** The container a menu title stands for, or null if it is none the networth readers know. */
    public static @Nullable MenuMatch match(@NotNull String title) {
        Matcher m;
        if ((m = ENDER_CHEST.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.ENDER_CHEST, "ENDER_CHEST_" + m.group(1), title, true);
        }
        if ((m = BACKPACK.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.BACKPACK, "BACKPACK_" + m.group(1), title, true);
        }
        if ((m = WARDROBE.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.WARDROBE, "WARDROBE_" + m.group(1), title, true);
        }
        if ((m = EQUIPMENT_WARDROBE.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.EQUIPMENT_WARDROBE, "EQUIPMENT_WARDROBE_" + m.group(1), title, true);
        }
        if ((m = PETS.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.PETS, "PETS_" + page(m.group(1), m.group(3)), title, m.group(2) == null);
        }
        if ((m = ACCESSORY_BAG.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.ACCESSORY_BAG, "ACCESSORY_BAG_" + page(m.group(1), m.group(2)), title, true);
        }
        if ((m = MUSEUM.matcher(title)).matches()) {
            return new MenuMatch(ContainerKind.MUSEUM, "MUSEUM_" + ItemIdUtil.toId(m.group(1)), title, true);
        }
        if (EQUIPMENT.matcher(title).matches()) {
            return new MenuMatch(ContainerKind.EQUIPMENT, "EQUIPMENT", title, true);
        }
        if ("Personal Vault".equals(title)) {
            return new MenuMatch(ContainerKind.PERSONAL_VAULT, "PERSONAL_VAULT", title, true);
        }
        if ("Quiver".equals(title)) {
            return new MenuMatch(ContainerKind.QUIVER, "QUIVER", title, true);
        }
        if ((m = FISHING_BAG.matcher(title)).matches()) {
            return inactive(ContainerKind.FISHING_BAG, "FISHING_BAG_" + page(m.group(1), null), title);
        }
        if ((m = POTION_BAG.matcher(title)).matches()) {
            return inactive(ContainerKind.POTION_BAG, "POTION_BAG_" + page(m.group(1), null), title);
        }
        if (BANK.matcher(title).matches()) {
            return inactive(title.startsWith("Personal") ? ContainerKind.BANK_PERSONAL : ContainerKind.BANK_COOP,
                    title.startsWith("Personal") ? "BANK_PERSONAL" : "BANK_COOP", title);
        }
        if ("Sack of Sacks".equals(title)) {
            return inactive(ContainerKind.SACK_UNKNOWN, "SACK_OF_SACKS", title);
        }
        if (title.endsWith(" Sack") && title.length() > " Sack".length()) {
            final String key = "SACK_" + ItemIdUtil.toId(title.substring(0, title.length() - " Sack".length()));
            if ("Runes Sack".equals(title)) {
                return inactive(ContainerKind.SACK_UNKNOWN, key, title);
            }
            return new MenuMatch(ContainerKind.SACK, key, title, true);
        }
        return null;
    }

    private static MenuMatch inactive(ContainerKind kind, String key, String title) {
        return new MenuMatch(kind, key, title, false);
    }

    private static int page(@Nullable String first, @Nullable String second) {
        final String page = first != null ? first : second;
        return page == null ? 1 : Integer.parseInt(page);
    }

    /**
     * Reads the player's items from a menu that {@link #match(String)} recognised.
     *
     * @param slots    the menu's own slots that are not empty (not the player inventory part)
     * @param menuSize the number of the menu's own slots (rows x 9)
     * @return the reading, or null if the menu is still loading (its frame is not there yet)
     */
    public static @Nullable MenuReading read(@NotNull MenuMatch match, @NotNull List<MenuSlot> slots, int menuSize) {
        if (slots.isEmpty()) {
            return null;
        }
        return switch (match.kind()) {
            // the top row is navigation; content from slot 9 on
            case ENDER_CHEST, BACKPACK -> hasAny(slots, 0, ROW - 1)
                    ? items(slots, slot -> slot.index() >= ROW && slot.index() < menuSize) : null;
            // 9 sets per page in columns: helmet i, chestplate i+9, leggings i+18, boots i+27 (equipment: necklace,
            // cloak, belt, gloves); selector row from 36
            case WARDROBE, EQUIPMENT_WARDROBE -> hasAny(slots, 4 * ROW, 5 * ROW - 1)
                    ? items(slots, slot -> slot.index() < 4 * ROW) : null;
            // pets in slots 10-43 without the side columns; only items with petInfo
            // a page without a single pet or accessory is the menu's frame before its items arrived: storing it would
            // wipe the page (the game shows no empty pages; a player without any keeps nothing to lose)
            case PETS -> nonEmpty(items(slots, slot -> slot.pet() && slot.index() >= 10 && slot.index() <= 43
                    && slot.index() % ROW != 0 && slot.index() % ROW != ROW - 1));
            case ACCESSORY_BAG -> nonEmpty(items(slots, slot -> true));
            case EQUIPMENT -> items(slots, slot -> slot.index() == 10 || slot.index() == 19 || slot.index() == 28
                    || slot.index() == 37);
            case PERSONAL_VAULT, QUIVER -> items(slots, slot -> true);
            case SACK -> new MenuReading(sackItems(match, slots), List.of());
            case MUSEUM -> museum(slots);
            default -> null;
        };
    }

    private static @Nullable MenuReading nonEmpty(MenuReading reading) {
        return reading.items().isEmpty() ? null : reading;
    }

    private static boolean hasAny(List<MenuSlot> slots, int from, int to) {
        return slots.stream().anyMatch(slot -> slot.index() >= from && slot.index() <= to);
    }

    private static MenuReading items(List<MenuSlot> slots, java.util.function.Predicate<MenuSlot> where) {
        final List<ItemSnapshot> items = new ArrayList<>();
        for (final MenuSlot slot : slots) {
            if (where.test(slot) && isItem(slot)) {
                items.add(snapshot(slot, slot.count()));
            }
        }
        return new MenuReading(items, List.of());
    }

    /** A real SkyBlock item, not a glass pane, button or the SkyBlock menu star. */
    static boolean isItem(MenuSlot slot) {
        if (slot.material().endsWith("glass_pane") || NAVIGATION.contains(slot.name())) {
            return false;
        }
        if (slot.pet()) {
            return true;
        }
        return slot.skyblockId() != null && !slot.skyblockId().isEmpty() && !SKYBLOCK_MENU.equals(slot.skyblockId());
    }

    private static List<ItemSnapshot> sackItems(MenuMatch match, List<MenuSlot> slots) {
        final List<ItemSnapshot> items = new ArrayList<>();
        final boolean gems = GEMSTONES_SACK.equals(match.title());
        for (final MenuSlot slot : slots) {
            if (!isItem(slot)) {
                continue;
            }
            if (gems) {
                gemEntries(slot, items);
                continue;
            }
            for (final String line : slot.lore()) {
                final Matcher m = SACK_STORED.matcher(line);
                if (m.find()) {
                    final long stored = parseAmount(m.group(1));
                    if (stored > 0) {
                        items.add(snapshot(slot, stored));
                    }
                    break;
                }
            }
        }
        return items;
    }

    /**
     * The Gemstones Sack shows one item per gem type (id {@code ROUGH_<TYPE>_GEM}) with a line per quality; each quality
     * becomes its own entry with the id's {@code ROUGH} replaced.
     */
    private static void gemEntries(MenuSlot slot, List<ItemSnapshot> into) {
        final String id = slot.skyblockId();
        if (id == null) {
            return;
        }
        for (final String line : slot.lore()) {
            final Matcher m = GEM_LINE.matcher(line);
            if (!m.find()) {
                continue;
            }
            final long amount = parseAmount(m.group(2));
            if (amount <= 0) {
                continue;
            }
            final String quality = m.group(1);
            final String qualityId = id.replace("ROUGH", quality.toUpperCase(Locale.ROOT));
            final String baseName = slot.name().startsWith("Rough ") ? slot.name().substring("Rough ".length()) : slot.name();
            into.add(new ItemSnapshot(-1, qualityId, quality + " " + baseName, amount, "", null, false, false,
                    lastLore(slot.lore())));
        }
    }

    private static MenuReading museum(List<MenuSlot> slots) {
        final List<ItemSnapshot> items = new ArrayList<>();
        final List<String> notInMuseum = new ArrayList<>();
        for (final MenuSlot slot : slots) {
            final String material = slot.material();
            if (material.endsWith("lime_dye")) {
                notInMuseum.add(slot.name()); // retrieved: counted where the player keeps it
                continue;
            }
            if (material.endsWith("gray_dye")) {
                continue; // never donated
            }
            // TODO(networth dump): an armor set icon stands for its pieces; expand from NEU's museum data
            if (slot.lore().contains(MUSEUM_ARMOR_SET) || !isItem(slot)) {
                continue;
            }
            items.add(snapshot(slot, slot.count()));
        }
        return new MenuReading(items, notInMuseum);
    }

    /**
     * The museum container after a page reading: the items shown replace stored ones with the same id, items now shown
     * as not donated or retrieved leave, and items of other pages of the category stay (titles have no page number).
     */
    public static @NotNull List<ItemSnapshot> mergeMuseum(@NotNull List<ItemSnapshot> stored, @NotNull MenuReading reading) {
        final Set<String> shownIds = new java.util.HashSet<>();
        reading.items().forEach(item -> shownIds.add(item.itemId()));
        final List<ItemSnapshot> merged = new ArrayList<>();
        for (final ItemSnapshot item : stored) {
            if (shownIds.contains(item.itemId())) {
                continue;
            }
            // the dye has the plain name; the stored item may carry a reforge prefix and stars
            if (reading.notInMuseum().stream().anyMatch(name -> !name.isEmpty() && item.name().contains(name))) {
                continue;
            }
            merged.add(item);
        }
        merged.addAll(reading.items());
        return merged;
    }

    /**
     * The uuid of a pet from its {@code petInfo} JSON: {@code uuid}, or for pets that have none (old pets) the
     * {@code uniqueId}, so they are counted once when they show on several pages or containers. Null if neither.
     */
    public static @Nullable String petUuid(@Nullable String petInfoJson) {
        if (petInfoJson == null || petInfoJson.isBlank()) {
            return null;
        }
        try {
            final JsonElement element = JsonParser.parseString(petInfoJson);
            if (!element.isJsonObject()) {
                return null;
            }
            for (final String key : List.of("uuid", "uniqueId")) {
                final JsonElement value = element.getAsJsonObject().get(key);
                if (value != null && value.isJsonPrimitive() && !value.getAsString().isBlank()) {
                    return value.getAsString();
                }
            }
        } catch (RuntimeException ignored) {
            // not JSON: no uuid
        }
        return null;
    }

    /** An item snapshot of a slot. */
    static ItemSnapshot snapshot(MenuSlot slot, long count) {
        final String id = slot.skyblockId() != null && !slot.skyblockId().isEmpty() ? slot.skyblockId() : "PET";
        final boolean coop = slot.lore().stream().anyMatch(line -> line.contains("Co-op Soulbound"));
        final boolean soulbound = coop || slot.lore().stream().anyMatch(line -> line.contains("Soulbound"));
        return new ItemSnapshot(slot.index(), id, slot.name(), count, slot.data(), slot.uuid(), soulbound, coop,
                lastLore(slot.lore()));
    }

    private static String lastLore(List<String> lore) {
        for (int i = lore.size() - 1; i >= 0; i--) {
            if (!lore.get(i).isBlank()) {
                return lore.get(i);
            }
        }
        return "";
    }

    /** "28,183" -> 28183; "1.5" -> 1. Malformed -> 0. */
    static long parseAmount(String text) {
        try {
            return (long) Double.parseDouble(text.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
