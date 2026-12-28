package de.vantrex.skysens.client.features.visuals.fireveil;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.vantrex.skysens.client.skyblock.location.LocationService;
import de.vantrex.skysens.client.util.ClientUtil;
import lombok.Getter;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * {@code /skysens fireveil capture}: writes every flame packet of the server to a file, one JSON object per line, with
 * the players around it and what they hold, to check {@link VeilRules} against the real server. Works whatever the
 * Fire Veil options are, stops by itself, and uploads nothing. Other players are only numbered ("p1"), not named.
 * Client thread only.
 */
final class FireVeilCapture {

    @Getter
    private static final FireVeilCapture instance = new FireVeilCapture();

    private static final long MAX_MS = 10 * 60_000L;
    private static final int MAX_LINES = 60_000;
    private static final long FLUSH_MS = 1_000L;
    /** Players this close to a flame are written with it. */
    private static final double NEARBY = 10;
    /** Other particles this close to the own player are counted while an own veil could be running. */
    private static final double OWN_VEIL_REACH = 6;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private @Nullable BufferedWriter writer;
    private Path file;
    private long startMs;
    private long lastFlushMs;
    private long lastOwnUseMs;
    private int lines;
    private int flames;
    private int matched;
    private int ownUses;
    private final Map<UUID, String> labels = new HashMap<>();
    /** Non-flame particles near the own player shortly after a cast, by type and speed. */
    private final Map<String, Integer> otherParticles = new TreeMap<>();

    private FireVeilCapture() {
    }

    boolean isRunning() {
        return this.writer != null;
    }

    /** Starts a capture, or stops the running one. */
    int toggle() {
        if (this.isRunning()) {
            this.stop();
            return 1;
        }
        final Path directory = FabricLoader.getInstance().getConfigDir().resolve("skysens").resolve("fireveil");
        try {
            Files.createDirectories(directory);
            this.file = directory.resolve("capture-" + LocalDateTime.now().format(STAMP) + ".jsonl").toAbsolutePath().normalize();
            this.writer = Files.newBufferedWriter(this.file);
        } catch (final IOException e) {
            ClientUtil.sendPrefixed("§cCould not create the capture file: " + e.getMessage());
            return 0;
        }
        this.startMs = Util.getMillis();
        this.lastFlushMs = this.startMs;
        this.lastOwnUseMs = Long.MIN_VALUE / 2;
        this.lines = 0;
        this.flames = 0;
        this.matched = 0;
        this.ownUses = 0;
        this.labels.clear();
        this.otherParticles.clear();
        final JsonObject line = this.line("start");
        line.addProperty("island", LocationService.getLocationName(LocationService.getInstance().getCurrentLocation()));
        this.write(line);
        ClientUtil.sendPrefixed("§7Fire Veil capture running for up to 10 minutes. Use your wand, let others use theirs, then run"
                + " §f/skysens fireveil capture§7 again to stop.");
        return 1;
    }

    private void stop() {
        if (this.writer == null) {
            return;
        }
        final JsonObject line = this.line("end");
        line.addProperty("flamePackets", this.flames);
        line.addProperty("matched", this.matched);
        line.addProperty("ownUses", this.ownUses);
        final JsonObject others = new JsonObject();
        this.otherParticles.forEach(others::addProperty);
        line.add("otherParticlesNearMeAfterCast", others);
        this.write(line);
        this.close();
        ClientUtil.sendPrefixed("§7Fire Veil capture finished: " + this.flames + " flame packets (" + this.matched
                + " matched to a caster), " + this.ownUses + " own casts. File: §f" + this.file);
    }

    private void close() {
        final BufferedWriter closing = this.writer;
        this.writer = null;
        if (closing != null) {
            try {
                closing.close();
            } catch (final IOException e) {
                ClientUtil.sendPrefixed("§cCould not finish the capture file: " + e.getMessage());
            }
        }
    }

