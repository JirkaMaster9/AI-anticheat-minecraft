package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import io.github.jirkamaster9.anticheat.core.ScaffoldRule;
import io.github.jirkamaster9.anticheat.world.Surroundings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Bridging. How fast or how neatly someone bridges does not matter here, so skilled bridging cannot trip these checks.
 * What matters is whether the clicks could come from the view direction that the client reports.
 */
final class ScaffoldCheck extends Check {
    private static final DoubleArith M = DoubleArith.INSTANCE;
    private static final double SNAP = Math.cos(Math.toRadians(40));
    private static final double BACK = Math.cos(Math.toRadians(10));

    private final BinomialRule snaps = HumanLimits.PLACE_SNAP.newRule();
    private final List<BlockHitResult> placed = new ArrayList<>();
    /** The position the client itself reported last. The server may have refused it, but the client aims from there. */
    private Vec3 position;
    /** Where the client stood when it clicked. It clicks before it moves, so this is where the last tick ended. */
    private Vec3 clickedFrom;
    /** The first block used in this client tick. */
    private BlockHitResult used;
    private boolean severalUsed;
    /** Refuse further block use in this tick. */
    private boolean block;
    /** View direction before a sudden turn that placed a block, until the next tick shows whether it turns back. */
    private Vec3 beforeSnap;
    private double aimBuffer;

    ScaffoldCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onPacket(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
            this.position = new Vec3(move.getX(0), move.getY(0), move.getZ(0));
        } else if (packet instanceof ServerboundUseItemOnPacket use) {
            BlockHitResult hit = use.getHitResult();
            // The client looks for the block in front of it once per tick, so every click in a tick has the same result.
            if (this.used == null) {
                this.used = hit;
            } else if (!this.severalUsed && !same(this.used, hit)) {
                this.severalUsed = true;
                this.block = this.flag(CheckType.MULTI_PLACE, 3, "used two places in one tick");
            }
            if (this.placed.size() < 20 && this.data.player().getItemInHand(use.getHand()).getItem() instanceof BlockItem) {
                this.placed.add(hit);
                this.clickedFrom = this.position;
            }
        }
    }

    @Override
    public boolean blocks(Packet<?> packet) {
        return this.block && packet instanceof ServerboundUseItemOnPacket;
    }

    private static boolean same(BlockHitResult a, BlockHitResult b) {
        return a.getBlockPos().equals(b.getBlockPos()) && a.getDirection() == b.getDirection() && a.getLocation().equals(b.getLocation());
    }

    @Override
    public void onClientTickEnd() {
        ServerPlayer player = this.data.player();
        Vec3 look = player.calculateViewVector(this.data.pitch, this.data.yaw);
        this.finishSnap(look);
        if (!this.placed.isEmpty() && !player.isPassenger()) {
            this.placed.forEach(hit -> this.aim(player, hit, look));
            Vec3 before = player.calculateViewVector(this.data.lastPitch, this.data.lastYaw);
            if (before.dot(look) <= SNAP) {
                this.beforeSnap = before;
            } else {
                this.snap(false);
            }
        }
        this.placed.clear();
        this.used = null;
        this.severalUsed = false;
        this.block = false;
    }

    private void aim(ServerPlayer player, BlockHitResult hit, Vec3 look) {
        WorldBorder border = player.level().getWorldBorder();
        if (this.clickedFrom == null || hit.isWorldBorderHit() && border.getDistanceToBorder(player) < 16) {
            return;
        }
        double miss = Double.MAX_VALUE;
        boolean off = true;
        // The pose reaches the server a little later than the click.
        for (float height : new float[] {player.getEyeHeight(), player.getEyeHeight(Pose.STANDING),
            player.getEyeHeight(Pose.CROUCHING), player.getEyeHeight(Pose.SWIMMING)}) {
            Vec3 w = hit.getLocation().subtract(this.clickedFrom.add(0, height, 0));
            double squared = ScaffoldRule.missSquared(M, w.x, w.y, w.z, look.x, look.y, look.z);
            double ahead = ScaffoldRule.ahead(M, w.x, w.y, w.z, look.x, look.y, look.z);
            off &= ScaffoldRule.offSight(squared, ahead);
            miss = Math.min(miss, ahead < 0 ? w.length() : Math.sqrt(squared));
        }
        if (!off) {
            this.aimBuffer = Math.max(0, this.aimBuffer - 0.1);
            return;
        }
        AABB box = player.getDimensions(player.getPose()).makeBoundingBox(this.clickedFrom);
        Surroundings around = Surroundings.scan(player.level(), box, box.inflate(1));
        if (around.piston || around.shulkerBox) {
            // These move the player after the position was sent.
            return;
        }
        // One stray click can come from a size change that the client has not seen yet.
        if (++this.aimBuffer > 2) {
            this.flag(CheckType.PLACE_AIM, 1, String.format(Locale.ROOT, "clicked %.2f blocks beside its line of sight", miss));
        }
    }

    private void finishSnap(Vec3 look) {
        if (this.beforeSnap != null) {
            this.snap(this.beforeSnap.dot(look) >= BACK);
            this.beforeSnap = null;
        }
    }

    private void snap(boolean snapped) {
        if (this.snaps.record(snapped)) {
            this.flag(CheckType.PLACE_SNAP, 5, "at least " + this.snaps.threshold() + " of " + HumanLimits.PLACE_SNAP.window
                + " placements snapped to the block and back");
        }
    }
}
