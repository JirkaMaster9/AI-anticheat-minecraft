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
 * packets, answering pings, and then runs the ticks that were due at F, at least one if any was due. After the frame the
 * next due time is in (F, F + L], where L is one tick length. Assumed: the pings handled in one frame are handled within
 * 250 ms, and the clocks of client and server differ by at most 0.5 percent. Frames may take any time, so freezes are
 * covered, and the network may delay anything by any amount as long as it keeps the order, which TCP does.
 */
class HeldPacketsProofs {
    @Test
    @DisplayName("Held packets: two counted answers come from different frames, a tick or more apart, whatever the connection does")
    void momentsAreInDifferentFrames() {
        try (Prover p = new Prover()) {
            var tick = p.real("tick", 50, 100000);
            var rate = p.of(HeldPacketsRule.CLOCK_RATE);
            var handling = p.mul(p.of(HeldPacketsRule.HANDLING_MS), rate);
            var frameA = p.real("frameA");
            var handledA = p.real("handledA");
            var arrivedA = p.real("arrivedA");
            var sentB = p.real("sentB");
            var handledB = p.real("handledB");
            var frameB = p.real("frameB");
            // Nothing arrives before it is sent. No other assumption about the network.
            p.assume(p.and(p.le(frameA, handledA), p.le(handledA, arrivedA)));
            p.assume(p.and(p.le(sentB, handledB), p.le(handledB, p.add(frameB, handling))));
            p.assume(p.le(HeldPacketsRule.nextMoment(p, arrivedA, tick), sentB));
            p.prove(p.le(p.add(frameA, p.mul(tick, rate)), frameB));
        }
    }

    @Test
    @DisplayName("Held packets: by induction, no unmodified client reaches the limit, on any connection and after any freeze")
    void limitIsSound() {
        try (Prover p = new Prover()) {
            // Induction hypothesis: after the frame of a counted answer, at most one tick is missing.
            var tick = p.real("tick", 50, 100000);
            var frameA = p.real("frameA");
            var due = p.real("due");
            p.assume(p.and(p.lt(frameA, due), p.le(due, p.add(frameA, tick))));
            var missing = p.real("missing", 0, 1);
            var frameB = p.real("frameB");
            // The theorem above.
            p.assume(p.le(p.add(frameA, tick), frameB));
            // So a tick was due by the next counted answer's frame. It ran in an earlier frame or at the end of this one.
            BoolExpr ran = p.le(due, frameB);
            var tickFirst = HeldPacketsRule.moment(p, HeldPacketsRule.tick(p, missing));
            var answerFirst = HeldPacketsRule.moment(p, missing);
            var limit = p.of(HeldPacketsRule.LIMIT);
            p.prove(p.and(ran, p.lt(tickFirst, limit), p.lt(answerFirst, limit),
                p.le(tickFirst, p.of(1)), p.le(HeldPacketsRule.tick(p, answerFirst), p.of(1))));
        }
    }

    @Test
    @DisplayName("Held packets: more ticks never raise the count, so the case with the fewest ticks is the worst")
    void ticksOnlyLower() {
        try (Prover p = new Prover()) {
            var low = p.real("low", 0, 1000);
            var high = p.real("high", 0, 1000);
            p.assume(p.le(low, high));
            p.prove(p.and(p.le(HeldPacketsRule.tick(p, high), high),
                p.le(HeldPacketsRule.tick(p, low), HeldPacketsRule.tick(p, high)),
                p.le(HeldPacketsRule.moment(p, low), HeldPacketsRule.moment(p, high))));
        }
    }

    @Test
    @DisplayName("Held packets: answering pings while holding all ticks back is caught within 1.6 seconds at 100 ms ping")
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
            p.prove(p.and(p.le(p.of(HeldPacketsRule.LIMIT), missing), p.le(time, p.of(1600))));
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
        double slowness = random.nextDouble() * 80;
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
                // Handling takes time, and packets that arrive meanwhile are handled in the same frame.
                double handled = frame;
                while (!down.isEmpty() && down.peek()[0] <= handled && handled <= frame + HeldPacketsRule.HANDLING_MS) {
                    lastUp = Math.max(lastUp, handled + base + random.nextDouble() * jitter);
                    up.add(new double[] {lastUp, down.poll()[1]});
                    handled += random.nextDouble() * slowness;
                }
                for (int i = 0; due <= frame; i++, due += 50 * clientRate) {
                    if (i < 10 && !cheat) {
                        up.add(new double[] {lastUp = Math.max(lastUp, handled + base), -1});
                    }
                }
                nextFrame = handled + (random.nextDouble() < freeze ? random.nextDouble() * 5000 : 2 + random.nextDouble() * 60);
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
