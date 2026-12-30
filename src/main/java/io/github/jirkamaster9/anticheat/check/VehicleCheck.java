package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.MotionRules;
import io.github.jirkamaster9.anticheat.core.VehicleRule;
import io.github.jirkamaster9.anticheat.world.Surroundings;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.animal.nautilus.AbstractNautilus;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.FoodOnAStickItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Compares each client tick of a steered vehicle with the most that the game's physics allow.
 *
 * <p>The rider's client moves boats, rafts, saddled horses, donkeys, mules and camels, pigs, striders, happy ghasts and
 * nautiluses. The server moves minecarts and everything without a saddle itself, so nobody can cheat with those.
 */
final class VehicleCheck extends Check {
    private static final DoubleArith M = DoubleArith.INSTANCE;
    /** The client may still slide the vehicle to its place for a few ticks after it mounts or is teleported. */
    private static final int SETTLE = 10;

    private enum Kind {
        BOAT, HORSE, CAMEL, PIG, STRIDER, GHAST, NAUTILUS
    }

    /** What the server knew about the vehicle in one tick. The client may still be acting on any unconfirmed one. */
    private record State(int id, double speed, double flyingSpeed, double step, double jump, double jumpBoost, double gravity,
                         double waterEfficiency, int levitation, boolean slowFalling, boolean dolphin) {
        State loosest(State o) {
            return new State(this.id, Math.max(this.speed, o.speed), Math.max(this.flyingSpeed, o.flyingSpeed),
                Math.max(this.step, o.step), Math.max(this.jump, o.jump), Math.max(this.jumpBoost, o.jumpBoost),
                Math.min(this.gravity, o.gravity), Math.max(this.waterEfficiency, o.waterEfficiency),
                Math.max(this.levitation, o.levitation), this.slowFalling | o.slowFalling, this.dolphin | o.dolphin);
        }
    }

    private record Push(int id, Vec3 velocity) {
    }

    private record Correction(int id, Vec3 position) {
    }

    /** The largest movement for one tick. */
    private record Limit(double side, double up) {
    }

    private final ArrayDeque<State> states = new ArrayDeque<>();
    private final List<Push> pushes = new ArrayList<>();
    private final ArrayDeque<Correction> corrections = new ArrayDeque<>();

    private Entity vehicle;
    private Kind kind;
    private Vec3 position;
    private Vec3 tickStart;
    private boolean moved;
    private boolean claimsGround;
    private Vec3 lastSafe;

    private Vec3 lastDelta = Vec3.ZERO;
    private boolean ground;
    private boolean velocityLost;
    private double carry;
    /** Falling speed that the vehicle may have had when it hit the ground, for the last three ticks. A bounce returns it. */
    private final double[] falls = new double[3];
    private AABB lastSwept;
    private boolean lastFluid;
    /** Water or lava around the vehicle was just removed, and the client does not know before this ping. */
    private int drainedId = Integer.MIN_VALUE;
    private boolean lastWet;
    private boolean splashed;
    /** Friction of the ground under the boat, 0 in the air, or -1 when the server cannot know it. */
    private double boatFriction = -1;
    /** The last known friction of ground under the boat. The client may still slide on it after it is gone. */
    private double lastGround;

    private int freeUntil;
    private int unloadedUntil;
    private int sprintUntil;
    private int boostUntil;
    private int teleportId = Integer.MIN_VALUE;
    /** Ticks without a move message that are still forgiven. */
    private double patience = 3;

    private boolean jumpKey;
    private int jumpKeySince;
    private double jumpAsked = -1;
    private double jumpPending;
    private int dashReadyAt;

    private double flyBuffer;
    private double speedBuffer;
    private int instantJumps;

    VehicleCheck(PlayerData data) {
        super(data);
    }

    private static Kind kindOf(Entity vehicle) {
        return switch (vehicle) {
            case AbstractBoat boat -> Kind.BOAT;
            case Camel camel -> Kind.CAMEL;
            case AbstractHorse horse -> Kind.HORSE;
            case Pig pig -> Kind.PIG;
            case Strider strider -> Kind.STRIDER;
            case HappyGhast ghast -> Kind.GHAST;
            case AbstractNautilus nautilus -> Kind.NAUTILUS;
            // Another mod's vehicle has its own physics.
            default -> null;
        };
    }

