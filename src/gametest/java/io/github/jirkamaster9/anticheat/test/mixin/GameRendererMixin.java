package io.github.jirkamaster9.anticheat.test.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws no world. Nobody looks at it, and without assets some entities, such as dropped items, crash the client. The
 * search for the block or entity under the crosshair still runs.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/GameRenderer;pick(F)V", shift = At.Shift.AFTER), cancellable = true)
    private void test$none(CallbackInfo ci) {
        ci.cancel();
    }
}
