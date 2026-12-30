package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.AntiCheat;
import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.MotionRules;
import io.github.jirkamaster9.anticheat.mixin.MovePacketAccessor;
import io.github.jirkamaster9.anticheat.world.Surroundings;
import io.github.jirkamaster9.anticheat.world.Surroundings.OldBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Compares each client tick of movement with the most that the game's physics allow. */
public final class MotionChecks {
    private static final DoubleArith M = DoubleArith.INSTANCE;
    private static final double GLIDE_ERROR = 0.005;

    /** What the server knew about the player in one tick. The client may still be acting on any unconfirmed one. */
    private record State(int id, boolean free, boolean mayFly, boolean gliding, double speed, double step, double jump,
                         double gravity, double waterEfficiency, int levitation, boolean slowFalling, boolean dolphin) {
    }

    /** A velocity the server sent. {@code set} replaces the client's velocity, otherwise it is added. */
    private static final class Push {
        final int id;
        final Vec3 velocity;
        final boolean set;
        double bestUp = Double.NEGATIVE_INFINITY;
        double bestAlong = Double.NEGATIVE_INFINITY;
        boolean disturbed;

        Push(int id, Vec3 velocity, boolean set) {
            this.id = id;
            this.velocity = velocity;
            this.set = set;
        }
    }

    private final PlayerData data;
    private final ArrayDeque<State> states = new ArrayDeque<>();
    private final List<Push> pushes = new ArrayList<>();
    private final ArrayDeque<OldBlock> removed = new ArrayDeque<>();

    private Vec3 position;
    private Vec3 lastDelta = Vec3.ZERO;
    private double lastH;
    private boolean ground;
    /** Friction that applied to the end of the last tick. */
    private double lastFriction = MotionRules.DRAG_H;
    private boolean velocityLost;
    /** Fastest fall that the last two ticks can have ended with. The landing tick itself is cut short. */
    private double deepestFall;
    private double fallBefore;
    private int lastPush = -1000;
    private int freeUntil;
    private int unloadedUntil;
    private int sprintUntil;
    private int usingTicks;
    private int boostUntil;
    private int stickyTicks;
    private boolean movedThisTick;
    private boolean answersTeleport;
    private Vec3 lastSafe;
    /** Where the client says it is while the server still waits for it to accept a teleport. */
    private Vec3 clientPosition;
    private int ticksBeforeTeleport;
    private boolean relativeTeleport;

    private double flyBuffer;
    private double speedBuffer;
    private double slowBuffer;
    private double glideBuffer;
    private double groundBuffer;
    private int pushMisses;
    private int vehicleHover;
    /** So many blocks changed that they were not all remembered. */
    private int manyChanges = -1000;

    public MotionChecks(PlayerData data) {
        this.data = data;
    }

    public Vec3 position() {
        // The client of a passenger sends only its view direction.
        ServerPlayer player = this.data.player();
        return this.position == null || player.isPassenger() ? player.position() : this.position;
    }

    /** How far the player moved in the last client tick. */
    public double lastDistance() {
        return this.lastDelta.length();
    }

    /** The last client tick in which a velocity from the server may have changed the movement. */
    public int lastPush() {
        return this.lastPush;
    }

    public boolean mayFly() {
        this.trimStates();
        return this.data.player().getAbilities().mayfly || this.states.stream().anyMatch(State::mayFly);
    }

