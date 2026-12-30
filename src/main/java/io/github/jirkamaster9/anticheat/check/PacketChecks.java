package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import net.minecraft.world.entity.player.Input;

/** Messages that the unmodified client never sends, or never sends together. */
public final class PacketChecks {
    private final PlayerData data;
    private int moves;
    private int movesWithoutTickEnd;
    private int menuMoves;
    private int steeringTicks;

    public PacketChecks(PlayerData data) {
        this.data = data;
    }

    /** @return true to drop the packet */
    public boolean move(boolean hasRotation, float pitch, boolean answersTeleport) {
        if (hasRotation && Math.abs(pitch) > 90.01F) {
            return this.data.flag(CheckType.BAD_PACKETS, 10, "looks past straight up or down");
        }
        if (answersTeleport) {
            return false;
        }
        this.movesWithoutTickEnd++;
        if (++this.moves > 1 && this.data.clientTick > 0 && this.movesWithoutTickEnd < 40) {
            return this.data.flag(CheckType.BAD_PACKETS, 1, "moved twice in one tick");
        }
        return false;
    }

    public void tickEnd() {
        this.moves = 0;
        this.movesWithoutTickEnd = 0;
        Input input = this.data.player().getLastClientInput();
        boolean steering = input.forward() != input.backward() || input.left() != input.right();
        this.steeringTicks = steering ? this.steeringTicks + 1 : 0;
    }

    public void abilities(boolean flying) {
        if (flying && !this.data.motion.mayFly()) {
            this.data.flag(CheckType.BAD_PACKETS, 5, "started flying without permission");
        }
    }

    public void attackSelf() {
        this.data.flag(CheckType.BAD_PACKETS, 10, "attacked itself");
    }

    /** Opening a menu releases every movement key, so a click in one cannot come while steering for ticks. */
    public boolean menuClick() {
        if (this.steeringTicks < 5 || this.data.player().isPassenger()) {
            this.menuMoves = Math.max(0, this.menuMoves - 1);
            return false;
        }
        if (++this.menuMoves < 3) {
            return false;
        }
        return this.data.flag(CheckType.INVENTORY_MOVE, 1, "clicked in a menu while holding a movement key");
    }
}
