package io.github.jirkamaster9.anticheat.core;

/**
 * Detects mining while eating or using an item.
 *
 * <p>The client starts no digging while it uses an item. The server's view of "using" can be ahead of the client's, so
 * the rule waits for the answer to the first ping sent after the use began. {@code UseProofs} tries every order of
 * messages.
 */
public final class UseRule {
    public static final int NOT_USING = -1;

    private UseRule() {
    }

    /** Call before every packet and at the end of every server tick. Returns the new value of {@code startedAt}. */
    public static int observe(int startedAt, boolean using, int nextPing) {
        if (!using) {
            return NOT_USING;
        }
        return startedAt == NOT_USING ? nextPing : startedAt;
    }

    /** Whether an unmodified client could not have started to dig now. */
    public static boolean digImpossible(int startedAt, int confirmedPing) {
        return startedAt != NOT_USING && confirmedPing >= startedAt;
    }
}
