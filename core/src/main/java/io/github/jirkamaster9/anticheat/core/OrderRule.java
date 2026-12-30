package io.github.jirkamaster9.anticheat.core;

/**
 * The order of messages inside one client tick.
 *
 * <p>An unmodified client runs every tick through the same stations: answer the server and handle menus, then keys,
 * then the player's own movement, then "tick end". The rule gives each station a number and remembers the highest one
 * reached. A message that belongs to an earlier station cannot follow. Tick end starts over at {@link #START}.
 */
public final class OrderRule {
    public static final double START = 0;

    /** What a message proves about the client's place in its tick, and up to which place it can still be sent. */
    public enum Step {
        PONG("answered a ping", 0, 0),
        TELEPORT_CONFIRM("confirmed a teleport", 0, 0),
        MENU_CLICK("clicked in a menu", 0, 0),
        SWAP_HANDS("swapped hands", 10, 10),
        DROP("dropped an item", 20, 20),
        /** After this the client ignores attack and use clicks for the rest of the tick. */
        RELEASE("released an item", 65, 20),
        /** Sent before the first action that needs it. The slot cannot change again in the same tick. */
        SLOT("changed the held slot", 0, 35),
        /** Mining starts with the attack key but goes on after the use key. */
        DIG("mined", 35, 70),
        ATTACK("attacked", 40, 40),
        STAB("stabbed", 40, 40),
        USE("used an item", 50, 50),
        PICK("picked a block", 0, 60),
        SWING("swung", 0, 80),
        CLOSE_MENU("closed a menu", 0, 80),
        ABILITIES("changed flying", 80, 80),
        RIDING_JUMP("jumped with a mount", 80, 80),
        GLIDE("started gliding", 80, 80),
        INPUT("sent its movement keys", 90, 80),
        /** Only for a turn that is certainly the tick's own. A rider sends it before the vehicle's movement. */
        TURN("turned", 95, 110),
        VEHICLE_MOVE("moved a vehicle", 0, 95),
        SPRINT("changed sprinting", 100, 95),
        /** Only for a movement that is certainly the tick's own, and not the answer to a teleport. */
        MOVE("moved", 110, 110);

        public final String did;
        public final double reached;
        public final double latest;

        Step(String did, double reached, double latest) {
            this.did = did;
            this.reached = reached;
            this.latest = latest;
        }
    }

    /** Messages that the client always sends as a pair, with nothing in between. */
    public enum Pair {
        NONE(0), MAIN_HAND_SWING(1), TELEPORT_POSITION(2);

        public final double code;

        Pair(double code) {
            this.code = code;
        }
    }

    private OrderRule() {
    }

    /** Above zero when the client was already past the last place where it can send this. */
    public static <T> T lateness(Arith<T> m, T place, T latest) {
        return m.sub(place, latest);
    }

    public static <T> T advance(Arith<T> m, T place, T reached) {
        return m.max(place, reached);
    }

    /** Zero when nothing was owed or when the owed second half of a pair arrived. */
    public static <T> T mismatch(Arith<T> m, T owed, T got) {
        return m.mul(owed, m.sub(owed, got));
    }

    public static boolean tooLate(double place, Step step) {
        return lateness(DoubleArith.INSTANCE, place, step.latest) > 0;
    }

    public static double advance(double place, Step step) {
        return advance(DoubleArith.INSTANCE, place, step.reached);
    }

    public static boolean brokenPair(Pair owed, Pair got) {
        return mismatch(DoubleArith.INSTANCE, owed.code, got.code) != 0;
    }
}
