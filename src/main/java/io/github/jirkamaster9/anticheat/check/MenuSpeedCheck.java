package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.BinomialRule;
import io.github.jirkamaster9.anticheat.core.DoubleArith;
import io.github.jirkamaster9.anticheat.core.MenuRule;
import java.util.ArrayDeque;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Chest stealers and inventory sorters.
 *
 * <p>It counts slots that the cursor has to travel to, not clicks. Vanilla sends many clicks for one press when a stack
 * is spread by dragging, when a double click collects a stack, and when a shift double click moves every stack of a
 * kind. Those need no travel and are left out.
 */
final class MenuSpeedCheck extends Check {
    /** Scrolling and touch screens go back and forth between a few slots without moving the cursor. */
    private static final int REMEMBERED_SLOTS = 4;

    private final FrameClock frames = new FrameClock();
    private final BinomialRule leaps = MenuRule.leaps();
    private final BinomialRule rhythm = MenuRule.rhythm();
    private final ArrayDeque<Integer> recentSlots = new ArrayDeque<>();
    private int menuId = -1;
    private ItemStack lastQuickMoved = ItemStack.EMPTY;
    private double earliest = Double.NEGATIVE_INFINITY;
    private Slot lastSlot;
    private int lastTick;
    private int lastGap = -1;
    private boolean block;

    MenuSpeedCheck(PlayerData data) {
        super(data);
    }

    private static double now() {
        return Latency.clock.getAsLong() / 1_000_000.0;
    }

    @Override
    public void onServerTick(int serverTick) {
        this.frames.sending(this.data.latency.nextId(), now());
    }

    @Override
    public void onClientTickEnd() {
        this.frames.tickEnded();
    }

    @Override
    public void onPacket(Packet<?> packet) {
        if (packet instanceof ServerboundPongPacket pong) {
            this.frames.answered(pong.getId());
        } else if (packet instanceof ServerboundContainerClickPacket click) {
            this.click(click);
        }
    }

    /** The answer for the packet that {@link #onPacket} just looked at. */
    @Override
    public boolean blocks(Packet<?> packet) {
        return packet instanceof ServerboundContainerClickPacket && this.block;
    }

    private void click(ServerboundContainerClickPacket click) {
        this.block = false;
        AbstractContainerMenu menu = this.data.player().containerMenu;
        int index = click.slotNum();
        // The game ignores these too. -999 is a click outside the menu.
        if (click.containerId() != menu.containerId || index < 0 || index >= menu.slots.size()) {
            return;
        }
        if (this.menuId != menu.containerId) {
            this.menuId = menu.containerId;
            this.recentSlots.clear();
            this.lastSlot = null;
            this.lastGap = -1;
            this.lastQuickMoved = ItemStack.EMPTY;
        }
        Slot slot = menu.slots.get(index);
        if (this.needsTravel(click.clickType(), slot) && this.isNew(index)) {
            this.reached(slot);
        }
    }

    private boolean needsTravel(ClickType type, Slot slot) {
        return switch (type) {
            case PICKUP, SWAP, THROW -> true;
            case QUICK_MOVE -> {
                ItemStack stack = slot.getItem();
                // Part of a shift double click, or a stack that is already gone.
                boolean sweep = stack.isEmpty() || ItemStack.isSameItemSameComponents(stack, this.lastQuickMoved);
                this.lastQuickMoved = stack.copy();
                yield !sweep;
            }
            case CLONE, QUICK_CRAFT, PICKUP_ALL -> false;
        };
    }

    private boolean isNew(int index) {
        boolean known = this.recentSlots.remove(index);
        this.recentSlots.addLast(index);
        if (this.recentSlots.size() > REMEMBERED_SLOTS) {
            this.recentSlots.removeFirst();
        }
        return !known;
    }

    private void reached(Slot slot) {
        double now = now();
        this.earliest = MenuRule.earliest(DoubleArith.INSTANCE, this.earliest, this.frames.inputNotBefore());
        if (MenuRule.tooFast(this.earliest, now)) {
            this.block = this.flag(CheckType.MENU_SPEED, 1,
                String.format(java.util.Locale.ROOT, "slots reached %.0f ms too early", this.earliest - now));
            this.earliest = now + MenuRule.FLICK_MS;
        }

        int gap = this.data.clientTick - this.lastTick;
        if (this.lastSlot != null) {
            this.leap(Math.hypot(slot.x - this.lastSlot.x, slot.y - this.lastSlot.y), gap);
            this.gap(gap);
        }
        this.lastSlot = slot;
        this.lastTick = this.data.clientTick;
    }

    private void leap(double distance, int gap) {
        if (distance >= MenuRule.LEAP_PIXELS && this.leaps.record(gap <= MenuRule.QUICK_TICKS)) {
            this.flag(CheckType.MENU_LEAP, 5, "at least " + this.leaps.threshold() + " of " + MenuRule.LEAP_WINDOW
                + " far slots were reached within " + MenuRule.QUICK_TICKS + " ticks");
        }
    }

    private void gap(int gap) {
        if (gap < MenuRule.RHYTHM_MIN_TICKS || gap > MenuRule.RHYTHM_MAX_TICKS) {
            this.lastGap = -1;
            return;
        }
        if (this.lastGap >= 0 && this.rhythm.record(gap == this.lastGap)) {
            this.flag(CheckType.MENU_RHYTHM, 5, "at least " + this.rhythm.threshold() + " of " + MenuRule.RHYTHM_WINDOW
                + " slots were clicked with equal spacing");
        }
        this.lastGap = gap;
    }
}
