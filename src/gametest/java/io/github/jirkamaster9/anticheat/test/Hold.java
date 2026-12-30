package io.github.jirkamaster9.anticheat.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.network.protocol.Packet;

/** A cheat that keeps some of the client's packets back and releases them later. Used on the client thread only. */
public final class Hold {
    private static Predicate<Packet<?>> which;
    private static final List<Packet<?>> HELD = new ArrayList<>();

    private Hold() {
    }

    static void start(Predicate<Packet<?>> packets) {
        which = packets;
    }

    static void release(Consumer<Packet<?>> send) {
        which = null;
        List<Packet<?>> held = List.copyOf(HELD);
        HELD.clear();
        held.forEach(send);
    }

    /** @return true when the packet must not be sent now */
    public static boolean keep(Packet<?> packet) {
        return which != null && which.test(packet) && HELD.add(packet);
    }
}
