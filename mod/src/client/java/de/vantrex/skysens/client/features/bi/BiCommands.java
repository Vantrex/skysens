package de.vantrex.skysens.client.features.bi;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.vantrex.skysens.client.bi.BiQueryService;
import de.vantrex.skysens.client.bi.BiRecorder;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.features.bi.dashboard.BiDashboardScreen;
import de.vantrex.skysens.client.util.ClientUtil;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;

import java.util.Objects;

/**
 * {@code /skysens bi} (opens the dashboard), {@code /skysens bi patchradar} (opens it on the Patch radar tab) and {@code /skysens bi delete} (asks for confirmation; deleting needs
 * {@code /skysens bi delete confirm} within {@link #CONFIRM_MS}). Also hands the dashboard to the BI options' buttons.
 */
public final class BiCommands {

    private static final long CONFIRM_MS = 30_000L;
    /** When {@code /skysens bi delete} was typed last (client thread only). */
    private static long deleteAskedAt = -CONFIRM_MS;
    private static boolean deleting;

    private BiCommands() {
    }

    /** Called once at startup: lets the BI options open the dashboard (the {@code bi} package can't see features). */
    public static void init() {
        BiRecorder.getInstance().setDashboardOpener(BiDashboardScreen::open);
        BiRecorder.getInstance().setDashboardTabOpener(key -> {
            if (BiRecorder.TAB_PATCH_RADAR.equals(key)) {
                BiDashboardScreen.openPatchRadar();
            }
        });
    }

    public static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommands.literal("bi")
                .executes(context -> {
                    BiDashboardScreen.open(false);
                    return 1;
                })
                .then(ClientCommands.literal("patchradar")
                        .executes(context -> {
                            BiDashboardScreen.openPatchRadar();
                            return 1;
                        }))
                .then(ClientCommands.literal("delete")
                        .executes(context -> askDelete())
                        .then(ClientCommands.literal("confirm")
                                .executes(context -> confirmDelete())));
    }

    private static int askDelete() {
        deleteAskedAt = System.currentTimeMillis();
        final String origin = Objects.requireNonNullElse(SkysensConfig.getInstance().biCategory.backendUrl, "");
        ClientUtil.sendPrefixed("§cThis deletes all your BI data on §f" + origin
                + "§c (every profile, all history) and the events waiting in the local upload queue. It can't be "
                + "undone. !profit and local stats are not affected.");
        ClientUtil.sendPrefixed("§7Type §f/skysens bi delete confirm§7 within 30 seconds to delete.");
        return 1;
    }

    private static int confirmDelete() {
        if (System.currentTimeMillis() - deleteAskedAt > CONFIRM_MS) {
            ClientUtil.sendPrefixed("§7Type §f/skysens bi delete§7 first.");
            return 0;
        }
        final BiQueryService queries = BiRecorder.getInstance().queries();
        if (queries == null || deleting) {
            return 0;
        }
        deleteAskedAt = -CONFIRM_MS;
        deleting = true;
        ClientUtil.sendPrefixed("§7Deleting your BI data...");
        queries.deleteMyData().whenComplete((count, error) -> Minecraft.getInstance().execute(() -> {
            deleting = false;
            if (error == null) {
                ClientUtil.sendPrefixed("§aDeleted " + count + " event" + (count == 1 ? "" : "s")
                        + " on the backend and the local upload queue.");
            } else {
                final Throwable cause = error.getCause() != null ? error.getCause() : error;
                ClientUtil.sendPrefixed("§cDeleting failed: " + Objects.requireNonNullElse(cause.getMessage(),
                        cause.getClass().getSimpleName()) + ". Nothing was deleted.");
            }
        }));
        return 1;
    }
}
