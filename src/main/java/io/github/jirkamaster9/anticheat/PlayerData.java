package io.github.jirkamaster9.anticheat;

import io.github.jirkamaster9.anticheat.check.BlockChecks;
import io.github.jirkamaster9.anticheat.check.Check;
import io.github.jirkamaster9.anticheat.check.Checks;
import io.github.jirkamaster9.anticheat.check.CombatChecks;
import io.github.jirkamaster9.anticheat.check.HumanChecks;
import io.github.jirkamaster9.anticheat.check.Latency;
import io.github.jirkamaster9.anticheat.check.MotionChecks;
import io.github.jirkamaster9.anticheat.check.PacketChecks;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;

/** Everything the anti-cheat remembers about one connection. Used on the server thread only. */
public final class PlayerData {
    /** Implemented on the packet listener by a mixin. */
    public interface Holder {
        PlayerData anticheat$data();
    }

    public final ServerGamePacketListenerImpl listener;
    public final Latency latency = new Latency(this);
    public final MotionChecks motion = new MotionChecks(this);
    public final CombatChecks combat = new CombatChecks(this);
    public final BlockChecks blocks = new BlockChecks(this);
    public final PacketChecks packets = new PacketChecks(this);
    public final HumanChecks human = new HumanChecks(this);
    private final List<Check> checks = Checks.create(this);

    /** Client ticks seen so far. */
    public int clientTick;
    /** View direction in the newest and the previous client tick. */
    public float yaw;
    public float pitch;
    public float lastYaw;
    public float lastPitch;

    private final double[] points = new double[CheckType.values().length];
    private final double[] alerted = new double[CheckType.values().length];
    private boolean skipped;

    public PlayerData(ServerGamePacketListenerImpl listener) {
        this.listener = listener;
    }

    public static PlayerData of(ServerPlayer player) {
        return ((Holder) player.connection).anticheat$data();
    }

    public ServerPlayer player() {
        return this.listener.player;
    }

    public boolean skipped() {
        return this.skipped;
    }

    /** Runs at the end of every server tick. */
    public void serverTick(int serverTick) {
        this.skipped = AntiCheat.isSkipped(this.player());
        double forgiven = AntiCheat.config().forgivePerMinute / 1200;
        for (int i = 0; i < this.points.length; i++) {
            this.points[i] = Math.max(0, this.points[i] - forgiven);
            this.alerted[i] = Math.min(this.alerted[i], this.points[i]);
        }
        this.checks.forEach(check -> check.onServerTick(serverTick));
        this.motion.serverTick();
        this.latency.serverTick(serverTick);
    }

    /** Runs for every packet, on the server thread, before the game acts on it. */
    public void packet(Packet<?> packet) {
        this.checks.forEach(check -> check.onPacket(packet));
    }

    /** Runs for every packet that the server thread sends to the client. */
    public void sent(Packet<?> packet) {
        this.checks.forEach(check -> check.onSend(packet));
    }

    /** Asks every check, so each one sees the packet even when an earlier one stops it. */
    public boolean blocked(Packet<?> packet) {
        boolean blocked = false;
        for (Check check : this.checks) {
            blocked |= check.blocks(packet);
        }
        return blocked;
    }

    /** Runs when the client says that one of its ticks ended. */
    public void clientTickEnd() {
        this.motion.tickEnd();
        this.blocks.tickEnd();
        this.combat.tickEnd();
        this.packets.tickEnd();
        this.checks.forEach(Check::onClientTickEnd);
        this.latency.clientTickEnd();
        this.clientTick++;
        this.lastYaw = this.yaw;
        this.lastPitch = this.pitch;
    }

    public void look(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    /**
     * Adds points for a check.
     *
     * @return true when the action should be blocked
     */
    public boolean flag(CheckType type, double weight, String detail) {
        Config config = AntiCheat.config();
        Config.CheckSettings settings = config.of(type);
        if (this.skipped || !settings.enabled || !this.listener.isAcceptingMessages()) {
            return false;
        }
        int i = type.ordinal();
        this.points[i] += weight;
        double now = this.points[i];
        if (config.debug) {
            AntiCheat.debug(this.player(), type, weight, now, detail, this.describe());
        }
        // One alert on the way in, then one per ten points, so staff chat stays readable. Debug mode already said it.
        if (!config.debug && now >= settings.alertAt && (this.alerted[i] == 0 || now >= this.alerted[i] + 10)) {
            this.alerted[i] = now;
            AntiCheat.alert(this.player(), type, now, detail);
        }
        if (now >= settings.punishAt && config.actionFor(type) != Config.Action.ALERT) {
            this.points[i] = 0;
            this.alerted[i] = 0;
            AntiCheat.punish(this.player(), type);
            return true;
        }
        return config.blockCheats && type.part == CheckType.Part.MODIFIED_CLIENT;
    }

    /** The player's situation, for debug mode. */
    private String describe() {
        ServerPlayer player = this.player();
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
            "client tick %d, pings waiting %d, server at %.2f %.2f %.2f in %s, look %.1f/%.1f, holds %s, %s",
            this.clientTick, this.latency.unanswered(), player.getX(), player.getY(), player.getZ(),
            player.level().dimension().identifier(), this.yaw, this.pitch, player.getMainHandItem(), this.motion.describe()));
        player.getActiveEffects().forEach(effect -> text.append(", ").append(effect));
        if (player.getVehicle() != null) {
            text.append(", rides ").append(player.getVehicle().getType().toShortString());
        }
        return text.toString();
    }

    public Map<CheckType, Double> points() {
        Map<CheckType, Double> result = new EnumMap<>(CheckType.class);
        for (CheckType type : CheckType.values()) {
            if (this.points[type.ordinal()] > 0) {
                result.put(type, this.points[type.ordinal()]);
            }
        }
        return result;
    }

    public void clearPoints() {
        Arrays.fill(this.points, 0);
        Arrays.fill(this.alerted, 0);
    }

    /** The view direction part of the way from the previous tick's to the newest. */
    public Vec3 lookAt(float part) {
        float turn = net.minecraft.util.Mth.wrapDegrees(this.yaw - this.lastYaw);
        return Vec3.directionFromRotation(this.lastPitch + (this.pitch - this.lastPitch) * part, this.lastYaw + turn * part);
    }
}
