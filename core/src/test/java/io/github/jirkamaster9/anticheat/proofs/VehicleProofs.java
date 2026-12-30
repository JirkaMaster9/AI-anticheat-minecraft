package io.github.jirkamaster9.anticheat.proofs;

import static io.github.jirkamaster9.anticheat.core.MotionRules.DRAG_H;
import static io.github.jirkamaster9.anticheat.core.MotionRules.MODEL_ERROR;
import static io.github.jirkamaster9.anticheat.core.MotionRules.groundAccel;
import static io.github.jirkamaster9.anticheat.core.VehicleRule.*;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.MotionRules;
import io.github.jirkamaster9.anticheat.core.VehicleRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "No false alarm" and "no escape" theorems for steered vehicles.
 *
 * <p>The model side is transcribed from the decompiled 1.21.11 {@code AbstractBoat.floatBoat} and {@code controlBoat},
 * {@code LivingEntity.travelInAir} and {@code travelFlying}, and the {@code getRiddenInput}, {@code getRiddenSpeed}
 * and {@code executeRidersJump} methods of the horses, camel, happy ghast and nautilus. It is also assumed that other
 * entities never push a ridden vehicle ({@code Entity.push} skips it), and that hitting a block only shortens a move.
 * Z3 cannot check these transcriptions against Mojang's code. Sideways movement of horses, pigs and striders is the
 * player's formula with other numbers, so {@code MotionProofs} covers its shape and only the numbers appear here.
 */
class VehicleProofs {
    /** Longest move that a client may make when it carries over at most prev * carry. */
    private static ArithExpr<RealSort> bound(Prover p, ArithExpr<RealSort> prev, double carry, double accel) {
        return MotionRules.horizontalBound(p, prev, p.of(carry), p.of(0), p.of(0), p.of(accel), p.of(0));
    }

    @Test
    @DisplayName("Lemma: two vectors in space of length at most A and B add up to length at most A + B")
    void triangleInequalityInSpace() {
        try (Prover p = new Prover()) {
            // Lagrange's identity: |a|^2 |b|^2 - dot^2 is a sum of three squares, so dot^2 <= |a|^2 |b|^2.
            var a = new ArithExpr[] {p.real("ax"), p.real("ay"), p.real("az")};
            var b = new ArithExpr[] {p.real("bx"), p.real("by"), p.real("bz")};
            var gap = p.sub(p.mul(dot(p, a, a), dot(p, b, b)), p.mul(dot(p, a, b), dot(p, a, b)));
            var c = new ArithExpr[] {minor(p, a, b, 1, 2), minor(p, a, b, 2, 0), minor(p, a, b, 0, 1)};
            p.prove(p.eq(gap, dot(p, c, c)));
        }
        // From here on steps 2 and 3 of MotionProofs.triangleInequality apply unchanged, as they only use lengths.
    }

    @SuppressWarnings("unchecked")
    private static ArithExpr<RealSort> dot(Prover p, ArithExpr[] a, ArithExpr[] b) {
        return p.add(p.add(p.mul(a[0], b[0]), p.mul(a[1], b[1])), p.mul(a[2], b[2]));
    }

    @SuppressWarnings("unchecked")
    private static ArithExpr<RealSort> minor(Prover p, ArithExpr[] a, ArithExpr[] b, int i, int j) {
        return p.sub(p.mul(a[i], b[j]), p.mul(a[j], b[i]));
    }

    @Test
    @DisplayName("Speed: no unmodified boat, ghast, nautilus or dashing camel exceeds the bound")
    void travelIsSound() {
        try (Prover p = new Prover()) {
            // Lengths, by the triangle lemmas. Drag comes before the input for boats and after the move for others.
            // Either way the move is last tick's move times one drag factor, plus this tick's input.
            var prev = p.real("prev", 0, 1000);
            var carry = p.real("carry", 0, 1);
            var drag = p.real("drag", 0, 1);
            p.assume(p.le(drag, carry));
            var set = p.real("set", 0, 1000);
            var start = p.real("start", 0, 1000);
            p.assume(p.or(p.le(start, p.mul(prev, drag)), p.le(start, set)));
            var accel = p.real("accel", 0, 10);
            var input = p.real("input", 0, 10);
            p.assume(p.le(input, accel));
            var dash = p.real("dash", 0, 100);
            var dashed = p.real("dashed", 0, 100);
            p.assume(p.le(dashed, dash));
            var error = p.real("error", 0, MODEL_ERROR);
            var moved = p.real("moved");
            p.assume(p.le(moved, p.add(p.add(p.add(start, input), dashed), error)));
            p.prove(p.le(moved, MotionRules.horizontalBound(p, prev, carry, set, p.of(0), accel, dash)));
        }
    }

