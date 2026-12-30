package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.AntiCheat;
import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts messages on the network thread. */
@Mixin(Connection.class)
abstract class ConnectionMixin {
    @Unique
    private long anticheat$second;
    @Unique
    private int anticheat$messages;

    @Shadow
    public abstract @Nullable PacketListener getPacketListener();

    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
        at = @At("HEAD"), cancellable = true)
    private void anticheat$count(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        if (!(this.getPacketListener() instanceof ServerGamePacketListenerImpl game)) {
            return;
        }
        long second = System.nanoTime() / 1_000_000_000L;
        if (second != this.anticheat$second) {
            this.anticheat$second = second;
            this.anticheat$messages = 0;
        }
        int limit = AntiCheat.config().packetsPerSecond;
        if (++this.anticheat$messages == limit + 1) {
            game.player.level().getServer().execute(() ->
                ((PlayerData.Holder) game).anticheat$data().flag(CheckType.PACKET_FLOOD, 10, "more than " + limit + " messages in a second"));
        }
        if (this.anticheat$messages > limit && AntiCheat.config().blockCheats) {
            ci.cancel();
        }
    }
}
