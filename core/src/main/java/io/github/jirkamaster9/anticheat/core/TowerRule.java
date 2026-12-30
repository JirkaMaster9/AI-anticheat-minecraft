package io.github.jirkamaster9.anticheat.core;

/**
 * Shortest time in which a jump can end on a block placed underneath.
 *
 * <p>The client is on the ground only after a downward move was stopped. A normal jump therefore has to pass its
 * highest point first, and then fall back to the new block. The matching theorems are in {@code TowerProofs}.
 */
public final class TowerRule {
    /** Client ticks from the last tick on the ground to the landing, for a block of normal height or less. */
    public static final int FASTEST_LANDING = 9;
    /** Largest height difference the rule judges. A higher landing is reached sooner on the way down. */
    public static final double MAX_GAIN = 1.01;
    /** Smallest jump power the rule judges. The vanilla value is 0.42. */
    public static final double MIN_JUMP = 0.4199;
    /** Largest gravity the rule judges, which is the vanilla value with room for rounding. */
    public static final double MAX_GRAVITY = 0.080001;
    /** Rounding error per tick that the proofs assume. */
    public static final double MODEL_ERROR = 0.00001;
    /** Error of the measured height gain that the proofs assume. Moves below 0.0002 blocks are not sent. */
    public static final double GAIN_ERROR = 0.0005;

    private TowerRule() {
    }

    /**
     * @param ticks client ticks since the last one on the ground. A single tick is a step up, not a jump
     * @param gain height of the landing above the start
     */
    public static boolean tooFast(int ticks, double gain) {
        return ticks > 1 && ticks < FASTEST_LANDING && gain <= MAX_GAIN;
    }
}
