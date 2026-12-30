package io.github.jirkamaster9.anticheat.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** What the blocks around one movement allow. */
public final class Surroundings {
    public boolean fluid;
    public boolean bubbles;
    public boolean climbable;
    /** Cobweb, powder snow or berry bush: slows a move and then zeroes the velocity. */
    public boolean sticky;
    public boolean cobweb;
    public boolean honey;
    /** Slime or bed: turns a fall into a bounce. */
    public boolean bouncy;
    public boolean piston;
    public boolean shulkerBox;
    public float mostSlippery = 0.6F;
    public float leastSlippery = 1;
    public float bestJumpFactor;

    private Surroundings() {
    }

    /** Looks at every block that a box touches while it moves, with a small margin. */
    public static Surroundings scan(ServerLevel level, AABB from, AABB to) {
        Surroundings result = new Surroundings();
        AABB area = from.minmax(to).inflate(0.1);
        for (BlockPos pos : BlockPos.betweenClosed(
            Mth.floor(area.minX), Mth.floor(area.minY - 1), Mth.floor(area.minZ),
            Mth.floor(area.maxX), Mth.floor(area.maxY), Mth.floor(area.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            Block block = state.getBlock();
            boolean below = pos.getY() + 1 <= area.minY;
            result.piston |= state.is(Blocks.MOVING_PISTON);
            result.bouncy |= block == Blocks.SLIME_BLOCK || block instanceof BedBlock;
            result.bubbles |= block == Blocks.BUBBLE_COLUMN;
            result.shulkerBox |= block instanceof ShulkerBoxBlock;
            if (below) {
                continue;
            }
            result.fluid |= !state.getFluidState().isEmpty();
            result.climbable |= state.is(BlockTags.CLIMBABLE) || block instanceof TrapDoorBlock;
            result.cobweb |= block == Blocks.COBWEB;
            result.sticky |= block == Blocks.COBWEB || block == Blocks.POWDER_SNOW || block == Blocks.SWEET_BERRY_BUSH;
            result.honey |= block == Blocks.HONEY_BLOCK;
        }
        result.scanFloor(level, from);
        return result;
    }

    /** The game looks half a block down, or at the supporting block for fences and walls. */
    private void scanFloor(ServerLevel level, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(
            Mth.floor(box.minX), Mth.floor(box.minY - 0.500001), Mth.floor(box.minZ),
            Mth.floor(box.maxX), Mth.floor(box.minY), Mth.floor(box.maxZ))) {
            Block block = level.getBlockState(pos).getBlock();
            this.mostSlippery = Math.max(this.mostSlippery, block.getFriction());
            this.leastSlippery = Math.min(this.leastSlippery, block.getFriction());
            this.bestJumpFactor = Math.max(this.bestJumpFactor, block.getJumpFactor());
        }
    }

    /** A thin slice just under a box, stretched along its horizontal movement. */
    private static AABB feet(AABB from, AABB to, double y, double depth) {
        AABB swept = from.minmax(to);
        return new AABB(swept.minX, y - depth, swept.minZ, swept.maxX, y, swept.maxZ);
    }

    /** Whether something solid is under any part of the way between two boxes, at the height of the second. */
    public static boolean supported(Entity entity, AABB from, AABB to) {
        return !entity.level().noCollision(entity, feet(from, to, to.minY + 0.001, 0.04));
    }

    /** Whether a box that falls by up to {@code fall} can touch the ground on the way. */
    public static boolean reachesGround(Entity entity, AABB from, AABB to, double fall) {
        return !entity.level().noCollision(entity, feet(from, to, from.minY + 0.001, Math.max(fall, 0) + 0.04));
    }
}
