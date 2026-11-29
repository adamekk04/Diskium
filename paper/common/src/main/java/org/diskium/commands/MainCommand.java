package org.diskium.commands;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.diskium.utils.Flags;

import java.io.File;
import java.util.Map;

public class MainCommand {

    /**
      * Builds the entire diskium command tree.
      *
      * @param dir Plugin's directory.
      * @return Command's node ready to register.
      */
    public static LiteralCommandNode<CommandSourceStack> register(File dir) {
        return Commands.literal("diskium")
                .requires(commandSourceStack -> commandSourceStack.getSender().hasPermission("diskium"))
                .then(ConfigCommand.entry(dir))
                .then(LogsCommand.entry())
                .then(PluginsCommand.entry())
                .then(WorldCommand.entry())
                .then(TaskCommand.entry())
                .then(BackupCommand.entry())
                .then(DeleteCommand.entry())
                .build();
    }

    static Map<String, Object> parseFlags(Flags flags, String input) throws CommandSyntaxException {
        try {
            return flags.parse(input);
        } catch (IllegalArgumentException e) {
            throw commandError(e.getMessage());
        }
    }

    static CommandSyntaxException commandError(String message) {
        return new SimpleCommandExceptionType(new LiteralMessage(message)).create();
    }
}
