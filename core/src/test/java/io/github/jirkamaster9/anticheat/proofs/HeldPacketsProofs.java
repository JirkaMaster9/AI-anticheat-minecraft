package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.BoolExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.HeldPacketsRule;
import java.util.ArrayDeque;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Held packets theorems.
 *
 * <p>Model of an unmodified client, from {@code Minecraft.runTick}: a frame starts at time F. It first handles waiting
 * packets, answering pings, and then runs every tick that was due at F, but at most 10. Ticks beyond 10 are dropped.
 * After the frame the next due time u is in (F, F + L], where L is one tick length with 0.5 percent clock error.
 * Assumed: the pings handled in one frame are handled within 175 ms. Frames may take any time, so freezes are covered,
 * and the network may delay anything by any amount as long as it keeps the order, which TCP does.
 *
 * <p>Invariant: missing = 0, or missing * L <= P - u + 2L, where P is when the last counted ping was handled.
 */
class HeldPacketsProofs {
    private static final double SHORTEST_TICK = 50 * HeldPacketsRule.CLOCK_RATE;

    private static BoolExpr invariant(Prover p, ArithExpr<RealSort> missing, ArithExpr<RealSort> tick,
        ArithExpr<RealSort> handled, ArithExpr<RealSort> due) {
        return p.or(p.eq(missing, p.of(0)),
            p.le(p.mul(missing, tick), p.add(p.sub(handled, due), p.mul(p.of(2), tick))));
    }

    @Test
    @DisplayName("Held packets: two counted answers were handled at least a tick apart, whatever the connection does")
    void momentsAreApart() {
        try (Prover p = new Prover()) {
            var tick = p.real("tick", 50, 100000);
            var handledA = p.real("handledA");
            var arrivedA = p.real("arrivedA");
            var sentB = p.real("sentB");
            var handledB = p.real("handledB");
            // Nothing arrives before it is sent. No other assumption about the network.
            p.assume(p.le(handledA, arrivedA));
            p.assume(p.le(sentB, handledB));
            p.assume(p.le(HeldPacketsRule.nextMoment(p, arrivedA, tick), sentB));
            p.prove(p.le(p.add(handledA, p.mul(tick, p.of(HeldPacketsRule.CLOCK_RATE))), handledB));
        }
    }

    @Test
    @DisplayName("Held packets: the invariant survives every answered ping")
    void momentKeepsInvariant() {
        try (Prover p = new Prover()) {
            var tick = p.real("tick", SHORTEST_TICK, 100000);
            var missing = p.real("missing", 0, 1000);
            var before = p.real("handledBefore");
            var due = p.real("due");
            var frame = p.real("previousFrame");
            var now = p.real("handledNow");
            p.assume(invariant(p, missing, tick, before, due));
            p.assume(p.le(p.add(before, tick), now));
            p.assume(p.le(due, p.add(frame, tick)));
            p.assume(p.le(frame, now));
            p.prove(invariant(p, HeldPacketsRule.moment(p, missing), tick, now, due));
        }
    }

    @Test
    @DisplayName("Held packets: the invariant survives every tick")
    void tickKeepsInvariant() {
        try (Prover p = new Prover()) {
            var tick = p.real("tick", SHORTEST_TICK, 100000);
            var missing = p.real("missing", 0, 1000);
            // The counter holds whole numbers.
            p.assume(p.or(p.eq(missing, p.of(0)), p.le(p.of(1), missing)));
            var handled = p.real("handled");
            var due = p.real("due");
            var nextDue = p.real("nextDue");
            p.assume(invariant(p, missing, tick, handled, due));
            p.assume(p.le(nextDue, p.add(due, tick)));
            p.prove(invariant(p, HeldPacketsRule.tick(p, missing), tick, handled, nextDue));
        }
    }

    @Test
    @DisplayName("Held packets: after a freeze that drops ticks, nothing is missing")
    void freezeResets() {
        try (Prover p = new Prover()) {
            ArithExpr<RealSort> missing = p.real("missing", 0, HeldPacketsRule.LIMIT);
            for (int i = 0; i < 10; i++) {
                missing = HeldPacketsRule.tick(p, missing);
            }
            p.prove(p.eq(missing, p.of(0)));
        }
    }

    @Test
    @DisplayName("Held packets: no unmodified client reaches the limit, on any connection and after any freeze")
    void limitIsSound() {
        try (Prover p = new Prover()) {
            var tick = p.real("tick", SHORTEST_TICK, 100000);
            // End of the previous frame: all ticks due at its start have run.
            var frame = p.real("previousFrame");
            var handled = p.real("handled");
            var due = p.real("due");
            var missing = p.real("missing", 0, 1000);
            p.assume(invariant(p, missing, tick, handled, due));
            p.assume(p.le(handled, p.add(frame, p.of(HeldPacketsRule.HANDLING_MS))));
            p.assume(p.lt(frame, due));
            // This frame counts n more moments, each a tick after the one before, before it runs its ticks.
            var n = p.real("moments", 1, 1000);
            p.assume(p.le(p.mul(p.sub(n, p.of(1)), tick), p.of(HeldPacketsRule.HANDLING_MS)));
            p.prove(p.lt(p.add(missing, n), p.of(HeldPacketsRule.LIMIT)));
        }
    }

