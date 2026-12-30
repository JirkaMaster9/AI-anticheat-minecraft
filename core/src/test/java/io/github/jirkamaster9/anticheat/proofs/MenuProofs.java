package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.MenuRule;
import java.math.BigInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Menu theorems.
 *
 * <p>Assumed, not proved: a cursor that reaches n new slots needs at least n * SLOT_MS - FLICK_MS for it, counted from
 * any earlier slot. A slot counts as reached when it is pressed, or in a drag when the game notices it. The server hears
 * of it only after that. The client is built in frames as described
 * in {@code FrameClock}, so a slot was reached after {@code notBefore}.
 */
class MenuProofs {
    @Test
    @DisplayName("Menu speed: by induction, no hand within the limits ever trips the check, whatever the lag")
    void speedIsSound() {
        try (Prover p = new Prover()) {
            // pace is the largest (time of slot j) + (slots since j) * SLOT_MS over all earlier slots j.
            // The assumption about hands says exactly that pace is never more than FLICK_MS after the current slot.
            var paceBefore = p.real("paceBefore");
            var earliestBefore = p.real("earliestBefore");
            p.assume(p.le(earliestBefore, paceBefore));
            var reached = p.real("reached");
            var pace = p.max(p.add(paceBefore, p.of(MenuRule.SLOT_MS)), reached);
            p.assume(p.le(pace, p.add(reached, p.of(MenuRule.FLICK_MS))));
            var notBefore = p.real("notBefore");
            p.assume(p.le(notBefore, reached));
            var now = p.real("now");
            p.assume(p.le(reached, now));
            var earliest = MenuRule.earliest(p, earliestBefore, notBefore);
            // The hypothesis carries over, and it implies that the alarm condition is false.
            p.prove(p.and(p.le(earliest, pace), p.le(earliest, p.add(now, p.of(MenuRule.FLICK_MS)))));
        }
    }

    @Test
    @DisplayName("Menu speed: emptying 27 different slots at once is caught at up to 260 ms total delay")
    void speedCatchesInstantStealer() {
        try (Prover p = new Prover()) {
            // Total delay: ping, the frames that FrameClock goes back, and the time the cheat takes.
            var delay = p.real("delay", 0, 260);
            var now = p.real("now");
            var notBefore = p.sub(now, delay);
            ArithExpr<RealSort> earliest = p.real("earliestBefore");
            for (int slot = 0; slot < 27; slot++) {
                earliest = MenuRule.earliest(p, earliest, notBefore);
            }
            p.prove(p.lt(p.add(now, p.of(MenuRule.FLICK_MS)), earliest));
        }
    }

    @Test
    @DisplayName("Menu speed: any steady pace of 10 ms per slot or less is caught, at any delay, given enough slots")
    void speedCatchesSteadyStealer() {
        try (Prover p = new Prover()) {
            // Each slot moves the earliest moment on by at least SLOT_MS (lemma), but real time by at most 10 ms.
            var before = p.real("before");
            var notBefore = p.real("notBefore");
            p.prove(p.le(p.add(before, p.of(MenuRule.SLOT_MS)), MenuRule.earliest(p, before, notBefore)));
        }
        try (Prover p = new Prover()) {
            var delay = p.real("delay", 0, 100000);
            var pace = p.real("pace", 0, 10);
            var slots = p.real("slots");
            p.assume(p.lt(p.add(delay, p.of(MenuRule.FLICK_MS)), p.mul(p.of(2), slots)));
            var gained = p.mul(slots, p.sub(p.of(MenuRule.SLOT_MS), pace));
            p.prove(p.lt(p.add(delay, p.of(MenuRule.FLICK_MS)), gained));
        }
    }

    @Test
    @DisplayName("Menu speed: the live rule alarms on an instant stealer and not on a fast drag over six rows")
    void speedOnExamples() {
        assertTrue(alarms(54, 0, 150));
        // One slot every 12 ms, seen with no delay at all, is the limit.
        assertFalse(alarms(54, 12, 0));
        assertFalse(alarms(1000, 12, 0));
    }

    private static boolean alarms(int slots, double pace, double delay) {
        double earliest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < slots; i++) {
            double now = 1000 + i * pace;
            earliest = MenuRule.earliest(DoubleArith.INSTANCE, earliest, now - delay);
            if (MenuRule.tooFast(earliest, now)) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("Menu leaps and rhythm: a window raises a false alarm at most once in 10^9, and a machine always does")
    void statisticsAreBounded() {
        check(MenuRule.leaps(), MenuRule.LEAP_WINDOW, MenuRule.LEAP_CHANCE);
        check(MenuRule.rhythm(), MenuRule.RHYTHM_WINDOW, MenuRule.RHYTHM_CHANCE);
    }

    private static void check(BinomialRule rule, int window, int chance) {
        // Exact tail, worked out action by action. ways[k] is P[k so far] * 1000^actions.
        BigInteger[] ways = new BigInteger[window + 2];
        java.util.Arrays.fill(ways, BigInteger.ZERO);
        ways[0] = BigInteger.ONE;
        for (int action = 0; action < window; action++) {
            for (int k = window; k >= 0; k--) {
                BigInteger stay = ways[k].multiply(BigInteger.valueOf(1000 - chance));
                ways[k] = k == 0 ? stay : stay.add(ways[k - 1].multiply(BigInteger.valueOf(chance)));
            }
        }
        BigInteger tail = BigInteger.ZERO;
        for (int k = rule.threshold(); k <= window; k++) {
            tail = tail.add(ways[k]);
        }
        BigInteger all = BigInteger.valueOf(1000).pow(window);
        assertTrue(tail.multiply(BigInteger.TEN.pow(MenuRule.ALARM_EXPONENT)).compareTo(all) <= 0);
        assertTrue(rule.threshold() <= window, "a machine must be able to reach the threshold");
        boolean alarm = false;
        for (int action = 0; action < window; action++) {
            alarm = rule.record(true);
        }
        assertTrue(alarm);
        System.out.println("threshold " + rule.threshold() + " of " + window);
    }
}