    /** The vehicle that the player steers, or null. */
    private Entity steered() {
        ServerPlayer player = this.data.player();
        Entity root = player.getRootVehicle();
        return root != player && root.getControllingPassenger() == player ? root : null;
    }

    // ---- What the server did ------------------------------------------------------------------------------------

    @Override
    public void onSend(Packet<?> packet) {
        Entity root = this.data.player().getRootVehicle();
        int id = this.data.latency.nextId();
        switch (packet) {
            case ClientboundSetEntityMotionPacket motion when motion.getId() == root.getId() && this.pushes.size() < 200 ->
                this.pushes.add(new Push(id, motion.getMovement()));
            case ClientboundTeleportEntityPacket teleport when teleport.id() == root.getId() -> this.teleportId = id;
            case ClientboundMoveVehiclePacket move when this.corrections.size() < 200 ->
                this.corrections.add(new Correction(id, move.position()));
            case ClientboundBlockUpdatePacket update -> this.blockSent(id, update.getPos(), update.getBlockState());
            case ClientboundSectionBlocksUpdatePacket update when this.lastFluid ->
                update.runUpdates((pos, state) -> this.blockSent(id, pos, state));
            default -> {
            }
        }
    }

    /** Until the client hears of it, it may go on swimming in water that is gone. */
    private void blockSent(int id, BlockPos pos, BlockState state) {
        if (this.lastFluid && state.getFluidState().isEmpty() && this.lastSwept.inflate(3).contains(Vec3.atCenterOf(pos))) {
            this.drainedId = id;
        }
    }

    @Override
    public void onServerTick(int serverTick) {
        if (this.vehicle instanceof LivingEntity living) {
            this.states.add(this.current(living));
            while (this.states.size() > 3) {
                Iterator<State> all = this.states.iterator();
                all.next();
                all.next();
                if (all.next().id > this.data.latency.confirmedId() && this.states.size() < 1200) {
                    break;
                }
                this.states.poll();
            }
        }
    }

    private static double value(LivingEntity living, net.minecraft.core.Holder<Attribute> attribute, double otherwise) {
        return living.getAttributes().hasAttribute(attribute) ? living.getAttributeValue(attribute) : otherwise;
    }

    private State current(LivingEntity living) {
        double speed = value(living, Attributes.MOVEMENT_SPEED, 0);
        if (living instanceof Strider strider && strider.isSuffocating()) {
            // The client warms its strider up by itself, before the server does.
            speed /= 0.66;
        }
        MobEffectInstance levitation = living.getEffect(MobEffects.LEVITATION);
        return new State(this.data.latency.nextId(), speed, value(living, Attributes.FLYING_SPEED, 0),
            Math.max(value(living, Attributes.STEP_HEIGHT, 0.6), 1), value(living, Attributes.JUMP_STRENGTH, 0),
            living.getJumpBoostPower(), living.getGravity(), value(living, Attributes.WATER_MOVEMENT_EFFICIENCY, 0),
            levitation == null ? 0 : levitation.getAmplifier() + 1,
            living.hasEffect(MobEffects.SLOW_FALLING), living.hasEffect(MobEffects.DOLPHINS_GRACE));
    }

    // ---- What the client did ------------------------------------------------------------------------------------

    @Override
    public void onPacket(Packet<?> packet) {
        switch (packet) {
            case ServerboundMoveVehiclePacket move -> this.move(move);
            case ServerboundPlayerInputPacket input -> {
                if (input.input().jump() && !this.jumpKey) {
                    this.jumpKeySince = this.data.clientTick;
                }
                this.jumpKey = input.input().jump();
            }
            case ServerboundPlayerCommandPacket command
                when command.getAction() == ServerboundPlayerCommandPacket.Action.START_RIDING_JUMP -> this.jump(command.getData());
            case ServerboundUseItemPacket use when this.data.player().getItemInHand(use.getHand()).getItem() instanceof FoodOnAStickItem<?> ->
                // A boost lasts at most 980 ticks, and starts on the client when the server's answer arrives.
                this.boostUntil = this.data.clientTick + 1080;
            default -> {
            }
        }
    }