    @Test
    @DisplayName("Held packets: answering pings while holding all ticks back is caught within 2.6 seconds at 100 ms ping")
    void holdIsCaught() {
        try (Prover p = new Prover()) {
            ArithExpr<RealSort> missing = p.real("missing", 0, 1000);
            ArithExpr<RealSort> time = p.of(0);
            for (int i = 0; i < (int) HeldPacketsRule.LIMIT; i++) {
                // The next ping that counts leaves at most a server tick after it may, takes the round trip, and is
                // read at the start of the next server tick.
                var round = p.real("round", 0, 100);
                var wait = p.real("wait", 0, 50);
                var read = p.real("read", 0, 50);
                time = p.add(HeldPacketsRule.nextMoment(p, time, p.of(50)), p.add(round, p.add(wait, read)));
                missing = HeldPacketsRule.moment(p, missing);
            }
            p.prove(p.and(p.le(p.of(HeldPacketsRule.LIMIT), missing), p.le(time, p.of(2600))));
        }
    }

    @Test
    @DisplayName("Held packets: by induction, an unmodified client never reaches the limit of ticks without a position")
    void positionsAreSound() {
        try (Prover p = new Prover()) {
            // Client: the reminder goes up each tick, and at 20 the position is sent and it starts again at 0.
            // Server: a position sets the count to 0, and then the end of every tick, also of that one, adds 1.
            var reminder = p.real("reminder", 0, 1000);
            p.assume(p.lt(reminder, p.of(HeldPacketsRule.POSITION_REMINDER)));
            var count = p.real("count", 0, 1000);
            p.assume(p.le(count, p.add(reminder, p.of(1))));
            var next = p.add(reminder, p.of(1));
            BoolExpr due = p.le(p.of(HeldPacketsRule.POSITION_REMINDER), next);
            // The client may also send earlier, because the player moved.
            BoolExpr sends = p.or(due, p.z3.mkBoolConst("moved"));
            @SuppressWarnings("unchecked")
            var nextReminder = (ArithExpr<RealSort>) p.z3.mkITE(sends, p.of(0), next);
            @SuppressWarnings("unchecked")
            var nextCount = (ArithExpr<RealSort>) p.z3.mkITE(sends, p.of(1), p.add(count, p.of(1)));
            p.prove(p.and(p.lt(nextReminder, p.of(HeldPacketsRule.POSITION_REMINDER)),
                p.le(nextCount, p.add(nextReminder, p.of(1))), p.lt(nextCount, p.of(HeldPacketsRule.POSITION_LIMIT))));
        }
    }

    /** A whole client, connection and server, to test the model and the rule together. Times are in ms. */
    private static double highestMissing(long seed, boolean cheat) {
        Random random = new Random(seed);
        DoubleArith m = DoubleArith.INSTANCE;
        double freeze = random.nextDouble() * 0.02;
        double jitter = random.nextDouble() * 400;
        double base = random.nextDouble() * 300;
        double clientRate = 0.996 + random.nextDouble() * 0.008;
        ArrayDeque<double[]> down = new ArrayDeque<>();
        ArrayDeque<double[]> up = new ArrayDeque<>();
        double lastDown = 0;
        double lastUp = 0;
        double nextFrame = 0;
        double due = 50;
        double lastArrival = 0;
        double missing = 0;
        double highest = 0;
        for (int serverTick = 0; serverTick < 6000; serverTick++) {
            double serverTime = serverTick * 50;
            while (nextFrame <= serverTime) {
                double frame = nextFrame;
                while (!down.isEmpty() && down.peek()[0] <= frame) {
                    lastUp = Math.max(lastUp, frame + base + random.nextDouble() * jitter);
                    up.add(new double[] {lastUp, down.poll()[1]});
                }
                for (int i = 0; due <= frame; i++, due += 50 * clientRate) {
                    if (i < 10 && !cheat) {
                        up.add(new double[] {lastUp = Math.max(lastUp, frame + base), -1});
                    }
                }
                nextFrame += random.nextDouble() < freeze ? random.nextDouble() * 5000 : 2 + random.nextDouble() * 60;
            }
            while (!up.isEmpty() && up.peek()[0] <= serverTime) {
                double sent = up.poll()[1];
                if (sent < 0) {
                    missing = HeldPacketsRule.tick(m, missing);
                } else if (sent >= HeldPacketsRule.nextMoment(m, lastArrival, 50.0)) {
                    lastArrival = serverTime;
                    missing = HeldPacketsRule.moment(m, missing);
                    highest = Math.max(highest, missing);
                }
            }
            lastDown = Math.max(lastDown, serverTime + base + random.nextDouble() * jitter);
            down.add(new double[] {lastDown, serverTime});
        }
        return highest;
    }

    @Test
    @DisplayName("Held packets: 300 simulated bad connections with freezes stay clear, and the same clients holding ticks do not")
    void simulation() {
        for (int seed = 0; seed < 300; seed++) {
            assertFalse(HeldPacketsRule.heldTicks(highestMissing(seed, false)), "seed " + seed);
            assertTrue(HeldPacketsRule.heldTicks(highestMissing(seed, true)), "seed " + seed);
        }
    }
}
