package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.ReactionRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reaction theorems.
 *
 * <p>Model: client ticks fall due one tick length apart and run at the next frame, at most FRAME_MS late. The person
 * sees the event at most EARLY_MS before the client answers the ping that follows it. Between that answer and the
 * action the server counts {@code ticks} tick ends. Assumed, not proved: the client draws at least 20 frames per
 * second, and a person who did not foresee the event needs REACTION_MS. Someone who foresaw it can be faster, which is
 * why the checks count many swaps and allow for a share of fast ones.
 */
class ReactionProofs {
    /** Real time from seeing the event to the action. */
    private static ArithExpr<RealSort> elapsed(Prover p, ArithExpr<RealSort> ticks, ArithExpr<RealSort> tick) {
        // The last tick before the ping answer was due at `due` and ran no earlier than that.
        var due = p.real("due");
        var answer = p.real("answer");
        p.assume(p.le(due, answer));
        // The first tick after the action was due ticks + 1 tick lengths later and ran at most one frame late.
        var action = p.real("action");
        p.assume(p.le(answer, action));
        p.assume(p.le(action, p.add(p.add(due, p.mul(p.add(ticks, p.of(1)), tick)), p.of(ReactionRule.FRAME_MS))));
        var seen = p.real("seen");
        p.assume(p.le(p.sub(answer, p.of(ReactionRule.EARLY_MS)), seen));
        p.assume(p.le(seen, answer));
        return p.sub(action, seen);
    }

    @Test
    @DisplayName("Reaction: a person who needs 220 ms is never counted as fast, at any tick rate and delay")
    void personIsNeverFast() {
        try (Prover p = new Prover()) {
            var ticks = p.real("ticks", 0, 100000);
            var tick = p.real("tick", 1, 10000);
            var elapsed = elapsed(p, ticks, tick);
            p.assume(p.le(p.of(ReactionRule.REACTION_MS), elapsed));
            p.prove(p.le(p.of(ReactionRule.REACTION_MS), ReactionRule.longest(p, ticks, tick)));
        }
    }

    @Test
    @DisplayName("Reaction: the longest time is exact, so no smaller limit would be safe")
    void limitIsTight() {
        try (Prover p = new Prover()) {
            var ticks = p.real("ticks", 0, 100);
            var tick = p.of(50);
            var elapsed = elapsed(p, ticks, tick);
            p.refute(p.le(elapsed, p.sub(ReactionRule.longest(p, ticks, tick), p.of(0.001))));
        }
    }

    @Test
    @DisplayName("Reaction: at 20 ticks per second, a swap in the same or the next client tick is always fast")
    void machineIsAlwaysFast() {
        assertTrue(ReactionRule.fast(0, 50));
        assertTrue(ReactionRule.fast(1, 50));
        assertFalse(ReactionRule.fast(2, 50));
        // A slowed-down server gives people more time per tick.
        assertFalse(ReactionRule.fast(1, 100));
    }
}
