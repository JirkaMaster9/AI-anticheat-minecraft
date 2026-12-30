package io.github.jirkamaster9.anticheat.proofs;

import static io.github.jirkamaster9.anticheat.core.OrderRule.Step.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jirkamaster9.anticheat.core.OrderRule;
import io.github.jirkamaster9.anticheat.core.OrderRule.Pair;
import io.github.jirkamaster9.anticheat.core.OrderRule.Step;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Packet order theorems.
 *
 * <p>Assumption: {@link #CLIENT} contains every order in which the unmodified 1.21.11 client can send these messages.
 * It was copied by hand from {@code Minecraft.runTick}, {@code tick}, {@code handleKeybinds}, {@code startAttack},
 * {@code startUseItem} and {@code continueAttack}, from {@code MultiPlayerGameMode}, and from {@code LocalPlayer.tick}
 * and {@code aiStep}. All of them run on one thread and the connection keeps the order.
 */
class OrderProofs {
    /** Places in the client's code. The number is the highest value the rule can have reached there. */
    private enum At {
        /** Answers to the server, menus, and the slot update at the start of {@code Minecraft.tick}. */
        BETWEEN(0),
        SWAP_KEY(10),
        DROP_KEY(20),
        /** The attack key on a block. The slot was not necessarily sent yet. */
        MINE_KEY(35),
        /** The attack key on an entity, or with a spear. The slot was sent just before. */
        ATTACK_KEY(40),
        USE_KEY(50),
        /** Use was let go. Waiting attack and use clicks are thrown away. */
        RELEASED(65),
        /** {@code continueAttack}, with the slot not yet sent or already sent. */
        MINE_ON(35),
        MINE_ON_SENT(65),
        AI_STEP(80),
        INPUT_SENT(90),
        WALK_SPRINT_SENT(100),
        RIDER_TURNED(95),
        RIDER_SPRINT_SENT(100),
        DONE(110);

        final double most;

        At(double most) {
            this.most = most;
        }
    }

    /** One possible action. Without a message it is only a move to the next place in the code. */
    private record Edge(At from, Step sends, At to) {
    }

    private static final List<Edge> CLIENT = new ArrayList<>();

    private static void loop(At at, Step... steps) {
        for (Step step : steps) {
            CLIENT.add(new Edge(at, step, at));
        }
    }

    private static void go(At from, At... next) {
        for (At to : next) {
            CLIENT.add(new Edge(from, null, to));
        }
    }

    private static void send(At from, Step step, At to) {
        CLIENT.add(new Edge(from, step, to));
    }

    static {
        loop(At.BETWEEN, PONG, TELEPORT_CONFIRM, MENU_CLICK, CLOSE_MENU, SWING, VEHICLE_MOVE, SLOT);
        go(At.BETWEEN, At.SWAP_KEY);
        loop(At.SWAP_KEY, SWAP_HANDS);
        go(At.SWAP_KEY, At.DROP_KEY);
        loop(At.DROP_KEY, DROP, SWING);
        // Either the player was using an item, or the attack, use and pick keys are read. Never both.
        go(At.DROP_KEY, At.MINE_KEY, At.MINE_ON);
        send(At.DROP_KEY, SLOT, At.DROP_KEY);
        send(At.DROP_KEY, RELEASE, At.RELEASED);
        go(At.DROP_KEY, At.ATTACK_KEY);
        loop(At.MINE_KEY, DIG, SWING);
        loop(At.ATTACK_KEY, ATTACK, STAB, SWING);
        // Picking a block does not send the slot, so the slot may still follow it.
        loop(At.MINE_KEY, PICK);
        send(At.MINE_KEY, SLOT, At.USE_KEY);
        go(At.MINE_KEY, At.USE_KEY, At.MINE_ON);
        go(At.ATTACK_KEY, At.USE_KEY);
        loop(At.USE_KEY, USE, SWING, PICK);
        go(At.USE_KEY, At.MINE_ON_SENT);
        go(At.RELEASED, At.MINE_ON_SENT);
        send(At.MINE_ON, SLOT, At.MINE_ON_SENT);
        loop(At.MINE_ON, DIG, SWING);
        loop(At.MINE_ON_SENT, DIG, SWING);
        go(At.MINE_ON, At.AI_STEP);
        go(At.MINE_ON_SENT, At.AI_STEP);
        // With a menu open the keys are skipped.
        go(At.BETWEEN, At.AI_STEP);
        loop(At.AI_STEP, ABILITIES, RIDING_JUMP, GLIDE, CLOSE_MENU);
        go(At.AI_STEP, At.INPUT_SENT);
        send(At.AI_STEP, INPUT, At.INPUT_SENT);
        // On foot: sprint, then movement.
        send(At.INPUT_SENT, SPRINT, At.WALK_SPRINT_SENT);
        send(At.INPUT_SENT, MOVE, At.DONE);
        send(At.INPUT_SENT, TURN, At.DONE);
        send(At.WALK_SPRINT_SENT, MOVE, At.DONE);
        send(At.WALK_SPRINT_SENT, TURN, At.DONE);
        // Riding: turn, then the vehicle, then sprint. In the air the turn is not recognised, so it may be missing.
        send(At.INPUT_SENT, TURN, At.RIDER_TURNED);
        go(At.INPUT_SENT, At.RIDER_TURNED);
        send(At.RIDER_TURNED, VEHICLE_MOVE, At.RIDER_TURNED);
        send(At.RIDER_TURNED, SPRINT, At.RIDER_SPRINT_SENT);
        go(At.WALK_SPRINT_SENT, At.DONE);
        go(At.RIDER_TURNED, At.DONE);
        go(At.RIDER_SPRINT_SENT, At.DONE);
        // From DONE the client sends "tick end", which sets the rule back to START.
    }

    @Test
    @DisplayName("Order: by induction, no unmodified client ever trips the check, whatever keys are pressed")
    void orderIsSound() {
        assertTrue(OrderRule.START <= At.BETWEEN.most);
        for (Edge edge : CLIENT) {
            try (Prover p = new Prover()) {
                // Induction hypothesis: the rule's value is at most the number of the place in the code.
                var place = p.real("place");
                p.assume(p.le(place, p.of(edge.from.most)));
                if (edge.sends == null) {
                    p.prove(p.le(place, p.of(edge.to.most)));
                } else {
                    var late = OrderRule.lateness(p, place, p.of(edge.sends.latest));
                    var next = OrderRule.advance(p, place, p.of(edge.sends.reached));
                    p.prove(p.and(p.le(late, p.of(0)), p.le(next, p.of(edge.to.most))));
                }
            } catch (AssertionError e) {
                throw new AssertionError("The client does this but the rule forbids it: " + edge, e);
            }
        }
    }

    @Test
    @DisplayName("Order: a forbidden order is caught whatever else is sent before it or in between")
    void orderHasNoEscape() {
        for (Step first : Step.values()) {
            for (Step second : Step.values()) {
                if (first.reached <= second.latest) {
                    continue;
                }
                try (Prover p = new Prover()) {
                    // Any history before the first message, and any messages between the two.
                    var before = p.real("before");
                    var between = p.real("between");
                    var place = OrderRule.advance(p, OrderRule.advance(p, before, p.of(first.reached)), between);
                    p.prove(p.lt(p.of(0), OrderRule.lateness(p, place, p.of(second.latest))));
                }
            }
        }
    }

    @Test
    @DisplayName("Order: attacks, item use, slot changes, menu clicks and ping answers after the movement are all caught")
    void cheatsAreCovered() {
        for (Step moved : List.of(MOVE, TURN, SPRINT, INPUT)) {
            for (Step action : List.of(ATTACK, STAB, USE, DIG, SLOT, SWAP_HANDS, DROP, RELEASE, SWING, MENU_CLICK, PONG,
                TELEPORT_CONFIRM, INPUT)) {
                assertForbidden(moved, action);
            }
        }
        // Switch to a weapon or block, act, and switch back before anyone sees it.
        assertForbidden(ATTACK, SLOT);
        assertForbidden(STAB, SLOT);
        assertForbidden(USE, SLOT);
        // Act with a menu while fighting.
        assertForbidden(ATTACK, MENU_CLICK);
        assertForbidden(USE, MENU_CLICK);
        // Stop using, hit, and use again at once.
        assertForbidden(RELEASE, ATTACK);
        assertForbidden(RELEASE, USE);
        assertForbidden(USE, ATTACK);
        // Fake movement for a critical hit, and a sprint reset for more knockback.
        assertForbidden(MOVE, ATTACK);
        assertForbidden(SPRINT, SPRINT);
    }

    private static void assertForbidden(Step first, Step second) {
        assertTrue(first.reached > second.latest, first + " then " + second + " should be caught");
    }

    /**
     * Walks through the whole client model and compares it with the rule. Each order of two messages that the client
     * cannot produce must be caught, except for the listed ones.
     */
    @Test
    @DisplayName("Order: the impossible orders that the rule lets through are exactly the listed ones")
    void knownGaps() {
        Map<Step, Set<Step>> possible = new EnumMap<>(Step.class);
        for (Edge first : CLIENT) {
            if (first.sends != null) {
                possible.computeIfAbsent(first.sends, step -> EnumSet.noneOf(Step.class)).addAll(sentFrom(first.to));
            }
        }
        assertEquals(EnumSet.allOf(Step.class), possible.keySet(), "every message has a place in the client model");
        Set<String> gaps = new TreeSet<>();
        for (Step first : Step.values()) {
            for (Step second : Step.values()) {
                boolean caught = first.reached > second.latest;
                boolean canHappen = possible.get(first).contains(second);
                assertTrue(!(caught && canHappen), first + " then " + second + " is normal but forbidden");
                if (!caught && !canHappen) {
                    gaps.add(first + ">" + second);
                }
            }
        }
        assertEquals(GAPS, gaps);
    }

    /**
     * Two movements in one tick are left to BAD_PACKETS, because answers to the server look like movements. The others
     * are orders that no known cheat needs, and catching them would need more state.
     */
    private static final Set<String> GAPS = new TreeSet<>(List.of(
        "MOVE>MOVE", "MOVE>TURN", "TURN>MOVE", "TURN>TURN",
        "DIG>ATTACK", "DIG>STAB",
        "ABILITIES>SWING", "GLIDE>SWING", "RIDING_JUMP>SWING",
        "PICK>ATTACK", "PICK>DROP", "PICK>MENU_CLICK", "PICK>PONG", "PICK>RELEASE", "PICK>STAB", "PICK>SWAP_HANDS",
        "PICK>TELEPORT_CONFIRM"));

    private static Set<Step> sentFrom(At start) {
        Set<Step> result = EnumSet.noneOf(Step.class);
        Set<At> seen = EnumSet.of(start);
        ArrayDeque<At> open = new ArrayDeque<>(seen);
        while (!open.isEmpty()) {
            At at = open.poll();
            for (Edge edge : CLIENT) {
                if (edge.from == at) {
                    if (edge.sends != null) {
                        result.add(edge.sends);
                    }
                    if (seen.add(edge.to)) {
                        open.add(edge.to);
                    }
                }
            }
        }
        return result;
    }

    @Test
    @DisplayName("Order: a pair is accepted only when its second half comes next")
    void pairs() {
        for (Pair owed : Pair.values()) {
            try (Prover p = new Prover()) {
                var got = p.real("got");
                var mismatch = OrderRule.mismatch(p, p.of(owed.code), got);
                p.prove(owed == Pair.NONE ? p.eq(mismatch, p.of(0))
                    : p.z3.mkIff(p.eq(mismatch, p.of(0)), p.eq(got, p.of(owed.code))));
            }
        }
    }
}
