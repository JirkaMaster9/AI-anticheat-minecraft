package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.OrderRule;
import io.github.jirkamaster9.anticheat.core.OrderRule.Pair;
import io.github.jirkamaster9.anticheat.core.OrderRule.Step;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Messages in an order that the unmodified client never produces, such as an attack after the tick's movement. */
final class PacketOrderCheck extends Check {
    /** A state of the player on the server that the client may still believe in. */
    private final class Recent {
        private boolean before;
        private int until = Integer.MIN_VALUE;

        /** Runs before the tick's ping is sent, so everything of this tick is applied once that ping is answered. */
        void serverTick(boolean now) {
            if (now || this.before) {
                this.until = PacketOrderCheck.this.data.latency.nextId();
            }
            this.before = now;
        }

        boolean possible() {
            return this.before || PacketOrderCheck.this.data.latency.confirmedId() < this.until;
        }
    }

    private final Recent riding = new Recent();
    private final Recent spectating = new Recent();
    private double place = OrderRule.START;
    private @Nullable Step furthest;
    private Pair owed = Pair.NONE;
    private boolean flagged;
    /** What the settings said about this tick's report, and whether the newest message is part of it. */
    private boolean mayBlock;
    private boolean wrong;

    PacketOrderCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onServerTick(int serverTick) {
        ServerPlayer player = this.data.player();
        this.riding.serverTick(player.isPassenger());
        this.spectating.serverTick(player.isSpectator());
    }

    @Override
    public void onPacket(Packet<?> packet) {
        this.wrong = false;
        if (packet instanceof ServerboundClientTickEndPacket) {
            return;
        }
        boolean answersTeleport = this.owed == Pair.TELEPORT_POSITION && isAnswer(packet);
        this.pair(packet, answersTeleport);
        Step step = answersTeleport ? null : this.step(packet);
        if (step == null) {
            return;
        }
        if (OrderRule.tooLate(this.place, step)) {
            this.report(step.did + " after it " + this.furthest.did + " in the same tick");
        }
        double next = OrderRule.advance(this.place, step);
        if (next > this.place) {
            this.place = next;
            this.furthest = step;
        }
    }

    /** Runs right after {@link #onPacket} for the same message. Dropping a move would only put the player out of step. */
    @Override
    public boolean blocks(Packet<?> packet) {
        return this.wrong && this.mayBlock && !(packet instanceof ServerboundMovePlayerPacket);
    }

    @Override
    public void onClientTickEnd() {
        this.place = OrderRule.START;
        this.furthest = null;
        // KILL_AURA already reports a hit without any swing.
        this.owed = Pair.NONE;
        this.flagged = false;
    }

    private void pair(Packet<?> packet, boolean answersTeleport) {
        Pair got = answersTeleport ? Pair.TELEPORT_POSITION
            : packet instanceof ServerboundSwingPacket swing && swing.getHand() == InteractionHand.MAIN_HAND ? Pair.MAIN_HAND_SWING
            : Pair.NONE;
        if (OrderRule.brokenPair(this.owed, got)) {
            this.report(this.owed == Pair.MAIN_HAND_SWING ? "did something else between a hit and its swing"
                : "did not send its position right after confirming a teleport");
        }
        this.owed = Pair.NONE;
        if (packet instanceof ServerboundAcceptTeleportationPacket) {
            this.owed = Pair.TELEPORT_POSITION;
        } else if ((isStab(packet) || isAttack(packet)) && !this.spectating.possible()) {
            // A spectator's click on an entity looks like an attack but has no swing.
            this.owed = Pair.MAIN_HAND_SWING;
        }
    }

    /** One wrong tick counts once, however many messages in it are out of order. */
    private void report(String detail) {
        this.wrong = true;
        if (!this.flagged) {
            this.flagged = true;
            this.mayBlock = this.flag(CheckType.PACKET_ORDER, 1, detail);
        }
    }

    /** The client answers teleports with this shape, whatever it is really standing on. */
    private static boolean isAnswer(Packet<?> packet) {
        return packet instanceof ServerboundMovePlayerPacket.PosRot move && !move.isOnGround() && !move.horizontalCollision();
    }

    private static boolean isStab(Packet<?> packet) {
        return packet instanceof ServerboundPlayerActionPacket action
            && action.getAction() == ServerboundPlayerActionPacket.Action.STAB;
    }

    private static boolean isAttack(Packet<?> packet) {
        if (!(packet instanceof ServerboundInteractPacket interact)) {
            return false;
        }
        boolean[] attack = new boolean[1];
        interact.dispatch(new ServerboundInteractPacket.Handler() {
            @Override
            public void onInteraction(InteractionHand hand) {
            }

            @Override
            public void onInteraction(InteractionHand hand, Vec3 location) {
            }

            @Override
            public void onAttack() {
                attack[0] = true;
            }
        });
        return attack[0];
    }

    /** Null for messages that say nothing about the order. */
    private @Nullable Step step(Packet<?> packet) {
        return switch (packet) {
            case ServerboundPongPacket pong -> Step.PONG;
            case ServerboundAcceptTeleportationPacket accept -> Step.TELEPORT_CONFIRM;
            case ServerboundContainerClickPacket click -> Step.MENU_CLICK;
            case ServerboundContainerClosePacket close -> Step.CLOSE_MENU;
            case ServerboundSetCarriedItemPacket slot -> Step.SLOT;
            case ServerboundInteractPacket interact -> isAttack(interact) ? Step.ATTACK : Step.USE;
            case ServerboundUseItemOnPacket use -> Step.USE;
            case ServerboundUseItemPacket use -> Step.USE;
            case ServerboundPickItemFromBlockPacket pick -> Step.PICK;
            case ServerboundPickItemFromEntityPacket pick -> Step.PICK;
            case ServerboundSwingPacket swing -> Step.SWING;
            case ServerboundPlayerActionPacket action -> switch (action.getAction()) {
                case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> Step.DIG;
                case DROP_ITEM, DROP_ALL_ITEMS -> Step.DROP;
                case RELEASE_USE_ITEM -> Step.RELEASE;
                case SWAP_ITEM_WITH_OFFHAND -> Step.SWAP_HANDS;
                case STAB -> Step.STAB;
            };
            case ServerboundPlayerAbilitiesPacket abilities -> Step.ABILITIES;
            case ServerboundPlayerCommandPacket command -> switch (command.getAction()) {
                case START_SPRINTING, STOP_SPRINTING -> Step.SPRINT;
                case START_RIDING_JUMP -> Step.RIDING_JUMP;
                case START_FALL_FLYING -> Step.GLIDE;
                default -> null;
            };
            case ServerboundPlayerInputPacket input -> Step.INPUT;
            case ServerboundMoveVehiclePacket vehicle -> Step.VEHICLE_MOVE;
            // A turn that the server ordered is answered before the keys are read, and looks like one made in the air.
            case ServerboundMovePlayerPacket.Rot turn -> turn.isOnGround() || turn.horizontalCollision() ? Step.TURN : null;
            // So does the answer when a vehicle that the client no longer knows was teleported with its rider.
            case ServerboundMovePlayerPacket.PosRot move -> isAnswer(move) && this.riding.possible() ? null : Step.MOVE;
            case ServerboundMovePlayerPacket move -> Step.MOVE;
            default -> null;
        };
    }
}
