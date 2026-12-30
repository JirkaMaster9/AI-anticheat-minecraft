package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.world.EntityHistory;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Inject(method = "tickServer", at = @At("RETURN"))
    private void anticheat$tick(BooleanSupplier haveTime, CallbackInfo ci) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        EntityHistory.tick(server, server.getTickCount());
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            PlayerData.of(player).serverTick(server.getTickCount());
        }
    }

    @Inject(method = "stopServer", at = @At("RETURN"))
    private void anticheat$stop(CallbackInfo ci) {
        EntityHistory.clear();
    }
}
