package io.github.jirkamaster9.anticheat.proofs;

import static io.github.jirkamaster9.anticheat.core.MotionRules.*;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.MotionRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "No false alarm" and "no escape" theorems for movement.
 *
 * <p>The model side is transcribed from the decompiled 1.21.11 {@code LivingEntity.travelInAir}, {@code travelInWater}
 * and {@code jumpFromGround}. Those transcriptions are assumptions: Z3 cannot check them against Mojang's code.
 */
class MotionProofs {
    @Test
    @DisplayName("Lemma: two horizontal vectors of length at most A and B add up to length at most A + B")
    void triangleInequality() {
        try (Prover p = new Prover()) {
            // Step 1, Cauchy-Schwarz: dot(a, b)^2 <= |a|^2 * |b|^2.
            var ax = p.real("ax");
            var az = p.real("az");
            var bx = p.real("bx");
            var bz = p.real("bz");
            var dot = p.add(p.mul(ax, bx), p.mul(az, bz));
            var a2 = p.add(p.mul(ax, ax), p.mul(az, az));
            var b2 = p.add(p.mul(bx, bx), p.mul(bz, bz));
            p.prove(p.le(p.mul(dot, dot), p.mul(a2, b2)));
        }
        try (Prover p = new Prover()) {
            // Step 2: dot^2 <= (AB)^2 and AB >= 0 give dot <= AB.
            var dot = p.real("dot");
            var ab = p.real("ab");
            p.assume(p.le(p.of(0), ab));
            p.assume(p.le(p.mul(dot, dot), p.mul(ab, ab)));
            p.prove(p.le(dot, ab));
        }
        try (Prover p = new Prover()) {
            // Step 3: |a + b|^2 = |a|^2 + 2 dot + |b|^2 <= (A + B)^2.
            var a2 = p.real("a2");
            var b2 = p.real("b2");
            var dot = p.real("dot");
            var a = p.real("A");
            var b = p.real("B");
            p.assume(p.le(p.of(0), a));
            p.assume(p.le(p.of(0), b));
            p.assume(p.le(a2, p.mul(a, a)));
            p.assume(p.le(b2, p.mul(b, b)));
            p.assume(p.le(dot, p.mul(a, b)));
            var sum = p.add(a, b);
            p.prove(p.le(p.add(p.add(a2, p.mul(p.of(2), dot)), b2), p.mul(sum, sum)));
        }
    }

    @Test
    @DisplayName("Lemma: hitting a wall never makes a horizontal move longer")
    void collisionShortens() {
        try (Prover p = new Prover()) {
            var x = p.real("x");
            var z = p.real("z");
            var kx = p.real("kx", 0, 1);
            var kz = p.real("kz", 0, 1);
            var cx = p.mul(kx, x);
            var cz = p.mul(kz, z);
            p.prove(p.le(p.add(p.mul(cx, cx), p.mul(cz, cz)), p.add(p.mul(x, x), p.mul(z, z))));
        }
    }

    @Test
    @DisplayName("Speed: no unmodified client exceeds the horizontal bound (ground, air, water, knockback, sprint jump)")
    void horizontalIsSound() {
        try (Prover p = new Prover()) {
            // Lengths. The two lemmas above turn the vector physics into these scalar facts.
            var prev = p.real("prev", 0, 1000);
            var friction = p.real("friction", 0, 1);
            var actualFriction = p.real("actualFriction", 0, 1);
            p.assume(p.le(actualFriction, friction));
            var set = p.real("setVelocity", 0, 1000);
            var add = p.real("addVelocity", 0, 1000);
            var accel = p.real("accel", 0, 1000);
            var jump = p.real("jump", 0, 1);
            // Velocity at the start of the tick: last move after drag, or what the server just set. Collisions shorten it.
            var start = p.real("start");
            p.assume(p.le(p.of(0), start));
            p.assume(p.or(p.le(start, p.mul(prev, actualFriction)), p.le(start, set)));
            var added = p.real("added", 0, 1000);
            p.assume(p.le(added, add));
            var input = p.real("input", 0, 1000);
            p.assume(p.le(input, accel));
            var boost = p.real("boost", 0, 1);
            p.assume(p.le(boost, jump));
            var error = p.real("error", 0, MODEL_ERROR);
            var moved = p.real("moved");
            p.assume(p.le(moved, p.add(p.add(p.add(p.add(start, added), input), boost), error)));
            p.prove(p.le(moved, MotionRules.horizontalBound(p, prev, friction, set, add, accel, jump)));
        }
    }

    @Test
    @DisplayName("Speed: any steady ground speed of 0.30 blocks per tick or more is caught (vanilla sprint is 0.28)")
    void steadySpeedHackIsCaught() {
        try (Prover p = new Prover()) {
            var speed = p.real("speed", 0.30, 100);
            var accel = p.of(groundAccel(0.13, 0.6));
            var friction = p.of(0.6 * DRAG_H);
            var bound = MotionRules.horizontalBound(p, speed, friction, p.of(0), p.of(0), accel, p.of(0));
            p.prove(p.lt(bound, speed));
        }
    }

    @Test
    @DisplayName("Speed: any steady airborne speed of 0.35 blocks per tick or more is caught")
    void steadyAirSpeedHackIsCaught() {
        try (Prover p = new Prover()) {
            var speed = p.real("speed", 0.35, 100);
            var bound = MotionRules.horizontalBound(p, speed, p.of(DRAG_H), p.of(0), p.of(0), p.of(AIR_ACCEL_SPRINT), p.of(0));
            p.prove(p.lt(bound, speed));
        }
    }

