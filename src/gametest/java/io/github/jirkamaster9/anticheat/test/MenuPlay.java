package io.github.jirkamaster9.anticheat.test;

import static io.github.jirkamaster9.anticheat.CheckType.MENU_LEAP;
import static io.github.jirkamaster9.anticheat.CheckType.MENU_OPEN;
import static io.github.jirkamaster9.anticheat.CheckType.MENU_RHYTHM;
import static io.github.jirkamaster9.anticheat.CheckType.MENU_SPEED;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Situations with a double chest. The normal ones use the real mouse and keyboard code of the client. */
final class MenuPlay {
    private static final int CHEST_SLOTS = 54;
    private static final BlockPos CHEST = new BlockPos(0, -60, 2);

    private final Harness h;
    private final Random random = new Random(5);

    MenuPlay(Harness h) {
        this.h = h;
    }

    /** Puts down a double chest with one stack per slot and opens it with the use key. */
    private void open(java.util.function.IntFunction<ItemStack> items) {
        this.h.ticks(10);
        this.h.client((client, player, tick) -> {
            if (client.screen != null) {
                client.screen.onClose();
            }
        });
        this.h.ticks(10);
        this.h.command("setblock 0 -60 2 chest[facing=north,type=left]", "setblock 1 -60 2 chest[facing=north,type=right]");
        this.h.server(player -> {
            BlockState state = player.level().getBlockState(CHEST);
            Container chest = ChestBlock.getContainer((ChestBlock) state.getBlock(), state, player.level(), CHEST, true);
            for (int i = 0; i < CHEST_SLOTS; i++) {
                chest.setItem(i, items.apply(i));
            }
        });
        this.h.ticks(15);
        this.h.client((client, player, tick) -> PlayTest.look(player, Vec3.atCenterOf(CHEST)));
        this.h.ticks(3);
        this.h.context.getInput().pressKey(o -> o.keyUse);
        this.h.context.waitFor(client -> client.screen instanceof ContainerScreen, 200);
        this.h.ticks(15);
    }

