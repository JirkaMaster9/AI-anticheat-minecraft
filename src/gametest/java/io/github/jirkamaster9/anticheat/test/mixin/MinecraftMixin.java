package io.github.jirkamaster9.anticheat.test.mixin;

import io.github.jirkamaster9.anticheat.test.Lag;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the test client tick faster than 20 times a second. The test clock counts ticks, so the checks do not notice. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "getTickTargetMillis", at = @At("HEAD"), cancellable = true)
    private void test$fast(CallbackInfoReturnable<Float> cir) {
        if (Lag.fast) {
            cir.setReturnValue(1F);
        }
    }
}
