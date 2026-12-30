package io.github.jirkamaster9.anticheat.test.mixin;

import io.github.jirkamaster9.anticheat.test.Hold;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets a test hold the client's packets back. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientListenerMixin {
    @Inject(method = "send", at = @At("HEAD"), cancellable = true)
    private void test$hold(Packet<?> packet, CallbackInfo ci) {
        if (Hold.keep(packet)) {
            ci.cancel();
        }
    }
}
