package io.github.jirkamaster9.anticheat.test;

import java.util.Random;

/** Simulated network delay, counted in ticks and applied in both directions. */
public final class Lag {
    public static volatile int tick;
    /** Set once the player has joined. */
    public static volatile boolean fast;
    private static volatile int delay;
    private static volatile int jitter;
    private static final Random RANDOM = new Random(7);

    private Lag() {
    }

    public static void set(int delay, int jitter) {
        Lag.delay = delay;
        Lag.jitter = jitter;
    }

    public static synchronized int now() {
        return jitter == 0 ? delay : delay + RANDOM.nextInt(jitter + 1);
    }
}
