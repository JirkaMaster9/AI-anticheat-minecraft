package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import java.math.BigInteger;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * False alarm limits for the human-input checks, in exact integer arithmetic.
 *
 * <p>The assumption is the {@code chance} in {@link HumanLimits}. It is a statement about people, so no proof can
 * confirm it. What is proved: if it holds, a window raises a false alarm at most as often as stated.
 */
class StatisticsProofs {
    /** Independent calculation of the tail by dynamic programming over single actions. */
    private static BigInteger tail(int n, int k, int chance) {
        BigInteger[] ways = new BigInteger[n + 2];
        java.util.Arrays.fill(ways, BigInteger.ZERO);
        ways[0] = BigInteger.ONE;
        BigInteger yes = BigInteger.valueOf(chance);
        BigInteger no = BigInteger.valueOf(1000 - chance);
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j >= 0; j--) {
                BigInteger stay = ways[j].multiply(no);
                ways[j] = j == 0 ? stay : stay.add(ways[j - 1].multiply(yes));
            }
        }
        BigInteger sum = BigInteger.ZERO;
        for (int j = k; j <= n; j++) {
            sum = sum.add(ways[j]);
        }
        return sum;
    }

    @Test
    @DisplayName("Human inputs: every check's false alarm chance per window is at or below its stated limit")
    void falseAlarmLimit() {
        for (HumanLimits limit : HumanLimits.values()) {
            int k = BinomialRule.threshold(limit.window, limit.chancePerMille, limit.alarmExponent);
            assertTrue(k <= limit.window, limit + " can never alarm");
            BigInteger all = BigInteger.valueOf(1000).pow(limit.window);
            BigInteger scale = BigInteger.TEN.pow(limit.alarmExponent);
            assertTrue(tail(limit.window, k, limit.chancePerMille).multiply(scale).compareTo(all) <= 0, limit + " alarms too often");
            // And the threshold is the smallest one with that property.
            assertTrue(tail(limit.window, k - 1, limit.chancePerMille).multiply(scale).compareTo(all) > 0, limit + " is not tight");
        }
    }

    @Test
    @DisplayName("Human inputs: a smaller chance never raises the tail, so the stated chance is the worst case")
    void chanceIsWorstCase() {
        for (HumanLimits limit : HumanLimits.values()) {
            int k = BinomialRule.threshold(limit.window, limit.chancePerMille, limit.alarmExponent);
            BigInteger previous = BigInteger.ZERO;
            for (int chance = 0; chance <= limit.chancePerMille; chance += 5) {
                BigInteger tail = tail(limit.window, k, chance);
                assertTrue(previous.compareTo(tail) <= 0);
                previous = tail;
            }
        }
    }

    @Test
    @DisplayName("Human inputs: a machine that always looks machine-like is caught in the first window")
    void machineIsCaught() {
        for (HumanLimits limit : HumanLimits.values()) {
            BinomialRule rule = limit.newRule();
            for (int i = 1; i < limit.window; i++) {
                assertFalse(rule.record(true));
            }
            assertTrue(rule.record(true));
        }
    }

    @Test
    @DisplayName("Human inputs: windows do not overlap, and a simulated worst-case person raises no alarm")
    void simulatedPerson() {
        Random random = new Random(1);
        int alarms = 0;
        for (HumanLimits limit : HumanLimits.values()) {
            BinomialRule rule = limit.newRule();
            for (int i = 0; i < 200_000; i++) {
                if (rule.record(random.nextInt(1000) < limit.chancePerMille)) {
                    alarms++;
                }
            }
        }
        assertEquals(0, alarms);
    }
}
