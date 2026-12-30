package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.CheckType;
import io.github.jirkamaster9.anticheat.PlayerData;
import io.github.jirkamaster9.anticheat.core.MenuOpenRule;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;

/** Cheats that click in the inventory without opening it, or keep fighting and mining while a menu is open. */
final class MenuOpenCheck extends Check {
    private final MenuOpenRule rule = new MenuOpenRule();
    /** Once this ping is answered, the client has seen the newest message that closes a menu. */
    private int closeSeenAt;
    private boolean block;

    MenuOpenCheck(PlayerData data) {
        super(data);
    }

    @Override
    public void onSend(Packet<?> packet) {
        boolean takesMenuAway = packet instanceof ClientboundContainerClosePacket || packet instanceof ClientboundRespawnPacket
            || packet instanceof ClientboundLoginPacket || packet instanceof ClientboundPlayerCombatKillPacket
            || packet instanceof ClientboundOpenBookPacket || packet instanceof ClientboundOpenSignEditorPacket
            || packet instanceof ClientboundShowDialogPacket || packet instanceof ClientboundClearDialogPacket
            || packet instanceof ClientboundGameEventPacket event && event.getEvent() == ClientboundGameEventPacket.WIN_GAME;
        if (takesMenuAway) {
            this.rule.serverClosed();
            this.closeSeenAt = this.data.latency.nextId();
        }
    }

    @Override
    public void onPacket(Packet<?> packet) {
        this.block = false;
        if (this.data.latency.confirmedId() >= this.closeSeenAt) {
            this.rule.serverCloseSeen();
        }
        if (packet instanceof ServerboundContainerClickPacket) {
            this.rule.menuClicked();
        } else if (packet instanceof ServerboundContainerClosePacket) {
            this.rule.clientClosed();
        } else if (needsNoMenu(packet) && this.rule.acted()) {
            this.block = this.flag(CheckType.MENU_OPEN, 1, "used " + packet.type().id().getPath() + " with a menu open");
        }
    }

    @Override
    public boolean blocks(Packet<?> packet) {
        return this.block;
    }

    private static boolean needsNoMenu(Packet<?> packet) {
        return packet instanceof ServerboundInteractPacket || packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundUseItemPacket
            || packet instanceof ServerboundPlayerActionPacket action && switch (action.getAction()) {
                case START_DESTROY_BLOCK, STOP_DESTROY_BLOCK, DROP_ITEM, DROP_ALL_ITEMS, SWAP_ITEM_WITH_OFFHAND, STAB -> true;
                // Opening a menu stops mining, and a used item is let go of after it.
                case ABORT_DESTROY_BLOCK, RELEASE_USE_ITEM -> false;
            };
    }
}