    @Test
    @DisplayName("Speed: the paddles push a boat by at most 0.04")
    void paddleIsSound() {
        for (int keys = 0; keys < 16; keys++) {
            boolean left = (keys & 1) != 0;
            boolean right = (keys & 2) != 0;
            boolean up = (keys & 4) != 0;
            boolean down = (keys & 8) != 0;
            double push = (left != right && !up && !down ? 0.005 : 0) + (up ? 0.04 : 0) - (down ? 0.005 : 0);
            if (Math.abs(push) > PADDLE) {
                throw new AssertionError("keys " + keys + " push by " + push);
            }
        }
    }

    @Test
    @DisplayName("Speed: any steady speed above these is caught (vanilla tops in brackets), in blocks per tick")
    void steadySpeedIsCaught() {
        steady(0.60, BOAT_DRAG, PADDLE + CURRENT); // Boat in water (0.40 still, 0.54 with the current).
        steady(0.46, BOAT_DRAG, PADDLE);           // Boat in the air (0.40).
        steady(0.12, 0.6, PADDLE);                 // Boat on stone, sand or grass (0.10).
        steady(2.30, 0.98, PADDLE);                // Boat on ice (2.00).
        steady(4.20, 0.989, PADDLE);               // Boat on blue ice (3.64).
        steady(0.76, 0.6 * DRAG_H, groundAccel(0.3375, 0.6)); // The fastest natural horse (0.74).
        steady(0.43, 0.6 * DRAG_H, groundAccel(0.19, 0.6));   // A sprinting camel (0.42).
        steady(0.39, FLY_DRAG, VehicleRule.ghastAccel(DoubleArith.INSTANCE, 0.05)); // A happy ghast (0.33).
        steady(0.38, NAUTILUS_DRAG, 0.0325);       // A nautilus in water between dashes (0.33).
    }

    private static void steady(double from, double carry, double accel) {
        try (Prover p = new Prover()) {
            var speed = p.real("speed", from, 1000);
            p.prove(p.lt(bound(p, speed, carry, accel), speed));
        }
    }

    @Test
    @DisplayName("Speed: a happy ghast's input never exceeds the acceleration in the rule")
    void ghastInputIsSound() {
        try (Prover p = new Prover()) {
            // Input (strafe, -sin pitch + jump, cos pitch) with strafe <= 1 and jump 0 or 0.5.
            var strafe = p.real("strafe", -1, 1);
            var cos = p.real("cos", 0, 1);
            var sin = p.real("sin", -1, 1);
            p.assume(p.eq(p.add(p.mul(cos, cos), p.mul(sin, sin)), p.of(1)));
            var jump = p.real("jump", 0, 0.5);
            var up = p.add(sin, jump);
            var length2 = p.add(p.add(p.mul(strafe, strafe), p.mul(up, up)), p.mul(cos, cos));
            p.prove(p.le(length2, p.of(GHAST_INPUT * GHAST_INPUT)));
        }
        try (Prover p = new Prover()) {
            // moveRelative shortens an input longer than 1 to 1, then multiplies it by the flying speed.
            var speed = p.real("speed", 0, 100);
            var length = p.real("length", 0, GHAST_INPUT);
            var scaled = p.min(p.mul(length, p.mul(speed, p.of(3.9F))), p.of(1));
            p.prove(p.le(p.mul(scaled, p.mul(speed, p.of(5.0 / 3))), VehicleRule.ghastAccel(p, speed)));
        }
    }

    /** The boat's velocity before this tick: kept, or zeroed by a floor (lost), or by a ceiling when rising. */
    private static ArithExpr<RealSort> boatVelocity(Prover p, ArithExpr<RealSort> prev, boolean lost) {
        var velocity = p.real("velocity");
        var zeroed = p.eq(velocity, p.of(0));
        p.assume(p.or(p.eq(velocity, prev), lost ? zeroed : p.and(zeroed, p.le(p.of(0), prev))));
        return velocity;
    }