    /** One vanilla airborne tick: gravity then drag, possibly cut short by a floor or ceiling. */
    private static ArithExpr<RealSort> vanillaAirTick(Prover p, ArithExpr<RealSort> prev, ArithExpr<RealSort> gravity, boolean lost) {
        var velocity = p.real("velocity");
        // The velocity is kept, or it is zeroed by a ceiling (only when rising) or, if lost, by a floor or cobweb.
        var kept = p.eq(velocity, prev);
        var zeroed = p.eq(velocity, p.of(0));
        p.assume(p.or(kept, lost ? zeroed : p.and(zeroed, p.le(p.of(0), prev))));
        var intended = p.mul(p.sub(velocity, gravity), p.of(0.98));
        var error = p.real("error", -MODEL_ERROR, MODEL_ERROR);
        var moved = p.real("moved");
        // No landing this tick: a downward move is completed. An upward move may be cut short by a ceiling.
        p.assume(p.or(p.eq(moved, p.add(intended, error)),
            p.and(p.le(p.of(0), intended), p.le(p.of(0), moved), p.le(moved, p.add(intended, error)))));
        return moved;
    }

    @Test
    @DisplayName("Fly: no unmodified airborne client exceeds the vertical bound")
    void airIsSound() {
        for (boolean lost : new boolean[] {false, true}) {
            try (Prover p = new Prover()) {
                var prev = p.real("prev", -100, 100);
                var smallestGravity = p.real("smallestGravity", 0, 1);
                var gravity = p.real("gravity", 0, 1);
                p.assume(p.le(smallestGravity, gravity));
                var moved = vanillaAirTick(p, prev, gravity, lost);
                p.prove(p.le(moved, MotionRules.airBound(p, prev, smallestGravity, lost)));
            }
        }
    }

    @Test
    @DisplayName("Fly: no unmodified jump exceeds the jump bound")
    void jumpIsSound() {
        try (Prover p = new Prover()) {
            var power = p.real("power", 0, 100);
            var prev = p.real("prev", -100, 100);
            var error = p.real("error", 0, MODEL_ERROR);
            var air = MotionRules.airBound(p, prev, p.of(0.08), true);
            // jumpFromGround uses max(power, current velocity).
            var velocity = p.mul(p.sub(prev, p.of(0.08)), p.of(0.98));
            var moved = p.add(p.max(power, velocity), error);
            p.prove(p.le(moved, MotionRules.jumpBound(p, power, air)));
        }
    }

    @Test
    @DisplayName("Fly: no unmodified swimmer exceeds the water bound")
    void fluidIsSound() {
        try (Prover p = new Prover()) {
            var prev = p.real("prev", -10, 10);
            // Drag 0.8, then jump key, then look steering towards at most 1, then current. Gravity only lowers it.
            var dragged = p.mul(prev, p.of(0.8));
            var jumped = p.add(dragged, p.real("jumpKey", 0, 0.04));
            var steer = p.real("steer", 0, 0.085);
            var look = p.real("look", -1, 1);
            var steered = p.add(jumped, p.mul(p.sub(look, jumped), steer));
            var swum = p.add(steered, p.real("current", 0, 0.014));
            var hop = p.add(p.of(0.3), p.real("hopJumpKey", 0, 0.04 + 0.085 + 0.014));
            var error = p.real("error", 0, MODEL_ERROR);
            var moved = p.real("moved");
            p.assume(p.or(p.le(moved, p.add(swum, error)), p.le(moved, p.add(hop, error))));
            p.prove(p.le(moved, MotionRules.fluidBound(p, prev)));
        }
    }

    @Test
    @DisplayName("Fly: Levitation bound equals the vanilla formula and grows with speed and level")
    void levitationIsMonotone() {
        try (Prover p = new Prover()) {
            var a = p.real("a", -100, 100);
            var b = p.real("b", -100, 100);
            p.assume(p.le(a, b));
            var low = p.real("low", 0, 256);
            var high = p.real("high", 0, 256);
            p.assume(p.le(low, high));
            var vanilla = p.mul(p.add(a, p.mul(p.sub(p.mul(p.of(0.05), low), a), p.of(0.2))), p.of(0.98));
            p.prove(p.le(vanilla, MotionRules.levitate(p, b, high)));
        }
    }

    @Test
    @DisplayName("Fly: hovering or rising in the air is caught on the second tick at the latest")
    void hoverIsCaught() {
        try (Prover p = new Prover()) {
            // Constant vertical speed that is not falling.
            var dy = p.real("dy", 0, 100);
            p.prove(p.lt(MotionRules.airBound(p, dy, p.of(0.08), true), dy));
        }
    }

    @Test
    @DisplayName("Fly: after any jump, passing the check for 14 airborne ticks forces the player to be falling")
    void jumpMustComeDown() {
        try (Prover p = new Prover()) {
            ArithExpr<RealSort> dy = p.real("first", -100, 0.42 + EPS_V);
            for (int i = 0; i < 14; i++) {
                var next = p.real("next");
                p.assume(p.le(next, MotionRules.airBound(p, dy, p.of(0.08), false)));
                dy = next;
            }
            p.prove(p.lt(dy, p.of(0)));
        }
    }

    @Test
    @DisplayName("Sanity: without the error allowance the bound would be too tight, so the proof is not empty")
    void toleranceMatters() {
        try (Prover p = new Prover()) {
            var prev = p.real("prev", -100, 100);
            var moved = vanillaAirTick(p, prev, p.of(0.08), false);
            p.refute(p.le(moved, MotionRules.fall(p, prev, p.of(0.08))));
        }
    }
}
