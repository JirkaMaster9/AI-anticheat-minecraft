package io.github.jirkamaster9.anticheat.test;

import static io.github.jirkamaster9.anticheat.CheckType.HELD_PACKETS;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** Clients that keep their movement to themselves, and players that have none to send. */
final class HeldTests {
    private HeldTests() {
    }

    static void legit(Harness h) {
        h.legit("stand still", () -> h.ticks(100));
        h.legit("stay on the death screen", () -> {
            h.command("kill @p");
            h.ticks(120);
            h.client((client, player, tick) -> player.respawn());
            h.ticks(60);
            waitUntilLoaded(h);
            h.ticks(60);
        });
    }

    static void cheats(Harness h) {
        h.cheat("hold movement back", HELD_PACKETS, () -> hold(h, packet -> packet instanceof ServerboundMovePlayerPacket));
        h.cheat("hold everything but ping answers back", HELD_PACKETS, () ->
            hold(h, packet -> !(packet instanceof ServerboundPongPacket) && !(packet instanceof ServerboundKeepAlivePacket)));
    }

    /** After a respawn the client does not move until its world is drawn, which takes real time and not ticks. */
    private static void waitUntilLoaded(Harness h) {
        h.context.waitFor(client -> client.getConnection() != null && client.getConnection().hasClientLoaded(),
            ClientGameTestContext.NO_TIMEOUT);
    }

    private static void hold(Harness h, Predicate<Packet<?>> packets) {
        waitUntilLoaded(h);
        // The server starts to expect positions only after it has seen one.
        h.ticks(25 + 2 * Integer.getInteger("anticheat.lag", 0));
        h.hold(o -> o.keyUp);
        for (int i = 0; i < 3; i++) {
            h.client((client, player, tick) -> Hold.start(packets));
            // Each of the three proven moments takes a round trip.
            walk(h, 50 + 10 * Integer.getInteger("anticheat.lag", 0));
            h.client((client, player, tick) -> Hold.release(client.getConnection()::send));
            walk(h, 10);
        }
    }

    private static void walk(Harness h, int ticks) {
        h.ticks(ticks, (client, player, tick) -> player.setYRot(player.getYRot() + 9));
    }
}
