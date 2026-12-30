package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.HumanLimits;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Times armour that is put on by clicking in the inventory. Each piece needs its own click in another place, and a
 * piece that broke has to be noticed first. Putting armour on from the hotbar is not timed, because holding the use
 * key and pressing number keys is fast for everyone.
 */
final class ArmorCheck extends SwapCheck {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** Clicks further apart than this do not belong together. */
    private static final int TOGETHER_TICKS = 40;

    private final BinomialRule rule = HumanLimits.AUTO_ARMOR.newRule();
    private final Item[] worn = new Item[SLOTS.length];
    private final Event[] lost = new Event[SLOTS.length];
    private boolean clicked;
    private int lastSlot = -1;
    private int lastTick;

    ArmorCheck(PlayerData data) {
        super(data);
    }

    @Override
    protected void settle() {
        ServerPlayer player = this.data.player();
        int filled = -1;
        int changes = 0;
        for (int i = 0; i < SLOTS.length; i++) {
            Item now = player.getItemBySlot(SLOTS[i]).getItem();
            if (this.worn[i] != null && now != this.worn[i]) {
                changes++;
                if (now != Items.AIR) {
                    filled = i;
                } else if (!this.clicked) {
                    this.lost[i] = new Event();
                }
            }
            this.worn[i] = now;
            if (this.lost[i] != null) {
                // Keeps the moment up to date at which the player learned of it.
                this.lost[i].learned();
            }
        }
        // One click changes one slot. More at once means that the server handed out the armour.
        if (this.clicked && filled >= 0 && changes == 1 && !player.hasInfiniteMaterials()) {
            this.judge(filled);
        }
        if (filled >= 0) {
            this.lost[filled] = null;
        }
        this.clicked = false;
    }

    private void judge(int slot) {
        int tick = this.data.clientTick;
        int delay = Integer.MAX_VALUE;
        if (this.lastSlot >= 0 && this.lastSlot != slot) {
            delay = tick - this.lastTick;
        }
        if (this.lost[slot] != null && this.lost[slot].age() >= 0) {
            delay = Math.min(delay, this.lost[slot].age());
        }
        this.lastSlot = slot;
        this.lastTick = tick;
        if (delay <= TOGETHER_TICKS && this.steady() && this.rule.record(this.fast(delay))) {
            this.flag(CheckType.AUTO_ARMOR, 5, "at least " + this.rule.threshold() + " of "
                + HumanLimits.AUTO_ARMOR.window + " armour pieces were put on at once");
        }
    }

    @Override
    protected void before(Packet<?> packet) {
        this.clicked = packet instanceof ServerboundContainerClickPacket click && click.containerId() == 0;
    }
}
