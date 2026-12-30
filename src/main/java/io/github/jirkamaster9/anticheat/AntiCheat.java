package io.github.jirkamaster9.anticheat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.UserBanListEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entry point, settings, alerts and punishments. */
public final class AntiCheat implements ModInitializer {
    public static final String ID = "aianticheat";
    public static final Logger LOGGER = LoggerFactory.getLogger(ID);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<UUID> MUTED = new HashSet<>();
    private static final Set<UUID> EXEMPT = new HashSet<>();
    private static Config config = new Config();

    @Override
    public void onInitialize() {
        try {
            reload();
        } catch (IOException e) {
            LOGGER.error("Could not read the settings, using the defaults", e);
        }
    }

    public static Config config() {
        return config;
    }

    private static Path settingsFile() {
        return FabricLoader.getInstance().getConfigDir().resolve(ID + ".json");
    }

    public static void reload() throws IOException {
        config = Config.load(settingsFile());
    }

    public static boolean toggleDebug() throws IOException {
        config.debug = !config.debug;
        config.save(settingsFile());
        return config.debug;
    }

    public static boolean toggleAlerts(UUID reader) {
        if (MUTED.remove(reader)) {
            return true;
        }
        MUTED.add(reader);
        return false;
    }

    public static boolean toggleExempt(UUID player) {
        if (EXEMPT.remove(player)) {
            return false;
        }
        EXEMPT.add(player);
        return true;
    }

    public static boolean hasLevel(ServerPlayer player, int level) {
        return player.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.byId(level)));
    }

    public static boolean isSkipped(ServerPlayer player) {
        int bypass = config.bypassPermissionLevel;
        return EXEMPT.contains(player.getUUID())
            || bypass > 0 && hasLevel(player, bypass)
            // Floodgate gives Bedrock players ids whose first half is zero.
            || config.skipBedrockPlayers && player.getUUID().getMostSignificantBits() == 0;
    }

    /** Tells staff, the console and the log file. */
    static void alert(ServerPlayer player, CheckType type, double points, String detail) {
        String kind = type.part == CheckType.Part.HUMAN_INPUT ? "human input" : "modified client";
        String line = String.format(Locale.ROOT, "%s %s (%s) %.1f points: %s",
            player.getScoreboardName(), type.description, type.id(), points, detail);
        LOGGER.warn("[{}] {}", kind, line);
        writeLog(kind, line);
        Component message = Component.literal("[AC] ").withStyle(ChatFormatting.RED)
            .append(Component.literal(player.getScoreboardName() + " ").withStyle(ChatFormatting.YELLOW))
            .append(Component.literal(type.description).withStyle(ChatFormatting.WHITE))
            .append(Component.literal(String.format(Locale.ROOT, " (%s, %.1f points: %s)", type.id(), points, detail))
                .withStyle(ChatFormatting.GRAY));
        for (ServerPlayer reader : player.level().getServer().getPlayerList().getPlayers()) {
            if (hasLevel(reader, config.staffPermissionLevel) && !MUTED.contains(reader.getUUID())) {
                reader.sendSystemMessage(message);
            }
        }
    }

    /** Debug mode: every flag at once, with everything known about the moment. The log gets the longest version. */
    static void debug(ServerPlayer player, CheckType type, double weight, double points, String detail, String state) {
        MinecraftServer server = player.level().getServer();
        String line = String.format(Locale.ROOT, "%s %s +%.2f = %.2f points: %s", player.getScoreboardName(), type.id(), weight, points, detail);
        String surroundings = String.format(Locale.ROOT, "ping %d ms, server %.1f ms per tick, %s",
            player.connection.latency(), server.getAverageTickTimeNanos() / 1e6, state);
        LOGGER.warn("[debug] {} | {}", line, surroundings);
        writeLog("debug", line + " | " + surroundings);
        Component message = Component.literal("[AC debug] ").withStyle(ChatFormatting.LIGHT_PURPLE)
            .append(Component.literal(line).withStyle(ChatFormatting.WHITE))
            .append(Component.literal("\n  " + surroundings).withStyle(ChatFormatting.GRAY));
        server.getPlayerList().getPlayers().forEach(reader -> reader.sendSystemMessage(message));
    }

    static void punish(ServerPlayer player, CheckType type) {
        Config.Action action = config.actionFor(type);
        if (action == Config.Action.ALERT) {
            return;
        }
        String template = action == Config.Action.BAN ? config.banMessage : config.kickMessage;
        String reason = template.replace("%check%", type.id());
        String done = player.getScoreboardName() + (action == Config.Action.BAN ? " was banned" : " was kicked") + " for " + type.id();
        LOGGER.warn(done);
        writeLog("punishment", done);
        if (action == Config.Action.BAN) {
            player.level().getServer().getPlayerList().getBans()
                .add(new UserBanListEntry(player.nameAndId(), null, ID, null, reason));
        }
        player.connection.disconnect(Component.literal(reason));
    }

    private static void writeLog(String kind, String line) {
        Path file = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("anticheat.log");
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, List.of(TIME.format(LocalDateTime.now()) + " [" + kind + "] " + line),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.warn("Could not write to the anti-cheat log: {}", e.toString());
        }
    }
}
