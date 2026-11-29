package org.diskium.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.BlockPositionResolver;
import io.papermc.paper.math.BlockPosition;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.diskium.management.WorldManagement;
import org.diskium.objects.DependingFlagObj;
import org.diskium.objects.FlagObj;
import org.diskium.utils.Flags;

public class WorldCommand {

    /**
      * Builds the world command with its subcommands.
      *
      * @return Builder ready to attach to the parent command.
      */
    public static LiteralArgumentBuilder<CommandSourceStack> entry() {
        return Commands.literal("world")
                .requires(commandSourceStack -> commandSourceStack.getSender().hasPermission("diskium.world"))
                .then(Commands.literal("getBlock").then(getBlock(true)).then(getBlock(false)))
                .then(
                        Commands.literal("info")
                                .executes(
                                        context -> {
                                            List<World> worlds = Bukkit.getWorlds();
                                            for (World world : worlds) {
                                                context.getSource().getSender().sendMessage(WorldManagement.info(world));
                                                if (worlds.getLast() != world) {
                                                    context.getSource().getSender().sendMessage("-----");
                                                }
                                            }

                                            return Command.SINGLE_SUCCESS;
                                        })
                                .then(
                                        Commands.argument("world", ArgumentTypes.world())
                                                .executes(
                                                        context -> {
                                                            World world = context.getArgument("world", World.class);

                                                            context
                                                                    .getSource()
                                                                    .getSender()
                                                                    .sendMessage(WorldManagement.info(world));

                                                            return Command.SINGLE_SUCCESS;
                                                        })))
                .then(Commands.literal("delete").then(delete(true)).then(delete(false)));
    }

    /**
      * Builds the getBlock subcommand.
      *
      * @param singleWorld Whether the subcommand should include a choice between different worlds or
      *     fetch the block from them all.
      * @return Builder ready to attach to the parent command.
      */
    private static ArgumentBuilder<CommandSourceStack, ?> getBlock(boolean singleWorld) {
        if (singleWorld) {
            return Commands.argument("world", ArgumentTypes.world()).then(getBlockSeparator(true));
        }

        return Commands.literal("all").then(getBlockSeparator(false));
    }

    /**
      * Builds the coordinates argument with block lookup execution and optional flags.
      *
      * @param singleWorld Whether the subcommand should include a choice between different worlds or
      *     fetch the block from them all.
      * @return Coordinates argument builder ready to attach to the parent command.
      */
    private static RequiredArgumentBuilder<CommandSourceStack, ?> getBlockSeparator(
            boolean singleWorld) {
        return Commands.argument("coords", ArgumentTypes.blockPosition())
                .executes(
                        context -> {
                            BlockPosition blockPosition =
                                    context
                                            .getArgument("coords", BlockPositionResolver.class)
                                            .resolve(context.getSource());

                            if (singleWorld) {
                                Location location =
                                        blockPosition.toLocation(context.getArgument("world", World.class));
                                WorldManagement.getBlock(location, true)
                                        .thenAccept(context.getSource().getSender()::sendMessage);
                            } else {
                                for (World world : Bukkit.getWorlds()) {
                                    Location location = blockPosition.toLocation(world);
                                    WorldManagement.getBlock(location, true)
                                            .thenAccept(context.getSource().getSender()::sendMessage);
                                }
                            }

                            return Command.SINGLE_SUCCESS;
                        })
                .then(
                        Commands.argument("flags", StringArgumentType.greedyString())
                                .suggests(
                                        (context, builder) -> {
                                            Flags flags = new Flags(new FlagObj<Boolean>("naturally", true, false));
                                            String typed = builder.getRemaining();
                                            String[] suggestions = flags.suggest(typed);

                                            int flagStart = typed.lastIndexOf("--");
                                            int equals = typed.lastIndexOf('=');
                                            int lastSpace = typed.lastIndexOf(' ');

                                            int offset = equals > flagStart ? equals + 1 : Math.max(0, flagStart);
                                            if (offset < lastSpace) {
                                                offset = lastSpace + 1;
                                            }
                                            SuggestionsBuilder completion =
                                                    builder.createOffset(builder.getStart() + offset);

                                            for (String suggestion : suggestions) {
                                                completion.suggest(suggestion);
                                            }

                                            return completion.buildFuture();
                                        })
                                .executes(
                                        context -> {
                                            Flags flags = new Flags(new FlagObj<>("naturally", true, false));
                                            Map<String, Object> values =
                                                    MainCommand.parseFlags(flags, StringArgumentType.getString(context, "flags"));
                                            boolean naturally = (boolean) values.getOrDefault("naturally", false);

                                            BlockPosition blockPosition =
                                                    context
                                                            .getArgument("coords", BlockPositionResolver.class)
                                                            .resolve(context.getSource());

                                            if (singleWorld) {
                                                Location location =
                                                        blockPosition.toLocation(context.getArgument("world", World.class));
                                                WorldManagement.getBlock(location, !naturally)
                                                        .thenAccept(context.getSource().getSender()::sendMessage);
                                                if (naturally) {
                                                    context
                                                            .getSource()
                                                            .getSender()
                                                            .sendMessage(Component.text(
                                                                            "Generating new world, it may take a while!", NamedTextColor.GOLD));
                                                }
                                            } else {
                                                if (naturally) {
                                                    context
                                                            .getSource()
                                                            .getSender()
                                                            .sendMessage(Component.text(
                                                                            "Generating new worlds, it may take a while!", NamedTextColor.GOLD));
                                                }
                                                for (World world : Bukkit.getWorlds()) {
                                                    Location location = blockPosition.toLocation(world);
                                                    WorldManagement.getBlock(location, !naturally)
                                                            .thenAccept(context.getSource().getSender()::sendMessage);
                                                }
                                            }

                                            return Command.SINGLE_SUCCESS;
                                        }));
    }

