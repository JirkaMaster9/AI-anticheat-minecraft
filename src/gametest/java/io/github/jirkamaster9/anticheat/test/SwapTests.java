package io.github.jirkamaster9.anticheat.test;

import static io.github.jirkamaster9.anticheat.CheckType.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;

/** Totems, armour and food, replaced by a person's hands and by a machine. */
final class SwapTests {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};

    private SwapTests() {
    }

    private static int lag() {
        return Integer.getInteger("anticheat.lag", 0);
    }

    private static void click(Minecraft client, LocalPlayer player, int slot, int button, ClickType type) {
        client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, slot, button, type, player);
    }

    private static void openInventory(Harness h) {
        h.client((client, player, tick) -> client.setScreen(new InventoryScreen(player)));
    }

    private static void closeInventory(Harness h) {
        h.client((client, player, tick) -> player.closeContainer());
    }

    /** Walks the same way back next time, so the player stays in the arena. */
    private static void turnBack(Harness h) {
        h.client((client, player, tick) -> player.setYRot(player.getYRot() + 180));
    }

    /** Uses up the totem in the off hand while another one lies in the first inventory slot. */
    private static void useTotem(Harness h) {
        h.command("item replace entity @p weapon.offhand with totem_of_undying", "item replace entity @p inventory.0 with totem_of_undying");
        h.ticks(10 + 2 * lag());
        h.server(player -> {
            player.setHealth(1);
            player.invulnerableTime = 0;
            player.hurtServer(player.level(), player.damageSources().generic(), 1000);
        });
    }

    static void legit(Harness h) {
        h.legit("replace totems by hand", () -> {
            for (int i = 0; i < 16; i++) {
                h.hold(o -> o.keyUp);
                useTotem(h);
                h.ticks(2 * lag() + 4);
                h.release(o -> o.keyUp);
                openInventory(h);
                h.ticks(4);
                h.client((client, player, tick) -> click(client, player, 9, 40, ClickType.SWAP));
                h.ticks(2);
                closeInventory(h);
                turnBack(h);
            }
        });
        h.legit("wait in the inventory for the totem", () -> {
            openInventory(h);
            for (int i = 0; i < 16; i++) {
                useTotem(h);
                h.ticks(2 * lag() + 4, (client, player, tick) -> {
                    if (player.getOffhandItem().isEmpty() && player.getInventory().getItem(9).is(Items.TOTEM_OF_UNDYING)) {
                        click(client, player, 9, 40, ClickType.SWAP);
                    }
                });
            }
        });
        h.legit("put on armour by hand", () -> {
            for (int round = 0; round < 6; round++) {
                h.command("clear @p");
                for (int i = 0; i < 4; i++) {
                    h.command("item replace entity @p inventory." + i + " with iron_" + PIECES[i]);
                }
                h.ticks(5 + 2 * lag());
                openInventory(h);
                for (int i = 0; i < 4; i++) {
                    int slot = 9 + i;
                    h.ticks(4);
                    h.client((client, player, tick) -> click(client, player, slot, 0, ClickType.QUICK_MOVE));
                }
                h.ticks(3);
                closeInventory(h);
            }
        });
        h.legit("eat and switch back by hand", () -> {
            h.command("item replace entity @p hotbar.1 with golden_apple 64");
            for (int i = 0; i < 42; i++) {
                h.client((client, player, tick) -> player.getInventory().setSelectedSlot(1));
                h.hold(o -> o.keyUse);
                h.ticks(35 + 2 * lag());
                h.release(o -> o.keyUse);
                h.ticks(1 + i % 3);
                h.client((client, player, tick) -> player.getInventory().setSelectedSlot(0));
                h.ticks(3);
            }
        });
        h.legit("mine and eat in turns with both keys held", () -> {
            h.command("fill -3 -60 2 3 -57 6 dirt", "item replace entity @p weapon.offhand with golden_apple 64", "tp @p 0.5 -60 0.5 0 20");
            h.ticks(5);
            h.hold(o -> o.keyAttack);
            for (int i = 0; i < 12; i++) {
                h.hold(o -> o.keyUse);
                h.ticks(i % 3 == 0 ? 45 : 3 + i);
                h.release(o -> o.keyUse);
                h.ticks(1 + i % 4);
            }
        });
    }

    static void cheats(Harness h) {
        h.cheat("auto totem", AUTO_TOTEM, () -> {
            h.hold(o -> o.keyUp);
            for (int i = 0; i < 28; i++) {
                useTotem(h);
                h.ticks(2 * lag() + 6, (client, player, tick) -> {
                    if (player.getOffhandItem().isEmpty() && player.getInventory().getItem(9).is(Items.TOTEM_OF_UNDYING)) {
                        click(client, player, 9, 40, ClickType.SWAP);
                    }
                });
                turnBack(h);
            }
        });
        h.cheat("auto armour", AUTO_ARMOR, () -> {
            for (int round = 0; round < 12; round++) {
                h.command("clear @p");
                for (int i = 0; i < 4; i++) {
                    h.command("item replace entity @p inventory." + i + " with iron_" + PIECES[i]);
                }
                h.ticks(50 + 2 * lag(), (client, player, tick) -> {
                    for (int i = 0; i < 4; i++) {
                        if (player.getItemBySlot(ARMOR[i]).isEmpty() && !player.getInventory().getItem(9 + i).isEmpty()) {
                            click(client, player, 9 + i, 0, ClickType.QUICK_MOVE);
                        }
                    }
                });
            }
        });
        h.cheat("auto eat", AUTO_EAT, () -> {
            h.command("item replace entity @p hotbar.1 with golden_apple 64", "item replace entity @p hotbar.2 with golden_apple 64");
            for (int i = 0; i < 82; i++) {
                int food = 1 + i % 2;
                h.client((client, player, tick) -> {
                    player.getInventory().setSelectedSlot(food);
                    client.options.keyUse.setDown(true);
                    client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                });
                h.ticks(40 + 2 * lag(), (client, player, tick) -> {
                    if (!player.isUsingItem() && player.getInventory().getSelectedSlot() == food) {
                        client.options.keyUse.setDown(false);
                        player.getInventory().setSelectedSlot(0);
                    }
                });
            }
        });
        h.cheat("mine while eating", USE_AND_DIG, () -> {
            h.command("fill -3 -60 2 3 -57 6 stone", "item replace entity @p weapon.offhand with golden_apple 64", "tp @p 0.5 -60 0.5 0 20");
            h.ticks(5);
            h.hold(o -> o.keyUse);
            h.ticks(100 + 2 * lag(), (client, player, tick) -> {
                if (tick % 10 == 9) {
                    client.getConnection().send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, new BlockPos(0, -59, 2), Direction.NORTH, 0));
                }
            });
        });
    }
}