    private static List<ItemStack> differentItems() {
        List<ItemStack> result = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR && item.getDefaultMaxStackSize() == 64 && result.size() < CHEST_SLOTS) {
                result.add(new ItemStack(item));
            }
        }
        return result;
    }

    private void openDifferent() {
        this.open(i -> differentItems().get(i));
    }

    private void moveTo(int slot) {
        double[] at = this.h.context.computeOnClient(client -> {
            Slot target = client.player.containerMenu.slots.get(slot);
            int scale = client.getWindow().getGuiScale();
            int left = (client.screen.width - 176) / 2;
            int top = (client.screen.height - 222) / 2;
            return new double[] {(left + target.x + 8) * scale, (top + target.y + 8) * scale};
        });
        this.h.context.getInput().setCursorPos(at[0], at[1]);
    }

    /** Presses and releases the left button through the menu's own mouse code. The test input cannot hold shift for it. */
    private void shiftClick(boolean secondOfDouble) {
        this.h.client((client, player, tick) -> {
            int scale = client.getWindow().getGuiScale();
            MouseButtonEvent event = new MouseButtonEvent(client.mouseHandler.xpos() / scale, client.mouseHandler.ypos() / scale,
                new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_MOD_SHIFT));
            client.screen.mouseClicked(event, secondOfDouble);
            client.screen.mouseReleased(event);
        });
        this.h.ticks(1);
    }

    private static void click(Minecraft client, LocalPlayer player, int slot, ClickType type) {
        client.gameMode.handleInventoryMouseClick(player.containerMenu.containerId, slot, 0, type, player);
    }

    private int stacksInChest() {
        this.h.ticks(20);
        AtomicInteger count = new AtomicInteger();
        this.h.server(player -> count.set((int) player.containerMenu.slots.subList(0, CHEST_SLOTS).stream().filter(Slot::hasItem).count()));
        return count.get();
    }

    private static void expect(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError("The situation did not happen: " + what);
        }
    }

    private List<Integer> shuffled() {
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < CHEST_SLOTS; i++) {
            slots.add(i);
        }
        Collections.shuffle(slots, this.random);
        return slots;
    }

    void legit() {
        this.legitOpen();
        this.h.legit("menu: shift click a chest empty", () -> {
            this.openDifferent();
            for (int slot = 0; slot < 36; slot++) {
                this.moveTo(slot);
                this.shiftClick(false);
                this.h.ticks(1 + this.random.nextInt(5));
            }
            expect(this.stacksInChest() == CHEST_SLOTS - 36, "36 stacks moved");
        });
        this.h.legit("menu: shift double click moves every stack of a kind", () -> {
            this.open(i -> new ItemStack(i == 53 ? Items.DIAMOND : Items.WOODEN_SWORD));
            this.moveTo(53);
            this.h.context.getInput().pressMouse(0);
            this.h.ticks(3);
            this.moveTo(4);
            this.shiftClick(false);
            this.shiftClick(true);
            expect(this.stacksInChest() <= 18, "the whole kind moved");
        });
        this.h.legit("menu: spread a stack by dragging", () -> {
            this.open(i -> i == 53 ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
            this.moveTo(53);
            this.h.context.getInput().pressMouse(0);
            this.h.ticks(3);
            this.moveTo(0);
            this.h.context.getInput().holdMouse(0);
            for (int slot = 0; slot < 45; slot++) {
                this.moveTo(slot);
                this.h.ticks(1);
            }
            this.h.context.getInput().releaseMouse(0);
            expect(this.stacksInChest() >= 40, "the stack was spread");
        });
        this.h.legit("menu: fast shift drag with a mouse helper mod", () -> {
            this.openDifferent();
            this.h.ticks(9, (client, player, tick) -> {
                for (int i = tick * 4; i < tick * 4 + 4; i++) {
                    int row = i / 9;
                    click(client, player, row * 9 + (row % 2 == 0 ? i % 9 : 8 - i % 9), ClickType.QUICK_MOVE);
                }
            });
            expect(this.stacksInChest() == CHEST_SLOTS - 36, "36 stacks moved");
        });
    }

    /** Uses the item in hand, which needs no target. */
    private void use() {
        this.h.context.getInput().pressKey(o -> o.keyUse);
        this.h.ticks(2);
    }

    void legitOpen() {
        this.h.legit("menu: close it, then use things", () -> {
            for (int i = 0; i < 5; i++) {
                this.openDifferent();
                this.h.client((client, player, tick) -> click(client, player, 3, ClickType.PICKUP));
                this.h.client((client, player, tick) -> client.screen.onClose());
                this.use();
            }
        });
        this.h.legit("menu: the server closes it while the player clicks", () -> {
            for (int i = 0; i < 5; i++) {
                this.openDifferent();
                this.h.server(player -> player.closeContainer());
                for (int tick = 0; tick < 12; tick++) {
                    this.h.client((client, player, t) -> {
                        if (client.screen instanceof ContainerScreen) {
                            click(client, player, 3, ClickType.PICKUP);
                        }
                    });
                    this.h.context.getInput().pressKey(o -> o.keyUse);
                }
                this.h.client((client, player, tick) -> player.closeContainer());
            }
        });
        this.h.legit("menu: die with it open, then use things", () -> {
            this.h.command("gamerule immediate_respawn true");
            for (int i = 0; i < 3; i++) {
                this.openDifferent();
                this.h.client((client, player, tick) -> click(client, player, 3, ClickType.PICKUP));
                this.h.command("kill @p");
                this.h.ticks(40);
                this.h.command("tp @p 0.5 -60 0.5 0 0");
                this.h.ticks(20);
                this.use();
            }
        });
    }

    void cheats() {
        this.h.cheat("click in the inventory without opening it, then hit", MENU_OPEN, () -> {
            this.h.command("give @p stone 64");
            this.h.ticks(15);
            for (int i = 0; i < 6; i++) {
                this.h.client((client, player, tick) -> click(client, player, 20, ClickType.PICKUP));
                this.h.ticks(3);
                this.use();
            }
        });
        this.h.cheat("instant chest stealer", MENU_SPEED, () -> {
            this.openDifferent();
            this.h.client((client, player, tick) -> {
                for (int slot = 0; slot < CHEST_SLOTS; slot++) {
                    click(client, player, slot, ClickType.QUICK_MOVE);
                }
            });
        });
        this.h.cheat("instant sorter", MENU_SPEED, () -> {
            this.openDifferent();
            this.h.client((client, player, tick) -> this.shuffled().forEach(slot -> click(client, player, slot, ClickType.PICKUP)));
        });
        this.h.cheat("stealer with one slot per tick in random order", MENU_LEAP, () -> {
            this.openDifferent();
            List<Integer> slots = this.shuffled();
            slots.addAll(this.shuffled());
            this.h.ticks(slots.size(), (client, player, tick) -> click(client, player, slots.get(tick), ClickType.PICKUP));
        });
        // Long enough for one whole window, wherever the last one ended.
        this.h.cheat("stealer with one slot every three ticks", MENU_RHYTHM, () -> {
            this.openDifferent();
            this.h.ticks(3 * 210, (client, player, tick) -> {
                if (tick % 3 == 0) {
                    click(client, player, tick / 3 % CHEST_SLOTS, ClickType.PICKUP);
                }
            });
        });
    }
}
