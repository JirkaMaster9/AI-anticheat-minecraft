package io.github.jirkamaster9.anticheat.core;

/**
 * Whether a clicked point lies on the line of sight.
 *
 * <p>An unmodified client finds the clicked point by following its view direction from its eye, once per client tick.
 * It then clicks, moves, and sends that same view direction. So the point must lie on the ray from the last sent
 * position along the next sent direction. The matching theorems are in {@code ScaffoldProofs}.
 */
public final class ScaffoldRule {
    /** Allowed distance between the clicked point and the line of sight, in blocks. */
    public static final double EPS = 0.03;
    /** Error per axis that the proofs assume: moves below 0.0002 blocks are not sent, plus rounding. */
    public static final double MODEL_ERROR = 0.001;

    private ScaffoldRule() {
    }

    /**
     * Squared distance from a point to the line of sight, for a direction of length 1: |w x d|^2.
     *
     * @param wx the clicked point minus the eye, and so on for the other axes
     * @param dx the view direction, and so on for the other axes
     */
    public static <T> T missSquared(Arith<T> m, T wx, T wy, T wz, T dx, T dy, T dz) {
        T cx = m.sub(m.mul(wy, dz), m.mul(wz, dy));
        T cy = m.sub(m.mul(wz, dx), m.mul(wx, dz));
        T cz = m.sub(m.mul(wx, dy), m.mul(wy, dx));
        return m.add(m.add(m.mul(cx, cx), m.mul(cy, cy)), m.mul(cz, cz));
    }

    /** How far along the view direction the point is. Negative means behind the eye. */
    public static <T> T ahead(Arith<T> m, T wx, T wy, T wz, T dx, T dy, T dz) {
        return m.add(m.add(m.mul(wx, dx), m.mul(wy, dy)), m.mul(wz, dz));
    }

    public static boolean offSight(double missSquared, double ahead) {
        return missSquared > EPS * EPS || ahead < -EPS;
    }
}
