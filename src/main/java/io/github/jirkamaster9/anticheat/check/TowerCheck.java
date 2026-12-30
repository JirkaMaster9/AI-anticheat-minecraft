package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.TowerRule;
import io.github.jirkamaster9.anticheat.world.Surroundings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Building upward: a jump has to pass its highest point before it can land on the block placed below. */
final class TowerCheck extends Check {
    /** The highest a normal jump gets. A ceiling below this cuts the jump short. */
    private static final double JUMP_HEIGHT = 1.26;

    private final List<BlockPos> placed = new ArrayList<>();
    private Vec3 position;
    private boolean ground;
    private Vec3 lastPosition;
    private boolean lastGround;
    /** Height at which the current jump started, or NaN when there is none that can be judged. */
    private double startY = Double.NaN;
    private int ticks;
    private int fastLandings;

    TowerCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onPacket(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move) {
            if (move.hasPosition()) {
                this.position = new Vec3(move.getX(0), move.getY(0), move.getZ(0));
            }
            this.ground = move.isOnGround();
        } else if (packet instanceof ServerboundAcceptTeleportationPacket) {
            this.lastPosition = null;
        } else if (packet instanceof ServerboundUseItemOnPacket use && this.placed.size() < 40
            && this.data.player().getItemInHand(use.getHand()).getItem() instanceof BlockItem) {
            // Replaceable blocks such as grass are built into, all others are built against.
            this.placed.add(use.getHitResult().getBlockPos());
            this.placed.add(use.getHitResult().getBlockPos().relative(use.getHitResult().getDirection()));
        }
    }

    @Override
    public void onClientTickEnd() {
        if (this.position != null && this.lastPosition != null) {
            this.tick(this.data.player());
        } else {
            this.startY = Double.NaN;
        }
        if (this.ground) {
            this.placed.clear();
        }
        this.lastPosition = this.position;
        this.lastGround = this.ground;
    }

    private void tick(ServerPlayer player) {
        if (this.lastGround) {
            boolean jumped = !this.ground && this.position.y > this.lastPosition.y;
            this.startY = jumped ? this.lastPosition.y : Double.NaN;
            this.ticks = 0;
        }
        this.ticks++;
        if (Double.isNaN(this.startY)) {
            return;
        }
        if (this.ticks < TowerRule.FASTEST_LANDING && !this.plainJump(player)) {
            this.startY = Double.NaN;
            return;
        }
        if (!this.ground) {
            return;
        }
        double gain = this.position.y - this.startY;
        if (gain > 0 && this.onPlacedBlock(player)) {
            if (!TowerRule.tooFast(this.ticks, gain)) {
                this.fastLandings = 0;
            } else if (++this.fastLandings >= 2) {
                this.flag(CheckType.TOWER, 1.5, String.format(Locale.ROOT,
                    "rose %.2f blocks onto a placed block in %d ticks (at least %d)", gain, this.ticks, TowerRule.FASTEST_LANDING));
            }
        }
        this.startY = Double.NaN;
    }

    /** Whether only the jump itself, gravity and drag can be moving the player: the assumptions of the proof. */
    private boolean plainJump(ServerPlayer player) {
        if (this.data.motion.lastPush() >= this.data.clientTick - 2 || this.data.motion.mayFly() || player.isPassenger()
            || player.isFallFlying() || player.isAutoSpinAttack() || player.hasEffect(MobEffects.LEVITATION)
            || player.getAttributeValue(Attributes.JUMP_STRENGTH) < TowerRule.MIN_JUMP
            || player.getAttributeValue(Attributes.GRAVITY) > TowerRule.MAX_GRAVITY) {
            return false;
        }
        AABB from = player.getDimensions(Pose.STANDING).makeBoundingBox(this.lastPosition);
        AABB to = from.move(this.position.subtract(this.lastPosition));
        Surroundings around = Surroundings.scan(player.level(), from, to);
        if (around.fluid || around.bubbles || around.climbable || around.sticky || around.honey || around.bouncy
            || around.piston || around.shulkerBox) {
            return false;
        }
        AABB swept = from.minmax(to);
        double top = this.startY + from.getYsize() + JUMP_HEIGHT;
        AABB headroom = new AABB(swept.minX, swept.maxY - 0.1, swept.minZ, swept.maxX, Math.max(top, swept.maxY), swept.maxZ);
        return player.level().noCollision(player, headroom);
    }

    private boolean onPlacedBlock(ServerPlayer player) {
        AABB feet = player.getDimensions(Pose.STANDING).makeBoundingBox(this.position);
        AABB below = new AABB(feet.minX, feet.minY - 0.1, feet.minZ, feet.maxX, feet.minY, feet.maxZ);
        return this.placed.stream().anyMatch(pos -> below.intersects(new AABB(pos)));
    }
}
