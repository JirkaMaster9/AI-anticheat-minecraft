package io.github.jirkamaster9.anticheat.proofs;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.ScaffoldRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scaffold theorems.
 *
 * <p>Model, transcribed from the decompiled 1.21.11 client ({@code Minecraft.tick}, {@code Entity.pick} and
 * {@code LocalPlayer.sendPosition}): the clicked point is eye + s * direction with s >= 0. The eye is known up to
 * MODEL_ERROR per axis. Assumed: the player rides nothing, no piston moves them, and the eye height is known.
 */
class ScaffoldProofs {
    private static final double E = ScaffoldRule.MODEL_ERROR;

    private static ArithExpr<RealSort> square(Prover p, ArithExpr<RealSort> a) {
        return p.mul(a, a);
    }

    @Test
    @DisplayName("Scaffold: a point the client is looking at is never flagged, whatever the direction and distance")
    void sightIsSound() {
        // Step 1: the distance s along the ray cancels out, so only the eye error is left.
        try (Prover p = new Prover()) {
            var s = p.real("s");
            var dx = p.real("dx");
            var dy = p.real("dy");
            var dz = p.real("dz");
            var ex = p.real("ex");
            var ey = p.real("ey");
            var ez = p.real("ez");
            p.prove(p.eq(
                ScaffoldRule.missSquared(p, p.add(p.mul(s, dx), ex), p.add(p.mul(s, dy), ey), p.add(p.mul(s, dz), ez), dx, dy, dz),
                ScaffoldRule.missSquared(p, ex, ey, ez, dx, dy, dz)));
        }
        // Step 2: one component of the cross product is at most twice the error.
        try (Prover p = new Prover()) {
            var a = p.real("a", -E, E);
            var b = p.real("b", -E, E);
            var u = p.real("u", -1, 1);
            var v = p.real("v", -1, 1);
            var c = p.sub(p.mul(a, u), p.mul(b, v));
            p.prove(p.and(p.le(p.of(-2 * E), c), p.le(c, p.of(2 * E))));
        }
        // Step 3: three such components stay below the limit.
        try (Prover p = new Prover()) {
            var a = p.real("a", -2 * E, 2 * E);
            var b = p.real("b", -2 * E, 2 * E);
            var c = p.real("c", -2 * E, 2 * E);
            p.prove(p.le(p.add(p.add(square(p, a), square(p, b)), square(p, c)), p.of(ScaffoldRule.EPS * ScaffoldRule.EPS)));
        }
        // Step 4: the point is not behind the eye. s * |d|^2 is replaced by any number that is not negative.
        try (Prover p = new Prover()) {
            var along = p.real("along", 0, 1000);
            var ahead = p.add(along, ScaffoldRule.ahead(p, p.real("ex", -E, E), p.real("ey", -E, E), p.real("ez", -E, E),
                p.real("dx", -1, 1), p.real("dy", -1, 1), p.real("dz", -1, 1)));
            p.prove(p.le(p.of(-ScaffoldRule.EPS), ahead));
        }
    }

    @Test
    @DisplayName("Scaffold: a point 0.04 blocks or more off the line of sight is always flagged")
    void offSightIsCaught() {
        // Step 1, Lagrange's identity: |w x d|^2 + (w . d)^2 = |w|^2 |d|^2.
        try (Prover p = new Prover()) {
            var wx = p.real("wx");
            var wy = p.real("wy");
            var wz = p.real("wz");
            var dx = p.real("dx");
            var dy = p.real("dy");
            var dz = p.real("dz");
            var w2 = p.add(p.add(square(p, wx), square(p, wy)), square(p, wz));
            var d2 = p.add(p.add(square(p, dx), square(p, dy)), square(p, dz));
            var ahead = ScaffoldRule.ahead(p, wx, wy, wz, dx, dy, dz);
            p.prove(p.eq(p.add(ScaffoldRule.missSquared(p, wx, wy, wz, dx, dy, dz), square(p, ahead)), p.mul(w2, d2)));
        }
        // Step 2: with w = a * d + n and n at right angles to d, that is |n|^2 |d|^2. The game's sine table keeps
        // |d|^2 within 0.001 of 1.
        try (Prover p = new Prover()) {
            var n2 = p.real("n2", 0.04 * 0.04, 10000);
            var d2 = p.real("d2", 0.999, 1.001);
            p.prove(p.lt(p.of(ScaffoldRule.EPS * ScaffoldRule.EPS), p.mul(n2, d2)));
        }
    }

    @Test
    @DisplayName("Scaffold: nobody can bridge forward while looking forward once the eye is 0.07 blocks past the edge")
    void forwardBridgingIsCaught() {
        try (Prover p = new Prover()) {
            // The bridge grows along x. The clicked face lies behind the eye: w = a * d + n has x <= -0.07, and d has x >= 0.
            var a = p.real("a", -1000, 1000);
            var dx = p.real("dx", 0, 1);
            var nx = p.real("nx");
            var n2 = p.real("n2", 0, 10000);
            p.assume(p.le(square(p, nx), n2));
            var d2 = p.real("d2", 0.999, 1.001);
            p.assume(p.le(p.add(p.mul(a, dx), nx), p.of(-0.07)));
            // By the identity above, missSquared = |n|^2 |d|^2 and ahead = a |d|^2. One of the two limits is broken.
            p.prove(p.or(p.lt(p.of(ScaffoldRule.EPS * ScaffoldRule.EPS), p.mul(n2, d2)),
                p.lt(p.mul(a, d2), p.of(-ScaffoldRule.EPS))));
        }
    }
}
