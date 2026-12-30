package io.github.jirkamaster9.anticheat.core;

/**
 * Asks whether a player's lag appears just when a fight starts.
 *
 * <p>If a client delays everything alike, one delay looks exactly like a bad connection, and no rule can tell them
 * apart. But a real connection does not know when its player attacks. So the delay around the first hit of a fight is
 * compared with the same player's delay in {@link #CALM_WINDOWS} equally spaced windows before it. A connection that is
 * always bad is just as bad in those windows, and does not stand out.
 */
public final class FightLagRule {
    public static final int CALM_WINDOWS = 9;
    /** The fight must be worse by this much. Covers a game that draws fewer frames per second in a fight. */
    public static final double MARGIN_MS = 40;

    private FightLagRule() {
    }

    /** How far the fight's delay is above the worst calm window. */
    public static <T> T excess(Arith<T> m, T fight, T[] calm) {
        T worst = calm[0];
        for (T window : calm) {
            worst = m.max(worst, window);
        }
        return m.sub(fight, worst);
    }

    public static boolean standsOut(double excess) {
        return excess >= MARGIN_MS;
    }
}
