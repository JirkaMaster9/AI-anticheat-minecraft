package io.github.jirkamaster9.anticheat.test.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No crumbs while mining, for the same reason as in {@link ParticleEngineMixin}. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @Inject(method = {"addBreakingBlockEffect", "addDestroyBlockEffect"}, at = @At("HEAD"), cancellable = true)
    private void test$none(CallbackInfo ci) {
        ci.cancel();
    }
}
