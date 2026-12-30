package io.github.jirkamaster9.anticheat.core;

/**
 * The assumptions about people behind the human-input checks. Each one says: whatever happened before, a person's
 * action looks machine-like with at most this chance. They are deliberately generous. They are not proved.
 */
public enum HumanLimits {
    /** Two clicks in a row are the same number of client ticks apart as the two before them. */
    CLICK_RHYTHM(200, 850, 9),
    /** After a totem saved a player in the middle of a fight, the next one is in the off hand by {@link ReactionRule}. */
    AUTO_TOTEM(14, 100, 9),
    /** Two armour slots are filled by separate clicks, or a broken piece is replaced, by {@link ReactionRule}. */
    AUTO_ARMOR(16, 200, 9),
    /** After a meal, the player is back on the previous hotbar slot in the very tick in which the meal ended. */
    AUTO_EAT(40, 400, 9),
    /** While the target moves, the crosshair is within 0.15 degrees of the target's exact centre line. */
    AIM_PRECISION(40, 350, 9),
    /** The view jumps 40 degrees or more onto a target in the tick of a hit, then straight back. */
    AIM_SNAP(20, 100, 9),
    /** The view jumps 40 degrees or more in the tick of a placement, then straight back. */
    PLACE_SNAP(20, 100, 9),
    /** In a fight, a turn does not fit the mouse steps that the player shows before and after the fight. */
    MOUSE_STEP(40, 100, 9),
    /** The delay at the start of a fight is well above all nine calm windows before it. See FightLagRule. */
    FIGHT_LAG(20, 200, 9);

    /** Number of actions in one window. */
    public final int window;
    /** Assumed largest chance per action, in thousandths. */
    public final int chancePerMille;
    /** The false alarm limit per window is 10 to the power of minus this. */
    public final int alarmExponent;

    HumanLimits(int window, int chancePerMille, int alarmExponent) {
        this.window = window;
        this.chancePerMille = chancePerMille;
        this.alarmExponent = alarmExponent;
    }

    public BinomialRule newRule() {
        return new BinomialRule(this.window, this.chancePerMille, this.alarmExponent);
    }
}
