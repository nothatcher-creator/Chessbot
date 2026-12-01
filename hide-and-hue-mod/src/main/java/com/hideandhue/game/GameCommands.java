package com.hideandhue.game;

import com.hideandhue.HideAndHue;
import com.hideandhue.paint.DummyManager;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.item.ItemStack;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class GameCommands {
    private static final int DEFAULT_PAINT = 90;
    private static final int DEFAULT_SEEK = 180;

    private GameCommands() {}

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                literal("hideandhue")
                        .then(literal("figure").executes(GameCommands::toggleFigure))
                        .then(literal("start").requires(s -> s.hasPermissionLevel(2))
                                .executes(c -> start(c, DEFAULT_PAINT, DEFAULT_SEEK))
                                .then(argument("paintSeconds", IntegerArgumentType.integer(10, 600))
                                        .executes(c -> start(c, IntegerArgumentType.getInteger(c, "paintSeconds"), DEFAULT_SEEK))
                                        .then(argument("seekSeconds", IntegerArgumentType.integer(20, 1800))
                                                .executes(c -> start(c, IntegerArgumentType.getInteger(c, "paintSeconds"),
                                                        IntegerArgumentType.getInteger(c, "seekSeconds"))))))
                        .then(literal("stop").requires(s -> s.hasPermissionLevel(2)).executes(c -> {
                            HideGame.stop(c.getSource().getServer());
                            return 1;
                        }))
                        .then(literal("seekers").requires(s -> s.hasPermissionLevel(2))
                                .then(argument("players", EntityArgumentType.players()).executes(c -> {
                                    var players = EntityArgumentType.getPlayers(c, "players");
                                    HideGame.chooseSeekers(players);
                                    c.getSource().sendFeedback(() -> Text.translatable("game.hideandhue.seekers_set", players.size()), true);
                                    return players.size();
                                })))));
    }

    private static int start(CommandContext<ServerCommandSource> c, int paint, int seek) {
        Text error = HideGame.start(c.getSource().getServer(), paint, seek);
        if (error != null) {
            c.getSource().sendError(error);
            return 0;
        }
        return 1;
    }

    /** Practice mode: turn yourself into a paintable figure (or back) outside a round. */
    private static int toggleFigure(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity player = c.getSource().getPlayerOrThrow();
        if (HideGame.phase() != HideGame.Phase.IDLE) {
            c.getSource().sendError(Text.translatable("game.hideandhue.error.running"));
            return 0;
        }
        boolean on = !DummyManager.isActive(player);
        DummyManager.setActive(player, on);
        if (on && !player.getInventory().contains(new ItemStack(HideAndHue.PAINT_BRUSH))) {
            player.getInventory().offerOrDrop(new ItemStack(HideAndHue.PAINT_BRUSH));
        }
        c.getSource().sendFeedback(() -> Text.translatable(on ? "game.hideandhue.figure_on" : "game.hideandhue.figure_off"), false);
        return 1;
    }
}
