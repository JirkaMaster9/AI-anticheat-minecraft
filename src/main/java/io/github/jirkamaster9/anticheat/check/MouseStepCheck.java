package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import io.github.jirkamaster9.anticheat.core.MouseStepDetector;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** Part 2: turns in a fight that do not fit the steps of the player's own mouse. */
final class MouseStepCheck extends Check {
    private final MouseStepDetector detector = new MouseStepDetector();
    private int lastAttack = -1000;

    MouseStepCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onPacket(Packet<?> packet) {
        if (packet instanceof ServerboundInteractPacket interact) {
            interact.dispatch(new ServerboundInteractPacket.Handler() {
                @Override
                public void onInteraction(InteractionHand hand) {
                }

                @Override
                public void onInteraction(InteractionHand hand, Vec3 location) {
                }

                @Override
                public void onAttack() {
                    MouseStepCheck.this.lastAttack = MouseStepCheck.this.data.clientTick;
                }
            });
        }
    }

    @Override
    public void onClientTickEnd() {
        // A boat or a horse turns its rider by amounts that have nothing to do with the mouse.
        if (this.data.player().isPassenger()) {
            return;
        }
        int confirmed = this.detector.tick(this.data.lastYaw, this.data.lastPitch, this.data.yaw, this.data.pitch,
            this.data.clientTick - this.lastAttack);
        if (confirmed > 0) {
            this.flag(CheckType.MOUSE_STEP, 5 * confirmed, "turns in a fight did not fit the player's own mouse steps ("
                + confirmed + " x " + HumanLimits.MOUSE_STEP.window + " ticks)");
        }
    }
}
