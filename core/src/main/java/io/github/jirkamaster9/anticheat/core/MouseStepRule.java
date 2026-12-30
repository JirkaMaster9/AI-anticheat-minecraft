package io.github.jirkamaster9.anticheat.core;

/**
 * Turns made with a mouse come in whole steps.
 *
 * <p>The client turns the view by {@code counts * step} per frame, where {@code counts} is what the mouse reported and
 * {@code step = 0.15 * 8 * (0.6 * sensitivity + 0.2)^3} degrees is the same for yaw and pitch. The server does not know
 * the step, only an interval {@code [low, high]} that contains it. A turn fits when some whole number of steps from
 * that interval explains it, give or take the rounding of the client's floats.
 */
public final class MouseStepRule {
    /** Assumed largest number of frames with mouse movement in one client tick. */
    public static final int FRAMES = 32;
    /** A turn is judged only if at most this share of all angles would fit by accident. */
    public static final double LUCK = 0.2;

    private MouseStepRule() {
    }

    /** Largest total rounding error of one tick's turn between two view angles. */
    public static double rounding(float from, float to) {
        double largest = Math.max(Math.abs(from), Math.abs(to));
        // Each frame rounds the sum by half a unit in the last place, and the turn itself by a relative 2^-23.
        return FRAMES * 0.5 * Math.ulp((float) largest) + Math.abs((double) to - from) * 0x1p-22;
    }

    /** Smallest turn that {@code counts} steps explain. */
    public static <T> T least(Arith<T> m, T counts, T low, T rounding) {
        return m.sub(m.mul(counts, low), rounding);
    }

    /** Largest turn that {@code counts} steps explain. */
    public static <T> T most(Arith<T> m, T counts, T high, T rounding) {
        return m.add(m.mul(counts, high), rounding);
    }

    /**
     * At most zero when the turn can be judged: the angles that fit are at most {@link #LUCK} of all angles.
     * One count is added, because {@code counts} is a guess and the true count could otherwise be the next one up.
     */
    public static <T> T vagueness(Arith<T> m, T counts, T low, T high, T rounding) {
        T next = m.add(counts, m.of(1));
        T width = m.sub(most(m, next, high, rounding), least(m, next, low, rounding));
        return m.sub(width, m.mul(m.of(LUCK), low));
    }
}
