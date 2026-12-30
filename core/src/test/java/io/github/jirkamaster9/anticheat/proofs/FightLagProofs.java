package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.FightLagRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Where the assumed chance in {@link HumanLimits#FIGHT_LAG} comes from.
 *
 * <p>Assumed: a real connection's delay does not depend on when a fight starts. Two models of such a connection are
 * covered. Either the windows are interchangeable, or the delay wanders by symmetric independent steps. Not covered: a
 * connection that gets steadily worse only during fights. {@link StatisticsProofs} turns the chance into an alarm rate.
 */
class FightLagProofs {
    private static final int WINDOWS = FightLagRule.CALM_WINDOWS + 1;

    @Test
    @DisplayName("Fake lag: at most one of ten windows can stand out, so interchangeable windows give a chance of at most 1 in 10")
    @SuppressWarnings("unchecked")
    void atMostOneStandsOut() {
        try (Prover p = new Prover()) {
            List<ArithExpr<RealSort>> windows = new ArrayList<>();
            for (int i = 0; i < WINDOWS; i++) {
                windows.add(p.real("window"));
            }
            ArithExpr<RealSort> count = p.of(0);
            for (int i = 0; i < WINDOWS; i++) {
                List<ArithExpr<RealSort>> others = new ArrayList<>(windows);
                ArithExpr<RealSort> fight = others.remove(i);
                var excess = FightLagRule.excess(p, fight, others.toArray(new ArithExpr[0]));
                count = p.add(count, (ArithExpr<RealSort>) p.z3.mkITE(p.le(p.of(FightLagRule.MARGIN_MS), excess), p.of(1), p.of(0)));
            }
            p.prove(p.le(count, p.of(1)));
        }
        assertTrue(1000 / WINDOWS <= HumanLimits.FIGHT_LAG.chancePerMille);
    }

    /** Counts the orders and signs of the steps, last step first, for which the walk ends above all earlier points. */
    private static long endsHighest(int[] steps, int used, int sum) {
        if (used == (1 << steps.length) - 1) {
            return 1;
        }
        long count = 0;
        for (int i = 0; i < steps.length; i++) {
            if ((used & 1 << i) == 0) {
                count += endsHighest(steps, used | 1 << i, sum + steps[i]);
                if (sum > steps[i]) {
                    count += endsHighest(steps, used | 1 << i, sum - steps[i]);
                }
            }
        }
        return count;
    }

    @Test
    @DisplayName("Fake lag: a wandering connection ends at its worst with chance 18.6 percent, below the assumed 20 percent")
    void wanderingConnection() {
        // Sparre Andersen's theorem: the chance is C(2n, n) / 4^n for every continuous symmetric step, and less with ties.
        // Counted here in full for nine steps of different size. Powers of two never add up to zero.
        int n = FightLagRule.CALM_WINDOWS;
        int[] steps = new int[n];
        long cases = 1;
        long choose = 1;
        for (int i = 0; i < n; i++) {
            steps[i] = 1 << i;
            cases *= 2L * (i + 1);
            choose = choose * (2 * n - i) / (i + 1);
        }
        long highest = endsHighest(steps, 0, 0);
        assertEquals(choose * cases, highest << 2 * n);
        assertTrue(highest * 1000 <= cases * HumanLimits.FIGHT_LAG.chancePerMille);
    }

    @Test
    @DisplayName("Fake lag: a delay added only in fights stands out when it beats the connection's own swing by 40 ms")
    @SuppressWarnings("unchecked")
    void addedDelayStandsOut() {
        try (Prover p = new Prover()) {
            var low = p.real("low", 0, 10000);
            var swing = p.real("swing", 0, 10000);
            ArithExpr<RealSort>[] calm = new ArithExpr[FightLagRule.CALM_WINDOWS];
            for (int i = 0; i < calm.length; i++) {
                calm[i] = p.real("calm");
                p.assume(p.and(p.le(low, calm[i]), p.le(calm[i], p.add(low, swing))));
            }
            var natural = p.real("natural");
            p.assume(p.le(low, natural));
            var added = p.real("added");
            p.assume(p.le(p.add(swing, p.of(FightLagRule.MARGIN_MS)), added));
            p.prove(p.le(p.of(FightLagRule.MARGIN_MS), FightLagRule.excess(p, p.add(natural, added), calm)));
        }
    }
}
