package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.UseRule;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The client starts no digging while it eats, drinks, blocks or draws a bow. */
final class UseCheck extends Check {
    private int startedAt = UseRule.NOT_USING;

    UseCheck(PlayerData data) {
        super(data);
    }

    private void observe() {
        ServerPlayer player = this.data.player();
        // When the item in the hand changes, the client stops at once and the server only in its next tick.
        boolean using = player.isUsingItem()
            && ItemStack.isSameItem(player.getItemInHand(player.getUsedItemHand()), player.getUseItem());
        this.startedAt = UseRule.observe(this.startedAt, using, this.data.latency.nextId());
    }

    @Override
    public void onPacket(Packet<?> packet) {
        this.observe();
    }

    @Override
    public boolean blocks(Packet<?> packet) {
        return packet instanceof ServerboundPlayerActionPacket action
            && action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK
            && UseRule.digImpossible(this.startedAt, this.data.latency.confirmedId())
            && this.flag(CheckType.USE_AND_DIG, 1, "started mining while using " + this.data.player().getUseItem().getItem());
    }

    @Override
    public void onServerTick(int serverTick) {
        this.observe();
    }
}
