package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;

/** The client stops sprinting as soon as the forward key is released. */
final class SprintCheck extends Check {
    private static final int LIMIT = 10;

    private int ticks;
    /** The server forgets the keys when the player respawns, but the client does not send them again. */
    private boolean forward;

    SprintCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onPacket(Packet<?> packet) {
        if (packet instanceof ServerboundPlayerInputPacket(Input input)) {
            this.forward = input.forward();
        }
    }

    @Override
    public void onClientTickEnd() {
        ServerPlayer player = this.data.player();
        // Swimming, flying and vehicles have their own sprint rules.
        boolean sideways = player.isSprinting() && !this.forward && !player.isInWater()
            && player.isAlive() && !player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying();
        this.ticks = sideways ? this.ticks + 1 : 0;
        if (this.ticks >= LIMIT) {
            this.ticks = 0;
            this.flag(CheckType.SPRINT, 1, "sprinting without the forward key for " + LIMIT + " ticks");
        }
    }
}
