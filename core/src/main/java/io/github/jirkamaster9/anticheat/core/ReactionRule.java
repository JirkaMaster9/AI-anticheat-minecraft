package io.github.jirkamaster9.anticheat.core;

/**
 * Decides whether a swap came sooner after the event that called for it than a person can react.
 *
 * <p>The delay is counted in the client's own ticks. The rule turns that count into the longest real time it can stand
 * for, and calls the swap fast only when even that is shorter than a person's reaction.
 */
public final class ReactionRule {
    /**
     * Assumed shortest time in which a person sees something unexpected, decides what to do and does it. Simple
     * reactions, with one button and no decision, take about this long on average.
     */
    public static final double REACTION_MS = 220;
    /** The client may see an event this long before it answers the ping that follows it. One server tick. */
    public static final double EARLY_MS = 50;
    /** Longest time between two frames, at 20 frames per second. The client handles its input once per frame. */
    public static final double FRAME_MS = 50;

    private ReactionRule() {
    }

    /** The longest real time from an event to an action with this many client tick ends in between. */
    public static <T> T longest(Arith<T> m, T ticks, T tickMs) {
        return m.add(m.mul(m.add(ticks, m.of(1)), tickMs), m.of(EARLY_MS + FRAME_MS));
    }

    public static boolean fast(int ticks, double tickMs) {
        return longest(DoubleArith.INSTANCE, (double) ticks, tickMs) < REACTION_MS;
    }
}