    @Test
    @DisplayName("Fly: no unmodified boat rises faster than the bound, in the air or in water")
    void boatIsSound() {
        for (boolean lost : new boolean[] {false, true}) {
            try (Prover p = new Prover()) {
                var prev = p.real("prev", -100, 100);
                // A boat that a ceiling stopped starts from zero. It then moved less than its velocity, but at least zero.
                var velocity = p.real("velocity");
                p.assume(p.or(p.eq(velocity, prev), lost ? p.eq(velocity, p.of(0)) : p.and(p.eq(velocity, p.of(0)), p.le(p.of(0), prev))));
                var moved = p.add(p.sub(velocity, p.of(BOAT_GRAVITY)), p.real("error", -MODEL_ERROR, MODEL_ERROR));
                p.prove(p.le(moved, VehicleRule.boatRise(p, prev, p.of(BOAT_GRAVITY), lost)));
            }
        }
        try (Prover p = new Prover()) {
            var prev = p.real("prev", -100, 100);
            var velocity = p.add(boatVelocity(p, prev, false), p.real("current", -CURRENT, CURRENT));
            var error = p.real("error", 0, MODEL_ERROR);
            // The boat's bottom is under water by at most one block. depth is that divided by the boat's height.
            var depth = p.real("depth", 0, 1 / BOAT_HEIGHT);
            var lift = p.mul(depth, p.of(0.04 / 0.65));
            var still = p.mul(p.add(p.sub(velocity, p.of(0.04)), lift), p.of(0.75));
            var flowing = p.sub(velocity, p.of(0.0007));
            var moved = p.real("moved");
            p.assume(p.or(p.eq(moved, p.add(still, error)), p.eq(moved, p.add(flowing, error))));
            p.prove(p.le(moved, VehicleRule.boatWaterRise(p, prev)));
        }
    }

    @Test
    @DisplayName("Fly: no unmodified boat is lifted further than the bound when it drops into water")
    void boatSurfaceIsSound() {
        try (Prover p = new Prover()) {
            var y = p.real("y", -1000, 1000);
            var fall = p.real("fall", 0, 100);
            // getWaterLevelAbove returns at most one more than ceil(top + fall), and ceil(x) < x + 1.
            var top = p.add(y, p.of(BOAT_HEIGHT));
            var ceil = p.real("ceil");
            p.assume(p.lt(ceil, p.add(p.add(top, fall), p.of(1))));
            var surface = p.real("surface");
            p.assume(p.le(surface, p.add(ceil, p.of(1))));
            var lifted = p.sub(p.add(p.sub(surface, p.of(BOAT_HEIGHT)), p.of(0.101)), y);
            p.prove(p.le(lifted, VehicleRule.boatSurface(p, fall)));
        }
    }

    @Test
    @DisplayName("Fly: a boat that hovers, rises or sinks at a steady rate in the air is caught")
    void boatFlyIsCaught() {
        try (Prover p = new Prover()) {
            var dy = p.real("dy", -100, 100);
            p.prove(p.lt(VehicleRule.boatRise(p, dy, p.of(BOAT_GRAVITY), false), dy));
        }
        try (Prover p = new Prover()) {
            var dy = p.real("dy", -0.034, 100);
            p.prove(p.lt(VehicleRule.boatRise(p, dy, p.of(BOAT_GRAVITY), true), dy));
        }
    }

    @Test
    @DisplayName("Fly: no unmodified horse, camel, pig, strider or nautilus rises faster than the air bound")
    void livingIsSound() {
        for (boolean lost : new boolean[] {false, true}) {
            try (Prover p = new Prover()) {
                var prev = p.real("prev", -100, 100);
                var smallestGravity = p.real("smallestGravity", 0, 1);
                var gravity = p.real("gravity", 0, 1);
                p.assume(p.le(smallestGravity, gravity));
                var lift = p.real("lift", 0, 10);
                var input = p.real("input", -10, 10);
                p.assume(p.le(input, lift));
                var landed = p.real("landed");
                var zeroed = p.eq(landed, p.of(0));
                p.assume(p.or(p.eq(landed, prev), lost ? zeroed : p.and(zeroed, p.le(p.of(0), prev))));
                var fallen = p.mul(p.sub(landed, gravity), p.of(0.98));
                // The next tick starts by rounding a small velocity to zero.
                var velocity = p.real("velocity");
                p.assume(p.or(p.eq(velocity, fallen),
                    p.and(p.eq(velocity, p.of(0)), p.lt(p.of(-DEAD_ZONE), fallen), p.lt(fallen, p.of(DEAD_ZONE)))));
                var intended = p.add(velocity, input);
                var error = p.real("error", -MODEL_ERROR, MODEL_ERROR);
                var moved = p.real("moved");
                // An upward move may be cut short by a ceiling. Landing is excluded: the check allows it separately.
                p.assume(p.or(p.eq(moved, p.add(intended, error)),
                    p.and(p.le(p.of(0), intended), p.le(p.of(0), moved), p.le(moved, p.add(intended, error)))));
                p.prove(p.le(moved, VehicleRule.rise(p, prev, smallestGravity, lift, lost)));
            }
        }
    }

