package org.diskium.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.diskium.management.ConfigManagement;
import org.diskium.utils.DateUtils;

public class ConfigCommand {

    /**
     * Builds the config command with its subcommands.
     *
     * @param dir Plugin's folder.
     * @return Builder ready to attach to the parent command.
     */
    public static LiteralArgumentBuilder<CommandSourceStack> entry(File dir) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("config")
                .requires(commandSourceStack -> commandSourceStack.getSender().hasPermission("diskium.config"));

        for (LiteralArgumentBuilder<CommandSourceStack> command : configs(dir)) {
            root.then(command);
        }

        return root;
    }

    /**
     * Builds all subcommands of config command.
     *
     * @param dir Plugin's folder.
     * @return Builders ready to attach to the config command.
     */
    private static List<LiteralArgumentBuilder<CommandSourceStack>> configs(File dir) {
        List<LiteralArgumentBuilder<CommandSourceStack>> list = new ArrayList<>();
        Map<String, Object> configs = ConfigManagement.getConfig(dir);

        for (Map.Entry<String, Object> config : configs.entrySet()) {
            String key = config.getKey();

            list.add(
                    Commands.literal(key)
                    .executes(context -> {
                                Object value = ConfigManagement.getSingleConfig(key);

                                context.getSource()
                                        .getSender()
                                        .sendMessage(
                                                Component.text(key, NamedTextColor.DARK_GREEN)
                                                        .append(Component.text(" = ", NamedTextColor.WHITE))
                                                        .append(Component.text(value.toString(), NamedTextColor.GREEN)));

                                return Command.SINGLE_SUCCESS;
                            })
                            .then(valueArg(key)
                                    .executes(context -> valueExecPart(key, getArgument(context, key), context)))
            );
        }

        return list;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> valueArg(String key) {
        if (key.equalsIgnoreCase("date-format")) {
            return Commands.argument("value", StringArgumentType.word());
        }

        return Commands.argument("value", BoolArgumentType.bool());
    }

    private static int valueExecPart(String key, Object value, CommandContext<CommandSourceStack> context) {
        boolean isDate = key.equalsIgnoreCase("date-format");

        if (!isDate || DateUtils.isValidString(value.toString())) {
            if (ConfigManagement.setSingleConfig(key, value)) {
                context.getSource()
                        .getSender()
                        .sendMessage(
                                Component.text("Set configuration ")
                                        .append(Component.text(key, NamedTextColor.DARK_GREEN))
                                        .append(Component.text(" to "))
                                        .append(Component.text(value.toString(), NamedTextColor.GREEN)));
            } else {
                context.getSource()
                        .getSender()
                        .sendMessage("Cannot set config, because something went wrong." + NamedTextColor.RED);
            }
        } else {
            context.getSource()
                    .getSender()
                    .sendMessage(Component.text("Invalid date!", NamedTextColor.RED));
        }

        return Command.SINGLE_SUCCESS;
    }

    private static Object getArgument(CommandContext<CommandSourceStack> context, String key) {
        if (key.equalsIgnoreCase("date-format")) {
            return StringArgumentType.getString(context, "value");
        }

        return BoolArgumentType.getBool(context, "value");
    }
}
