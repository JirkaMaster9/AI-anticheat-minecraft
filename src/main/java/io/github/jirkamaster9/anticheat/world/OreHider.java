package io.github.jirkamaster9.anticheat.world;

import io.github.jirkamaster9.anticheat.AntiCheat;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Sends stone in place of ores that are buried on all six sides. The real ore is sent as soon as a neighbour opens.
 * A client cannot show what it was never told, so no X-ray detection is needed.
 */
public final class OreHider {
    private static final Map<Block, BlockState> COVERS = new IdentityHashMap<>();

    static {
        cover(Blocks.STONE, Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE, Blocks.REDSTONE_ORE,
            Blocks.LAPIS_ORE, Blocks.DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK);
        cover(Blocks.DEEPSLATE, Blocks.DEEPSLATE_COAL_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.DEEPSLATE_COPPER_ORE,
            Blocks.DEEPSLATE_GOLD_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
            Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.DEEPSLATE_EMERALD_ORE);
        cover(Blocks.NETHERRACK, Blocks.NETHER_GOLD_ORE, Blocks.NETHER_QUARTZ_ORE, Blocks.ANCIENT_DEBRIS);
    }

    private OreHider() {
    }

    private static void cover(Block cover, Block... ores) {
        for (Block ore : ores) {
            COVERS.put(ore, cover.defaultBlockState());
        }
    }

    public static boolean hides(BlockState state) {
        return COVERS.containsKey(state.getBlock());
    }

    /** The sections to send: the chunk's own ones, or copies where ores were covered. */
    public static LevelChunkSection[] sections(LevelChunk chunk) {
        LevelChunkSection[] own = chunk.getSections();
        if (!AntiCheat.config().hideOres || !(chunk.getLevel() instanceof ServerLevel level)) {
            return own;
        }
        LevelChunkSection[] result = own;
        for (int i = 0; i < own.length; i++) {
            if (!own[i].hasOnlyAir() && own[i].maybeHas(OreHider::hides)) {
                LevelChunkSection covered = cover(level, chunk, own, i);
                if (covered != null) {
                    if (result == own) {
                        result = own.clone();
                    }
                    result[i] = covered;
                }
            }
        }
        return result;
    }

    private static LevelChunkSection cover(ServerLevel level, LevelChunk chunk, LevelChunkSection[] sections, int index) {
        LevelChunkSection section = sections[index];
        LevelChunkSection copy = null;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState cover = COVERS.get(section.getBlockState(x, y, z).getBlock());
                    if (cover == null || !buried(level, chunk, sections, index, x, y, z)) {
                        continue;
                    }
                    if (copy == null) {
                        copy = section.copy();
                    }
                    copy.setBlockState(x, y, z, cover, false);
                }
            }
        }
        return copy;
    }

    private static boolean buried(ServerLevel level, LevelChunk chunk, LevelChunkSection[] sections, int index, int x, int y, int z) {
        for (Direction side : Direction.values()) {
            int nx = x + side.getStepX();
            int ny = y + side.getStepY();
            int nz = z + side.getStepZ();
            BlockState state;
            if ((nx | nz) >= 0 && nx < 16 && nz < 16) {
                int section = index + (ny < 0 ? -1 : ny > 15 ? 1 : 0);
                if (section < 0 || section >= sections.length) {
                    return false;
                }
                state = sections[section].getBlockState(nx, ny & 15, nz);
            } else {
                ChunkPos pos = chunk.getPos();
                LevelChunk next = level.getChunkSource().getChunkNow(pos.x + (nx >> 4), pos.z + (nz >> 4));
                if (next == null) {
                    return false;
                }
                state = next.getSection(index).getBlockState(nx & 15, ny, nz & 15);
            }
            if (!state.isSolidRender()) {
                return false;
            }
        }
        return true;
    }

    /** Shows the ores around a block that stopped being solid. */
    public static void opened(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            LevelChunk chunk = level.getChunkSource().getChunkNow(next.getX() >> 4, next.getZ() >> 4);
            if (chunk != null && hides(chunk.getBlockState(next))) {
                level.getChunkSource().blockChanged(next);
            }
        }
    }
}
