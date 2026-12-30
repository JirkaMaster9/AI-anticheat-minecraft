package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Items;

/**
 * Times how fast a used totem is replaced.
 *
 * <p>Someone who waits in the inventory with the cursor on the next totem can be instant. So only totems used while the
 * player was moving or fighting count, because the client does neither while a menu is open.
 */
final class TotemCheck extends SwapCheck {
    private static final int BUSY_TICKS = 2;
    private static final int FORGET_TICKS = 100;

    private final BinomialRule rule = HumanLimits.AUTO_TOTEM.newRule();
    private int used = -1;
    private Event pop;
    private boolean busyAtPop;
    private int busyTick = -BUSY_TICKS - 1;
    private boolean swapped;

    TotemCheck(PlayerData data) {
        super(data);
    }

    private static int used(ServerPlayer player) {
        return player.getStats().getValue(Stats.ITEM_USED.get(Items.TOTEM_OF_UNDYING));
    }

    private boolean busy() {
        return this.data.clientTick - this.busyTick <= BUSY_TICKS;
    }

    @Override
    protected void settle() {
        ServerPlayer player = this.data.player();
        boolean offHand = player.getOffhandItem().has(DataComponents.DEATH_PROTECTION);
        if (this.pop != null) {
            // Remember the state at the moment the player learned of it.
            if (!this.pop.learned()) {
                this.busyAtPop = this.busy();
            }
            int age = this.pop.age();
            if (offHand) {
                if (this.swapped && age >= 0 && this.busyAtPop && this.steady() && this.rule.record(this.fast(age))) {
                    this.flag(CheckType.AUTO_TOTEM, 5, "at least " + this.rule.threshold() + " of "
                        + HumanLimits.AUTO_TOTEM.window + " used totems were replaced at once");
                }
                this.pop = null;
            } else if (age > FORGET_TICKS || !player.isAlive()) {
                this.pop = null;
            }
        }
        this.swapped = false;
        int now = used(player);
        if (this.used >= 0 && now > this.used && !offHand && !player.getMainHandItem().has(DataComponents.DEATH_PROTECTION)) {
            this.pop = new Event();
            this.busyAtPop = this.busy();
        }
        this.used = now;
    }

    @Override
    protected void before(Packet<?> packet) {
        switch (packet) {
            case ServerboundContainerClickPacket click -> this.swapped = true;
            case ServerboundPlayerActionPacket action -> {
                switch (action.getAction()) {
                    case SWAP_ITEM_WITH_OFFHAND -> this.swapped = true;
                    case START_DESTROY_BLOCK -> this.busyTick = this.data.clientTick;
                    default -> {
                    }
                }
            }
            case ServerboundInteractPacket interact -> this.busyTick = this.data.clientTick;
            case ServerboundUseItemPacket use -> this.busyTick = this.data.clientTick;
            case ServerboundUseItemOnPacket use -> this.busyTick = this.data.clientTick;
            default -> {
            }
        }
    }

    @Override
    public void onClientTickEnd() {
        super.onClientTickEnd();
        Input input = this.data.player().getLastClientInput();
        if (input.forward() || input.backward() || input.left() || input.right()) {
            this.busyTick = this.data.clientTick;
        }
    }
}
