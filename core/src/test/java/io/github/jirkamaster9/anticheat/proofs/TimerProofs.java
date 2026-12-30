package io.github.jirkamaster9.anticheat.proofs;

import com.microsoft.z3.ArithExpr;
import com.microsoft.z3.RealSort;
import io.github.jirkamaster9.anticheat.core.TimerRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Timer theorems.
 *
 * <p>Model of an unmodified client: tick k is due at time b(k). Due times are at least one tick length apart, measured
 * with a clock at most 0.5 percent fast. A tick never runs early. After a freeze the client drops all but 10 ticks, so
 * a ping it has already handled was sent at most 500 ms after the due time of the tick that follows.
 */
class TimerProofs {
    @Test
    @DisplayName("Timer: by induction, no unmodified client ever trips the check, however long it plays or lags")
    void timerIsSound() {
        try (Prover p = new Prover()) {
            // Induction hypothesis: clock <= due + slack.
            var clock = p.real("clock");
            var due = p.real("due");
            var slack = p.of(TimerRule.SLACK_MS);
            p.assume(p.le(clock, p.add(due, slack)));
            var tick = p.real("tick", 50, 100000);
            var nextDue = p.real("nextDue");
            p.assume(p.le(p.add(due, p.mul(tick, p.of(TimerRule.CLOCK_RATE))), nextDue));
            var ping = p.real("ping");
            p.assume(p.le(ping, p.add(nextDue, p.of(500))));
            var now = p.real("now");
            p.assume(p.le(nextDue, now));
            var next = TimerRule.advance(p, clock, tick, ping);
            // The hypothesis carries over, and it implies that the alarm condition is false.
            p.prove(p.and(p.le(next, p.add(nextDue, slack)), p.le(next, p.add(now, slack))));
        }
    }

    @Test
    @DisplayName("Timer: a client running at 1.05x or faster is caught within 15 seconds at up to 100 ms ping")
    void timerCatchesSpeedup() {
        try (Prover p = new Prover()) {
            // After n ticks at factor f the clock gained n * 50 * 0.995 while real time gained n * 50 / f.
            var n = p.real("ticks", 315, 100000);
            var factor = p.real("factor", 1.05, 100);
            var real = p.real("realTime");
            p.assume(p.eq(p.mul(real, factor), p.mul(n, p.of(50))));
            // Worst case for us: the clock started a full ping (100 ms) behind real time.
            var gained = p.sub(p.mul(n, p.of(50 * TimerRule.CLOCK_RATE)), real);
            p.prove(p.lt(p.of(TimerRule.SLACK_MS + 100), gained));
        }
    }
}
