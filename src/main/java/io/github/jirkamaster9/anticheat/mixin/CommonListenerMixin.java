package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.PlayerData;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
abstract class CommonListenerMixin {
    @Shadow
    @Final
    protected MinecraftServer server;

    @Inject(method = "handlePong", at = @At("HEAD"))
    private void anticheat$pong(ServerboundPongPacket packet, CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl game) {
            // Moves the packet to the server thread, in order with the movement packets around it.
            PacketUtils.ensureRunningOnSameThread(packet, game, this.server.packetProcessor());
            ((PlayerData.Holder) game).anticheat$data().latency.pong(packet.getId());
        }
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V", at = @At("HEAD"))
    private void anticheat$sent(Packet<?> packet, @Nullable ChannelFutureListener listener, CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl game && this.server.isSameThread()) {
            // Null while the listener's own constructor runs.
            PlayerData data = ((PlayerData.Holder) game).anticheat$data();
            if (data != null) {
                anticheat$inspect(data, packet);
            }
        }
    }

    @Unique
    private static void anticheat$inspect(PlayerData data, Packet<?> packet) {
        if (!(packet instanceof BundlePacket<?>)) {
            data.sent(packet);
        }
        switch (packet) {
            case ClientboundSetEntityMotionPacket motion when motion.getId() == data.player().getId() ->
                data.motion.pushed(motion.getMovement(), true);
            case ClientboundExplodePacket explosion -> explosion.playerKnockback().ifPresent(push -> data.motion.pushed(push, false));
            case ClientboundPlayerPositionPacket teleport -> data.motion.teleported(teleport.change(), teleport.relatives());
            case BundlePacket<?> bundle -> bundle.subPackets().forEach(inner -> anticheat$inspect(data, inner));
            default -> {
            }
        }
    }
}
