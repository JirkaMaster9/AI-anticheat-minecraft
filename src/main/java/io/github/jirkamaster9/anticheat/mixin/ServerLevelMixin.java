package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.AntiCheat;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.world.OreHider;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void anticheat$changed(BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo ci) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (!before.isAir() && before != after) {
            for (ServerPlayer player : level.players()) {
                if (player.connection != null) {
                    PlayerData.of(player).motion.blockChanged(pos, before);
                }
            }
        }
        if (AntiCheat.config().hideOres && before.isSolidRender() && !after.isSolidRender()) {
            OreHider.opened(level, pos);
        }
    }
}
