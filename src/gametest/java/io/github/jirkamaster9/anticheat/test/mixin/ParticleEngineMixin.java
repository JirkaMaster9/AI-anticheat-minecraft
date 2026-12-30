package io.github.jirkamaster9.anticheat.test.mixin;

import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No particles: the tests run without downloaded assets, and the totem's particles crash the client then. */
@Mixin(ParticleEngine.class)
abstract class ParticleEngineMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void test$none(CallbackInfoReturnable<?> cir) {
        cir.setReturnValue(null);
    }
}
