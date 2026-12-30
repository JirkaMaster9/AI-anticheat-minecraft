package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.AntiCheat;
import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import java.util.ArrayDeque;

/**
 * Part 2: clicking and aiming statistics. Time is counted in the client's own ticks, so lag cannot distort it.
 * These checks never block an action. They only add points.
 */
public final class HumanChecks {
    private static final int LONGEST_INTERVAL = 10;
    private static final int RATE_TICKS = 100;

    private final PlayerData data;
    private final BinomialRule rhythm = HumanLimits.CLICK_RHYTHM.newRule();
    private final BinomialRule precision = HumanLimits.AIM_PRECISION.newRule();
    private final BinomialRule snap = HumanLimits.AIM_SNAP.newRule();
    private final ArrayDeque<Integer> clicks = new ArrayDeque<>();
    private int lastClick = -1000;
    private int lastInterval = -1;

    public HumanChecks(PlayerData data) {
        this.data = data;
    }

    /** One left click: an arm swing that does not come from mining or using something. */
    public void click() {
        int tick = this.data.clientTick;
        int interval = tick - this.lastClick;
        this.lastClick = tick;
        if (interval <= LONGEST_INTERVAL) {
            if (this.lastInterval >= 0 && this.rhythm.record(interval == this.lastInterval)) {
                this.data.flag(CheckType.CLICK_RHYTHM, 5, "at least " + this.rhythm.threshold() + " of "
                    + HumanLimits.CLICK_RHYTHM.window + " clicks had equal spacing");
            }
            this.lastInterval = interval;
        } else {
            this.lastInterval = -1;
        }

        this.clicks.add(tick);
        while (this.clicks.peek() <= tick - RATE_TICKS) {
            this.clicks.poll();
        }
        int limit = AntiCheat.config().clicksPerSecond * RATE_TICKS / 20;
        if (this.clicks.size() > limit) {
            this.data.flag(CheckType.CLICK_RATE, 2, this.clicks.size() + " clicks in five seconds");
            this.clicks.clear();
        }
    }

    /** One hit on a moving target. */
    public void aim(double yawError) {
        if (this.precision.record(yawError < 0.15)) {
            this.data.flag(CheckType.AIM_PRECISION, 5, "at least " + this.precision.threshold() + " of "
                + HumanLimits.AIM_PRECISION.window + " hits were on the exact centre");
        }
    }

    /** One hit, and whether the view jumped to the target and back. */
    public void turn(boolean snapped) {
        if (this.snap.record(snapped)) {
            this.data.flag(CheckType.AIM_SNAP, 5, "at least " + this.snap.threshold() + " of "
                + HumanLimits.AIM_SNAP.window + " hits snapped to the target and back");
        }
    }
}
