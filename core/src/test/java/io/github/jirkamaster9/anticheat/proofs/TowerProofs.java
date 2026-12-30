package io.github.jirkamaster9.anticheat.proofs;

import static io.github.jirkamaster9.anticheat.core.TowerRule.*;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.BoolExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.MotionRules;
import io.github.jirkamaster9.anticheat.core.TowerRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tower theorems.
 *
 * <p>Model, transcribed from the decompiled 1.21.11 {@code LivingEntity.jumpFromGround}, {@code travelInAir} and
 * {@code Entity.move}: a jump starts with at least the jump power, every later tick applies gravity and drag, and the
 * client is on the ground only in a tick whose downward move was cut short. Assumed: nothing but the jump moves the
 * player. The check stands down near ceilings, liquids, slime, pistons, climbable and sticky blocks, and after a
 * velocity from the server.
 */
class TowerProofs {
    /** The condition for a jump to land in exactly this tick. */
    private static BoolExpr landsIn(Prover p, int tick) {
        var velocity = p.real("jump", MIN_JUMP, 100);
        ArithExpr<RealSort> height = p.of(0);
        for (int i = 1; i < tick; i++) {
            height = p.add(height, velocity);
            // Slow Falling only lowers gravity, and may change it in any tick.
            var gravity = p.real("gravity", 0, MAX_GRAVITY);
            var next = p.real("velocity");
            p.assume(p.eq(next, p.add(MotionRules.fall(p, velocity, gravity), p.real("error", -MODEL_ERROR, MODEL_ERROR))));
            velocity = next;
        }
        var floor = p.real("floor", -100, MAX_GAIN + GAIN_ERROR);
        return p.and(p.lt(velocity, p.of(0)), p.le(p.add(height, velocity), floor));
    }

    @Test
    @DisplayName("Tower: no jump of normal power or more lands on a block of normal height in fewer than 9 ticks")
    void landingIsSound() {
        for (int tick = 2; tick < FASTEST_LANDING; tick++) {
            assertTrue(TowerRule.tooFast(tick, MAX_GAIN));
            try (Prover p = new Prover()) {
                p.prove(p.z3.mkNot(landsIn(p, tick)));
            }
        }
    }

    @Test
    @DisplayName("Tower: the limit is exact, because the normal jump does land in tick 9")
    void limitIsTight() {
        assertFalse(TowerRule.tooFast(FASTEST_LANDING, 1));
        try (Prover p = new Prover()) {
            p.refute(p.z3.mkNot(landsIn(p, FASTEST_LANDING)));
        }
        double velocity = 0.42;
        double height = 0;
        int tick = 1;
        while (velocity >= 0 || height + velocity > 1) {
            height += velocity;
            velocity = MotionRules.fall(DoubleArith.INSTANCE, velocity, 0.08);
            tick++;
        }
        assertTrue(tick == FASTEST_LANDING, "landed in tick " + tick);
    }

    @Test
    @DisplayName("Tower: any tower of one-block jumps that rises faster than 2.23 blocks per second has a jump that is flagged")
    void fastTowerIsCaught() {
        try (Prover p = new Prover()) {
            // If no level is flagged, each takes 9 ticks or more and gains one block. Sum over all levels:
            var levels = p.real("levels", 1, 100000);
            var ticks = p.real("ticks");
            p.assume(p.le(p.mul(p.of(FASTEST_LANDING), levels), ticks));
            var gain = p.real("gain");
            p.assume(p.le(gain, p.mul(p.of(1), levels)));
            // gain / (ticks / 20) < 2.23
            p.prove(p.lt(p.mul(p.of(20), gain), p.mul(p.of(2.23), ticks)));
        }
    }
}
