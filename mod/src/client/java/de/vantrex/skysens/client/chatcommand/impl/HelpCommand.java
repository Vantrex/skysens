package de.vantrex.skysens.client.chatcommand.impl;

import de.vantrex.skysens.client.chatcommand.ChatCommand;
import de.vantrex.skysens.client.chatcommand.ChatCommandContext;
import de.vantrex.skysens.client.chatcommand.ChatCommandRegistry;
import de.vantrex.skysens.client.chatcommand.ChatCommandService;
import de.vantrex.skysens.client.config.SkysensConfig;
import de.vantrex.skysens.client.util.ChatLimits;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** {@code !help} lists all enabled commands, {@code !help <command>} explains one. */
public class HelpCommand implements ChatCommand {

    private final ChatCommandRegistry registry;

    public HelpCommand(@NotNull ChatCommandRegistry registry) {
        this.registry = registry;
    }

    @Override
    public @NotNull String name() {
        return "help";
    }

    @Override
    public @NotNull List<String> aliases() {
        return List.of("h", "commands");
    }

    @Override
    public @NotNull String description() {
        return "Lists the commands or explains one";
    }

    @Override
    public @NotNull String usage() {
        return "[command]";
    }

    @Override
    public boolean isEnabled() {
        return SkysensConfig.getInstance().chatCommandsCategory.commands.help;
    }

    /** Other mods' !help lists their own commands, not SkySens' ones, so this always answers. */
    @Override
    public boolean defersToOtherMods() {
        return false;
    }

    @Override
    public void execute(@NotNull ChatCommandContext context) {
        if (context.hasArgs()) {
            String label = context.arg(0);
            if (label.startsWith(ChatCommandService.PREFIX)) {
                label = label.substring(ChatCommandService.PREFIX.length());
            }
            final String finalLabel = label;
            this.registry.find(label)
                    .filter(command -> isAvailable(command, context))
                    .ifPresentOrElse(
                            command -> context.reply(describe(command)),
                            () -> context.reply("Unknown command: " + finalLabel));
            return;
        }
        final List<String> commands = this.registry.getCommands().stream()
                .filter(command -> isAvailable(command, context))
                .map(command -> ChatCommandService.PREFIX + command.name())
                .toList();
        final String head = "Commands: ";
        final String tail = " (" + ChatCommandService.PREFIX + "help <command> for details)";
        // commands that don't fit are left out whole
        final String fitting = ChatLimits.joinFitting(commands, ", ", context.maxReplyLength() - head.length() - tail.length());
        context.reply(head + fitting + tail);
    }

    private static boolean isAvailable(ChatCommand command, ChatCommandContext context) {
        return command.isEnabled() && command.channels().contains(context.channel());
    }

    private static String describe(ChatCommand command) {
        final String usage = command.usage().isEmpty() ? "" : " " + command.usage();
        return "Usage: " + ChatCommandService.PREFIX + command.name() + usage + " - " + command.description();
    }

}
