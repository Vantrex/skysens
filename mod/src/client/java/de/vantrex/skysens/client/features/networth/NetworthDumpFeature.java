package de.vantrex.skysens.client.features.networth;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.vantrex.skysens.client.core.feature.AfterTickFeature;
import de.vantrex.skysens.client.core.feature.SkySensFeature;
import de.vantrex.skysens.client.util.ClientUtil;
import de.vantrex.skysens.client.util.ScoreboardUtil;
import de.vantrex.skysens.client.util.TabListUtil;
import lombok.Getter;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * {@code /skysens networth dump}: while armed (15 minutes), saves every menu the player opens as JSON, once its content
 * was the same on two polls in a row and again after each page change, and the tab list and sidebar once a minute.
 * The files help to build the networth readers against real data. Strictly read-only: this never clicks, pages or
 * opens anything. Independent of the BI setting; files stay on the PC under {@code config/skysens/networth/dumps/}
 * and nothing is uploaded. Item uuids are replaced by a hash ({@link DumpSanitizer}). Client thread only.
 */
@SkySensFeature
public final class NetworthDumpFeature implements AfterTickFeature {

    @Getter
    private static final NetworthDumpFeature instance = new NetworthDumpFeature();

    static final long ARMED_MS = 15 * 60_000L;
    private static final long TAB_INTERVAL_MS = 60_000L;
    private static final int POLL_TICKS = 5;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private long armedUntilMs;
    private long nextTabDumpMs;
    private int ticks;
    /** The content seen on the last poll, and the content that was last written, of the screen that is open. */
    private @Nullable String lastSignature;
    private @Nullable String lastDumpedSignature;
    private int menuDumps;
    private int tabDumps;

    private NetworthDumpFeature() {
    }

    @Override
    public boolean isActive() {
        return true;
    }

    boolean isArmed() {
        return System.currentTimeMillis() < this.armedUntilMs;
    }

