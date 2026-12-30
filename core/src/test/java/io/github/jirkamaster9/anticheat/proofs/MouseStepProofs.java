package io.github.jirkamaster9.anticheat.proofs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import io.github.jirkamaster9.anticheat.core.MouseGrid;
import io.github.jirkamaster9.anticheat.core.MouseStepDetector;
import io.github.jirkamaster9.anticheat.core.MouseStepRule;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Mouse steps, from {@code MouseHandler.turnPlayer} and {@code Entity.turn} of the 1.21.11 client.
 *
 * <p>Assumed: the mouse reports whole counts, the sensitivity stays the same, and at most {@link MouseStepRule#FRAMES}
 * frames per tick move the view. Players who break the first two are covered by the simulations below, not by a proof.
 * That at most one honest fight tick in ten breaks the assumptions is a statement about people (see HumanLimits).
 */
class MouseStepProofs {
    /** A true step inside the interval, a true count, and a turn that differs from their product only by rounding. */
    private static final class Honest implements AutoCloseable {
        final Prover p = new Prover();
        final RealExpr low = this.p.real("low", 0.0001, 0.7);
        final RealExpr high = this.p.real("high", 0.0001, 0.7);
        final RealExpr step = this.p.real("step", 0.0001, 0.7);
        final RealExpr rounding = this.p.real("rounding", 0, 0.1);
        final RealExpr turn = this.p.real("turn", 0, 31);
        final ArithExpr<RealSort> counts;

        Honest(ArithExpr<RealSort> fixed) {
            this.counts = fixed == null ? this.p.real("counts", 0, 1_000_000) : fixed;
            this.p.assume(this.p.le(this.low, this.step));
            this.p.assume(this.p.le(this.step, this.high));
            ArithExpr<RealSort> exact = this.p.mul(this.counts, this.step);
            this.p.assume(this.p.le(this.p.sub(exact, this.rounding), this.turn));
            this.p.assume(this.p.le(this.turn, this.p.add(exact, this.rounding)));
        }

        @Override
        public void close() {
            this.p.close();
        }
    }

    @Test
    @DisplayName("Mouse steps: a real mouse turn always lies between the least and the most its count explains")
    void honestTurnFits() {
        try (Honest h = new Honest(null)) {
            h.p.prove(h.p.and(h.p.le(MouseStepRule.least(h.p, h.counts, h.low, h.rounding), h.turn),
                h.p.le(h.turn, MouseStepRule.most(h.p, h.counts, h.high, h.rounding))));
        }
    }

    @Test
    @DisplayName("Mouse steps: when a turn is judged, the count the server works out is the true count")
    void countIsRight() {
        try (Honest h = new Honest(null)) {
            Prover p = h.p;
            // The server takes the whole number nearest to turn / middle.
            RealExpr guess = p.real("guess", 0, 1_000_000);
            ArithExpr<RealSort> middle = p.mul(p.of(0.5), p.add(h.low, h.high));
            ArithExpr<RealSort> half = p.mul(p.of(0.5), middle);
            p.assume(p.le(p.sub(p.mul(guess, middle), half), h.turn));
            p.assume(p.le(h.turn, p.add(p.mul(guess, middle), half)));
            p.assume(p.le(MouseStepRule.vagueness(p, guess, h.low, h.high, h.rounding), p.of(0)));
            // Two different whole numbers differ by at least one, so less than one means equal.
            p.prove(p.and(p.lt(p.sub(guess, h.counts), p.of(1)), p.lt(p.sub(h.counts, guess), p.of(1))));
        }
    }

    @Test
    @DisplayName("Mouse steps: narrowing the interval never loses the true step")
    void narrowingKeepsStep() {
        try (Honest h = new Honest(null)) {
            Prover p = h.p;
            p.assume(p.le(p.of(1), h.counts));
            RealExpr low = p.real("newLow");
            RealExpr high = p.real("newHigh");
            p.assume(p.eq(p.mul(h.counts, low), p.sub(h.turn, h.rounding)));
            p.assume(p.eq(p.mul(h.counts, high), p.add(h.turn, h.rounding)));
            p.prove(p.and(p.le(low, h.step), p.le(h.step, high)));
        }
    }

    @Test
    @DisplayName("Mouse steps: at most a fifth of all angles fit by accident when a turn is judged")
    void luckIsLimited() {
        try (Prover p = new Prover()) {
            RealExpr low = p.real("low", 0.0001, 0.7);
            RealExpr high = p.real("high", 0.0001, 0.7);
            RealExpr counts = p.real("counts", 0, 1_000_000);
            RealExpr rounding = p.real("rounding", 0, 0.1);
            p.assume(p.le(low, high));
            p.assume(p.le(MouseStepRule.vagueness(p, counts, low, high, rounding), p.of(0)));
            ArithExpr<RealSort> fitting = p.sub(MouseStepRule.most(p, counts, high, rounding),
                MouseStepRule.least(p, counts, low, rounding));
            // Neighbouring counts are at least one low step apart.
            p.prove(p.le(fitting, p.mul(p.of(0.2), low)));
        }
    }

    @Test
    @DisplayName("Mouse steps: a cheat whose angles ignore the steps fails a window with a chance above 99.999 percent")
    void cheatIsCaught() {
        HumanLimits limit = HumanLimits.MOUSE_STEP;
        int threshold = BinomialRule.threshold(limit.window, limit.chancePerMille, limit.alarmExponent);
        double caught = 0;
        for (int k = threshold; k <= limit.window; k++) {
            double ways = 1;
            for (int i = 0; i < k; i++) {
                ways = ways * (limit.window - i) / (i + 1);
            }
            caught += ways * Math.pow(1 - MouseStepRule.LUCK, k) * Math.pow(MouseStepRule.LUCK, limit.window - k);
        }
        assertTrue(caught > 0.99999, "caught " + caught);
    }

    // ---- Simulated players, using the client's own float arithmetic --------------------------------------------

    private static final class Player {
        final Random random;
        final MouseStepDetector detector = new MouseStepDetector();
        final int frames;
        double sensitivity;
        boolean smooth;
        boolean fractions;
        boolean spyglass;
        /** Share of the distance to a target that the cheat turns by per tick. Zero for no cheat. */
        double assist;
        float yaw;
        float pitch;
        int alarms;

        Player(long seed, double sensitivity, int frames) {
            this.random = new Random(seed);
            this.sensitivity = sensitivity;
            this.frames = frames;
            this.yaw = this.random.nextFloat() * 720 - 360;
        }

        private double step() {
            double e = this.sensitivity * 0.6F + 0.2F;
            return e * e * e * (this.spyglass ? 1 : 8);
        }

        /** {@code Entity.turn}. */
        private void turn(double dx, double dy) {
            float f = (float) dy * 0.15F;
            float g = (float) dx * 0.15F;
            this.pitch = Math.clamp((this.pitch + f) % 360.0F, -90.0F, 90.0F);
            this.yaw = this.yaw + g;
        }

        void play(int ticks, boolean fight) {
            for (int i = 0; i < ticks; i++) {
                float lastYaw = this.yaw;
                float lastPitch = this.pitch;
                double speedX = this.random.nextGaussian() * 40 / this.frames;
                double speedY = (this.random.nextGaussian() * 15 - this.pitch * 0.2) / this.frames;
                for (int frame = 0; frame < this.frames; frame++) {
                    double x = speedX + this.random.nextGaussian();
                    double y = speedY + this.random.nextGaussian();
                    if (!this.fractions) {
                        x = Math.rint(x);
                        y = Math.rint(y);
                    }
                    double scale = this.smooth ? this.random.nextDouble() : 1;
                    this.turn(x * this.step() * scale, y * this.step() * scale);
                }
                if (fight && this.assist > 0) {
                    this.yaw += (float) (this.random.nextGaussian() * 10 * this.assist);
                    this.pitch += (float) (this.random.nextGaussian() * 3 * this.assist);
                }
                this.alarms += this.detector.tick(lastYaw, lastPitch, this.yaw, this.pitch, fight ? i % 10 : 1000);
            }
        }
    }

    private interface Change {
        void apply(Player player, boolean fight);
    }

    /** Every player has its own fixed seed, so running them in parallel does not change the result. */
    private static int alarms(int players, Change change) {
        return (int) IntStream.range(0, players).parallel().filter(i -> {
            Player player = new Player(i, new Random(i).nextDouble(), new int[] {2, 3, 8, 12, 30}[i % 5]);
            for (int round = 0; round < 10; round++) {
                change.apply(player, false);
                player.play(200, false);
                change.apply(player, true);
                player.play(200, true);
            }
            change.apply(player, false);
            player.play(200, false);
            return player.alarms > 0;
        }).count();
    }

    @Test
    @DisplayName("Mouse steps: 1000 simulated honest players at every sensitivity raise no alarm, and their step is found")
    void honestPlayers() {
        assertEquals(0, alarms(1000, (player, fight) -> { }));
        int found = 0;
        for (int i = 0; i < 1000; i++) {
            Player player = new Player(i, i / 999.0, 12);
            player.play(200, false);
            MouseGrid grid = player.detector.grid();
            double step = player.step() * 0.15F;
            if (grid != null) {
                found++;
                assertTrue(grid.low() <= step && step <= grid.high(), "step " + step + " is not in " + grid);
            }
        }
        assertTrue(found >= 950, "found " + found);
    }

    @Test
    @DisplayName("Mouse steps: honest players with odd setups raise no alarm")
    void oddSetups() {
        assertEquals(0, alarms(300, (player, fight) -> player.fractions = true), "fractional mouse");
        assertEquals(0, alarms(300, (player, fight) -> player.smooth = true), "smooth camera");
        assertEquals(0, alarms(300, (player, fight) -> player.spyglass = fight), "spyglass");
        assertEquals(0, alarms(300, (player, fight) -> player.sensitivity = player.random.nextDouble()), "new sensitivity");
        // The first change comes before a peaceful round, so the two factors undo each other.
        assertEquals(0, alarms(300, (player, fight) -> {
            player.sensitivity = fight ? player.sensitivity * 0.6 : Math.min(1, player.sensitivity / 0.6);
        }), "zoom in fights");
    }

    @Test
    @DisplayName("Mouse steps: aim assist in fights is caught for at least 95 percent of simulated players")
    void aimAssist() {
        for (double strength : new double[] {0.05, 0.3, 1}) {
            int caught = alarms(300, (player, fight) -> player.assist = strength);
            System.out.println("aim assist strength " + strength + ": caught " + caught + " of 300");
            assertTrue(caught >= 285, "strength " + strength + ": caught " + caught);
        }
    }

    @Test
    @DisplayName("Mouse steps: known gap, a cheat that rounds to the player's own step is not caught")
    void roundedCheatEscapes() {
        MouseGrid grid = new MouseGrid(0.15, 0.15);
        assertEquals(MouseGrid.Fit.YES, grid.fit(new MouseGrid.Turn(0.15 * 7, 1e-5)));
        assertEquals(MouseGrid.Fit.NO, grid.fit(new MouseGrid.Turn(0.15 * 7.4, 1e-5)));
    }
}
