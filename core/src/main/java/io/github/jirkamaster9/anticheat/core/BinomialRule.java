package io.github.jirkamaster9.anticheat.core;

import java.math.BigInteger;

/**
 * The statistical rule behind the human-input checks.
 *
 * <p>Of {@code window} actions, count how many look machine-like. The assumption is that for a person each action
 * looks machine-like with probability at most {@code chance}, whatever happened before. The rule alarms at the
 * smallest count whose exact binomial tail is at most {@code alarmRate}, so the chance that one window raises a
 * false alarm is at most {@code alarmRate}. The threshold is worked out in exact integer arithmetic.
 */
public final class BinomialRule {
    private static final int SCALE = 1000;

    private final int window;
    private final int threshold;
    private int seen;
    private int suspicious;

    /**
     * @param chancePerMille the assumed upper limit on {@code chance}, in thousandths
     * @param alarmRateExponent the false alarm limit per window is 10 to the power of minus this number
     */
    public BinomialRule(int window, int chancePerMille, int alarmRateExponent) {
        this.window = window;
        this.threshold = threshold(window, chancePerMille, alarmRateExponent);
    }

    /** Smallest k with P[Binomial(n, chance) >= k] at most 10^-exponent, or n + 1 when there is none. */
    public static int threshold(int n, int chancePerMille, int exponent) {
        if (n < 1 || chancePerMille < 0 || chancePerMille > SCALE || exponent < 0) {
            throw new IllegalArgumentException("window " + n + ", chance " + chancePerMille + ", exponent " + exponent);
        }
        BigInteger limit = BigInteger.valueOf(SCALE).pow(n);
        BigInteger scale = BigInteger.TEN.pow(exponent);
        int k = n + 1;
        BigInteger tail = BigInteger.ZERO;
        while (k > 0) {
            tail = tail.add(term(n, k - 1, chancePerMille));
            if (tail.multiply(scale).compareTo(limit) > 0) {
                break;
            }
            k--;
        }
        return k;
    }

    /** P[X = k] multiplied by SCALE^n. */
    static BigInteger term(int n, int k, int chancePerMille) {
        BigInteger choose = BigInteger.ONE;
        for (int i = 0; i < k; i++) {
            choose = choose.multiply(BigInteger.valueOf(n - i)).divide(BigInteger.valueOf(i + 1));
        }
        return choose.multiply(BigInteger.valueOf(chancePerMille).pow(k))
            .multiply(BigInteger.valueOf(SCALE - chancePerMille).pow(n - k));
    }

    /** Records one action. Returns true when a full window ends at or above the threshold. */
    public boolean record(boolean machineLike) {
        this.seen++;
        if (machineLike) {
            this.suspicious++;
        }
        if (this.seen < this.window) {
            return false;
        }
        boolean alarm = this.suspicious >= this.threshold;
        this.reset();
        return alarm;
    }

    public void reset() {
        this.seen = 0;
        this.suspicious = 0;
    }

    public int threshold() {
        return this.threshold;
    }
}