    private void jump(int power) {
        this.jumpAsked = VehicleRule.jumpScale(power);
        if (this.vehicle == null) {
            return;
        }
        // The key message of the first tick arrives after that tick's charging, and the release does not charge.
        double ticks = this.jumpKey ? this.data.clientTick - this.jumpKeySince - 1 : 0;
        double limit = VehicleRule.chargeLimit(M, Math.max(ticks, 0));
        if (power <= limit) {
            this.instantJumps = Math.max(0, this.instantJumps - 1);
        } else if (++this.instantJumps >= 2) {
            this.flag(CheckType.VEHICLE_JUMP, 1.5, String.format(Locale.ROOT, "%s jumped with power %d after charging for %.0f ticks (limit %.0f)",
                this.name(), power, Math.max(ticks, 0), limit));
        }
    }

    private void move(ServerboundMoveVehiclePacket packet) {
        Entity steered = this.steered();
        Vec3 to = packet.position();
        if (steered == null || !Double.isFinite(to.x + to.y + to.z)) {
            // The server ignores the message as well.
            this.vehicle = null;
            return;
        }
        if (steered != this.vehicle) {
            this.start(steered, to);
        }
        this.claimsGround = packet.onGround();
        for (Iterator<Correction> all = this.corrections.iterator(); all.hasNext();) {
            Correction correction = all.next();
            if (correction.position.distanceToSqr(to) < 1.0E-8) {
                // The client's answer to being put back. It keeps its velocity, and this is not a tick of movement.
                while (this.corrections.poll() != correction) {
                    // Older ones can no longer be answered.
                }
                this.position = to;
                this.tickStart = to;
                this.boatFriction = -1;
                return;
            }
        }
        this.position = to;
        this.moved = true;
    }

    private void start(Entity steered, Vec3 at) {
        this.vehicle = steered;
        this.kind = kindOf(steered);
        this.position = at;
        this.tickStart = at;
        this.lastSafe = null;
        this.lastDelta = Vec3.ZERO;
        this.ground = false;
        this.velocityLost = true;
        this.carry = 1;
        java.util.Arrays.fill(this.falls, 0);
        this.lastFluid = false;
        this.lastWet = false;
        this.boatFriction = -1;
        this.jumpPending = 0;
        this.jumpAsked = -1;
        this.dashReadyAt = 0;
        this.states.clear();
        this.freeUntil = this.data.clientTick + SETTLE;
    }

    @Override
    public void onClientTickEnd() {
        ServerPlayer player = this.data.player();
        int now = this.data.clientTick;
        if (player.isSprinting()) {
            this.sprintUntil = now + 3;
        }
        this.patience = Math.min(3, this.patience + 0.005);
        int confirmed = this.data.latency.confirmedId();
        if (this.vehicle != null && this.vehicle != this.steered()) {
            this.vehicle = null;
        }
        if (this.vehicle == null || this.kind == null) {
            this.pushes.removeIf(push -> push.id <= confirmed);
            this.corrections.removeIf(correction -> correction.id <= confirmed);
            this.moved = false;
            return;
        }
        if (!this.moved && this.patience >= 1) {
            // For example, the client just put the carrot on a stick away and the server does not know yet.
            this.patience--;
            this.freeUntil = Math.max(this.freeUntil, now + SETTLE);
        }
        this.moved = false;
        if (this.teleportId - 1 <= confirmed && this.teleportId != Integer.MIN_VALUE) {
            this.freeUntil = Math.max(this.freeUntil, now + SETTLE);
            if (this.teleportId <= confirmed) {
                this.teleportId = Integer.MIN_VALUE;
            }
        }
        this.tick(player.level(), now, confirmed);
        this.pushes.removeIf(push -> push.id <= confirmed);
        this.corrections.removeIf(correction -> correction.id <= confirmed);
        this.tickStart = this.position;
    }

