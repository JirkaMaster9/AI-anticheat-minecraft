package io.github.jirkamaster9.anticheat.core;

/** Smallest number of client ticks that mining a block takes. */
public final class BreakRule {
    public static final double EPS = 0.001;

    private BreakRule() {
    }

    /**
     * Most progress the client can have made. One extra tick is counted because the client also mines during the
     * tick in which it starts.
     */
    public static <T> T maxProgress(Arith<T> m, T elapsedTicks, T bestProgressPerTick) {
        return m.mul(m.add(elapsedTicks, m.of(1)), bestProgressPerTick);
    }

    public static boolean tooFast(int elapsedTicks, double bestProgressPerTick) {
        return maxProgress(DoubleArith.INSTANCE, (double) elapsedTicks, bestProgressPerTick) < 1 - EPS;
    }
}
