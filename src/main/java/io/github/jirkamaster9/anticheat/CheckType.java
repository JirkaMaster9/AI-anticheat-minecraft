package io.github.jirkamaster9.anticheat;

/** Every check, in one of the two parts of the anti-cheat. */
public enum CheckType {
    // Part 1: things an unmodified client cannot do.
    SPEED(Part.MODIFIED_CLIENT, "moves faster than the game allows"),
    FLY(Part.MODIFIED_CLIENT, "rises or hovers against gravity"),
    ELYTRA(Part.MODIFIED_CLIENT, "glides faster than the game allows"),
    NO_SLOW(Part.MODIFIED_CLIENT, "keeps full speed while using an item"),
    NO_FALL(Part.MODIFIED_CLIENT, "claims to be on the ground in the air"),
    VELOCITY(Part.MODIFIED_CLIENT, "ignores knockback"),
    TIMER(Part.MODIFIED_CLIENT, "runs the game faster than real time"),
    VEHICLE_FLY(Part.MODIFIED_CLIENT, "rises or hovers with a vehicle"),
    VEHICLE_SPEED(Part.MODIFIED_CLIENT, "moves a vehicle faster than the game allows"),
    VEHICLE_JUMP(Part.MODIFIED_CLIENT, "jumps with a mount without charging"),
    SPRINT(Part.MODIFIED_CLIENT, "sprints without moving forward"),
    REACH(Part.MODIFIED_CLIENT, "hits from too far away"),
    HITBOX(Part.MODIFIED_CLIENT, "hits a target it is not looking at"),
    WALL_HIT(Part.MODIFIED_CLIENT, "hits through solid blocks"),
    KILL_AURA(Part.MODIFIED_CLIENT, "attacks in a way the game cannot"),
    FAST_BREAK(Part.MODIFIED_CLIENT, "breaks blocks too fast"),
    BLOCK_REACH(Part.MODIFIED_CLIENT, "uses blocks from too far away"),
    BLOCK_AIM(Part.MODIFIED_CLIENT, "uses blocks it is not looking at"),
    IMPOSSIBLE_PLACE(Part.MODIFIED_CLIENT, "places against air or a hidden face"),
    PLACE_AIM(Part.MODIFIED_CLIENT, "clicks a point it is not looking at"),
    MULTI_PLACE(Part.MODIFIED_CLIENT, "uses several blocks in one tick"),
    TOWER(Part.MODIFIED_CLIENT, "builds upward faster than jumping allows"),
    USE_AND_DIG(Part.MODIFIED_CLIENT, "mines while eating or using an item"),
    INVENTORY_MOVE(Part.MODIFIED_CLIENT, "walks while clicking in a menu"),
    MENU_SPEED(Part.MODIFIED_CLIENT, "moves items faster than a cursor can travel"),
    BAD_PACKETS(Part.MODIFIED_CLIENT, "sends messages the game never sends"),
    PACKET_ORDER(Part.MODIFIED_CLIENT, "sends messages in an impossible order"),
    PACKET_FLOOD(Part.MODIFIED_CLIENT, "floods the server with messages"),

    // Part 2: statistics about how people play. Evidence, not certainty.
    CLICK_RATE(Part.HUMAN_INPUT, "clicks faster than a person can sustain"),
    CLICK_RHYTHM(Part.HUMAN_INPUT, "clicks with a machine's rhythm"),
    AUTO_TOTEM(Part.HUMAN_INPUT, "replaces used totems faster than a person can react"),
    AUTO_ARMOR(Part.HUMAN_INPUT, "puts on armour faster than a person can click"),
    AUTO_EAT(Part.HUMAN_INPUT, "switches to food and back with a machine's timing"),
    AIM_PRECISION(Part.HUMAN_INPUT, "aims with a machine's precision"),
    AIM_SNAP(Part.HUMAN_INPUT, "snaps to targets and back"),
    PLACE_SNAP(Part.HUMAN_INPUT, "snaps to place a block and back"),
    MENU_LEAP(Part.HUMAN_INPUT, "jumps between far menu slots too quickly"),
    MENU_RHYTHM(Part.HUMAN_INPUT, "clicks menu slots with a machine's rhythm"),
    MOUSE_STEP(Part.HUMAN_INPUT, "turns by amounts its own mouse cannot make");

    public enum Part {
        MODIFIED_CLIENT, HUMAN_INPUT
    }

    public final Part part;
    public final String description;

    CheckType(Part part, String description) {
        this.part = part;
        this.description = description;
    }

    public String id() {
        return this.name().toLowerCase(java.util.Locale.ROOT);
    }
}
