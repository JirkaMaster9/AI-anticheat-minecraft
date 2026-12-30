package io.github.jirkamaster9.anticheat.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Compares how a player turns in a fight with how the same player turns outside of fights.
 *
 * <p>Outside of fights it learns the size of the player's mouse steps. In a fight it counts ticks whose turn is not a
 * whole number of those steps. It alarms only when the same steps show up again after the fight, so a changed
 * sensitivity, and a mouse or trackpad without steps, cause no alarm.
 */
public final class MouseStepDetector {
    /** A tick belongs to a fight up to this long after an attack. */
    public static final int FIGHT = 10;
    /** A tick is peaceful from this long after an attack. */
    public static final int PEACE = 20;
    /** Axis turns needed to learn the steps. */
    public static final int LEARN = 100;
    /** A spyglass makes steps eight times smaller, so eighths of a step also count as fitting. */
    public static final int PARTS = 8;
    private static final double LARGEST_TURN = 30;

    private final BinomialRule rule = HumanLimits.MOUSE_STEP.newRule();
    private final List<MouseGrid.Turn> peace = new ArrayList<>();
    private final List<MouseGrid.Turn> fight = new ArrayList<>();
    private MouseGrid grid;
    private int fightTicks;
    private int pending;

    /**
     * Records one client tick.
     *
     * @return how many suspicious windows were just confirmed
     */
    public int tick(float lastYaw, float lastPitch, float yaw, float pitch, int sinceAttack) {
        boolean fighting = sinceAttack <= FIGHT;
        if (!fighting && sinceAttack < PEACE) {
            return 0;
        }
        List<MouseGrid.Turn> turns = new ArrayList<>(2);
        add(turns, lastYaw, yaw);
        // At straight up or down the client cuts the turn off.
        if (Math.abs(lastPitch) < 90 && Math.abs(pitch) < 90) {
            add(turns, lastPitch, pitch);
        }
        if (turns.isEmpty()) {
            return 0;
        }
        if (fighting) {
            this.fight(turns);
            return 0;
        }
        this.peace.addAll(turns);
        return this.peace.size() >= LEARN ? this.learn() : 0;
    }

    private static void add(List<MouseGrid.Turn> turns, float from, float to) {
        double size = Math.abs((double) to - from);
        if (size > 0 && size <= LARGEST_TURN) {
            turns.add(new MouseGrid.Turn(size, MouseStepRule.rounding(from, to)));
        }
    }

    private void fight(List<MouseGrid.Turn> turns) {
        if (this.grid == null) {
            return;
        }
        MouseGrid parts = this.grid.divide(PARTS);
        boolean judged = false;
        boolean off = false;
        for (MouseGrid.Turn turn : turns) {
            MouseGrid.Fit fit = parts.fit(turn);
            judged |= fit != MouseGrid.Fit.UNKNOWN;
            off |= fit == MouseGrid.Fit.NO;
        }
        if (!judged) {
            return;
        }
        this.fight.addAll(turns);
        boolean alarm = this.rule.record(off);
        if (++this.fightTicks < HumanLimits.MOUSE_STEP.window) {
            return;
        }
        // Turns with steps of another size mean a zoom or a new sensitivity, not a machine.
        if (alarm && MouseGrid.find(this.fight) == null) {
            this.pending++;
            // Only turns from after this window may confirm it.
            this.peace.clear();
        }
        this.fight.clear();
        this.fightTicks = 0;
    }

    private int learn() {
        MouseGrid found = MouseGrid.find(this.peace);
        this.peace.clear();
        int confirmed = 0;
        if (this.grid != null && found != null && found.matches(this.grid)) {
            confirmed = this.pending;
        } else {
            this.rule.reset();
            this.fight.clear();
            this.fightTicks = 0;
        }
        this.pending = 0;
        this.grid = found;
        return confirmed;
    }

    /** The learned step, or null. */
    public MouseGrid grid() {
        return this.grid;
    }
}