    void tick() {
        if (this.writer == null) {
            return;
        }
        final long now = Util.getMillis();
        if (now - this.startMs > MAX_MS || this.lines >= MAX_LINES) {
            this.stop();
            return;
        }
        if (now - this.lastFlushMs > FLUSH_MS) {
            this.lastFlushMs = now;
            try {
                this.writer.flush();
            } catch (final IOException e) {
                this.fail(e);
            }
        }
    }

    void ownUse(LocalPlayer player) {
        if (this.writer == null) {
            return;
        }
        this.lastOwnUseMs = Util.getMillis();
        this.ownUses++;
        final JsonObject line = this.line("ownUse");
        line.add("pos", numbers(player.getX(), player.getY(), player.getZ()));
        this.write(line);
    }

    void flame(ClientboundLevelParticlesPacket packet, @Nullable UUID caster, HeldItems heldItems) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (this.writer == null || minecraft.level == null) {
            return;
        }
        this.flames++;
        if (caster != null) {
            this.matched++;
        }
        if (this.lines >= MAX_LINES) {
            return;
        }
        final JsonObject line = this.line("flame");
        line.add("pos", numbers(packet.getX(), packet.getY(), packet.getZ()));
        line.addProperty("count", packet.getCount());
        line.add("dist", numbers(packet.getXDist(), packet.getYDist(), packet.getZDist()));
        line.addProperty("speed", packet.getMaxSpeed());
        line.addProperty("override", packet.isOverrideLimiter());
        line.addProperty("always", packet.alwaysShow());
        if (caster != null) {
            line.addProperty("match", this.label(caster));
        }
        final JsonArray near = new JsonArray();
        for (final Player player : minecraft.level.players()) {
            final double dx = packet.getX() - player.getX();
            final double dy = packet.getY() - player.getY();
            final double dz = packet.getZ() - player.getZ();
            final double distance = Math.hypot(dx, dz);
            if (distance > NEARBY || Math.abs(dy) > NEARBY) {
                continue;
            }
            final HeldItems.Held held = heldItems.of(player);
            final JsonObject entry = new JsonObject();
            entry.addProperty("p", this.label(player.getUUID()));
            entry.addProperty("r", round(distance));
            entry.add("off", numbers(dx, dy, dz));
            entry.addProperty("id", held.id());
            entry.addProperty("name", held.name());
            near.add(entry);
        }
        line.add("near", near);
        this.write(line);
    }

    void otherParticle(ClientboundLevelParticlesPacket packet) {
        final LocalPlayer self = Minecraft.getInstance().player;
        if (self == null || Util.getMillis() - this.lastOwnUseMs > VeilRules.MAX_LATCH_MS
                || self.distanceToSqr(packet.getX(), packet.getY(), packet.getZ()) > OWN_VEIL_REACH * OWN_VEIL_REACH) {
            return;
        }
        final String type = BuiltInRegistries.PARTICLE_TYPE.getKey(packet.getParticle().getType()) + " speed " + packet.getMaxSpeed();
        this.otherParticles.merge(type, 1, Integer::sum);
    }

    private JsonObject line(String type) {
        final JsonObject line = new JsonObject();
        line.addProperty("t", Util.getMillis() - this.startMs);
        line.addProperty("type", type);
        return line;
    }

    private String label(UUID id) {
        final LocalPlayer self = Minecraft.getInstance().player;
        if (self != null && self.getUUID().equals(id)) {
            return "me";
        }
        return this.labels.computeIfAbsent(id, key -> "p" + (this.labels.size() + 1));
    }

    private void write(JsonObject line) {
        if (this.writer == null) {
            return;
        }
        try {
            this.writer.write(line.toString());
            this.writer.newLine();
            this.lines++;
        } catch (final IOException e) {
            this.fail(e);
        }
    }

    private void fail(IOException e) {
        ClientUtil.sendPrefixed("§cFire Veil capture stopped, writing failed: " + e.getMessage());
        this.close();
    }

    private static JsonArray numbers(double... values) {
        final JsonArray array = new JsonArray();
        for (final double value : values) {
            array.add(round(value));
        }
        return array;
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

}
