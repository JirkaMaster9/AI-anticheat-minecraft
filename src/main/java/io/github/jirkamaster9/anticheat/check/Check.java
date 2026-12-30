package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import net.minecraft.network.protocol.Packet;

/**
 * One check for one player. Each connection gets its own instance, so fields are per-player state.
 * All hooks run on the server thread, in the order in which the client sent its packets.
 */
public abstract class Check {
    protected final PlayerData data;

    protected Check(PlayerData data) {
        this.data = data;
    }

    /** Every packet from the client, before the game acts on it. Read only: do not change or drop it here. */
    public void onPacket(Packet<?> packet) {
    }

    /** Every packet to the client, just before it is sent. Bundles arrive here unpacked. */
    public void onSend(Packet<?> packet) {
    }

    /**
     * Asked before the game acts on a move, an attack or other use of an entity, mining, using a block, or a click in a
     * menu. Return true to stop it, normally by passing on what {@link #flag} returned.
     */
    public boolean blocks(Packet<?> packet) {
        return false;
    }

    /** The client finished one of its ticks. This is the clock to use, because lag does not distort it. */
    public void onClientTickEnd() {
    }

    /** The server is about to finish a tick. The tick's ping has not been sent yet. */
    public void onServerTick(int serverTick) {
    }

    /** Adds points. Returns true when the settings say that the action should be blocked. */
    protected final boolean flag(CheckType type, double weight, String detail) {
        return this.data.flag(type, weight, detail);
    }
}