    @Test
    @DisplayName("Fly: a living vehicle that hovers or rises in the air is caught")
    void livingFlyIsCaught() {
        try (Prover p = new Prover()) {
            var dy = p.real("dy", 0, 100);
            p.prove(p.lt(VehicleRule.rise(p, dy, p.of(0.08), p.of(0), true), dy));
        }
    }

    @Test
    @DisplayName("Fly: passing the check, even the strongest natural horse must be falling 14 ticks after its jump")
    void horseMustComeDown() {
        try (Prover p = new Prover()) {
            ArithExpr<RealSort> dy = p.real("first", -100, 1.0 + EPS);
            for (int i = 0; i < 14; i++) {
                var next = p.real("next");
                p.assume(p.le(next, VehicleRule.rise(p, dy, p.of(0.08), p.of(0), false)));
                dy = next;
            }
            p.prove(p.lt(dy, p.of(0)));
        }
    }

    @Test
    @DisplayName("Jump: horse jumps and camel dashes stay within the bound for the power that was asked for")
    void jumpIsSound() {
        try (Prover p = new Prover()) {
            var strength = p.real("strength", 0, 32);
            var scale = p.real("scale", 0, 1);
            var boost = p.real("boost", 0, 30);
            // Slime and honey only lower the block's jump factor.
            var actual = p.real("actual", 0, 32);
            p.assume(p.le(actual, strength));
            var error = p.real("error", 0, MODEL_ERROR);
            var horse = p.add(p.add(p.mul(actual, scale), boost), error);
            var camel = p.mul(p.mul(p.of(1.4285F), scale), p.add(actual, boost));
            p.prove(p.and(p.le(horse, VehicleRule.horseJump(p, strength, scale, boost)),
                p.le(camel, VehicleRule.camelDashUp(p, strength, scale, boost))));
        }
    }

    @Test
    @DisplayName("Jump: no unmodified client charges the bar faster than the limit")
    void chargeIsSound() {
        try (Prover p = new Prover()) {
            // Up to tick 9 the bar shows ticks / 10. From tick 10 on it shows 0.8 + 0.2 / (ticks - 9), and sinks.
            var ticks = p.real("ticks", 0, 100000);
            var real = p.real("real", 0, 100000);
            // A cooldown can only delay the charging.
            p.assume(p.le(real, ticks));
            var rest = p.real("rest", 0, 1);
            var bar = p.real("bar");
            p.assume(p.or(
                p.and(p.lt(real, p.of(10)), p.eq(bar, p.mul(real, p.of(0.1)))),
                p.and(p.le(p.of(10), real), p.eq(p.mul(rest, p.sub(real, p.of(9))), p.of(0.2)), p.eq(bar, p.add(p.of(0.8), rest)))));
            var power = p.add(p.mul(bar, p.of(100)), p.real("rounding", -1, 0.001));
            p.prove(p.le(power, VehicleRule.chargeLimit(p, ticks)));
        }
    }

    @Test
    @DisplayName("Jump: asking for a full jump after charging for less than 8 ticks is caught")
    void instantJumpIsCaught() {
        try (Prover p = new Prover()) {
            var ticks = p.real("ticks", 0, 8);
            var power = p.real("power", 90, 100);
            p.prove(p.lt(VehicleRule.chargeLimit(p, ticks), power));
        }
    }

    @Test
    @DisplayName("Sanity: without the error allowance the bound would be too tight, so the proof is not empty")
    void toleranceMatters() {
        try (Prover p = new Prover()) {
            var prev = p.real("prev", -100, 100);
            var moved = p.add(p.sub(prev, p.of(BOAT_GRAVITY)), p.real("error", 0, MODEL_ERROR));
            p.refute(p.le(moved, p.sub(prev, p.of(BOAT_GRAVITY))));
        }
    }
}
