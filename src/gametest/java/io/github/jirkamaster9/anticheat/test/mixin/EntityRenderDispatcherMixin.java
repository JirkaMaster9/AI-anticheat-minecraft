package io.github.jirkamaster9.anticheat.test.mixin;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Picking up an item asks how to draw it, which crashes the client without assets. */
@Mixin(EntityRenderDispatcher.class)
abstract class EntityRenderDispatcherMixin {
    @Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true)
    private void test$none(CallbackInfoReturnable<EntityRenderState> cir) {
        cir.setReturnValue(new EntityRenderState());
    }
}