    private void tick(ServerLevel level, int now, int confirmed) {
        ServerPlayer player = this.data.player();
        Vec3 from = this.tickStart;
        Vec3 to = this.position;
        Vec3 delta = to.subtract(from);
        double h = delta.horizontalDistance();
        AABB fromBox = this.vehicle.getDimensions(this.vehicle.getPose()).makeBoundingBox(from);
        AABB toBox = fromBox.move(delta);

        if (player.connection.chunkSender.isPending(ChunkPos.asLong(BlockPos.containing(to)))) {
            this.unloadedUntil = now + 40;
        }
        boolean known = level.hasChunkAt(BlockPos.containing(from)) && level.hasChunkAt(BlockPos.containing(to));
        if (!known || delta.lengthSqr() > 400) {
            // The game itself refuses moves of more than ten blocks.
            this.freeUntil = Math.max(this.freeUntil, now + 1);
            this.finish(delta, false, true, 1, false);
            return;
        }
        Surroundings around = Surroundings.scan(level, fromBox, toBox);
        if (around.piston) {
            this.freeUntil = Math.max(this.freeUntil, now + 5);
        }
        AABB swept = fromBox.minmax(toBox);
        if (this.lastFluid && !around.fluid && !Surroundings.scan(level, this.lastSwept, this.lastSwept).fluid) {
            this.drainedId = this.data.latency.nextId();
        }
        this.lastSwept = swept;
        boolean drained = this.drainedId >= confirmed;
        this.lastFluid = around.fluid || drained;
        around.fluid |= drained;
        boolean ghost = this.data.motion.nearRemovedBlock(swept);
        boolean movingSolid = this.nearMovingSolid(level, swept);
        boolean supported = Surroundings.supported(this.vehicle, fromBox, toBox);

        double setH = 0;
        double setY = Double.NEGATIVE_INFINITY;
        double setLength = 0;
        for (Push push : this.pushes) {
            if (push.id - 1 <= confirmed) {
                setH = Math.max(setH, push.velocity.horizontalDistance());
                setY = Math.max(setY, push.velocity.y);
                setLength = Math.max(setLength, push.velocity.length());
            }
        }

        // The jump bar's message is sent after the vehicle moved, so it counts from the next tick on.
        double jump = this.jumpPending;
        if (this.kind == Kind.NAUTILUS || this.ground) {
            this.jumpPending = 0;
        }
        if (this.jumpAsked >= 0) {
            boolean ignored = this.kind == Kind.CAMEL && !this.claimsGround || this.isDasher() && now < this.dashReadyAt;
            this.jumpPending = ignored ? 0 : this.jumpAsked;
            this.jumpAsked = -1;
        }

        double drop = Math.max(-this.lastDelta.y, 0) + 0.1;
        boolean touches = Surroundings.reachesGround(this.vehicle, fromBox, toBox, drop);
        Limit limit = switch (this.kind) {
            case BOAT -> this.boat(level, fromBox, around, ghost, drained, setH, setY);
            case GHAST -> this.ghast(around, setLength);
            default -> this.living(level, around, ghost, jump, setH, setY, setLength, now);
        };

        // ---- Things that can lift any vehicle -------------------------------------------------------------------
        double up = limit.up;
        double step = this.kind != Kind.BOAT && (touches || this.ground || ghost) && h > 0.0001 ? this.loosest().step : 0;
        if (supported || ghost) {
            up = Math.max(up, 0);
        }
        if (around.bubbles) {
            up = Math.max(up, this.kind == Kind.BOAT ? 0.75 : 1.85);
        }
        if (around.sticky || around.climbable && this.climbs()) {
            up = Math.max(up, 0.2 + VehicleRule.EPS);
        }
        if (around.honey) {
            up = Math.max(up, -0.04);
        }
        if (around.shulkerBox) {
            up = Math.max(up, 0.6);
        }
        if (around.bouncy) {
            up = Math.max(up, Math.max(this.falls[0], Math.max(this.falls[1], this.falls[2])));
        }
        if (now < this.unloadedUntil) {
            up = Math.max(up, 0);
        }

        double tooHigh;
        double tooFast;
        boolean stepped = delta.y > up && step > 0 && delta.y <= step + VehicleRule.EPS;
        if (this.kind == Kind.GHAST) {
            // It flies freely, so only the length of the whole move is limited.
            double y = stepped || delta.y > 0 && delta.y <= up && (around.bouncy || around.bubbles || around.shulkerBox) ? 0 : delta.y;
            tooFast = Math.sqrt(h * h + y * y) - limit.side;
            tooHigh = 0;
        } else {
            tooHigh = stepped ? 0 : delta.y - up;
            tooFast = h - limit.side;
        }
        if (movingSolid) {
            tooHigh = 0;
        }

        boolean free = now < this.freeUntil;
        boolean undo = false;
        if (!free) {
            this.flyBuffer = this.judge(this.flyBuffer, tooHigh);
            this.speedBuffer = this.judge(this.speedBuffer, tooFast);
            if (tooHigh > 0 && this.flyBuffer > 1) {
                this.flyBuffer = 1;
                undo = this.flag(CheckType.VEHICLE_FLY, Math.min(0.5 + tooHigh * 2, 5), String.format(Locale.ROOT,
                    "%s moved %.3f up (limit %.3f) and %.3f sideways", this.name(), delta.y, up, h));
            }
            if (tooFast > 0 && this.speedBuffer > 1) {
                this.speedBuffer = 1;
                undo |= this.flag(CheckType.VEHICLE_SPEED, Math.min(0.5 + tooFast * 2, 5), String.format(Locale.ROOT,
                    "%s moved %.3f sideways (limit %.3f) and %.3f up", this.name(), h, limit.side, delta.y));
            }
        }

        boolean groundPossible = supported || ghost || movingSolid || around.shulkerBox || this.kind == Kind.STRIDER && around.fluid;
        boolean lost = free || supported || touches || around.sticky || stepped || this.kind == Kind.BOAT && this.splashed;
        this.finish(stepped ? new Vec3(delta.x, 0, delta.z) : delta, this.claimsGround && groundPossible, lost,
            this.nextCarry(level, around, ghost), !free && tooHigh <= 0 && tooFast <= 0);
        if (undo && this.lastSafe != null && this.vehicle.level() == level) {
            this.vehicle.absSnapTo(this.lastSafe.x, this.lastSafe.y, this.lastSafe.z, this.vehicle.getYRot(), this.vehicle.getXRot());
            player.connection.send(ClientboundMoveVehiclePacket.fromEntity(this.vehicle));
        }
    }