    static Path dumpDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("networth").resolve("dumps");
    }

    int start() {
        this.armedUntilMs = System.currentTimeMillis() + ARMED_MS;
        this.nextTabDumpMs = 0;
        this.lastSignature = null;
        this.lastDumpedSignature = null;
        this.menuDumps = 0;
        this.tabDumps = 0;
        ClientUtil.sendPrefixed("§7Networth dump armed for 15 minutes. Open the menus from the checklist; nothing is clicked or opened for you."
                + " Files: §fconfig/skysens/networth/dumps/§7, nothing is uploaded. Stop with §f/skysens networth dump stop§7.");
        return 1;
    }

    int stop() {
        if (!this.isArmed()) {
            ClientUtil.sendPrefixed("§7Networth dump is not armed.");
            return 1;
        }
        this.armedUntilMs = 0;
        this.lastSignature = null;
        this.lastDumpedSignature = null;
        ClientUtil.sendPrefixed("§7Networth dump stopped: " + this.menuDumps + " menus, " + this.tabDumps + " tab list files. Pack them with §f/skysens networth dump zip§7.");
        return 1;
    }

    int zip() {
        final Path dir = dumpDir();
        if (!Files.isDirectory(dir)) {
            ClientUtil.sendPrefixed("§cNothing dumped yet. Start with /skysens networth dump start.");
            return 0;
        }
        final Path zip = dir.getParent().resolve("networth-dump-" + LocalDateTime.now().format(STAMP) + ".zip");
        int count = 0;
        try (Stream<Path> files = Files.list(dir); OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream zos = new ZipOutputStream(out)) {
            for (final Path file : files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList()) {
                zos.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, zos);
                zos.closeEntry();
                count++;
            }
        } catch (final IOException e) {
            ClientUtil.sendPrefixed("§cCould not write the zip: " + e.getMessage());
            return 0;
        }
        if (count == 0) {
            try {
                Files.deleteIfExists(zip);
            } catch (final IOException ignored) {
                // an empty zip is harmless
            }
            ClientUtil.sendPrefixed("§cNothing dumped yet. Start with /skysens networth dump start.");
            return 0;
        }
        ClientUtil.sendPrefixed("§7Packed " + count + " files into §f" + zip.toAbsolutePath() + "§7. Send that file.");
        return 1;
    }

    @Override
    public void afterTick() {
        if (this.armedUntilMs == 0) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (now >= this.armedUntilMs) {
            this.armedUntilMs = 0;
            this.lastSignature = null;
            this.lastDumpedSignature = null;
            ClientUtil.sendPrefixed("§7Networth dump ended after 15 minutes: " + this.menuDumps + " menus, " + this.tabDumps
                    + " tab list files. Pack them with §f/skysens networth dump zip§7.");
            return;
        }
        final Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) {
            return;
        }
        if (now >= this.nextTabDumpMs) {
            this.nextTabDumpMs = now + TAB_INTERVAL_MS;
            this.dumpTabAndSidebar();
        }
        this.ticks++;
        if (this.ticks % POLL_TICKS == 0) {
            this.pollMenu(client);
        }
    }

    private void pollMenu(final Minecraft client) {
        if (!(client.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            this.lastSignature = null;
            this.lastDumpedSignature = null;
            return;
        }
        final AbstractContainerMenu menu = screen.getMenu();
        final String title = DumpText.raw(screen.getTitle());
        final JsonObject content = this.menuJson(screen, menu, title);
        if (content == null) {
            this.lastSignature = null;
            return;
        }
        // the signature is the menu part only: moving things in the own inventory must not trigger a new dump
        final String signature = title + "\n" + content.get("slots");
        final boolean stable = signature.equals(this.lastSignature);
        this.lastSignature = signature;
        if (!stable || signature.equals(this.lastDumpedSignature)) {
            return;
        }
        this.lastDumpedSignature = signature;
        this.writeMenu(screen, menu, title);
    }

    /** The JSON of the menu's own (non-player) slots; null if there is no content to dump yet (loading, only glass panes). */
    private @Nullable JsonObject menuJson(final AbstractContainerScreen<?> screen, final AbstractContainerMenu menu, final String title) {
        final JsonArray slots = new JsonArray();
        boolean content = false;
        for (final Slot slot : menu.slots) {
            if (slot.container instanceof Inventory) {
                continue;
            }
            final ItemStack stack = slot.getItem();
            if (stack.isEmpty()) {
                continue;
            }
            final JsonObject json = slotJson(slot, stack);
            slots.add(json);
            if (!json.get("id").getAsString().endsWith("glass_pane")) {
                content = true;
            }
        }
        if (!content) {
            return null;
        }
        final JsonObject root = new JsonObject();
        root.add("slots", slots);
        return root;
    }

    private void writeMenu(final AbstractContainerScreen<?> screen, final AbstractContainerMenu menu, final String rawTitle) {
        final JsonObject root = new JsonObject();
        final String stripped = strip(screen.getTitle());
        root.addProperty("rawTitle", rawTitle);
        root.addProperty("title", stripped);
        root.addProperty("menuType", menu.getClass().getSimpleName());
        root.addProperty("size", menu.slots.size());
        final JsonArray slots = new JsonArray();
        for (final Slot slot : menu.slots) {
            final ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) {
                final JsonObject json = slotJson(slot, stack);
                json.addProperty("playerSlot", slot.container instanceof Inventory);
                slots.add(json);
            }
        }
        root.add("slots", slots);
        final Path file = dumpDir().resolve(LocalDateTime.now().format(STAMP) + "-" + DumpSanitizer.fileName(stripped) + ".json");
        if (write(file, root)) {
            this.menuDumps++;
            ClientUtil.sendPrefixed("§7Dumped '" + stripped + "', " + menu.slots.size() + " slots");
        }
    }

    private static JsonObject slotJson(final Slot slot, final ItemStack stack) {
        final JsonObject json = new JsonObject();
        json.addProperty("index", slot.index);
        json.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        json.addProperty("count", stack.getCount());
        json.addProperty("name", DumpSanitizer.hashUuids(DumpText.raw(stack.getHoverName())));
        final JsonArray lore = new JsonArray();
        final ItemLore itemLore = stack.get(DataComponents.LORE);
        if (itemLore != null) {
            for (final Component line : itemLore.lines()) {
                lore.add(DumpSanitizer.hashUuids(DumpText.raw(line)));
            }
        }
        json.add("lore", lore);
        final CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        json.addProperty("data", custom == null ? "" : DumpSanitizer.hashUuids(custom.copyTag().toString()));
        return json;
    }

    private void dumpTabAndSidebar() {
        final JsonObject root = new JsonObject();
        final JsonArray tab = new JsonArray();
        for (final Component line : TabListUtil.components()) {
            tab.add(DumpSanitizer.hashUuids(DumpText.raw(line)));
        }
        root.add("tabList", tab);
        final String title = ScoreboardUtil.getSidebarTitle();
        root.addProperty("sidebarTitle", title == null ? "" : title);
        final JsonArray sidebar = new JsonArray();
        final List<String> lines = ScoreboardUtil.getSidebarLines();
        if (lines != null) {
            lines.forEach(sidebar::add);
        }
        root.add("sidebar", sidebar);
        if (write(dumpDir().resolve("tablist-" + LocalDateTime.now().format(STAMP) + ".json"), root)) {
            this.tabDumps++;
        }
    }

    private static String strip(final Component component) {
        final String stripped = ChatFormatting.stripFormatting(component.getString());
        return stripped == null ? "" : stripped.trim();
    }

    private static boolean write(final Path file, final JsonObject root) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
            return true;
        } catch (final IOException e) {
            ClientUtil.sendPrefixed("§cCould not write " + file.getFileName() + ": " + e.getMessage());
            return false;
        }
    }

}
