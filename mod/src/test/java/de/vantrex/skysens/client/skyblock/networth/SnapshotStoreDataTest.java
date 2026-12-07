package de.vantrex.skysens.client.skyblock.networth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link SnapshotDedupe} and the store file ({@link SnapshotFile}). */
class SnapshotStoreDataTest {

    private static ItemSnapshot item(String id, String uuid) {
        return new ItemSnapshot(0, id, id, 1, "", uuid, false, false, "");
    }

    private static ContainerSnapshot container(String key, ContainerKind kind, long readAt, ItemSnapshot... items) {
        return new ContainerSnapshot(key, kind, "", List.of(items), readAt, "MENU");
    }

    @Test
    void uuidItemsCountOnceInTheNewestContainer() {
        final ContainerSnapshot enderChest = container("ENDER_CHEST_1", ContainerKind.ENDER_CHEST, 1_000,
                item("HYPERION", "u1"), item("ENCHANTED_DIAMOND", null), item("TERMINATOR", "u2"));
        final ContainerSnapshot inventory = container("INVENTORY", ContainerKind.INVENTORY, 2_000,
                item("HYPERION", "u1"), item("ENCHANTED_DIAMOND", null));
        final List<ContainerSnapshot> result = SnapshotDedupe.dedupe(List.of(enderChest, inventory));
        assertEquals(List.of("ENCHANTED_DIAMOND", "TERMINATOR"),
                result.get(0).items().stream().map(ItemSnapshot::itemId).toList());
        assertEquals(List.of("HYPERION", "ENCHANTED_DIAMOND"),
                result.get(1).items().stream().map(ItemSnapshot::itemId).toList());
    }

    @Test
    void sameUuidTwiceInOneContainerCountsOnce() {
        final ContainerSnapshot wardrobe = container("WARDROBE_1", ContainerKind.WARDROBE, 1_000,
                item("NECRON_HELMET", "u1"), item("NECRON_HELMET", "u1"));
        assertEquals(1, SnapshotDedupe.dedupe(List.of(wardrobe)).getFirst().items().size());
    }

    @Test
    void fileRoundTrip(@TempDir Path dir) throws Exception {
        final Path file = dir.resolve("acc").resolve("profile.json.gz");
        final SnapshotFile written = new SnapshotFile(SnapshotFile.VERSION,
                List.of(container("SACK_MINING", ContainerKind.SACK, 5, new ItemSnapshot(3, "MITHRIL_ORE", "Mithril",
                        28_183, "{id:\"MITHRIL_ORE\"}", null, true, false, "COMMON"))),
                List.of(new ScalarReading(ContainerKind.PURSE, 1_234_567.0, 6, "SIDEBAR")));
        written.write(file);
        assertTrue(Files.isRegularFile(file));
        assertFalse(Files.exists(dir.resolve("acc").resolve("profile.json.gz.tmp")));
        assertEquals(written, SnapshotFile.read(file));
    }

    @Test
    void brokenFileIsSetAsideAndReadsEmpty(@TempDir Path dir) throws Exception {
        final Path file = dir.resolve("profile.json.gz");
        Files.writeString(file, "not gzip", StandardCharsets.UTF_8);
        final SnapshotFile read = SnapshotFile.read(file);
        assertTrue(read.containers().isEmpty());
        assertFalse(Files.exists(file));
        try (var files = Files.list(dir)) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().startsWith("profile.json.gz.broken-")));
        }
    }

    @Test
    void missingFileReadsEmpty(@TempDir Path dir) {
        assertTrue(SnapshotFile.read(dir.resolve("none.json.gz")).containers().isEmpty());
    }
}
