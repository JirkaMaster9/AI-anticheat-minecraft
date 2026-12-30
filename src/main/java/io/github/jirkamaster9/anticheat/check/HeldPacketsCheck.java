package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.HeldPacketsRule;
import java.util.ArrayDeque;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Blink: the client answers pings or finishes ticks, but keeps its movement to itself. See {@link HeldPacketsRule}. */
final class HeldPacketsCheck extends Check {
    private static final DoubleArith M = DoubleArith.INSTANCE;

    private record Ping(int id, double sentAt) {
    }

    private final ArrayDeque<Ping> pings = new ArrayDeque<>();
    private double tickMs = 50;
    private int tickRateKnownAt;
    private double lastMoment = Double.NEGATIVE_INFINITY;
    private double missing;

    private ServerPlayer body;
    private Level level;
    private int walkingSince;
    private boolean answersTeleport;
    /** Finished ticks since the last position, or -1 while the client need not send any. */
    private int withoutPosition = -1;

    HeldPacketsCheck(PlayerData data) {
        super(data);
    }

    private static double now() {
        return Latency.clock.getAsLong() / 1_000_000.0;
    }

    @Override
    public void onServerTick(int serverTick) {
        // Taken before the ping leaves, so the client certainly handles it later than this.
        this.pings.add(new Ping(this.data.latency.nextId(), now()));

        ServerPlayer player = this.data.player();
        double rate = Math.max(50, player.level().tickRateManager().millisecondsPerTick());
        if (rate != this.tickMs) {
            this.tickMs = rate;
            this.tickRateKnownAt = this.data.latency.nextId();
        }
        // Riders, spectators inside another player and the dead do not report a position.
        boolean walking = player.isAlive() && player.getCamera() == player && !player.isPassenger();
        if (!walking || player != this.body || player.level() != this.level) {
            this.body = player;
            this.level = player.level();
            this.walkingSince = this.data.latency.nextId();
            this.withoutPosition = -1;
        }
    }

    @Override
    public void onPacket(Packet<?> packet) {
        switch (packet) {
            case ServerboundPongPacket pong -> this.answered(pong.getId());
            case ServerboundAcceptTeleportationPacket accepted -> this.answersTeleport = true;
            case ServerboundMovePlayerPacket move -> {
                // The answer to a teleport comes even while the client loads a world and does not move yet.
                if (!this.answersTeleport && move.hasPosition() && this.data.latency.confirmedId() >= this.walkingSince) {
                    this.withoutPosition = 0;
                }
                this.answersTeleport = false;
            }
            default -> {
            }
        }
    }

    private void answered(int id) {
        while (!this.pings.isEmpty() && this.pings.peek().id < id) {
            this.pings.poll();
        }
        if (this.pings.isEmpty() || this.pings.peek().id != id) {
            return;
        }
        double sentAt = this.pings.poll().sentAt;
        if (this.data.clientTick == 0 || id < this.tickRateKnownAt) {
            this.missing = 0;
            this.lastMoment = now();
            return;
        }
        if (sentAt < HeldPacketsRule.nextMoment(M, this.lastMoment, this.tickMs)) {
            return;
        }
        this.lastMoment = now();
        this.missing = HeldPacketsRule.moment(M, this.missing);
        if (HeldPacketsRule.heldTicks(this.missing)) {
            this.missing = 0;
            this.flag(CheckType.HELD_PACKETS, 2, "answered pings but held back its ticks");
        }
    }

    @Override
    public void onClientTickEnd() {
        this.missing = HeldPacketsRule.tick(M, this.missing);
        this.answersTeleport = false;
        if (this.withoutPosition >= 0 && HeldPacketsRule.heldPositions(++this.withoutPosition)) {
            this.withoutPosition = 0;
            this.flag(CheckType.HELD_PACKETS, 2, "sent no position for " + HeldPacketsRule.POSITION_LIMIT + " ticks");
        }
    }
}
