package io.github.jirkamaster9.anticheat.core;

/**
 * Upper bounds on how far an unmodified 1.21.11 client can move in one client tick.
 * The matching theorems are in {@code MotionProofs}.
 */
public final class MotionRules {
    /** Vanilla vertical drag. */
    public static final double DRAG_Y = 0.98;
    /** Vanilla horizontal drag, before block slipperiness. */
    public static final double DRAG_H = 0.91;
    /** Vanilla sprint-jump boost. */
    public static final double SPRINT_JUMP = 0.2;
    /** Vanilla air acceleration while sprinting and while not. */
    public static final double AIR_ACCEL_SPRINT = 0.026;
    public static final double AIR_ACCEL = 0.02;
    /** Allowed measurement error per tick (float rounding, packed velocities, skipped tiny moves). */
    public static final double EPS_H = 0.005;
    public static final double EPS_V = 0.003;
    /** Error budget that the proofs assume for the client. It must stay below the two values above. */
    public static final double MODEL_ERROR = 0.001;

    private MotionRules() {
    }

    /** Ground acceleration for a movement speed and the slipperiness of the block underfoot. */
    public static double groundAccel(double speed, double slipperiness) {
        return speed * 0.21600002 / (slipperiness * slipperiness * slipperiness);
    }

    /**
     * Largest horizontal distance for this tick.
     *
     * @param prev horizontal distance moved last tick
     * @param friction largest factor by which last tick's movement can carry over
     * @param setVelocity largest velocity the server may just have set on the client, or 0
     * @param addVelocity sum of the velocities the server may just have added, or 0
     * @param accel largest acceleration from input, water currents and pushing
     * @param jumpBoost {@link #SPRINT_JUMP} when a sprint jump was possible, else 0
     */
    public static <T> T horizontalBound(Arith<T> m, T prev, T friction, T setVelocity, T addVelocity, T accel, T jumpBoost) {
        T carried = m.max(m.mul(prev, friction), setVelocity);
        return m.add(m.add(m.add(m.add(carried, addVelocity), accel), jumpBoost), m.of(EPS_H));
    }

    /** Vertical velocity of a free-falling player one tick later. */
    public static <T> T fall(Arith<T> m, T dy, T gravity) {
        return m.mul(m.sub(dy, gravity), m.of(DRAG_Y));
    }

    /** Vertical velocity one tick later under Levitation. {@code level} is the amplifier plus one. */
    public static <T> T levitate(Arith<T> m, T dy, T level) {
        T target = m.mul(m.of(0.05), level);
        T moved = m.add(dy, m.mul(m.sub(target, dy), m.of(0.2)));
        return m.mul(moved, m.of(DRAG_Y));
    }

    /**
     * Largest vertical movement for an airborne tick, before special surfaces are added.
     *
     * @param prev vertical movement last tick
     * @param gravity smallest gravity that may apply
     * @param velocityLost true when the client may have had its velocity zeroed (landing, cobweb)
     */
    public static <T> T airBound(Arith<T> m, T prev, T gravity, boolean velocityLost) {
        T bound = fall(m, prev, gravity);
        if (velocityLost) {
            bound = m.max(bound, fall(m, m.of(0), gravity));
        }
        return m.add(bound, m.of(EPS_V));
    }

    /** Largest vertical movement when the client may have pressed jump on the ground. */
    public static <T> T jumpBound(Arith<T> m, T jumpPower, T airBound) {
        return m.max(m.add(jumpPower, m.of(EPS_V)), airBound);
    }

    /**
     * Largest vertical movement in water or lava. A tick adds at most 0.04 (jump key), 0.085 of the gap to the look
     * direction (swimming) and 0.014 (current), and scales by 0.8. Leaving over a ledge sets 0.3.
     */
    public static <T> T fluidBound(Arith<T> m, T prev) {
        T swum = m.add(m.mul(m.max(prev, m.of(0)), m.of(0.8)), m.of(0.14));
        return m.add(m.max(swum, m.of(0.44)), m.of(EPS_V));
    }
}
