package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.PlayerData;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** This method returns normally only on the server thread, so it sees each packet once and in order. */
@Mixin(PacketUtils.class)
abstract class PacketUtilsMixin {
    @Inject(method = "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;"
        + "Lnet/minecraft/network/PacketProcessor;)V", at = @At("RETURN"))
    private static void anticheat$packet(Packet<?> packet, PacketListener listener, PacketProcessor processor, CallbackInfo ci) {
        if (listener instanceof PlayerData.Holder holder) {
            holder.anticheat$data().packet(packet);
        }
    }
}
