package io.github.jirkamaster9.anticheat.core;

/**
 * Upper bounds on how an unmodified 1.21.11 client moves the vehicle it steers, for one client tick.
 * Sideways movement uses {@link MotionRules#horizontalBound}. The matching theorems are in {@code VehicleProofs}.
 */
public final class VehicleRule {
    /** Allowed error per tick. The game also rounds speeds below 0.003 to zero, which can hide that much falling. */
    public static final double EPS = 0.005;
    /** Below this a living vehicle's velocity becomes zero. */
    public static final double DEAD_ZONE = 0.003;

    /** Largest push of a paddle, and of flowing water. */
    public static final double PADDLE = 0.04;
    public static final double CURRENT = 0.014;
    /** Boat drag in water and in the air. On land it is the block's friction. */
    public static final double BOAT_DRAG = 0.9;
    public static final double BOAT_GRAVITY = 0.04;
    public static final double BOAT_HEIGHT = 0.5625;

    /** Air drag of flying and falling vehicles, and water drag of a nautilus. */
    public static final double FLY_DRAG = 0.91;
    public static final double NAUTILUS_DRAG = 0.9;
    /** Length of the longest input vector of a happy ghast: forward, sideways and jump together, rounded up. */
    public static final double GHAST_INPUT = 1.803;

    private VehicleRule() {
    }

    /** Largest upward movement of a boat that touches no water. {@code lost}: a landing may have zeroed its velocity. */
    public static <T> T boatRise(Arith<T> m, T prev, T gravity, boolean lost) {
        T velocity = lost ? m.max(prev, m.of(0)) : prev;
        return m.add(m.sub(velocity, gravity), m.of(EPS));
    }

    /** Largest upward movement of a boat in water: flowing water keeps the velocity, still water lifts it. */
    public static <T> T boatWaterRise(Arith<T> m, T prev) {
        T flowing = m.add(prev, m.of(CURRENT));
        T still = m.add(m.mul(prev, m.of(0.75)), m.of(0.0626));
        return m.add(m.max(flowing, still), m.of(EPS));
    }

    /** A boat that falls into water is put onto the surface at once. {@code fall} is how far it fell last tick. */
    public static <T> T boatSurface(Arith<T> m, T fall) {
        return m.add(m.add(fall, m.of(2.11)), m.of(EPS));
    }

    /** Largest upward movement of a living vehicle in the air. {@code lift} is its largest upward input. */
    public static <T> T rise(Arith<T> m, T prev, T gravity, T lift, boolean lost) {
        T bound = MotionRules.fall(m, prev, gravity);
        if (lost) {
            bound = m.max(bound, MotionRules.fall(m, m.of(0), gravity));
        }
        return m.add(m.add(bound, lift), m.of(EPS));
    }

    /** Largest change of a happy ghast's velocity from input, in any direction. */
    public static <T> T ghastAccel(Arith<T> m, T flyingSpeed) {
        T input = m.min(m.mul(flyingSpeed, m.of(3.9001 * GHAST_INPUT)), m.of(1));
        return m.mul(input, m.mul(flyingSpeed, m.of(5.0001 / 3)));
    }

    /** Share of the full jump that a jump message asks for. */
    public static double jumpScale(int power) {
        return power >= 90 ? 1 : 0.4 + 0.4 * Math.max(power, 0) / 90;
    }

    /** Largest jump power after the bar has charged for {@code ticks} client ticks. */
    public static <T> T chargeLimit(Arith<T> m, T ticks) {
        return m.add(m.min(m.mul(ticks, m.of(10)), m.of(100)), m.of(0.5));
    }

    /** Upward velocity of a horse's jump. */
    public static <T> T horseJump(Arith<T> m, T strength, T scale, T jumpBoost) {
        return m.add(m.add(m.mul(strength, scale), jumpBoost), m.of(EPS));
    }

    /** Upward velocity that a camel's dash adds. */
    public static <T> T camelDashUp(Arith<T> m, T strength, T scale, T jumpBoost) {
        return m.mul(m.mul(m.add(strength, jumpBoost), scale), m.of(1.4286));
    }
}
