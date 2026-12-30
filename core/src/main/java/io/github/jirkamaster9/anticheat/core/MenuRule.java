package io.github.jirkamaster9.anticheat.core;

/**
 * How fast one cursor can work through the slots of a menu.
 *
 * <p>The rule keeps the earliest moment at which the newest slot can have been reached. That moment moves on by
 * {@link #SLOT_MS} per new slot. It is never before {@code notBefore}, a time that the slot was certainly not reached
 * before. If the earliest possible moment is still to come, no single cursor did this.
 */
public final class MenuRule {
    /**
     * A person's cursor needs this long per new slot, 83 slots a second. This is an assumption about hands, chosen
     * for the fastest case: holding shift and dragging across full rows with a mouse helper mod.
     */
    public static final double SLOT_MS = 12;
    /** One flick may be this much faster, so a row of nine slots can take as little as 58 ms. */
    public static final double FLICK_MS = 50;

    /** A leap is a jump over at least this many menu pixels, five slots. */
    public static final double LEAP_PIXELS = 90;
    /** A leap is quick when the click after it comes at most this many client ticks later. */
    public static final int QUICK_TICKS = 2;
    /** Rhythm looks at gaps from here on. Shorter ones happen while dragging and say nothing. */
    public static final int RHYTHM_MIN_TICKS = 2;
    public static final int RHYTHM_MAX_TICKS = 10;

    /** Assumption: whatever happened before, a person makes a leap quick with at most this chance, in thousandths. */
    public static final int LEAP_CHANCE = 350;
    public static final int LEAP_WINDOW = 30;
    /** Assumption: whatever happened before, a gap equals the one before it with at most this chance, in thousandths. */
    public static final int RHYTHM_CHANCE = 700;
    public static final int RHYTHM_WINDOW = 100;
    /** The false alarm limit per window is 10 to the power of minus this. */
    public static final int ALARM_EXPONENT = 9;

    private MenuRule() {
    }

    public static <T> T earliest(Arith<T> m, T earliestBefore, T notBefore) {
        return m.max(m.add(earliestBefore, m.of(SLOT_MS)), notBefore);
    }

    public static boolean tooFast(double earliest, double now) {
        return earliest > now + FLICK_MS;
    }

    public static BinomialRule leaps() {
        return new BinomialRule(LEAP_WINDOW, LEAP_CHANCE, ALARM_EXPONENT);
    }

    public static BinomialRule rhythm() {
        return new BinomialRule(RHYTHM_WINDOW, RHYTHM_CHANCE, ALARM_EXPONENT);
    }
}
