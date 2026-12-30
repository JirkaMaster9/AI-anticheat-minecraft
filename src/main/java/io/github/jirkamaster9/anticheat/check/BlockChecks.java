package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BreakRule;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.ReachRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Mining and placing. */
public final class BlockChecks {
    private static final DoubleArith M = DoubleArith.INSTANCE;

    private final PlayerData data;
    private final List<AABB> used = new ArrayList<>();
    private BlockPos digging;
    private BlockState diggingState;
    private int digStart;
    private double bestProgress;
    private int lastUse = -100;
    private double breakBuffer;
    private double reachBuffer;
    private double aimBuffer;
    private double placeBuffer;

    public BlockChecks(PlayerData data) {
        this.data = data;
    }

    /** Arm swings that belong to mining or using a block are not clicks. */
    public boolean busy() {
        return this.digging != null || this.data.clientTick - this.lastUse < 6;
    }

    public void itemUsed() {
        this.lastUse = this.data.clientTick;
    }

    private double progress(BlockPos pos, BlockState state) {
        ServerPlayer player = this.data.player();
        return state.getDestroyProgress(player, player.level(), pos);
    }

    /** @return true to ignore the action */
    public boolean startDig(BlockPos pos) {
        ServerPlayer player = this.data.player();
        this.lastUse = this.data.clientTick;
        if (!player.level().isLoaded(pos)) {
            return false;
        }
        BlockState state = player.level().getBlockState(pos);
        this.digging = pos.immutable();
        this.diggingState = state;
        this.digStart = this.data.clientTick;
        this.bestProgress = state.isAir() ? 1 : this.progress(pos, state);
        this.used.add(new AABB(pos));
        boolean block = this.reach(new AABB(pos));
        if (this.bestProgress >= 1 || player.getAbilities().instabuild) {
            this.digging = null;
        }
        return block;
    }

    /** @return true to refuse the break */
    public boolean stopDig(BlockPos pos) {
        this.lastUse = this.data.clientTick;
        BlockPos started = this.digging;
        this.digging = null;
        if (started == null || !started.equals(pos)) {
            return false;
        }
        BlockState state = this.data.player().level().getBlockState(pos);
        if (state != this.diggingState) {
            return false;
        }
        double best = Math.max(this.bestProgress, this.progress(pos, state));
        int elapsed = this.data.clientTick - this.digStart;
        if (!BreakRule.tooFast(elapsed, best)) {
            this.breakBuffer = Math.max(0, this.breakBuffer - 0.1);
            return false;
        }
        // A Haste effect that just ended on the server can explain one early break, not several.
        if (++this.breakBuffer <= 1) {
            return false;
        }
        return this.data.flag(CheckType.FAST_BREAK, 1.5, String.format(Locale.ROOT,
            "broke a block in %d ticks that needs %d", elapsed + 1, (int) Math.ceil(1 / best)));
    }

    public void abortDig() {
        this.lastUse = this.data.clientTick;
        this.digging = null;
    }

    /** @return true to ignore the action */
    public boolean useOn(BlockHitResult hit, ItemStack stack) {
        ServerPlayer player = this.data.player();
        this.lastUse = this.data.clientTick;
        BlockPos pos = hit.getBlockPos();
        if (!player.level().isLoaded(pos)) {
            return false;
        }
        AABB box = new AABB(pos);
        this.used.add(box);
        boolean block = this.reach(box);
        if (!(stack.getItem() instanceof BlockItem)) {
            return block;
        }
        BlockPos placed = pos.relative(hit.getDirection());
        this.data.motion.placeTried(placed);
        String problem = null;
        if (player.level().getBlockState(pos).isAir()) {
            problem = "placed against air";
        } else if (!hit.isInside() && !this.facesEye(hit)) {
            problem = "placed on the far side of a block";
        }
        if (problem == null) {
            this.placeBuffer = Math.max(0, this.placeBuffer - 0.1);
            return block;
        }
        return ++this.placeBuffer > 2 && this.data.flag(CheckType.IMPOSSIBLE_PLACE, 1, problem) || block;
    }

    /** A ray can only enter a face from its outer side, so the eye must be on that side of the point it hit. */
    private boolean facesEye(BlockHitResult hit) {
        Vec3 feet = this.data.motion.position();
        double slack = this.data.motion.lastDistance() + ReachRule.EPS;
        Vec3 normal = hit.getDirection().getUnitVec3();
        for (double height : CombatChecks.eyeHeights(this.data.player())) {
            if (feet.add(0, height, 0).subtract(hit.getLocation()).dot(normal) >= -slack) {
                return true;
            }
        }
        return false;
    }

    private boolean reach(AABB box) {
        ServerPlayer player = this.data.player();
        if (player.isPassenger()) {
            return false;
        }
        Vec3 feet = this.data.motion.position();
        double nearest = Double.MAX_VALUE;
        for (double height : CombatChecks.eyeHeights(player)) {
            nearest = Math.min(nearest, Math.sqrt(ReachRule.distanceSquared(M, feet.x, feet.y + height, feet.z,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)));
        }
        // Outlines never stick out of their block by more than half a block (fences and extended pistons).
        double range = player.blockInteractionRange();
        if (!ReachRule.tooFar(nearest, this.data.motion.lastDistance(), range)) {
            this.reachBuffer = Math.max(0, this.reachBuffer - 0.1);
            return false;
        }
        return ++this.reachBuffer > 2 && this.data.flag(CheckType.BLOCK_REACH, 1,
            String.format(Locale.ROOT, "used a block %.2f blocks away (limit %.2f)", nearest, range));
    }

    public void tickEnd() {
        if (this.digging != null) {
            BlockState state = this.data.player().level().getBlockState(this.digging);
            if (state == this.diggingState) {
                this.bestProgress = Math.max(this.bestProgress, this.progress(this.digging, state));
            }
        }
        for (AABB box : this.used) {
            if (this.data.player().isPassenger() || CombatChecks.looksAt(this.data, box.inflate(0.1).expandTowards(0, 0.5, 0))) {
                this.aimBuffer = Math.max(0, this.aimBuffer - 0.25);
            } else if (++this.aimBuffer > 3) {
                this.data.flag(CheckType.BLOCK_AIM, 1, "was not looking at the block");
            }
        }
        this.used.clear();
    }
}
