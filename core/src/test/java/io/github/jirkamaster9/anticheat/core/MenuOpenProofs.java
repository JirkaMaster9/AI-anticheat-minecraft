package io.github.jirkamaster9.anticheat.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tries every reachable combination of client, network and rule, so this is a proof for the model below.
 *
 * <p>Model of an unmodified client: it clicks in a menu only while one is open, and acts in the world only while none
 * is. It closes a menu with a message. A close from the server takes the menu away silently. Both directions deliver
 * in order. Messages on the way are counted up to {@link #MOST}, and the server sends no more while the way is full.
 */
class MenuOpenProofs {
    private static final int MOST = 5;

    /** toClient holds closes (C) and opens (O). toServer holds clicks (K), closes (X), actions (A) and seen closes (S). */
    private record World(boolean menu, String toClient, String toServer, int unseen, int rule) {
    }

    @Test
    @DisplayName("Menu open: in every reachable state, no unmodified client ever trips the check")
    void sound() {
        Set<World> seen = new HashSet<>();
        ArrayDeque<World> todo = new ArrayDeque<>();
        add(new World(false, "", "", 0, new MenuOpenRule().state()), seen, todo);
        int actions = 0;
        while (!todo.isEmpty()) {
            World w = todo.poll();
            if (w.toServer.length() < MOST) {
                // The client opens its own inventory, clicks, closes, or acts in the world.
                if (w.menu) {
                    add(new World(true, w.toClient, w.toServer + "K", w.unseen, w.rule), seen, todo);
                    add(new World(false, w.toClient, w.toServer + "X", w.unseen, w.rule), seen, todo);
                } else {
                    add(new World(true, w.toClient, w.toServer, w.unseen, w.rule), seen, todo);
                    add(new World(false, w.toClient, w.toServer + "A", w.unseen, w.rule), seen, todo);
                }
                if (!w.toClient.isEmpty()) {
                    boolean close = w.toClient.charAt(0) == 'C';
                    add(new World(!close, w.toClient.substring(1), close ? w.toServer + "S" : w.toServer, w.unseen, w.rule), seen, todo);
                }
            }
            if (w.toClient.length() < MOST) {
                add(new World(w.menu, w.toClient + "O", w.toServer, w.unseen, w.rule), seen, todo);
                if (w.unseen < MOST) {
                    MenuOpenRule rule = MenuOpenRule.of(w.rule);
                    rule.serverClosed();
                    add(new World(w.menu, w.toClient + "C", w.toServer, w.unseen + 1, rule.state()), seen, todo);
                }
            }
            if (!w.toServer.isEmpty()) {
                MenuOpenRule rule = MenuOpenRule.of(w.rule);
                int unseen = w.unseen;
                switch (w.toServer.charAt(0)) {
                    case 'K' -> rule.menuClicked();
                    case 'X' -> rule.clientClosed();
                    case 'S' -> {
                        // Only the answer to the newest close counts.
                        if (--unseen == 0) {
                            rule.serverCloseSeen();
                        }
                    }
                    default -> {
                        actions++;
                        assertFalse(rule.acted(), () -> "false alarm in " + w);
                    }
                }
                add(new World(w.menu, w.toClient, w.toServer.substring(1), unseen, rule.state()), seen, todo);
            }
        }
        assertTrue(actions > 1000, "the model must reach many actions");
        System.out.println(seen.size() + " states, " + actions + " actions");
    }

    private static void add(World world, Set<World> seen, ArrayDeque<World> todo) {
        if (seen.add(world)) {
            todo.add(world);
        }
    }

    @Test
    @DisplayName("Menu open: from every state without a server close on its way, a click and then an action is caught")
    void catchesActionAfterClick() {
        for (int state = 0; state < 2; state++) {
            MenuOpenRule rule = MenuOpenRule.of(state);
            rule.menuClicked();
            assertTrue(rule.acted());
        }
    }
}
