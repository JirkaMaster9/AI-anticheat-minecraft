package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.AntiCheat;
import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.FightLagRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import java.util.ArrayDeque;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Lag that appears whenever the player starts a fight with another player. See {@link FightLagRule}. */
final class FakeLagCheck extends Check {
    private static final double WINDOW_MS = 2000;
    /** From the start of one window to the start of the next. */
    private static final double SPACING_MS = 3000;
    /** The fight's window starts this long before the first hit arrives. */
    private static final double LEAD_MS = 500;
    private static final double HISTORY_MS = LEAD_MS + FightLagRule.CALM_WINDOWS * SPACING_MS;
    /** Answers get this long to arrive before the fight is judged. */
    private static final double JUDGE_AFTER_MS = 4500;

    private static final class Ping {
        final int id;
        final double sentAt;
        double answeredAt = Double.NaN;

        Ping(int id, double sentAt) {
            this.id = id;
            this.sentAt = sentAt;
        }
    }

    private final BinomialRule rule = HumanLimits.FIGHT_LAG.newRule();
    private final ArrayDeque<Ping> pings = new ArrayDeque<>();
    private final ArrayDeque<Ping> waiting = new ArrayDeque<>();
    private double lastHit = now();
    private double fight = Double.NaN;
    private ServerPlayer body;
    private double lastServerTick = now();
    private boolean serverStalled;

    FakeLagCheck(PlayerData data) {
        super(data);
    }

    private static double now() {
        return System.nanoTime() / 1_000_000.0;
    }

    @Override
    public void onPacket(Packet<?> packet) {
        if (packet instanceof ServerboundPongPacket pong) {
            while (!this.waiting.isEmpty() && this.waiting.peek().id <= pong.getId()) {
                this.waiting.poll().answeredAt = now();
            }
        } else if (packet instanceof ServerboundInteractPacket hit
            && hit.getTarget(this.data.player().level()) instanceof Player) {
            hit.dispatch(new ServerboundInteractPacket.Handler() {
                @Override
                public void onInteraction(InteractionHand hand) {
                }

                @Override
                public void onInteraction(InteractionHand hand, Vec3 location) {
                }

                @Override
                public void onAttack() {
                    FakeLagCheck.this.attacked();
                }
            });
        }
    }

    private void attacked() {
        double now = now();
        boolean first = now - this.lastHit > HISTORY_MS;
        this.lastHit = now;
        if (first && !this.pings.isEmpty() && this.pings.peek().sentAt <= now - HISTORY_MS) {
            this.fight = now;
            this.body = this.data.player();
            this.serverStalled = false;
        }
    }

    @Override
    public void onServerTick(int serverTick) {
        double now = now();
        double tickMs = Math.max(50, this.data.player().level().tickRateManager().millisecondsPerTick());
        // A slow server delays every answer, and fights can slow the server down.
        this.serverStalled |= now - this.lastServerTick > 1.5 * tickMs;
        this.lastServerTick = now;
        if (now - this.fight >= JUDGE_AFTER_MS) {
            this.judge(now);
            this.fight = Double.NaN;
        }
        Ping ping = new Ping(this.data.latency.nextId(), now);
        this.pings.add(ping);
        this.waiting.add(ping);
        while (this.pings.peek().sentAt < now - HISTORY_MS - JUDGE_AFTER_MS - WINDOW_MS) {
            this.pings.poll();
        }
    }

    private void judge(double now) {
        // Dying and changing worlds freeze the game for a moment.
        if (this.serverStalled || this.data.player() != this.body || !this.body.isAlive()) {
            return;
        }
        Double[] calm = new Double[FightLagRule.CALM_WINDOWS];
        for (int i = 0; i < calm.length; i++) {
            calm[i] = this.delay(this.fight - LEAD_MS - (i + 1) * SPACING_MS, now);
        }
        double excess = FightLagRule.excess(DoubleArith.INSTANCE, this.delay(this.fight - LEAD_MS, now), calm);
        AntiCheat.LOGGER.debug("{}: delay at the start of a fight is {} ms above the worst calm window",
            this.body.getScoreboardName(), Math.round(excess));
        if (this.rule.record(FightLagRule.standsOut(excess))) {
            this.flag(CheckType.FAKE_LAG, 5, "at least " + this.rule.threshold() + " of " + HumanLimits.FIGHT_LAG.window
                + " fights began with a jump in delay");
        }
    }

    /** Average delay of the pings sent in a window. A ping without an answer counts with its delay so far. */
    private double delay(double from, double now) {
        double sum = 0;
        int count = 0;
        for (Ping ping : this.pings) {
            if (ping.sentAt >= from && ping.sentAt < from + WINDOW_MS) {
                sum += (Double.isNaN(ping.answeredAt) ? now : ping.answeredAt) - ping.sentAt;
                count++;
            }
        }
        // An empty calm window can only come from a stalled server. It must not make the fight stand out.
        return count == 0 ? Double.POSITIVE_INFINITY : sum / count;
    }
}