    /**
      * Builds the delete subcommand.
      *
      * @param singleWorld Whether the subcommand should include a choice between different world or
      *     delete them all.
      * @return Builder ready to attach to the parent command.
      */
    public static ArgumentBuilder<CommandSourceStack, ?> delete(boolean singleWorld) {
        if (singleWorld) {
            return Commands.argument("world", ArgumentTypes.world()).then(deleteSeparator(true));
        }

        return Commands.literal("all").then(deleteSeparator(false));
    }

    /**
      * Builds the delete arguments and flags.
      *
      * @param singleWorld Whether the subcommand should include a choice between different world or
      *     delete them all.
      * @return Argument builder with flags ready to attach to the parent command.
      */
    private static RequiredArgumentBuilder<CommandSourceStack, ?> deleteSeparator(
            boolean singleWorld) {
        return Commands.argument("flags", StringArgumentType.greedyString())
                .suggests(
                        (context, builder) -> {
                            Flags flags =
                                    new Flags(
                                            new FlagObj<>("checker", "radius", "border", "whole_world", "chunk", "region"),
                                            new FlagObj<>("checkForBuilds", true, false),
                                            new DependingFlagObj<Integer>("radius", "checker", new String[] {"radius"}),
                                            new DependingFlagObj<Integer>(
                                                    "x", "checker", new String[] {"chunk", "region"}),
                                            new DependingFlagObj<Integer>(
                                                    "z", "checker", new String[] {"chunk", "region"}),
                                            new DependingFlagObj<>("in", "checker", new String[] {"radius"}, true, false));
                            String typed = builder.getRemaining();
                            String[] suggestions = flags.suggest(typed);

                            int flagStart = typed.lastIndexOf("--");
                            int equals = typed.lastIndexOf('=');
                            int lastSpace = typed.lastIndexOf(' ');

                            int offset = equals > flagStart ? equals + 1 : Math.max(0, flagStart);
                            if (offset < lastSpace) {
                                offset = lastSpace + 1;
                            }
                            SuggestionsBuilder completion = builder.createOffset(builder.getStart() + offset);

                            for (String suggestion : suggestions) {
                                completion.suggest(suggestion);
                            }

                            return completion.buildFuture();
                        })
                .executes(
                        context -> {
                            Flags flags =
                                    new Flags(
                                            new FlagObj<>("checker", "radius", "border", "whole_world", "chunk", "region"),
                                            new FlagObj<>("checkForBuilds", true, false),
                                            new DependingFlagObj<Integer>("radius", "checker", new String[] {"radius"}),
                                            new DependingFlagObj<Integer>(
                                                    "x", "checker", new String[] {"chunk", "region"}),
                                            new DependingFlagObj<Integer>(
                                                    "z", "checker", new String[] {"chunk", "region"}),
                                            new DependingFlagObj<>("in", "checker", new String[] {"radius"}, true, false));
                            Map<String, Object> values =
                                    MainCommand.parseFlags(flags, StringArgumentType.getString(context, "flags"));
                            requireFlags(values, "checker", "checkForBuilds");
                            String checker = ((String) values.get("checker")).toLowerCase(Locale.ROOT);
                            switch (checker) {
                                case "chunk", "region" -> requireFlags(values, "x", "z");
                                case "radius" -> requireFlags(values, "radius", "in");
                                case "border", "whole_world" -> {}
                                default -> throw MainCommand.commandError("Unknown --checker value: " + checker);
                            }

                            if (singleWorld) {
                                World world = context.getArgument("world", World.class);
                                deleteLogic(world, checker, values);
                            } else {
                                for (World world : Bukkit.getWorlds()) {
                                    deleteLogic(world, checker, values);
                                }
                            }

                            return Command.SINGLE_SUCCESS;
                        });
    }

    private static void requireFlags(Map<String, Object> values, String... names)
            throws CommandSyntaxException {
        for (String name : names) {
            if (!values.containsKey(name)) {
                throw MainCommand.commandError("Missing required flag --" + name);
            }
        }
    }

    private static void deleteLogic(World world, String checker, Map<String, Object> values) {
        boolean checkForBuilds = (boolean) values.get("checkForBuilds");
        switch (checker) {
            case "border" -> WorldManagement.del(
                    world,
                    true,
                    (int) world.getWorldBorder().getSize() / 2,
                    checkForBuilds,
                    world.getWorldBorder().getCenter());
            case "whole_world" -> WorldManagement.del(world, checkForBuilds);
            case "radius" -> WorldManagement.del(
                    world,
                    (boolean) values.get("in"),
                    (int) values.get("radius"),
                    checkForBuilds,
                    new Location(world, 0, 0, 0));
            case "chunk", "region" -> WorldManagement.delSector(
                    (int) values.get("x"),
                    (int) values.get("z"),
                    checker.equals("chunk"),
                    checkForBuilds,
                    world);
        }
    }
}
