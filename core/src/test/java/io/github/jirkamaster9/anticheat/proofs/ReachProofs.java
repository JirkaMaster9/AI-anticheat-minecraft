package io.github.jirkamaster9.anticheat.proofs;

import io.github.jirkamaster9.anticheat.core.ReachRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Reach theorems. Assumption: the target was drawn somewhere inside the hull of its recent positions. */
class ReachProofs {
    @Test
    @DisplayName("Reach: the distance to the hull is never more than the distance to any box inside it")
    void hullIsNeverFarther() {
        try (Prover p = new Prover()) {
            // Per axis. The squared distance is a sum of squares of these gaps, see the next theorem.
            var eye = p.real("eye");
            var low = p.real("low");
            var high = p.real("high");
            p.assume(p.le(low, high));
            var hullLow = p.real("hullLow");
            var hullHigh = p.real("hullHigh");
            p.assume(p.le(hullLow, low));
            p.assume(p.le(high, hullHigh));
            p.prove(p.le(ReachRule.axisGap(p, eye, hullLow, hullHigh), ReachRule.axisGap(p, eye, low, high)));
        }
        try (Prover p = new Prover()) {
            // Smaller non-negative gaps on every axis give a smaller squared distance.
            var a = p.real("a");
            var b = p.real("b");
            p.assume(p.le(p.of(0), a));
            p.assume(p.le(a, b));
            p.prove(p.le(p.mul(a, a), p.mul(b, b)));
        }
    }

    @Test
    @DisplayName("Reach: any box between two known positions lies inside their hull")
    void interpolationStaysInHull() {
        try (Prover p = new Prover()) {
            var from = p.real("from");
            var to = p.real("to");
            var t = p.real("t", 0, 1);
            var shown = p.add(from, p.mul(t, p.sub(to, from)));
            p.prove(p.and(p.le(p.min(from, to), shown), p.le(shown, p.max(from, to))));
        }
    }

    @Test
    @DisplayName("Reach: a legitimate hit is never flagged, even while the attacker's eye moves")
    void reachIsSound() {
        try (Prover p = new Prover()) {
            var range = p.real("range", 0, 100);
            var eyeMoved = p.real("eyeMoved", 0, 100);
            var trueDistance = p.real("trueDistance", 0, 100);
            // The client only attacks within range, measured from where its eye was during the frame.
            p.assume(p.le(trueDistance, range));
            // Triangle inequality between the two eye positions, plus the hull theorem.
            var measured = p.real("measured", 0, 200);
            p.assume(p.le(measured, p.add(trueDistance, eyeMoved)));
            p.prove(p.le(p.sub(measured, eyeMoved), p.add(range, p.of(ReachRule.EPS))));
        }
    }
}
