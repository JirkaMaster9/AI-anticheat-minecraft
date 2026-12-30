package io.github.jirkamaster9.anticheat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;

/** The /anticheat command. */
public final class Commands {
    private Commands() {
    }

    private static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static void reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal("[AC] " + text), false);
    }

    private static boolean isStaff(CommandSourceStack source) {
        return source.permissions().hasPermission(
            new Permission.HasCommandLevel(PermissionLevel.byId(AntiCheat.config().staffPermissionLevel)));
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("anticheat").requires(Commands::isStaff)
            .then(literal("alerts").executes(context -> {
                boolean on = AntiCheat.toggleAlerts(context.getSource().getPlayerOrException().getUUID());
                reply(context.getSource(), "Alerts are now " + (on ? "on" : "off") + " for you.");
                return 1;
            }))
            .then(literal("status").then(net.minecraft.commands.Commands.argument("player", EntityArgument.player()).executes(context -> {
                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                Map<CheckType, Double> points = PlayerData.of(player).points();
                StringBuilder text = new StringBuilder(player.getScoreboardName());
                text.append(points.isEmpty() ? " has no points." : " has points:");
                points.forEach((type, value) -> text.append(String.format(Locale.ROOT, "%n  %s %.1f", type.id(), value)));
                reply(context.getSource(), text.toString());
                return points.size();
            })))
            .then(literal("clear").then(net.minecraft.commands.Commands.argument("player", EntityArgument.player()).executes(context -> {
                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                PlayerData.of(player).clearPoints();
                reply(context.getSource(), "Cleared " + player.getScoreboardName() + ".");
                return 1;
            })))
            .then(literal("exempt").then(net.minecraft.commands.Commands.argument("player", EntityArgument.player()).executes(context -> {
                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                boolean exempt = AntiCheat.toggleExempt(player.getUUID());
                reply(context.getSource(), player.getScoreboardName() + (exempt ? " is no longer checked." : " is checked again."));
                return 1;
            })))
            .then(literal("debug").executes(context -> {
                try {
                    boolean on = AntiCheat.toggleDebug();
                    reply(context.getSource(), on ? "Debug is on: everyone sees every flag." : "Debug is off: only staff see alerts.");
                    return 1;
                } catch (IOException e) {
                    context.getSource().sendFailure(Component.literal("[AC] " + e.getMessage()));
                    return 0;
                }
            }))
            .then(literal("reload").executes(context -> {
                try {
                    AntiCheat.reload();
                    reply(context.getSource(), "Settings reloaded.");
                    return 1;
                } catch (IOException e) {
                    context.getSource().sendFailure(Component.literal("[AC] " + e.getMessage()));
                    return 0;
                }
            })));
    }
}
