package io.github.jirkamaster9.anticheat.core;

/**
 * Detects a client that runs faster than real time.
 *
 * <p>The rule keeps a clock that advances by one tick length for each client tick. It is never behind the send time
 * of the newest ping the client has answered, because those ticks happened after that ping. If the clock gets
 * further ahead of real time than an unmodified client can explain, the client is too fast.
 */
public final class TimerRule {
    /** An unmodified client runs at most 10 catch-up ticks after a freeze (500 ms). 50 ms is spare. */
    public static final double SLACK_MS = 550;
    /** Tolerated clock error between client and server: 0.5 percent. */
    public static final double CLOCK_RATE = 0.995;

    private TimerRule() {
    }

    public static <T> T advance(Arith<T> m, T clock, T tickMs, T confirmedPingSentAt) {
        return m.max(m.add(clock, m.mul(tickMs, m.of(CLOCK_RATE))), confirmedPingSentAt);
    }

    public static boolean tooFast(double clock, double now) {
        return clock > now + SLACK_MS;
    }
}