    private void finish(Vec3 delta, boolean grounded, boolean lost, double carry, boolean safe) {
        this.lastDelta = delta;
        this.ground = grounded;
        this.velocityLost = lost;
        this.carry = carry;
        this.falls[this.data.clientTick % 3] = Math.max(-delta.y, 0) + 0.08;
        if (safe) {
            this.lastSafe = this.position;
        }
        if (this.vehicle instanceof AbstractBoat boat) {
            // The server's boat is exactly where the client's is, unless the last move was refused.
            float friction = boat.position().distanceToSqr(this.position) < 1.0E-8 ? boat.getGroundFriction() : -1;
            this.boatFriction = Float.isNaN(friction) ? 0 : friction;
            if (this.boatFriction > 0) {
                this.lastGround = this.boatFriction;
            }
        }
    }

    private double judge(double buffer, double excess) {
        return excess > 0 ? buffer + Math.min(0.4 + excess * 5, 2) : Math.max(0, buffer - 0.02);
    }

    // ---- Limits per vehicle -------------------------------------------------------------------------------------

    private Limit boat(ServerLevel level, AABB box, Surroundings around, boolean ghost, boolean drained,
                       double setH, double setY) {
        double prev = this.lastDelta.y;
        boolean wet = inWater(level, box);
        boolean splash = wet && !this.lastWet;
        this.lastWet = wet;
        this.splashed = splash;
        double current = around.fluid ? VehicleRule.CURRENT : 0;
        double friction;
        double up;
        if (splash) {
            // The game skips drag and gravity in the tick in which a boat drops into water.
            friction = 1;
            up = Math.max(VehicleRule.boatSurface(M, Math.max(-prev, 0)), prev + VehicleRule.EPS);
        } else if (wet) {
            friction = VehicleRule.BOAT_DRAG;
            up = VehicleRule.boatWaterRise(M, prev);
            if (this.velocityLost) {
                up = Math.max(up, VehicleRule.boatWaterRise(M, 0.0));
            }
        } else {
            if (ghost || this.boatFriction < 0) {
                friction = Math.max(Math.max(VehicleRule.BOAT_DRAG, around.mostSlippery), this.lastGround);
            } else {
                friction = this.boatFriction == 0 ? VehicleRule.BOAT_DRAG : this.boatFriction;
            }
            up = VehicleRule.boatRise(M, prev, this.vehicle.getGravity(), this.velocityLost || around.sticky) + current;
            if (drained) {
                friction = Math.max(friction, VehicleRule.BOAT_DRAG);
                up = Math.max(up, VehicleRule.boatWaterRise(M, prev));
            }
        }
        up = Math.max(up, setY + VehicleRule.EPS);
        double side = MotionRules.horizontalBound(M, this.lastDelta.horizontalDistance(), friction, setH, 0.0,
            VehicleRule.PADDLE + current, 0.0);
        return new Limit(side, up);
    }

