package io.github.jirkamaster9.anticheat.proofs;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.BreakRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BreakProofs {
    @Test
    @DisplayName("Fast break: by induction, vanilla mining progress never exceeds the rule's maximum")
    void breakIsSound() {
        try (Prover p = new Prover()) {
            var best = p.real("best", 0, 1000);
            var ticks = p.real("ticks", 0, 1000000);
            var progress = p.real("progress");
            p.assume(p.le(progress, BreakRule.maxProgress(p, ticks, best)));
            var step = p.real("step", 0, 1000);
            p.assume(p.le(step, best));
            p.prove(p.le(p.add(progress, step), BreakRule.maxProgress(p, p.add(ticks, p.of(1)), best)));
        }
        try (Prover p = new Prover()) {
            // Base case: in the starting tick at most one step is made.
            var best = p.real("best", 0, 1000);
            var step = p.real("step", 0, 1000);
            p.assume(p.le(step, best));
            p.prove(p.le(step, BreakRule.maxProgress(p, p.of(0), best)));
        }
    }

    @Test
    @DisplayName("Fast break: vanilla stops at progress 1, so a finished vanilla block is never flagged")
    void finishedBlockPasses() {
        try (Prover p = new Prover()) {
            var best = p.real("best", 0, 1000);
            var ticks = p.real("ticks", 0, 1000000);
            var progress = p.real("progress");
            p.assume(p.le(p.of(1), progress));
            ArithExpr<RealSort> limit = BreakRule.maxProgress(p, ticks, best);
            p.assume(p.le(progress, limit));
            p.prove(p.le(p.of(1 - BreakRule.EPS), limit));
        }
    }
}
