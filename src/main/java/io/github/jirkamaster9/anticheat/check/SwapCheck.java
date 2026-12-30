package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.ReactionRule;
import net.minecraft.network.protocol.Packet;

/** Shared parts of the checks that time how quickly a player answers something by swapping items. */
abstract class SwapCheck extends Check {
    /** A client that ends no tick for this long is frozen or lagging, and its clicks then arrive in one burst. */
    private static final long FREEZE_NANOS = 200_000_000L;
    private static final int FREEZE_TICKS = 10;

    /** Something that happened on the server and that the player can only know about later. */
    protected final class Event {
        private final int ping = SwapCheck.this.data.latency.nextId();
        private int learnedTick = -1;

        private void update() {
            if (this.learnedTick < 0 && SwapCheck.this.data.latency.confirmedId() >= this.ping) {
                this.learnedTick = SwapCheck.this.data.clientTick;
            }
        }

        /** Whether the client has certainly seen it. */
        boolean learned() {
            this.update();
            return this.learnedTick >= 0;
        }

        /** Client ticks since the client learned of it, or -1 while it cannot know. */
        int age() {
            if (this.learned()) {
                return SwapCheck.this.data.clientTick - this.learnedTick;
            }
            // Sent between the two pings, so the client may have seen it already.
            return SwapCheck.this.data.latency.confirmedId() == this.ping - 1 ? 0 : -1;
        }
    }

    private long lastTickEnd = Latency.clock.getAsLong();
    private int steadyFrom;

    protected SwapCheck(PlayerData data) {
        super(data);
    }

    /** Looks at what the previous packet or the server tick changed. */
    protected abstract void settle();

    /** A packet that the game has not acted on yet. */
    protected abstract void before(Packet<?> packet);

    @Override
    public final void onPacket(Packet<?> packet) {
        this.settle();
        this.before(packet);
    }

    @Override
    public void onClientTickEnd() {
        if (this.frozen()) {
            this.steadyFrom = this.data.clientTick + FREEZE_TICKS;
        }
        this.lastTickEnd = Latency.clock.getAsLong();
    }

    @Override
    public void onServerTick(int serverTick) {
        this.settle();
    }

    private boolean frozen() {
        return Latency.clock.getAsLong() - this.lastTickEnd > FREEZE_NANOS;
    }

    /** Whether the client runs smoothly, so that its tick count says something about time. */
    protected final boolean steady() {
        return this.data.clientTick >= this.steadyFrom && !this.frozen();
    }

    protected final boolean fast(int ticks) {
        // The client follows a slower tick rate but never ticks faster than 20 times a second.
        return ReactionRule.fast(ticks, Math.max(50, this.data.player().level().tickRateManager().millisecondsPerTick()));
    }
}
