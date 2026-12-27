package de.vantrex.skysens.client.skyblock.networth;

import de.vantrex.skysens.client.core.event.EventListenerRegistry;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.skyblock.event.LocationChangeEvent;
import de.vantrex.skysens.client.skyblock.event.SackItemsAddedEvent;
import de.vantrex.skysens.client.skyblock.event.SackItemsRemovedEvent;
import de.vantrex.skysens.client.skyblock.event.SkyblockJoinEvent;
import de.vantrex.skysens.client.skyblock.item.HypixelExtraAttributes;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.skyblock.player.EssenceReadings;
import de.vantrex.skysens.client.skyblock.player.ProfileService;
import de.vantrex.skysens.client.skyblock.player.PurseParser;
import de.vantrex.skysens.client.skyblock.sack.SackItem;
import de.vantrex.skysens.client.util.ChatUtil;
import de.vantrex.skysens.client.util.ItemUtil;
import de.vantrex.skysens.client.util.ScoreboardUtil;
import de.vantrex.skysens.client.util.TabListUtil;
import de.vantrex.skysens.shared.bi.event.NetworthSources;
import lombok.Getter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * The networth container readers (read-only: never clicks, pages or opens anything). Only while BI tracks
 * ({@link NetworthSnapshotStore#isEnabled()}), on SkyBlock, with the profile id known:
 * <ul>
 *     <li>Every tick the open menu: if its title is a known container ({@link NetworthMenus}), the content is stored
 *     once it stayed the same for {@link #STABLE_TICKS} ticks and its frame has loaded, and again after each change
 *     (page flip, items moved). Banker and essence menus give coin and essence amounts.</li>
 *     <li>Every {@link #INVENTORY_TICKS} ticks the player's inventory, armor, purse and the tab list (bank, essence);
 *     after joining or a server switch not before {@link #SETTLE_TICKS}.</li>
 *     <li>Nothing in the Rift: it has its own inventory, armor and equipment.</li>
 *     <li>Sack chat deltas ({@code SackTracker}) on top of a sack's menu reading.</li>
 * </ul>
 * See {@code docs/architecture/networth.md#container-readers}.
 */
public final class ContainerReader implements AfterTickFeature {

    @Getter
    private static final ContainerReader instance = new ContainerReader();

    /**
     * A menu is stored once its content stayed the same for this many ticks after it last changed (the menu is checked
     * every tick). Short, because players flip through paged menus in well under a second; the game sends a page's
     * content in one go, and readings without the menu's frame or without any pet or accessory count as loading.
     */
    private static final int STABLE_TICKS = 2;
    private static final int INVENTORY_TICKS = 600;
    /** After joining or a server switch, the inventory is read no sooner than this. */
    private static final int SETTLE_TICKS = 100;
    private static final int PLAYER_INVENTORY_SLOTS = 36;
    private static final String RIFT_MODE = "rift";
    /** Source of the purse reading; local only (scalars are not containers, never sent as {@code networth.container}). */
    private static final String SIDEBAR = "SIDEBAR";
    /** TODO(networth dump): chat names of gemstone deltas vs the Gemstones Sack's entries are not known. */
    private static final String GEMSTONES_SACK = "Gemstones Sack";

    private final NetworthSnapshotStore store = NetworthSnapshotStore.getInstance();
    private volatile int inventoryTicks;
    private @Nullable Screen lastScreen;
    private @Nullable String lastSignature;
    private int stableTicks;
    private @Nullable String committedSignature;

    private ContainerReader() {
        EventListenerRegistry.REGISTRY.registerListener(event -> this.onSack(event.getItems(), 1, event.getWindowMs()),
                SackItemsAddedEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.onSack(event.getItems(), -1, event.getWindowMs()),
                SackItemsRemovedEvent.class);
        // may come from the Mod API's packet thread: only an int is set, read on the client thread
        EventListenerRegistry.REGISTRY.registerListener(event -> this.delayInventoryRead(), LocationChangeEvent.class);
        EventListenerRegistry.REGISTRY.registerListener(event -> this.delayInventoryRead(), SkyblockJoinEvent.class);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> this.store.flushOnShutdown());
    }

    @Override
    public boolean isActive() {
        return this.store.isEnabled();
    }

    @Override
    public void afterTick() {
        if (!this.ready()) {
            return;
        }
        // the Rift has its own inventory, armor and equipment: reading them would replace the main ones
        if (RIFT_MODE.equals(LocationService.getInstance().getCurrentMode())) {
            this.lastSignature = null;
            return;
        }
        final Minecraft client = Minecraft.getInstance();
        this.pollMenu(client.gui.screen());
        this.inventoryTicks--;
        if (this.inventoryTicks <= 0 && client.player != null) {
            this.inventoryTicks = INVENTORY_TICKS;
            this.readInventory(client.player);
            this.readPurse();
            this.readTabList();
        }
    }

    /** Joining or switching servers: the inventory may be half sent for a moment, so its next read waits a bit. */
    private void delayInventoryRead() {
        this.inventoryTicks = Math.max(this.inventoryTicks, SETTLE_TICKS);
    }

    /** The store of the current account and profile is selected and loaded. */
    private boolean ready() {
        final String profile = ProfileService.getInstance().getCurrentProfileId();
        final UUID account = account();
        return profile != null && account != null && this.store.ready(account, profile);
    }

    // ------------------------------------------------------------------ menus

    private void pollMenu(@Nullable Screen screen) {
        if (screen != this.lastScreen) {
            this.lastScreen = screen;
            this.lastSignature = null;
            this.committedSignature = null;
        }
        if (!(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        final String title = ChatUtil.strip(screen.getTitle().getString());
        final NetworthMenus.MenuMatch match = NetworthMenus.match(title);
        final boolean readable = match != null && match.readable() && match.kind().isActive();
        // the banker's menus and the essence menus only show amounts in lore (coins, essence)
        final boolean amounts = NetworthMenus.isBankMenu(title) || title.contains("Essence");
        if (!readable && !amounts) {
            this.lastSignature = null;
            return;
        }
        final List<Slot> slots = new ArrayList<>();
        int menuSize = 0;
        for (final Slot slot : container.getMenu().slots) {
            if (slot.container instanceof Inventory) {
                continue;
            }
            menuSize++;
            if (!slot.getItem().isEmpty()) {
                slots.add(slot);
            }
        }
        final String signature = signature(title, slots);
        if (!signature.equals(this.lastSignature)) {
            this.lastSignature = signature;
            this.stableTicks = 0;
            return;
        }
        if (++this.stableTicks < STABLE_TICKS || signature.equals(this.committedSignature)) {
            return;
        }
        final List<NetworthMenus.MenuSlot> menuSlots = new ArrayList<>(slots.size());
        for (final Slot slot : slots) {
            menuSlots.add(menuSlot(slot.index, slot.getItem()));
        }
        if (amounts) {
            this.committedSignature = signature;
            this.readAmounts(title, menuSlots);
            return;
        }
        final NetworthMenus.MenuReading reading = NetworthMenus.read(match, menuSlots, menuSize);
        if (reading == null) {
            return; // still loading
        }
        this.committedSignature = signature;
        List<ItemSnapshot> items = reading.items();
        if (match.kind() == ContainerKind.MUSEUM) {
            final ContainerSnapshot stored = this.store.get(match.key());
            items = NetworthMenus.mergeMuseum(stored == null ? List.of() : stored.items(), reading);
        }
        this.store.put(new ContainerSnapshot(match.key(), match.kind(), title, items, System.currentTimeMillis(),
                NetworthSources.MENU));
        final int pages = NetworthMenus.pageCount(match);
        if (pages > 0) {
            this.store.dropPagesBeyond(NetworthMenus.pagePrefix(match), pages);
        }
    }

    /** Exact bank balances (banker menus) and essence balances (Essence Guide, essence shops). */
    private void readAmounts(String title, List<NetworthMenus.MenuSlot> slots) {
        final long now = System.currentTimeMillis();
        NetworthMenus.bankBalances(title, slots).forEach((kind, value) ->
                this.store.putScalar(new ScalarReading(kind, value, now, NetworthSources.MENU)));
        final Map<String, Long> essence = NetworthMenus.essenceBalances(title, slots);
        if (!essence.isEmpty()) {
            this.putEssence(essence, now, NetworthSources.MENU);
        }
    }

    private void putEssence(Map<String, Long> essence, long now, String source) {
        final ContainerSnapshot stored = this.store.get(ContainerKind.ESSENCE.name());
        this.store.put(new ContainerSnapshot(ContainerKind.ESSENCE.name(), ContainerKind.ESSENCE, "",
                NetworthEssence.merge(stored == null ? List.of() : stored.items(), essence), now, source));
    }

    /** Cheap content fingerprint of the menu's filled slots, to see when it stopped changing. */
    private static String signature(String title, List<Slot> slots) {
        final StringBuilder builder = new StringBuilder(title);
        for (final Slot slot : slots) {
            final ItemStack stack = slot.getItem();
            builder.append('|').append(slot.index).append(':').append(BuiltInRegistries.ITEM.getKey(stack.getItem()))
                    .append('x').append(stack.getCount())
                    .append('#').append(stack.getHoverName().getString().hashCode())
                    .append('#').append(Objects.hashCode(stack.get(DataComponents.CUSTOM_DATA)))
                    .append('#').append(Objects.hashCode(stack.get(DataComponents.LORE)));
        }
        return builder.toString();
    }

    // ------------------------------------------------------------------ inventory, armor, purse

    private void readInventory(LocalPlayer player) {
        final long now = System.currentTimeMillis();
        final Inventory inventory = player.getInventory();
        final List<ItemSnapshot> items = new ArrayList<>();
        for (int i = 0; i < PLAYER_INVENTORY_SLOTS; i++) {
            addInventoryItem(i, inventory.getItem(i), items);
        }
        this.store.put(new ContainerSnapshot(ContainerKind.INVENTORY.name(), ContainerKind.INVENTORY, "", items, now,
                NetworthSources.INVENTORY));
        final List<ItemSnapshot> armor = new ArrayList<>();
        final EquipmentSlot[] pieces = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < pieces.length; i++) {
            addInventoryItem(i, player.getItemBySlot(pieces[i]), armor);
        }
        this.store.put(new ContainerSnapshot(ContainerKind.ARMOR.name(), ContainerKind.ARMOR, "", armor, now,
                NetworthSources.INVENTORY));
    }

    /** Adds the stack if it is a SkyBlock item; not the SkyBlock menu star and not the quiver's arrow display item. */
    private static void addInventoryItem(int index, ItemStack stack, List<ItemSnapshot> into) {
        if (stack.isEmpty()) {
            return;
        }
        final CompoundTag extra = HypixelExtraAttributes.getExtraAttributes(stack).orElse(null);
        if (extra != null && "true".equals(extra.getString("quiver_arrow").orElse(null))) {
            return; // the quiver's content, counted in QUIVER
        }
        final NetworthMenus.MenuSlot slot = menuSlot(index, stack);
        if (NetworthMenus.isItem(slot)) {
            into.add(NetworthMenus.snapshot(slot, slot.count()));
        }
    }

    private void readPurse() {
        final OptionalLong purse = PurseParser.parse(ScoreboardUtil.getSidebarLines());
        if (purse.isPresent()) {
            this.store.putScalar(new ScalarReading(ContainerKind.PURSE, purse.getAsLong(), System.currentTimeMillis(), SIDEBAR));
        }
    }

    /**
     * The tab list: bank balances (Profile widget, rounded by the game) and essence (Essence widget, if the player shows
     * it). Essence types the widget does not show keep their stored amount.
     */
    private void readTabList() {
        final List<String> lines = TabListUtil.lines();
        final long now = System.currentTimeMillis();
        final BankTabLine.Balances bank = BankTabLine.parse(lines);
        if (bank != null) {
            this.putTabBank(ContainerKind.BANK_COOP, bank.profile(), bank.profileRounding(), now);
            this.putTabBank(ContainerKind.BANK_PERSONAL, bank.personal(), bank.personalRounding(), now);
        }
        final Map<String, Long> essence = EssenceReadings.fromTab(lines);
        if (!essence.isEmpty()) {
            this.putEssence(essence, now, NetworthSources.TAB_LIST);
        }
    }

    /** A tab list balance; a shortened one does not replace an exact menu reading it is a rounding of. */
    private void putTabBank(ContainerKind kind, @Nullable Double value, double rounding, long now) {
        if (value == null) {
            return;
        }
        final ScalarReading stored = this.store.scalar(kind);
        if (rounding > 0 && stored != null && NetworthSources.MENU.equals(stored.source())
                && Math.abs(stored.value() - value) <= rounding) {
            return;
        }
        this.store.putScalar(new ScalarReading(kind, value, now, NetworthSources.TAB_LIST));
    }

    // ------------------------------------------------------------------ sacks

    private void onSack(List<SackItem> items, int sign, long windowMs) {
        if (!this.store.isEnabled()) {
            return;
        }
        final long windowStart = System.currentTimeMillis() - windowMs;
        for (final SackItem item : items) {
            if (item.sack() == null || GEMSTONES_SACK.equals(item.sack())) {
                continue;
            }
            this.store.applySackDelta(item.sack(), item.name(), (long) sign * item.amount(), windowStart);
        }
    }

    // ------------------------------------------------------------------ item data

    /** The Minecraft-free view of a stack. */
    private static NetworthMenus.MenuSlot menuSlot(int index, ItemStack stack) {
        final CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        final CompoundTag extra = HypixelExtraAttributes.getExtraAttributes(stack).orElse(null);
        String skyblockId = null;
        String uuid = null;
        boolean pet = false;
        if (extra != null) {
            skyblockId = extra.getString("id").orElse(null);
            uuid = extra.getString("uuid").orElse(null);
            if (extra.contains("petInfo")) {
                pet = true;
                if (uuid == null) {
                    uuid = NetworthMenus.petUuid(extra.getString("petInfo").orElse(null));
                }
            }
        }
        return new NetworthMenus.MenuSlot(index, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                stack.getCount(), ChatUtil.strip(stack.getHoverName().getString()), ItemUtil.strippedLore(stack),
                skyblockId, pet, custom == null ? "" : custom.copyTag().toString(),
                uuid == null || uuid.isBlank() ? null : uuid);
    }

    private static @Nullable UUID account() {
        final User user = Minecraft.getInstance().getUser();
        return user == null ? null : user.getProfileId();
    }
}
