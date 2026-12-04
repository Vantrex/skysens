package de.vantrex.skysens.client.core.command;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short aliases ({@code /sens}, {@code /bi}) that are only usable while the connected server's own command tree has
 * no command of that name. The server command wins: the alias node's {@code requires} fails, so Fabric neither
 * executes it (the command goes to the server) nor offers it for tab completion.
 *
 * <p>The tree is read by {@code ServerCommandTreeMixin} right after the server's command packet is applied and
 * <em>before</em> Fabric merges the client commands into it, so SkySens' own nodes are never mistaken for the
 * server's. The set is replaced on every command packet and cleared on disconnect.
 */
public final class CommandAliases {

    public static final String SENS = "sens";
    public static final String BI = "bi";

    private static final Set<String> SERVER_TAKEN = ConcurrentHashMap.newKeySet();

    private CommandAliases() {
    }

    /** Whether the alias may be used: false while the server has its own command of that name. */
    public static boolean isAvailable(String alias) {
        return !SERVER_TAKEN.contains(alias);
    }

    /** Called with the server's command tree before client commands are merged into it. */
    public static void onServerTree(RootCommandNode<?> root) {
        SERVER_TAKEN.clear();
        for (final String alias : new String[]{SENS, BI}) {
            final CommandNode<?> child = root.getChild(alias);
            if (child != null) {
                SERVER_TAKEN.add(alias);
            }
        }
    }

    public static void reset() {
        SERVER_TAKEN.clear();
    }
}
