package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;

/**
 * Times the way back after a meal: switch to food, eat, switch back. Leaving too early cancels the meal, so a person
 * leaves some time to spare, while a machine is back in the very tick in which the meal ended. The length of the meal
 * itself needs no check, because the server alone decides when it is over.
 */
final class EatCheck extends SwapCheck {
    /** The meal starts this soon after switching to the food. */
    private static final int START_TICKS = 5;
    private static final int RETURN_TICKS = 20;

    private final BinomialRule rule = HumanLimits.AUTO_EAT.newRule();
    private int cameFrom = -1;
    private int cameTick;
    /** The item being eaten, how often it was eaten before, and the slot to return to. */
    private Item food;
    private int eatenBefore;
    private int origin = -1;
    private Event finished;

    EatCheck(PlayerData data) {
        super(data);
    }

    @Override
    protected void settle() {
        ServerPlayer player = this.data.player();
        boolean eating = player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND
            && player.getUseItem().has(DataComponents.CONSUMABLE);
        if (eating && this.food == null) {
            // Carried on eating instead of going back.
            this.judge(false);
            this.food = player.getUseItem().getItem();
            this.eatenBefore = player.getStats().getValue(Stats.ITEM_USED.get(this.food));
            this.origin = this.data.clientTick - this.cameTick <= START_TICKS ? this.cameFrom : -1;
        } else if (!eating && this.food != null) {
            if (this.origin >= 0 && player.getStats().getValue(Stats.ITEM_USED.get(this.food)) > this.eatenBefore) {
                this.finished = new Event();
            }
            this.food = null;
        }
        if (this.finished != null && this.finished.age() > RETURN_TICKS) {
            this.judge(false);
        }
    }

    private void judge(boolean atOnce) {
        if (this.finished == null) {
            return;
        }
        this.finished = null;
        if (this.steady() && this.rule.record(atOnce)) {
            this.flag(CheckType.AUTO_EAT, 5, "at least " + this.rule.threshold() + " of "
                + HumanLimits.AUTO_EAT.window + " meals ended with a switch back in the same tick");
        }
    }

    @Override
    protected void before(Packet<?> packet) {
        if (packet instanceof ServerboundSetCarriedItemPacket carried) {
            int slot = this.data.player().getInventory().getSelectedSlot();
            if (carried.getSlot() != slot) {
                if (this.finished != null) {
                    this.judge(carried.getSlot() == this.origin && this.finished.age() == 0);
                }
                this.cameFrom = slot;
                this.cameTick = this.data.clientTick;
            }
        }
    }
}
