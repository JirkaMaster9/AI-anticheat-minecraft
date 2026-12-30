package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jirkamaster9.anticheat.core.UseRule;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Mining while using an item, proved by visiting every state that client, server and network can reach.
 *
 * <p>Model of 1.21.11. The client digs only while it is not using an item. It starts using on its own or when the
 * server's flag says so, and stops on release, on the server's flag and on the "finished" message. The server handles
 * packets first, then sends the flag if it was written, then may finish the meal, then sends the ping. Messages keep
 * their order in each direction. The search has no limit on time. It limits the messages under way to
 * {@link #IN_FLIGHT} each way. Assumed: nothing but these messages changes the item in the hand.
 */
class UseProofs {
    private static final int IN_FLIGHT = 5;
    /** Ping ids are kept relative to the next one, so the number of states is finite. */
    private static final int NEXT = 1000;
    private static final int OLDEST = NEXT - 2 * IN_FLIGHT - 2;

    /**
     * @param down server to client: T and F the flag, E finished eating, P ping
     * @param up client to server: U use, R release, S switch to an equal stack, D dig, A ping answer
     */
    private record State(boolean client, boolean server, boolean dirty, int startedAt, String down, String up) {
        int confirmed() {
            return NEXT - 1 - (int) (this.down + this.up).chars().filter(c -> c == 'P' || c == 'A').count();
        }
    }

    private final Set<State> seen = new HashSet<>();
    private final ArrayDeque<State> open = new ArrayDeque<>();

    private void add(State s) {
        if (s.down.length() <= IN_FLIGHT && s.up.length() <= IN_FLIGHT && this.seen.add(s)) {
            this.open.add(s);
        }
    }

    /** Returns whether some reachable dig by an unmodified client breaks the rule. */
    private boolean falseAlarmPossible(BiPredicate<Integer, Integer> digImpossible) {
        this.seen.clear();
        this.add(new State(false, false, false, UseRule.NOT_USING, "", ""));
        while (!this.open.isEmpty()) {
            State s = this.open.poll();
            this.clientMoves(s);
            this.serverTick(s, false);
            if (s.server) {
                this.serverTick(s, true);
            }
            if (!s.up.isEmpty() && this.serverPacket(s, digImpossible)) {
                this.open.clear();
                return true;
            }
        }
        return false;
    }

    private void clientMoves(State s) {
        if (s.client) {
            this.add(new State(false, s.server, s.dirty, s.startedAt, s.down, s.up + "R"));
            this.add(new State(true, s.server, s.dirty, s.startedAt, s.down, s.up + "S"));
        } else {
            this.add(new State(true, s.server, s.dirty, s.startedAt, s.down, s.up + "U"));
            // The client may think that it cannot eat now, and still send the message.
            this.add(new State(false, s.server, s.dirty, s.startedAt, s.down, s.up + "U"));
            this.add(new State(false, s.server, s.dirty, s.startedAt, s.down, s.up + "D"));
        }
        if (!s.down.isEmpty()) {
            char message = s.down.charAt(0);
            boolean client = message == 'T' || message == 'P' && s.client;
            this.add(new State(client, s.server, s.dirty, s.startedAt, s.down.substring(1), message == 'P' ? s.up + "A" : s.up));
        }
    }

    private void serverTick(State s, boolean finish) {
        String down = s.dirty ? s.down + (s.server ? "T" : "F") : s.down;
        boolean using = s.server && !finish;
        if (finish) {
            down += "E";
        }
        int startedAt = UseRule.observe(s.startedAt, using, NEXT);
        // The ping goes out, so every id moves one step into the past.
        startedAt = startedAt == UseRule.NOT_USING ? startedAt : Math.max(startedAt - 1, OLDEST);
        this.add(new State(s.client, using, finish, startedAt, down + "P", s.up));
    }

    private boolean serverPacket(State s, BiPredicate<Integer, Integer> digImpossible) {
        int startedAt = UseRule.observe(s.startedAt, s.server, NEXT);
        String up = s.up.substring(1);
        switch (s.up.charAt(0)) {
            case 'D' -> {
                if (digImpossible.test(startedAt, s.confirmed())) {
                    return true;
                }
                this.add(new State(s.client, s.server, s.dirty, startedAt, s.down, up));
            }
            case 'U' -> {
                this.add(new State(s.client, s.server, s.dirty, startedAt, s.down, up));
                this.add(new State(s.client, true, s.dirty || !s.server, startedAt, s.down, up));
            }
            case 'R', 'S' -> this.add(new State(s.client, false, s.dirty || s.server, startedAt, s.down, up));
            default -> this.add(new State(s.client, s.server, s.dirty, startedAt, s.down, up));
        }
        return false;
    }

    @Test
    @DisplayName("Use: in every reachable order of messages, no unmodified client is flagged for mining while eating")
    void useIsSound() {
        assertFalse(this.falseAlarmPossible(UseRule::digImpossible));
        assertTrue(this.seen.size() > 10_000, "only " + this.seen.size() + " states");
        // The search must reach the case that the rule is about, or the result would mean nothing.
        assertTrue(this.seen.stream().anyMatch(s -> UseRule.digImpossible(s.startedAt, s.confirmed())));
    }

    @Test
    @DisplayName("Use: waiting one ping less would flag unmodified clients, so the rule is as strict as it can be")
    void useIsTight() {
        assertTrue(this.falseAlarmPossible((started, confirmed) -> UseRule.digImpossible(started, confirmed + 1)));
    }

    @Test
    @DisplayName("Use: mining while eating is caught as soon as the first ping after the first bite is answered")
    void cheatIsCaught() {
        int started = UseRule.observe(UseRule.NOT_USING, true, 5);
        assertEquals(5, UseRule.observe(started, true, 9));
        assertFalse(UseRule.digImpossible(started, 4));
        assertTrue(UseRule.digImpossible(started, 5));
        assertFalse(UseRule.digImpossible(UseRule.observe(started, false, 9), 9));
    }
}
