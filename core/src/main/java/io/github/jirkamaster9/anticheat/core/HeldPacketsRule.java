package io.github.jirkamaster9.anticheat.core;

/**
 * Detects a client that keeps running but holds back what it did, which is known as blink or fake lag.
 *
 * <p>A slow connection delays everything alike and keeps the order. So the rules never look at how late something is.
 * They only use what the client has sent and what it has left out in between.
 *
 * <p><b>Ticks.</b> A ping sent after the answer to an earlier ping arrived proves that the client handled the two at
 * different moments, however bad the connection is. When such moments are too far apart to fit into one frame, an
 * unmodified client also ran a tick in between, because every frame ends with the ticks that are due. A freeze is one
 * long frame, so it gives no moments. {@code missing} counts proven moments minus finished ticks, never below zero.
 *
 * <p><b>Positions.</b> A living player that is not riding or spectating through another entity sends its position at least
 * every 20 ticks, also when it stands still. Dead players do not, which testing with a real client showed.
 */
public final class HeldPacketsRule {
    /** Alarm at this many missing ticks. */
    public static final double LIMIT = 3;
    /** Assumed longest time in one frame between the first and the last ping that it handles. */
    public static final double HANDLING_MS = 250;
    /** Tolerated clock error between client and server: 0.5 percent. */
    public static final double CLOCK_RATE = 1.005;
    /** An unmodified client sends its position when this many ticks have passed. */
    public static final int POSITION_REMINDER = 20;
    /** Alarm at this many finished ticks without a position. */
    public static final int POSITION_LIMIT = 30;

    private HeldPacketsRule() {
    }

    /** The earliest send time of a ping whose answer counts as a new moment. */
    public static <T> T nextMoment(Arith<T> m, T lastAnswerArrivedAt, T tickMs) {
        return m.add(lastAnswerArrivedAt, m.mul(m.add(tickMs, m.of(HANDLING_MS)), m.of(CLOCK_RATE)));
    }

    public static <T> T moment(Arith<T> m, T missing) {
        return m.add(missing, m.of(1));
    }

    public static <T> T tick(Arith<T> m, T missing) {
        return m.max(m.of(0), m.sub(missing, m.of(1)));
    }

    public static boolean heldTicks(double missing) {
        return missing >= LIMIT;
    }

    public static boolean heldPositions(int ticksWithoutPosition) {
        return ticksWithoutPosition >= POSITION_LIMIT;
    }
}
