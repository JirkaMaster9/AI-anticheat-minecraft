package io.github.jirkamaster9.anticheat.world;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** Where entities were in recent ticks, because players see the past. */
public final class EntityHistory {
    /** Ticks kept. Enough for three seconds of latency. */
    private static final int KEEP = 70;
    /** Mobs are followed for this long after the last hit on them. */
    private static final int FOLLOW = 200;
    /** The client glides to a new position over 3 ticks, and the server sends positions every 3 ticks at most. */
    private static final int SHOWN_LATE = 7;

    private record Sample(int tick, AABB box) {
    }

    private static final class Track {
        final ArrayDeque<Sample> samples = new ArrayDeque<>();
        int until;
    }

    private static final Map<Entity, Track> TRACKS = new HashMap<>();

    private EntityHistory() {
    }

    public static void tick(MinecraftServer server, int tick) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            follow(player, tick);
        }
        for (Iterator<Map.Entry<Entity, Track>> all = TRACKS.entrySet().iterator(); all.hasNext();) {
            Map.Entry<Entity, Track> entry = all.next();
            Track track = entry.getValue();
            if (entry.getKey().isRemoved() || track.until < tick) {
                all.remove();
                continue;
            }
            track.samples.add(new Sample(tick, entry.getKey().getBoundingBox()));
            if (track.samples.size() > KEEP) {
                track.samples.poll();
            }
        }
    }

    public static void follow(Entity entity, int tick) {
        TRACKS.computeIfAbsent(entity, e -> new Track()).until = tick + FOLLOW;
    }

    public static void clear() {
        TRACKS.clear();
    }

    /**
     * The smallest box around every place where a client that has seen server tick {@code seen} can show the entity,
     * or null when the history does not reach back far enough.
     */
    public static @Nullable AABB hull(Entity entity, int seen) {
        Track track = TRACKS.get(entity);
        if (track == null || track.samples.isEmpty() || track.samples.peek().tick > seen - SHOWN_LATE) {
            return null;
        }
        AABB hull = null;
        for (Sample sample : track.samples) {
            if (sample.tick >= seen - SHOWN_LATE && sample.tick <= seen + 1) {
                hull = hull == null ? sample.box : hull.minmax(sample.box);
            }
        }
        return hull;
    }
}