    /** For debug mode. */
    public String describe() {
        ServerPlayer player = this.data.player();
        Vec3 at = this.position();
        return String.format(Locale.ROOT, "client at %.3f %.3f %.3f, last move %.3f %.3f %.3f, ground %s, friction %.3f, "
                + "sprinting %s, sneaking %s, using item %d ticks, gliding %s, in water %s, velocities waiting %d, "
                + "last knockback %d ticks ago, blocks just removed %d, speed %.3f",
            at.x, at.y, at.z, this.lastDelta.x, this.lastDelta.y, this.lastDelta.z, this.ground, this.lastFriction,
            player.isSprinting(), player.isShiftKeyDown(), this.usingTicks, player.isFallFlying(), player.isInWater(),
            this.pushes.size(), this.data.clientTick - this.lastPush, this.removed.size(),
            player.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    // ---- What the server did ------------------------------------------------------------------------------------

    public void serverTick() {
        this.states.add(this.current(this.data.latency.nextId()));
        this.trimStates();
        while (!this.removed.isEmpty() && this.removed.peek().id() + 2 < this.data.latency.confirmedId()) {
            this.removed.poll();
        }
    }

    private void trimStates() {
        // Keep two confirmed states, because the client applies them during its next tick.
        while (this.states.size() > 3) {
            Iterator<State> all = this.states.iterator();
            all.next();
            all.next();
            if (all.next().id > this.data.latency.confirmedId() && this.states.size() < 1200) {
                return;
            }
            this.states.poll();
        }
    }

    private State current(int id) {
        ServerPlayer player = this.data.player();
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        MobEffectInstance levitation = player.getEffect(MobEffects.LEVITATION);
        boolean free = player.isSpectator() || player.getAbilities().mayfly || player.isPassenger() || player.isSleeping()
            || player.isDeadOrDying() || player.isAutoSpinAttack() || player.noPhysics || player.isChangingDimension();
        return new State(id, free, player.getAbilities().mayfly, player.isFallFlying(),
            player.isSprinting() ? speed / 1.3 : speed,
            player.getAttributeValue(Attributes.STEP_HEIGHT),
            player.getAttributeValue(Attributes.JUMP_STRENGTH),
            player.getAttributeValue(Attributes.GRAVITY),
            player.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY),
            levitation == null ? 0 : levitation.getAmplifier() + 1,
            player.hasEffect(MobEffects.SLOW_FALLING), player.hasEffect(MobEffects.DOLPHINS_GRACE));
    }

    public void pushed(Vec3 velocity, boolean set) {
        if (this.pushes.size() < 200) {
            this.pushes.add(new Push(this.data.latency.nextId(), velocity, set));
        }
    }

    public void teleported(PositionMoveRotation change, Set<Relative> relatives) {
        // The new velocity is allowed on top of the old one. Which of the two applies does not matter for the bound.
        this.pushed(change.deltaMovement(), true);
        boolean keepsOffset = relatives.contains(Relative.X) || relatives.contains(Relative.Y) || relatives.contains(Relative.Z);
        this.relativeTeleport = keepsOffset;
        if (change.position().distanceToSqr(this.position()) > 32 * 32) {
            this.unloadedUntil = this.data.clientTick + 60;
        }
    }

    /** The client accepted a teleport. It answers at once with one extra position message. */
    public void teleportAccepted() {
        // The client keeps standing on the ground in its own eyes, so its next tick is a normal walking tick.
        this.position = this.data.player().position();
        this.clientPosition = null;
        this.answersTeleport = true;
        this.velocityLost = true;
        this.lastSafe = this.position;
    }

    /** A block changed. The client may still see the old one. */
    public void blockChanged(BlockPos pos, BlockState before) {
        if (this.position().distanceToSqr(Vec3.atCenterOf(pos)) >= 100) {
            return;
        }
        if (this.removed.size() < 500) {
            this.removed.add(new OldBlock(this.data.latency.nextId(), pos.immutable(), before));
        } else {
            this.manyChanges = this.data.latency.nextId();
        }
    }

    /** The client may briefly stand on a block that the server refused. */
    public void placeTried(BlockPos pos) {
        this.blockChanged(pos, Blocks.STONE.defaultBlockState());
    }

    public void rocketUsed(int flight) {
        this.boostUntil = this.data.clientTick + 10 * (flight + 1) + 60;
    }

    /** The client launches itself (riptide trident, spear lunge) and the server learns of it afterwards. */
    public void launched(int ticks) {
        this.freeUntil = Math.max(this.freeUntil, this.data.clientTick + ticks);
    }

    // ---- What the client did ------------------------------------------------------------------------------------

    /** @return true to drop the packet */
    public boolean move(ServerboundMovePlayerPacket packet, boolean waitingForTeleport, boolean loaded) {
        ServerPlayer player = this.data.player();
        if (packet.hasRotation()) {
            this.data.look(packet.getYRot(0), packet.getXRot(0));
        }
        boolean answer = this.answersTeleport && packet.hasPosition() && packet.hasRotation();
        this.answersTeleport = false;
        if (this.data.packets.move(packet.hasRotation(), packet.getXRot(0), answer || waitingForTeleport || !loaded)) {
            return true;
        }
        if (waitingForTeleport || !loaded) {
            this.beforeTeleport(packet);
            this.position = null;
            this.movedThisTick = true;
            return false;
        }
        if (answer) {
            this.answered(new Vec3(packet.getX(0), packet.getY(0), packet.getZ(0)));
            return false;
        }
        this.movedThisTick = true;
        Vec3 from = this.position();
        Vec3 to = new Vec3(packet.getX(from.x), packet.getY(from.y), packet.getZ(from.z));
        if (!Double.isFinite(to.x + to.y + to.z)) {
            return false;
        }
        if (this.tick(from, to, packet.isOnGround(), (MovePacketAccessor) packet) && !player.isPassenger()) {
            Vec3 back = this.lastSafe == null ? player.position() : this.lastSafe;
            this.data.listener.teleport(back.x, back.y, back.z, player.getYRot(), player.getXRot());
            return true;
        }
        return false;
    }

    /** After a relative teleport the client is where its own movement took it, which is a little ahead of the server. */
    private void answered(Vec3 at) {
        double ahead = 1 + this.ticksBeforeTeleport;
        if (this.relativeTeleport && this.position != null && at.distanceToSqr(this.position) < ahead * ahead) {
            this.position = at;
        }
        this.ticksBeforeTeleport = 0;
    }

    /** The client plays on until the teleport reaches it, and can take its speed along. */
    private void beforeTeleport(ServerboundMovePlayerPacket packet) {
        this.ground = packet.isOnGround();
        this.ticksBeforeTeleport++;
        Vec3 from = this.clientPosition != null ? this.clientPosition : this.position;
        if (!packet.hasPosition() || from == null) {
            return;
        }
        this.clientPosition = new Vec3(packet.getX(0), packet.getY(0), packet.getZ(0));
        double sprinting = 3.6 * this.data.player().getAttributeValue(Attributes.MOVEMENT_SPEED);
        double h = Math.min(this.clientPosition.subtract(from).horizontalDistance(), sprinting);
        if (Double.isFinite(h)) {
            this.lastH = Math.max(this.lastH, h);
        }
    }

    public void tickEnd() {
        if (!this.movedThisTick && this.position != null) {
            // The client skips the message when it moved less than 0.0002 blocks. That still is a tick of physics.
            this.tick(this.position, this.position, this.ground, null);
        }
        this.movedThisTick = false;
    }

    /** @return true when the move should be undone */
    private boolean tick(Vec3 from, Vec3 to, boolean claimsGround, MovePacketAccessor packet) {
        if (!this.pushes.isEmpty()) {
            this.lastPush = this.data.clientTick;
        }
        ServerPlayer player = this.data.player();
        ServerLevel level = player.level();
        int now = this.data.clientTick;
        Vec3 delta = to.subtract(from);
        double h = delta.horizontalDistance();
        this.trimStates();

        if (player.isSprinting()) {
            this.sprintUntil = now + 3;
        }
        this.usingTicks = player.isUsingItem() && !player.isPassenger() ? this.usingTicks + 1 : 0;
        if (player.connection.chunkSender.isPending(ChunkPos.asLong(BlockPos.containing(to)))) {
            // The client does not have this chunk yet.
            this.unloadedUntil = now + 40;
        }

        State live = this.current(this.data.latency.nextId());
        boolean free = live.free;
        boolean gliding = live.gliding;
        double speed = live.speed;
        double step = live.step;
        double jump = live.jump;
        double leastJumpPower = live.jump;
        double gravity = live.gravity;
        double water = live.waterEfficiency;
        int levitation = live.levitation;
        boolean slowFalling = live.slowFalling;
        boolean dolphin = live.dolphin;
        double jumpBoost = player.getJumpBoostPower();
        for (State state : this.states) {
            free |= state.free;
            gliding |= state.gliding;
            speed = Math.max(speed, state.speed);
            step = Math.max(step, state.step);
            jump = Math.max(jump, state.jump);
            leastJumpPower = Math.min(leastJumpPower, state.jump);
            gravity = Math.min(gravity, state.gravity);
            water = Math.max(water, state.waterEfficiency);
            levitation = Math.max(levitation, state.levitation);
            slowFalling |= state.slowFalling;
            dolphin |= state.dolphin;
        }
        if (free) {
            this.freeUntil = Math.max(this.freeUntil, now + 3);
        }

        AABB fromBox = player.getDimensions(player.getPose()).makeBoundingBox(from);
        AABB toBox = fromBox.move(delta);
        if (now < this.freeUntil || delta.lengthSqr() > 400 || !level.hasChunkAt(BlockPos.containing(to))
            || !level.hasChunkAt(BlockPos.containing(from))) {
            // The vanilla server already rejects moves of more than ten blocks.
            this.finish(to, delta, h, claimsGround, MotionRules.DRAG_H, true, false);
            this.pushes.removeIf(push -> push.id <= this.data.latency.confirmedId());
            return false;
        }

        Surroundings around = this.around(fromBox, toBox);
        if (around.piston) {
            this.freeUntil = now + 5;
        }
        boolean ghost = this.nearRemovedBlock(fromBox.minmax(toBox));

        // ---- Velocities from the server -------------------------------------------------------------------------
        double setH = 0;
        double setY = Double.NEGATIVE_INFINITY;
        double addH = 0;
        double addY = 0;
        int confirmed = this.data.latency.confirmedId();
        for (Push push : this.pushes) {
            if (push.id - 1 > confirmed) {
                continue;
            }
            if (push.set) {
                setH = Math.max(setH, push.velocity.horizontalDistance());
                setY = Math.max(setY, push.velocity.y);
            } else {
                addH += push.velocity.horizontalDistance();
                addY += Math.max(push.velocity.y, 0);
            }
        }

        // ---- Vertical -------------------------------------------------------------------------------------------
        double prev = this.lastDelta.y;
        double smallestGravity = slowFalling && prev <= 0 ? Math.min(gravity, 0.01) : gravity;
        boolean lost = this.velocityLost || around.sticky;
        double up = MotionRules.airBound(M, prev, smallestGravity, lost);
        double falling = up;
        if (levitation > 0) {
            up = Math.max(up, MotionRules.levitate(M, Math.max(prev, 0), (double) levitation) + MotionRules.EPS_V);
        }
        up = Math.max(up, setY + MotionRules.EPS_V);
        // The jump may come on top of any other velocity, but the game takes the larger one.
        double jumpPower = jump * Math.max(around.bestJumpFactor, 0.5) + this.bestJumpBoost(jumpBoost);
        boolean canJump = this.ground || ghost;
        if (canJump) {
            up = MotionRules.jumpBound(M, jumpPower, up);
        }
        double drop = Math.max(-falling, 0);
        boolean touches = Surroundings.reachesGround(player, fromBox, toBox, drop);
        boolean supported = Surroundings.supported(player, fromBox, toBox);
        if (touches || this.ground || ghost) {
            up = Math.max(up, h > 0.0001 ? step + MotionRules.EPS_V : 0);
        }
        if (supported || ghost) {
            up = Math.max(up, 0);
        }
        if (around.fluid) {
            up = Math.max(up, MotionRules.fluidBound(M, prev));
        }
        if (around.bubbles) {
            up = Math.max(up, Math.clamp(prev + 0.1, 0.8, 1.8) + 0.05);
        }
        if (around.climbable) {
            up = Math.max(up, 0.2 + MotionRules.EPS_V);
        }
        if (around.sticky) {
            up = Math.max(up, 0.2 + MotionRules.EPS_V);
        }
        if (around.honey) {
            up = Math.max(up, -0.04);
        }
        if (around.shulkerBox) {
            up = Math.max(up, 0.6);
        }
        if (around.bouncy) {
            up = Math.max(up, -this.deepestFall);
        }
        if (now < this.unloadedUntil) {
            // Without a loaded chunk the client falls at a fixed slow rate, or not at all.
            up = Math.max(up, 0);
        }
        up += addY;

        // ---- Horizontal -----------------------------------------------------------------------------------------
        boolean sprint = now <= this.sprintUntil;
        double walk = speed * (sprint ? 1.3 : 1);
        double airAccel = sprint ? MotionRules.AIR_ACCEL_SPRINT : MotionRules.AIR_ACCEL;
        boolean startsOnGround = this.ground || ghost;
        double accel = startsOnGround ? Math.max(MotionRules.groundAccel(walk, around.leastSlippery), airAccel) : airAccel;
        double carry = this.lastFriction;
        if (around.fluid) {
            boolean deep = !level.getFluidState(BlockPos.containing(from.x, from.y + 0.3, from.z)).isEmpty()
                && !level.getFluidState(BlockPos.containing(to.x, to.y + 0.3, to.z)).isEmpty();
            double swim = 0.02 + Math.max(walk - 0.02, 0) * Math.min(water, 1) + 0.02;
            accel = deep ? swim : Math.max(accel, swim);
            carry = dolphin ? Math.max(carry, 0.96) : carry;
        }
        // The smallest jump that the client may have made, in case it does not know of a jump effect yet.
        double leastJump = around.sticky ? 0 : leastJumpPower * (around.honey ? 0.5 : 1) - 0.05;
        boolean jumped = canJump && (delta.y > leastJump
            || delta.y >= 0 && !level.noCollision(player, fromBox.expandTowards(0, jumpPower, 0)));
        double boost = jumped && sprint ? MotionRules.SPRINT_JUMP : 0;
        // At an edge a sneaking client shortens the move but keeps its velocity.
        double before = player.isShiftKeyDown() ? Math.max(this.lastH, walk) : this.lastH;
        double side = MotionRules.horizontalBound(M, before, carry, setH, addH, accel, boost);

        // ---- Gliding --------------------------------------------------------------------------------------------
        boolean glideLimit = false;
        if (gliding) {
            Vec3 glide = this.glide(this.lastDelta, smallestGravity);
            Vec3 start = this.glide(new Vec3(this.lastDelta.x, (prev - smallestGravity) * MotionRules.DRAG_Y, this.lastDelta.z),
                smallestGravity);
            double most = Math.max(glide.horizontalDistance(), start.horizontalDistance()) + GLIDE_ERROR;
            double mostUp = Math.max(glide.y, start.y) + GLIDE_ERROR;
            if (now < this.boostUntil) {
                double total = Math.max(Math.max(glide.length(), start.length()), 1.75) + 0.1;
                most = Math.max(most, total);
                mostUp = Math.max(mostUp, total);
            }
            glideLimit = true;
            side = Math.max(side, most + setH + addH);
            up = Math.max(up, mostUp + addY);
        }

        double tooHigh = delta.y - up;
        double tooFast = h - side;
        if (tooFast > 0) {
            // Bodies push each other apart by up to 0.05 per tick. Looked up only when it matters.
            int bodies = level.getEntities(player, fromBox.minmax(toBox).inflate(0.5), Entity::isPushable).size();
            tooFast -= 0.05 * Math.min(bodies, 8);
        }
        if ((tooHigh > 0 || tooFast > 0) && this.nearMovingSolid(level, fromBox)) {
            tooHigh = 0;
            tooFast = 0;
        }

        boolean undo = false;
        if (glideLimit) {
            undo |= this.judge(CheckType.ELYTRA, Math.max(tooHigh, tooFast), h, side, delta.y, up);
        } else {
            undo |= this.judge(CheckType.FLY, tooHigh, h, side, delta.y, up);
            undo |= this.judge(CheckType.SPEED, tooFast, h, side, delta.y, up);
            if (tooFast <= 0) {
                undo |= this.checkSlow(player, around, h, before, carry, setH, addH, accel, delta.y, up);
            }
        }

        // ---- Ground claim ---------------------------------------------------------------------------------------
        boolean groundPossible = supported || ghost || around.shulkerBox
            || this.nearMovingSolid(level, fromBox);
        boolean grounded = claimsGround && groundPossible;
        if (claimsGround && !groundPossible && packet != null) {
            this.groundBuffer += 1;
            if (this.groundBuffer > 2 && this.data.flag(CheckType.NO_FALL, 1, "claimed ground with nothing below")) {
                packet.anticheat$setOnGround(false);
            }
        } else {
            this.groundBuffer = Math.max(0, this.groundBuffer - 0.05);
        }

        this.checkPushes(player, delta, around, accel, confirmed);

        double friction = around.fluid ? 0.9 : this.ground && !ghost ? around.mostSlippery * MotionRules.DRAG_H : MotionRules.DRAG_H;
        if (around.fluid && !startsOnGround) {
            friction = MotionRules.DRAG_H;
        }
        this.finish(to, delta, h, grounded, friction, supported || touches || around.sticky, !undo && grounded);
        return undo;
    }

    private void finish(Vec3 to, Vec3 delta, double h, boolean grounded, double friction, boolean lost, boolean safe) {
        this.position = to;
        this.lastDelta = delta;
        this.lastH = h;
        this.ground = grounded;
        this.lastFriction = friction;
        this.velocityLost = lost;
        double fall = Math.min(delta.y, 0) * MotionRules.DRAG_Y - 0.08;
        this.deepestFall = Math.min(fall, this.fallBefore);
        this.fallBefore = fall;
        if (safe) {
            this.lastSafe = to;
        }
    }

    private double bestJumpBoost(double live) {
        // The effect can end on the server first. Its removal reaches the client within the unconfirmed window.
        if (live > 0) {
            this.recentJumpBoost = live;
            this.recentJumpBoostId = this.data.latency.nextId();
        } else if (this.recentJumpBoostId + 2 < this.data.latency.confirmedId()) {
            this.recentJumpBoost = 0;
        }
        return Math.max(live, this.recentJumpBoost);
    }

    private double recentJumpBoost;
    private int recentJumpBoostId;

    private boolean judge(CheckType type, double excess, double h, double side, double y, double up) {
        double buffer = switch (type) {
            case FLY -> this.flyBuffer;
            case SPEED -> this.speedBuffer;
            default -> this.glideBuffer;
        };
        boolean undo = false;
        if (excess > 0) {
            buffer += Math.min(0.4 + excess * 5, 2);
            if (buffer > 1) {
                buffer = 1;
                undo = this.data.flag(type, Math.min(0.5 + excess * 2, 5), String.format(Locale.ROOT,
                    "moved %.3f sideways (limit %.3f) and %.3f up (limit %.3f)", h, side, y, up));
            }
        } else {
            buffer = Math.max(0, buffer - 0.02);
        }
        switch (type) {
            case FLY -> this.flyBuffer = buffer;
            case SPEED -> this.speedBuffer = buffer;
            default -> this.glideBuffer = buffer;
        }
        return undo;
    }

    /** Eating, blocking and drawing a bow scale the input. */
    private boolean checkSlow(ServerPlayer player, Surroundings around, double h, double before, double carry, double setH,
                              double addH, double accel, double y, double up) {
        if (this.usingTicks < 6 || around.fluid) {
            this.slowBuffer = Math.max(0, this.slowBuffer - 0.05);
            return false;
        }
        UseEffects effects = player.getUseItem().getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
        double boost = effects.canSprint() ? MotionRules.SPRINT_JUMP : 0;
        double side = MotionRules.horizontalBound(M, before, carry, setH, addH, accel * effects.speedMultiplier(), boost);
        if (h <= side || !player.level().getEntities(player, player.getBoundingBox().inflate(0.5), Entity::isPushable).isEmpty()) {
            this.slowBuffer = Math.max(0, this.slowBuffer - 0.1);
            return false;
        }
        if (++this.slowBuffer < 5) {
            return false;
        }
        return this.data.flag(CheckType.NO_SLOW, 0.5, String.format(Locale.ROOT, "moved %.3f sideways (limit %.3f)", h, side));
    }

    /** Transcribed from {@code LivingEntity.updateFallFlyingMovement}. */
    private Vec3 glide(Vec3 v, double gravity) {
        Vec3 look = Vec3.directionFromRotation(this.data.pitch, this.data.yaw);
        double pitch = Math.toRadians(this.data.pitch);
        double flat = look.horizontalDistance();
        double speed = v.horizontalDistance();
        double lift = Math.cos(pitch) * Math.cos(pitch);
        v = v.add(0, gravity * (-1 + lift * 0.75), 0);
        if (v.y < 0 && flat > 0) {
            double pull = v.y * -0.1 * lift;
            v = v.add(look.x * pull / flat, pull, look.z * pull / flat);
        }
        if (pitch < 0 && flat > 0) {
            double climb = speed * -Math.sin(pitch) * 0.04;
            v = v.add(-look.x * climb / flat, climb * 3.2, -look.z * climb / flat);
        }
        if (flat > 0) {
            v = v.add((look.x / flat * speed - v.x) * 0.1, 0, (look.z / flat * speed - v.z) * 0.1);
        }
        return v.multiply(0.99, 0.98, 0.99);
    }

    private void checkPushes(ServerPlayer player, Vec3 delta, Surroundings around, double accel, int confirmed) {
        boolean several = this.pushes.size() > 1;
        for (Iterator<Push> all = this.pushes.iterator(); all.hasNext();) {
            Push push = all.next();
            if (push.id - 1 > confirmed) {
                continue;
            }
            double length = push.velocity.horizontalDistance();
            push.bestUp = Math.max(push.bestUp, delta.y);
            if (length > 0) {
                push.bestAlong = Math.max(push.bestAlong, (delta.x * push.velocity.x + delta.z * push.velocity.z) / length);
            }
            AABB box = player.getDimensions(player.getPose()).makeBoundingBox(this.position());
            push.disturbed |= several || !push.set || around.fluid || around.sticky || around.climbable || around.honey
                || !player.level().noCollision(player, box.expandTowards(push.velocity).inflate(0.1, 0, 0.1).move(0, 0.05, 0));
            if (push.id > confirmed) {
                continue;
            }
            all.remove();
            if (push.disturbed || push.velocity.y < 0.1) {
                continue;
            }
            // The client starts its tick with exactly this velocity. Input can take away at most one tick of acceleration.
            boolean ignoredUp = push.bestUp < push.velocity.y * 0.9 - 0.02;
            boolean ignoredAlong = length - accel > 0.1 && push.bestAlong < (length - accel) * 0.9 - 0.02;
            if (!ignoredUp && !ignoredAlong) {
                this.pushMisses = Math.max(0, this.pushMisses - 1);
            } else if (++this.pushMisses >= 2) {
                this.data.flag(CheckType.VELOCITY, 1.5, String.format(Locale.ROOT,
                    "knocked %.2f up and %.2f along, moved %.2f and %.2f", push.velocity.y, length, push.bestUp, push.bestAlong));
            }
        }
    }

    /** The blocks around a movement, with those that the client may still see. */
    Surroundings around(AABB from, AABB to) {
        return Surroundings.scan(this.data.player().level(), from, to, this.removed);
    }

    /** Whether a block that the client may still see was just removed under or around a box. */
    public boolean nearRemovedBlock(AABB box) {
        if (this.manyChanges + 2 >= this.data.latency.confirmedId()) {
            return true;
        }
        AABB area = box.inflate(0.3, 0, 0.3).expandTowards(0, -1.1, 0);
        for (OldBlock old : this.removed) {
            if (old.state().blocksMotion() && area.intersects(new AABB(old.pos()))) {
                return true;
            }
        }
        return false;
    }

    /** Boats, shulkers and similar can be stood on, and the client may show them somewhere else. */
    private boolean nearMovingSolid(ServerLevel level, AABB box) {
        return !level.getEntities(this.data.player(), box.inflate(1.5), e -> e.canBeCollidedWith(this.data.player())).isEmpty();
    }

    /** @return true when the move should be undone */
    public boolean moveVehicle(Entity vehicle, Vec3 to) {
        Vec3 delta = to.subtract(vehicle.position());
        AABB box = vehicle.getBoundingBox();
        ServerLevel level = this.data.player().level();
        AABB below = box.move(delta).inflate(0.3, 0, 0.3).expandTowards(0, -1, 0);
        boolean floats = !(vehicle instanceof net.minecraft.world.entity.LivingEntity living && living.hasEffect(MobEffects.LEVITATION))
            && !vehicle.isFlyingVehicle() && !vehicle.isNoGravity() && !level.containsAnyLiquid(below)
            && level.noCollision(vehicle, below);
        this.vehicleHover = floats && delta.y >= -0.01 ? this.vehicleHover + 1 : 0;
        boolean undo = false;
        // The strongest horse rises for less than 25 ticks.
        if (this.vehicleHover > 25) {
            this.vehicleHover = 20;
            undo = this.data.flag(CheckType.VEHICLE, 1, "hovered in a vehicle");
        }
        if (vehicle instanceof AbstractBoat && delta.horizontalDistance() > 4) {
            undo |= this.data.flag(CheckType.VEHICLE, 1, String.format(Locale.ROOT, "boat moved %.1f in one tick", delta.horizontalDistance()));
        }
        return undo;
    }
}
