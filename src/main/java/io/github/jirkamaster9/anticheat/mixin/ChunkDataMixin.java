package io.github.jirkamaster9.anticheat.mixin;

import io.github.jirkamaster9.anticheat.world.OreHider;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The game asks for the sections twice in a row: once to size the buffer and once to fill it. */
@Mixin(ClientboundLevelChunkPacketData.class)
abstract class ChunkDataMixin {
    @Unique
    private static final ThreadLocal<LevelChunkSection @Nullable []> ANTICHEAT$SECTIONS = new ThreadLocal<>();

    @Redirect(method = "calculateChunkSize",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private static LevelChunkSection[] anticheat$cover(LevelChunk chunk) {
        LevelChunkSection[] sections = OreHider.sections(chunk);
        ANTICHEAT$SECTIONS.set(sections);
        return sections;
    }

    @Redirect(method = "extractChunkData",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private static LevelChunkSection[] anticheat$reuse(LevelChunk chunk) {
        LevelChunkSection[] sections = ANTICHEAT$SECTIONS.get();
        ANTICHEAT$SECTIONS.remove();
        return sections == null ? chunk.getSections() : sections;
    }
}
