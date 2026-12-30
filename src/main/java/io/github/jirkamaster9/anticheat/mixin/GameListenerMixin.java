package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.PlayerData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every hook runs right after the packet reached the server thread and before the game acts on it. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class GameListenerMixin implements PlayerData.Holder {
    @Unique
    private static final String ON_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
        + "Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow
    public ServerPlayer player;
    @Shadow
    private @Nullable Vec3 awaitingPositionFromClient;
    @Shadow
    private int awaitingTeleport;

    @Unique
    private @Nullable PlayerData anticheat$data;

    @Shadow
    public abstract boolean hasClientLoaded();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void anticheat$create(CallbackInfo ci) {
        this.anticheat$data = new PlayerData((ServerGamePacketListenerImpl) (Object) this);
    }

    @Override
    public PlayerData anticheat$data() {
        return this.anticheat$data;
    }

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void anticheat$move(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (this.anticheat$data.motion.move(packet, this.awaitingPositionFromClient != null, this.hasClientLoaded())
            | this.anticheat$data.blocked(packet)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleAcceptTeleportPacket", at = @At("RETURN"))
    private void anticheat$teleportAccepted(ServerboundAcceptTeleportationPacket packet, CallbackInfo ci) {
        if (packet.getId() == this.awaitingTeleport && this.awaitingPositionFromClient == null) {
            this.anticheat$data.motion.teleportAccepted();
        }
    }

    @Inject(method = "handleClientTickEnd", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER))
    private void anticheat$tickEnd(ServerboundClientTickEndPacket packet, CallbackInfo ci) {
        this.anticheat$data.clientTickEnd();
    }

    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void anticheat$moveVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        Entity vehicle = this.player.getRootVehicle();
        if (vehicle != this.player && vehicle.getControllingPassenger() == this.player
            && this.anticheat$data.motion.moveVehicle(vehicle, packet.position())) {
            this.player.connection.send(ClientboundMoveVehiclePacket.fromEntity(vehicle));
            ci.cancel();
        }
    }

    @Inject(method = "handleInteract", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void anticheat$interact(ServerboundInteractPacket packet, CallbackInfo ci) {
        Entity target = packet.getTarget(this.player.level());
        if (target == null || !this.hasClientLoaded()) {
            return;
        }
        PlayerData data = this.anticheat$data;
        if (data.blocked(packet)) {
            ci.cancel();
        }
        int tick = this.player.level().getServer().getTickCount();
        packet.dispatch(new ServerboundInteractPacket.Handler() {
            @Override
            public void onInteraction(InteractionHand hand) {
                data.blocks.itemUsed();
            }

            @Override
            public void onInteraction(InteractionHand hand, Vec3 location) {
                data.blocks.itemUsed();
            }

            @Override
            public void onAttack() {
                if (data.combat.attack(target, tick)) {
                    ci.cancel();
                }
            }
        });
    }

    @Inject(method = "handleAnimate", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER))
    private void anticheat$swing(ServerboundSwingPacket packet, CallbackInfo ci) {
        this.anticheat$data.combat.swing();
        if (packet.getHand() == InteractionHand.MAIN_HAND && !this.anticheat$data.blocks.busy()) {
            this.anticheat$data.human.click();
        }
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void anticheat$action(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        PlayerData data = this.anticheat$data;
        boolean block = data.blocked(packet) | switch (packet.getAction()) {
            case START_DESTROY_BLOCK -> data.blocks.startDig(packet.getPos());
            case STOP_DESTROY_BLOCK -> data.blocks.stopDig(packet.getPos());
            case ABORT_DESTROY_BLOCK -> {
                data.blocks.abortDig();
                yield false;
            }
            case RELEASE_USE_ITEM -> {
                if (this.player.getUseItem().is(Items.TRIDENT)) {
                    data.motion.launched(40);
                }
                yield false;
            }
            case STAB -> {
                data.motion.launched(15);
                yield false;
            }
            default -> false;
        };
        if (block) {
            this.player.connection.ackBlockChangesUpTo(packet.getSequence());
            this.player.connection.send(new ClientboundBlockUpdatePacket(this.player.level(), packet.getPos()));
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItemOn", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void anticheat$useOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (this.hasClientLoaded() && (this.anticheat$data.blocked(packet)
            | this.anticheat$data.blocks.useOn(packet.getHitResult(), this.player.getItemInHand(packet.getHand())))) {
            this.player.connection.ackBlockChangesUpTo(packet.getSequence());
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItem", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER))
    private void anticheat$use(ServerboundUseItemPacket packet, CallbackInfo ci) {
        this.anticheat$data.blocks.itemUsed();
        ItemStack stack = this.player.getItemInHand(packet.getHand());
        Fireworks rocket = stack.get(DataComponents.FIREWORKS);
        if (rocket != null) {
            this.anticheat$data.motion.rocketUsed(rocket.flightDuration());
        }
    }

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void anticheat$menuClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        if (this.anticheat$data.packets.menuClick() | this.anticheat$data.blocked(packet)) {
            this.player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAbilities", at = @At(value = "INVOKE", target = ON_THREAD, shift = At.Shift.AFTER))
    private void anticheat$abilities(ServerboundPlayerAbilitiesPacket packet, CallbackInfo ci) {
        this.anticheat$data.packets.abilities(packet.isFlying());
    }
}
