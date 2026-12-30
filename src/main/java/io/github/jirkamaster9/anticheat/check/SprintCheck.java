package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import net.minecraft.server.level.ServerPlayer;

/** The client stops sprinting as soon as the forward key is released. */
final class SprintCheck extends Check {
    private static final int LIMIT = 10;

    private int ticks;

    SprintCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onClientTickEnd() {
        ServerPlayer player = this.data.player();
        // Swimming, flying and vehicles have their own sprint rules.
        boolean sideways = player.isSprinting() && !player.getLastClientInput().forward() && !player.isInWater()
            && !player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying();
        this.ticks = sideways ? this.ticks + 1 : 0;
        if (this.ticks >= LIMIT) {
            this.ticks = 0;
            this.flag(CheckType.SPRINT, 1, "sprinting without the forward key for " + LIMIT + " ticks");
        }
    }
}