    /** The game's own test for a boat in or under water. */
    private static boolean inWater(ServerLevel level, AABB box) {
        double top = box.maxY + 0.001;
        for (BlockPos pos : BlockPos.betweenClosed(
            Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
            Mth.ceil(box.maxX) - 1, Mth.ceil(top) - 1, Mth.ceil(box.maxZ) - 1)) {
            FluidState fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER)) {
                continue;
            }
            double surface = pos.getY() + (double) fluid.getHeight(level, pos);
            if (pos.getY() < Mth.ceil(box.minY + 0.001) && box.minY < surface || pos.getY() >= Mth.floor(box.maxY) && top < surface) {
                return true;
            }
        }
        return false;
    }

    private Limit ghast(Surroundings around, double setLength) {
        double accel = VehicleRule.ghastAccel(M, this.loosest().flyingSpeed) + (around.fluid ? VehicleRule.CURRENT : 0);
        double most = MotionRules.horizontalBound(M, this.lastDelta.length(), VehicleRule.FLY_DRAG, setLength, 0.0, accel, 0.0);
        return new Limit(most, most);
    }

    private Limit living(ServerLevel level, Surroundings around, boolean ghost, double jump, double setH, double setY,
                         double setLength, int now) {
        State state = this.loosest();
        double prev = this.lastDelta.y;
        boolean startsOnGround = this.ground || ghost;
        boolean swims = this.kind == Kind.NAUTILUS && around.fluid;
        double boost = now <= this.boostUntil ? 2.15 : 1;
        double speed = switch (this.kind) {
            case CAMEL -> state.speed + (now <= this.sprintUntil ? 0.1 : 0);
            case PIG -> state.speed * 0.225 * boost;
            case STRIDER -> state.speed * 0.55 * boost;
            case NAUTILUS -> state.speed * (around.fluid ? 0.0325 : 0.02);
            default -> state.speed;
        };
        double accel = speed * 0.1;
        if (startsOnGround) {
            accel = Math.max(accel, MotionRules.groundAccel(speed, around.leastSlippery));
        }
        if (swims) {
            accel = Math.max(accel, Math.max(speed, 0.02));
        } else if (around.fluid) {
            accel = Math.max(accel, 0.02 + Math.max(speed - 0.02, 0) * Math.min(state.waterEfficiency, 1)) + VehicleRule.CURRENT;
        }

        // ---- Jumps and dashes -----------------------------------------------------------------------------------
        double dash = 0;
        double jumpUp = Double.NEGATIVE_INFINITY;
        if (jump > 0) {
            double strength = state.jump * Math.max(around.bestJumpFactor, 0.5);
            if (this.kind == Kind.NAUTILUS) {
                dash = (around.fluid ? 1.2001 : 0.5001) * jump * state.speed;
                jumpUp = Math.max(prev, 0) + dash + accel + VehicleRule.EPS;
                this.dashReadyAt = now + 36;
            } else if (startsOnGround && this.kind == Kind.CAMEL) {
                dash = 22.2223 * jump * state.speed;
                jumpUp = Math.max(prev, 0) + VehicleRule.camelDashUp(M, strength, jump, state.jumpBoost) + VehicleRule.EPS;
                this.dashReadyAt = now + 50;
            } else if (startsOnGround && this.kind == Kind.HORSE) {
                dash = 0.4001 * jump;
                jumpUp = VehicleRule.horseJump(M, strength, jump, state.jumpBoost);
            }
        }

        // ---- Up and down ----------------------------------------------------------------------------------------
        double gravity = state.slowFalling && prev <= 0 ? Math.min(state.gravity, 0.01) : state.gravity;
        double lift = this.kind == Kind.NAUTILUS ? accel : 0;
        double up = VehicleRule.rise(M, prev, gravity, lift, this.velocityLost || around.sticky);
        if (state.levitation > 0) {
            up = Math.max(up, MotionRules.levitate(M, Math.max(prev, 0), (double) state.levitation) + lift + VehicleRule.EPS);
        }
        up = Math.max(Math.max(up, setY + lift + VehicleRule.EPS), jumpUp);
        if (around.fluid) {
            up = Math.max(up, MotionRules.fluidBound(M, prev));
        }

        double side = MotionRules.horizontalBound(M, this.lastDelta.horizontalDistance(), this.carry, setH, 0.0, accel, dash);
        if (swims) {
            // It swims in the direction it looks, so the length of the whole move is what counts.
            double most = MotionRules.horizontalBound(M, this.lastDelta.length(), Math.max(this.carry, VehicleRule.NAUTILUS_DRAG),
                setLength, 0.0, accel, dash);
            side = Math.max(side, most);
            up = Math.max(up, most);
        }
        return new Limit(side, up);
    }

    /** The largest share of this tick's movement that a living vehicle can keep for the next. */
    private double nextCarry(ServerLevel level, Surroundings around, boolean ghost) {
        double friction = this.ground && !ghost ? around.mostSlippery * MotionRules.DRAG_H : MotionRules.DRAG_H;
        if (this.kind == Kind.BOAT || !around.fluid) {
            return friction;
        }
        double drag = switch (this.kind) {
            case NAUTILUS -> VehicleRule.NAUTILUS_DRAG;
            case HORSE, CAMEL -> this.vehicle instanceof SkeletonHorse ? 0.96 : 0.8;
            case STRIDER -> level.getFluidState(BlockPos.containing(this.position)).is(FluidTags.LAVA) ? 0.6 : 0.8;
            default -> 0.8;
        };
        return Math.max(friction, this.loosest().dolphin ? 0.96 : drag);
    }

    private State loosest() {
        State result = this.current((LivingEntity) this.vehicle);
        for (State state : this.states) {
            result = result.loosest(state);
        }
        return result;
    }

    private boolean isDasher() {
        return this.kind == Kind.CAMEL || this.kind == Kind.NAUTILUS;
    }

    private boolean climbs() {
        return this.kind == Kind.PIG || this.kind == Kind.STRIDER || this.kind == Kind.NAUTILUS;
    }

    /** Boats, shulkers and similar can be stood on, and the client may show them somewhere else. */
    private boolean nearMovingSolid(ServerLevel level, AABB box) {
        return !level.getEntities(this.vehicle, box.inflate(1),
            e -> !e.isPassengerOfSameVehicle(this.vehicle) && this.vehicle.canCollideWith(e)).isEmpty();
    }

    private String name() {
        return this.vehicle.getType().toShortString();
    }
}
