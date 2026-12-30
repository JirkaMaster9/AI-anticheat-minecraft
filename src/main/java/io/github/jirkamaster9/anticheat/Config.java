package io.github.jirkamaster9.anticheat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Settings, stored as JSON in the server's own config folder. */
public final class Config {
    /** What happens when a player reaches {@code punishAt}. */
    public enum Action {
        ALERT, KICK, BAN
    }

    /** Settings for one check. An empty action means the general one. */
    public static final class CheckSettings {
        public boolean enabled = true;
        public Action action;
        public double alertAt = 3;
        public double punishAt = 30;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();

    /** The general action. ALERT only tells staff and never touches the player. */
    public Action action = Action.ALERT;
    /** For testing: show every single flag to everyone at once, with the measured values and the limit. */
    public boolean debug = false;
    /** Also undo impossible moves and ignore impossible hits. */
    public boolean blockCheats = false;
    /** How many points a player loses per minute of clean play. */
    public double forgivePerMinute = 3;
    /** Staff with this permission level (1 to 4) see alerts and may use /anticheat. */
    public int staffPermissionLevel = 2;
    /** Players with this permission level are never checked. 0 turns this off. */
    public int bypassPermissionLevel = 0;
    /** Skip Bedrock players that join through Floodgate, because their game has different physics. */
    public boolean skipBedrockPlayers = true;
    /** Send stone in place of ores that no open block touches, so X-ray shows nothing. */
    public boolean hideOres = true;
    /** Messages per second from one connection before PACKET_FLOOD. */
    public int packetsPerSecond = 2000;
    /** Clicks per second, averaged over five seconds, before CLICK_RATE. */
    public int clicksPerSecond = 25;
    public String kickMessage = "Kicked by anti-cheat: %check%";
    public String banMessage = "Banned by anti-cheat: %check%";
    public Map<String, CheckSettings> checks = new TreeMap<>();

    public CheckSettings of(CheckType type) {
        return this.checks.computeIfAbsent(type.id(), id -> new CheckSettings());
    }

    public Action actionFor(CheckType type) {
        Action own = this.of(type).action;
        return own == null ? this.action : own;
    }

    /** Reads the file, fills in anything missing and writes it back. A broken file is reported and left alone. */
    public static Config load(Path file) throws IOException {
        Config config = new Config();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                Config read = GSON.fromJson(reader, Config.class);
                if (read != null) {
                    config = read;
                }
            } catch (JsonParseException e) {
                throw new IOException("The settings file is not valid JSON: " + e.getMessage(), e);
            }
        }
        config.repair();
        config.save(file);
        return config;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (Writer writer = Files.newBufferedWriter(file)) {
            GSON.toJson(this, writer);
        }
    }

    private void repair() {
        if (this.action == null) {
            this.action = Action.ALERT;
        }
        if (this.checks == null) {
            this.checks = new TreeMap<>();
        }
        this.checks.values().removeIf(java.util.Objects::isNull);
        this.staffPermissionLevel = Math.clamp(this.staffPermissionLevel, 1, 4);
        this.bypassPermissionLevel = Math.clamp(this.bypassPermissionLevel, 0, 4);
        this.packetsPerSecond = Math.max(this.packetsPerSecond, 500);
        this.clicksPerSecond = Math.max(this.clicksPerSecond, 1);
        for (CheckType type : CheckType.values()) {
            this.of(type);
        }
    }
}
