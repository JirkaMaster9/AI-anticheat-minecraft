package io.github.jirkamaster9.anticheat.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** An interval that contains the size of one mouse step, in degrees. */
public record MouseGrid(double low, double high) {
    /** One turn around one axis in one tick: its size in degrees, and the most that rounding can have changed it. */
    public record Turn(double size, double rounding) {
    }

    public enum Fit {
        YES, NO, UNKNOWN
    }

    private static final DoubleArith M = DoubleArith.INSTANCE;
    /** Vanilla steps lie between 0.0096 and 0.6144 degrees. Zoom mods can make them smaller. */
    private static final double SMALLEST = 0.001;
    private static final double LARGEST = 0.615;
    private static final int BASES = 8;
    private static final int MOST_COUNTS = 64;
    private static final int LEAST_JUDGED = 30;
    /** Room for the rounding of this class's own divisions. */
    private static final double PAD = 1e-12;

    private double counts(Turn turn) {
        return Math.rint(turn.size / ((this.low + this.high) / 2));
    }

    public Fit fit(Turn turn) {
        double counts = this.counts(turn);
        if (MouseStepRule.vagueness(M, counts, this.low, this.high, turn.rounding) > 0) {
            return Fit.UNKNOWN;
        }
        return MouseStepRule.least(M, counts, this.low, turn.rounding) <= turn.size
            && turn.size <= MouseStepRule.most(M, counts, this.high, turn.rounding) ? Fit.YES : Fit.NO;
    }

    /** Uses a turn that fits to narrow the interval. The true step never falls out of it. */
    MouseGrid narrow(Turn turn) {
        double counts = this.counts(turn);
        if (counts < 1) {
            return this;
        }
        return new MouseGrid(Math.max(this.low, (turn.size - turn.rounding) / counts * (1 - PAD)),
            Math.min(this.high, (turn.size + turn.rounding) / counts * (1 + PAD)));
    }

    public MouseGrid divide(int parts) {
        return new MouseGrid(this.low / parts, this.high / parts);
    }

    /** Whether both can describe the same step. */
    public boolean matches(MouseGrid other) {
        return this.low <= other.high && other.low <= this.high;
    }

    /**
     * Finds the largest step that explains at least 95 percent of the turns.
     *
     * @return null when there is none, as with a trackpad, a smooth camera or a mouse that reports fractions
     */
    public static MouseGrid find(List<Turn> turns) {
        List<Turn> sorted = new ArrayList<>(turns);
        sorted.removeIf(turn -> turn.size < SMALLEST);
        sorted.sort(Comparator.comparingDouble(Turn::size));
        MouseGrid best = null;
        // Several starting points, because the smallest turn may be one of the few that do not fit.
        for (Turn base : sorted.subList(0, Math.min(BASES, sorted.size()))) {
            for (int counts = 1; counts <= MOST_COUNTS && base.size / counts >= SMALLEST; counts++) {
                double step = base.size / counts;
                if (step > LARGEST) {
                    continue;
                }
                if (best != null && step <= best.high) {
                    break;
                }
                double error = base.rounding / counts + step * PAD;
                MouseGrid grid = new MouseGrid(step - error, step + error).explain(sorted);
                if (grid != null) {
                    best = grid;
                    break;
                }
            }
        }
        return best;
    }

    /** From small turns to large ones, because small ones can be judged while the interval is still wide. */
    private MouseGrid explain(List<Turn> sorted) {
        MouseGrid grid = this;
        int judged = 0;
        int misses = 0;
        for (Turn turn : sorted) {
            switch (grid.fit(turn)) {
                case YES -> {
                    judged++;
                    grid = grid.narrow(turn);
                }
                case NO -> {
                    judged++;
                    misses++;
                }
                case UNKNOWN -> {
                }
            }
            if (misses * 20 > sorted.size()) {
                return null;
            }
        }
        return judged >= LEAST_JUDGED && misses * 20 <= judged ? grid : null;
    }
}
