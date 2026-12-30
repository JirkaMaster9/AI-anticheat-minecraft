package io.github.jirkamaster9.anticheat.test;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;

/** Plays one situation at a time and collects the points that it caused. */
final class Harness {
    interface Step {
        void run(Minecraft client, LocalPlayer player, int tick);
    }

    interface Script {
        void run();
    }

    final ClientGameTestContext context;
    final TestDedicatedServerContext server;
    private final List<String> report = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final String only = System.getProperty("anticheat.only", "");

    private int count;

    Harness(ClientGameTestContext context, TestDedicatedServerContext server) {
        this.context = context;
        this.server = server;
    }

    void command(String... commands) {
        for (String command : commands) {
            this.server.runCommand(command);
        }
    }

    void server(java.util.function.Consumer<ServerPlayer> action) {
        this.server.runOnServer(s -> action.accept(s.getPlayerList().getPlayers().getFirst()));
    }

    void client(Step step) {
        this.context.runOnClient(client -> step.run(client, client.player, 0));
    }

    void hold(java.util.function.Function<Options, KeyMapping> key) {
        this.context.getInput().holdKey(key);
    }

    void release(java.util.function.Function<Options, KeyMapping> key) {
        this.context.getInput().releaseKey(key);
    }

    /** Runs a step before each of the next client ticks. */
    void ticks(int count, Step step) {
        for (int i = 0; i < count; i++) {
            int tick = i;
            this.context.runOnClient(client -> step.run(client, client.player, tick));
            this.context.waitTick();
        }
    }

    void ticks(int count) {
        this.context.waitTicks(count);
    }

    private void reset() {
        this.context.runOnClient(client -> {
            if (client.screen != null) {
                client.player.closeContainer();
            }
            KeyMapping.releaseAll();
        });
        for (java.util.function.Function<Options, KeyMapping> key : List.<java.util.function.Function<Options, KeyMapping>>of(
            o -> o.keyUp, o -> o.keyDown, o -> o.keyLeft, o -> o.keyRight, o -> o.keyJump, o -> o.keyShift, o -> o.keySprint,
            o -> o.keyAttack, o -> o.keyUse)) {
            this.context.getInput().releaseKey(key);
        }
        this.command("ride @p dismount", "kill @e[type=!player]", "kill @e[type=item]", "gamemode survival @p", "effect clear @p", "clear @p",
            "fill -30 -60 -30 30 -54 30 air", "fill -30 -53 -30 30 -47 30 air", "fill -30 -46 -30 30 -40 30 air",
            "fill -30 -64 -30 30 -64 30 bedrock", "fill -30 -63 -30 30 -62 30 dirt", "fill -30 -61 -30 30 -61 30 grass_block",
            "effect give @p instant_health 1 10 true", "effect give @p saturation 1 10 true", "tp @p 0.5 -60 0.5 0 0");
        this.ticks(45);
        this.server(player -> PlayerData.of(player).clearPoints());
    }

    private Map<CheckType, Double> play(Script script) {
        this.reset();
        script.run();
        this.ticks(25);
        Map<CheckType, Double> result = new EnumMap<>(CheckType.class);
        this.server(player -> result.putAll(PlayerData.of(player).points()));
        return result;
    }

    /** Situations can be split over several games that run side by side. */
    private boolean skip(String name) {
        if (this.count++ % Integer.getInteger("anticheat.shards", 1) != Integer.getInteger("anticheat.shard", 0)) {
            return true;
        }
        return !this.only.isEmpty() && java.util.Arrays.stream(this.only.split(",")).noneMatch(name::contains);
    }

    /** Normal play. Any point at all is a failure. */
    void legit(String name, Script script) {
        if (this.skip(name)) {
            return;
        }
        Map<CheckType, Double> points = this.play(script);
        this.note(points.isEmpty(), "legit", name, points);
    }

    /** A cheat. The expected check must reach the alert level. */
    void cheat(String name, CheckType expected, Script script) {
        if (this.skip(name)) {
            return;
        }
        Map<CheckType, Double> points = this.play(script);
        this.note(points.getOrDefault(expected, 0.0) >= 3, "cheat", name + " -> " + expected.id(), points);
    }

    private void note(boolean ok, String kind, String name, Map<CheckType, Double> points) {
        String line = (ok ? "PASS " : "FAIL ") + kind + " " + name + " " + points;
        this.report.add(line);
        System.out.println("[PLAY] " + line);
        if (!ok) {
            this.failures.add(line);
        }
    }

    void finish() {
        System.out.println("[PLAY] " + (this.report.size() - this.failures.size()) + " of " + this.report.size() + " passed");
        if (!this.failures.isEmpty()) {
            throw new AssertionError(this.failures.size() + " situations failed:\n" + String.join("\n", this.failures));
        }
    }
}
