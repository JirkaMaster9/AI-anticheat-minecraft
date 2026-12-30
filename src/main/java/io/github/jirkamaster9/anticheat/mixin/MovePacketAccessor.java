package io.github.jirkamaster9.anticheat.mixin;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerboundMovePlayerPacket.class)
public interface MovePacketAccessor {
    @Mutable
    @Accessor("onGround")
    void anticheat$setOnGround(boolean value);
}
