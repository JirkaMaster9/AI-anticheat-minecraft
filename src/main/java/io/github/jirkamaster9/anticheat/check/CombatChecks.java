package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.ReachRule;
import io.github.jirkamaster9.anticheat.world.EntityHistory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Attacks. */
public final class CombatChecks {
    private static final DoubleArith M = DoubleArith.INSTANCE;

    /** A hit that waits for the view direction that the client sends at the end of the same tick. */
    private record Hit(AABB hull, float margin) {
    }

    /** A jump of the view onto a target, which counts as a snap only if the next tick turns back. */
    private record Turn(float fromYaw, float toYaw, boolean large) {
    }

    private final PlayerData data;
    private final List<Hit> hits = new ArrayList<>();
    private Entity target;
    private boolean severalTargets;
    private boolean swung;
    private Turn turn;
    private double lastBearing;
    private double reachBuffer;
    private double hitboxBuffer;
    private double wallBuffer;
    private double auraBuffer;

    public CombatChecks(PlayerData data) {
        this.data = data;
    }

    public void swing() {
        this.swung = true;
    }

    private static double distance(Vec3 p, AABB b) {
        return Math.sqrt(ReachRule.distanceSquared(M, p.x, p.y, p.z, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ));
    }

    /** Eye heights the client may be using, because the pose reaches the server a little later. */
    static double[] eyeHeights(ServerPlayer player) {
        return new double[] {player.getEyeHeight(), player.getEyeHeight(Pose.STANDING), player.getEyeHeight(Pose.CROUCHING)};
    }

    /** @return true to ignore the attack */
    public boolean attack(Entity entity, int serverTick) {
        ServerPlayer player = this.data.player();
        if (entity == player) {
            this.data.packets.attackSelf();
            return true;
        }
        boolean block = false;
        if (this.target != null && this.target != entity && !this.severalTargets) {
            this.severalTargets = true;
            block = this.data.flag(CheckType.KILL_AURA, 3, "hit two targets in one tick");
        }
        this.target = entity;
        if (player.isUsingItem() && player.getTicksUsingItem() > 5) {
            this.auraBuffer += 1;
            if (this.auraBuffer > 3) {
                block |= this.data.flag(CheckType.KILL_AURA, 1, "attacked while using an item");
            }
        } else {
            this.auraBuffer = Math.max(0, this.auraBuffer - 0.2);
        }

        EntityHistory.follow(entity, serverTick);
        AABB hull = EntityHistory.hull(entity, this.data.latency.confirmedServerTick());
        if (hull == null || entity instanceof EnderDragonPart || player.isPassenger()) {
            return block;
        }
        AttackRange weapon = player.entityAttackRange();
        double range = weapon.effectiveMaxRange(player) + weapon.hitboxMargin();
        Vec3 feet = this.data.motion.position();
        double eyeMoved = this.data.motion.lastDistance();
        double nearest = Double.MAX_VALUE;
        for (double eye : eyeHeights(player)) {
            nearest = Math.min(nearest, distance(feet.add(0, eye, 0), hull));
        }
        if (ReachRule.tooFar(nearest, eyeMoved, range)) {
            this.reachBuffer += 1;
            // One stray hit can come from a teleporting target. The buffer drains slowly.
            if (this.reachBuffer > 1) {
                block |= this.data.flag(CheckType.REACH, Math.min(1 + (nearest - range), 4),
                    String.format(Locale.ROOT, "hit from %.2f blocks (limit %.2f)", nearest - eyeMoved, range));
            }
        } else {
            this.reachBuffer = Math.max(0, this.reachBuffer - 0.05);
            block |= this.wall(player, feet, hull);
        }
        this.hits.add(new Hit(hull, weapon.hitboxMargin()));
        return block;
    }

    /** With no free line from the eye to any part of the target, the client would have hit the block instead. */
    private boolean wall(ServerPlayer player, Vec3 feet, AABB hull) {
        for (double height : eyeHeights(player)) {
            Vec3 eye = feet.add(0, height, 0);
            for (int i = 0; i < 27; i++) {
                Vec3 point = new Vec3(Mth.lerp(i % 3 / 2.0, hull.minX, hull.maxX), Mth.lerp(i / 3 % 3 / 2.0, hull.minY, hull.maxY),
                    Mth.lerp(i / 9 / 2.0, hull.minZ, hull.maxZ));
                HitResult ray = player.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (ray.getType() == HitResult.Type.MISS) {
                    this.wallBuffer = Math.max(0, this.wallBuffer - 0.25);
                    return false;
                }
            }
        }
        this.wallBuffer += 1;
        return this.wallBuffer > 2 && this.data.flag(CheckType.WALL_HIT, 1.5, "no free line to the target");
    }

    /** Whether any view direction between the last two ticks points at a box. */
    static boolean looksAt(PlayerData data, AABB box) {
        ServerPlayer player = data.player();
        Vec3 feet = data.motion.position();
        AABB wide = box.inflate(data.motion.lastDistance());
        for (double height : eyeHeights(player)) {
            Vec3 eye = feet.add(0, height, 0);
            if (wide.contains(eye)) {
                return true;
            }
            for (int i = 0; i <= 8; i++) {
                Vec3 look = data.lookAt(i / 8F);
                if (wide.clip(eye, eye.add(look.scale(16))).isPresent()) {
                    return true;
                }
            }
        }
        return false;
    }

    public void tickEnd() {
        this.finishTurn();
        for (Hit hit : this.hits) {
            if (looksAt(this.data, hit.hull.inflate(0.1 + hit.margin))) {
                this.hitboxBuffer = Math.max(0, this.hitboxBuffer - 0.25);
            } else if (++this.hitboxBuffer > 3) {
                this.data.flag(CheckType.HITBOX, 1, "was not looking at the target");
            }
        }
        if (this.target != null) {
            if (!this.swung) {
                this.data.flag(CheckType.KILL_AURA, 1, "hit without swinging");
            }
            if (this.target instanceof LivingEntity && !this.hits.isEmpty()) {
                this.measureAim();
            }
        }
        this.hits.clear();
        this.target = null;
        this.severalTargets = false;
        this.swung = false;
    }

    /** Collects the statistics for part 2. */
    private void measureAim() {
        Vec3 eye = this.data.motion.position();
        AABB hull = this.hits.getLast().hull;
        double width = this.target.getBbWidth();
        double dx = hull.getCenter().x - eye.x;
        double dz = hull.getCenter().z - eye.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        // Only a precise target position says something about precision, so skip targets that were moving fast.
        boolean precise = hull.getXsize() < width + 0.25 && hull.getZsize() < width + 0.25;
        if (distance > 1.5 && precise && Math.abs(Mth.wrapDegrees(bearing - this.lastBearing)) > 1) {
            this.data.human.aim(Math.abs(Mth.wrapDegrees(bearing - this.data.yaw)));
        }
        this.lastBearing = bearing;
        float change = Math.abs(Mth.wrapDegrees(this.data.yaw - this.data.lastYaw));
        this.turn = new Turn(this.data.lastYaw, this.data.yaw, change >= 40);
    }

    private void finishTurn() {
        if (this.turn != null) {
            boolean back = Math.abs(Mth.wrapDegrees(this.data.yaw - this.turn.toYaw)) >= 30
                && Math.abs(Mth.wrapDegrees(this.data.yaw - this.turn.fromYaw)) <= 10;
            this.data.human.turn(this.turn.large && back);
            this.turn = null;
        }
    }
}
