package io.github.jirkamaster9.anticheat.core;

/** Smallest distance at which an attack or a block action can have happened. */
public final class ReachRule {
    /** Allowed measurement error in blocks. */
    public static final double EPS = 0.03;

    private ReachRule() {
    }

    /** Distance on one axis from a point to an interval. */
    public static <T> T axisGap(Arith<T> m, T point, T low, T high) {
        return m.max(m.max(m.sub(low, point), m.sub(point, high)), m.of(0));
    }

    /** Squared distance from a point to a box. */
    public static <T> T distanceSquared(Arith<T> m, T x, T y, T z, T x0, T y0, T z0, T x1, T y1, T z1) {
        T dx = axisGap(m, x, x0, x1);
        T dy = axisGap(m, y, y0, y1);
        T dz = axisGap(m, z, z0, z1);
        return m.add(m.add(m.mul(dx, dx), m.mul(dy, dy)), m.mul(dz, dz));
    }

    /**
     * @param distance distance from the current eye to the hull of every place the target can have been shown
     * @param eyeMoved how far the attacker's eye moved in the last tick
     * @param range the attacker's attack range, including the weapon's margin
     */
    public static boolean tooFar(double distance, double eyeMoved, double range) {
        return distance - eyeMoved > range + EPS;
    }
}
