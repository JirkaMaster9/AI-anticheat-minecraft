package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.TimerRule;
import java.util.ArrayDeque;
import java.util.function.LongSupplier;
import net.minecraft.network.protocol.common.ClientboundPingPacket;

/**
 * Knows which server ticks the client has already seen, and runs the timer check.
 *
 * <p>The server sends one numbered ping per tick. The client answers pings in order with everything else it does, so
 * once ping n is answered, the client has applied all that was sent before it.
 */
public final class Latency {
    private static final int FIRST_ID = 0x41430000;
    private static final int UNANSWERED_LIMIT = 20 * 40;

    private record Ping(int id, int serverTick, double sentAt) {
    }

    private final PlayerData data;
    private final ArrayDeque<Ping> waiting = new ArrayDeque<>();
    private int nextId = FIRST_ID;
    private int confirmedId = FIRST_ID - 1;
    private int confirmedServerTick = -1;
    private double confirmedSentAt;
    private double clientClock = Double.NEGATIVE_INFINITY;
    private int ticksSincePong;

    public Latency(PlayerData data) {
        this.data = data;
    }

    /** Nanoseconds. Replaced by the game tests, which do not run in real time. */
    public static LongSupplier clock = System::nanoTime;

    private static double now() {
        return clock.getAsLong() / 1_000_000.0;
    }

    void send(int serverTick) {
        int id = this.nextId++;
        this.waiting.add(new Ping(id, serverTick, now()));
        this.data.listener.send(new ClientboundPingPacket(id));
    }

    public void serverTick(int serverTick) {
        this.send(serverTick);
    }

    /** The id of the next ping. Anything sent now is certainly applied once that id is confirmed. */
    public int nextId() {
        return this.nextId;
    }

    public int confirmedId() {
        return this.confirmedId;
    }

    public int confirmedServerTick() {
        return this.confirmedServerTick;
    }

    /** Pings sent but not answered. One per tick, so this is the delay in ticks. */
    public int unanswered() {
        return this.waiting.size();
    }

    public void pong(int id) {
        if (id < FIRST_ID || id >= this.nextId || id <= this.confirmedId) {
            // Another mod's ping.
            return;
        }
        int skipped = 0;
        Ping ping = this.waiting.poll();
        while (ping != null && ping.id != id) {
            skipped++;
            ping = this.waiting.poll();
        }
        if (ping == null) {
            return;
        }
        if (skipped > 0) {
            this.data.flag(CheckType.BAD_PACKETS, 2, "left out " + skipped + " ping answers");
        }
        this.confirmedId = id;
        this.confirmedServerTick = ping.serverTick;
        this.confirmedSentAt = ping.sentAt;
        this.ticksSincePong = 0;
    }

    void timer() {
        if (this.confirmedServerTick < 0) {
            return;
        }
        double tickMs = Math.max(50, this.data.player().level().tickRateManager().millisecondsPerTick());
        this.clientClock = TimerRule.advance(DoubleArith.INSTANCE, this.clientClock, tickMs, this.confirmedSentAt);
        double now = now();
        if (TimerRule.tooFast(this.clientClock, now)) {
            this.data.flag(CheckType.TIMER, 1, String.format("%.0f ms ahead of real time", this.clientClock - now));
            this.clientClock = now;
        }
    }

    public void clientTickEnd() {
        this.timer();
        // The client keeps ticking but stopped answering pings, which would hide its latency from every check.
        if (++this.ticksSincePong > UNANSWERED_LIMIT && this.waiting.size() > UNANSWERED_LIMIT) {
            this.ticksSincePong = 0;
            this.data.flag(CheckType.BAD_PACKETS, 5, "does not answer pings");
        }
    }
}
