package io.github.jirkamaster9.anticheat.test;

import static io.github.jirkamaster9.anticheat.CheckType.*;

import io.github.jirkamaster9.anticheat.check.Latency;
import java.util.Properties;
import java.util.Random;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A real client plays on a real dedicated server: first normally, then with cheats. */
public final class PlayTest implements FabricClientGameTest {
    private final Random random = new Random(3);
    private Harness h;

    @Override
    public void runTest(ClientGameTestContext context) {
        Properties properties = new Properties();
        properties.setProperty("level-type", "minecraft:flat");
        properties.setProperty("spawn-monsters", "false");
        properties.setProperty("view-distance", "5");
        properties.setProperty("allow-flight", "true");
        properties.setProperty("max-tick-time", "-1");
        properties.setProperty("server-port", String.valueOf(25570 + Integer.getInteger("anticheat.slot", 0)));
        int delay = Integer.getInteger("anticheat.lag", 0);
        try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties)) {
            Latency.clock = () -> Lag.tick * 50_000_000L;
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_SERVER_TICK.register(s -> Lag.tick = s.getTickCount());
            try (TestServerConnection connection = server.connect()) {
                connection.getClientWorld().waitForChunksDownload();
                context.waitTicks(80);
                Lag.set(delay, delay / 3);
                context.runOnClient(client -> client.noRender = true);
                Lag.fast = true;
                this.h = new Harness(context, server);
                this.h.command("gamerule advance_time false", "gamerule spawn_mobs false", "gamerule random_tick_speed 0");
                this.h.command("tick rate 1000", "anticheat debug");
                String part = System.getProperty("anticheat.part", "all");
                if (!part.equals("cheat")) {
                    this.legitMovement();
                    this.legitActions();
                    SwapTests.legit(this.h);
                    new MenuPlay(this.h).legit();
                }
                if (!part.equals("legit")) {
                    this.cheats();
                    HeldTests.cheats(this.h);
                    SwapTests.cheats(this.h);
                    new MenuPlay(this.h).cheats();
                }
                Lag.set(0, 0);
                this.h.finish();
            }
        }
    }

    static void look(LocalPlayer player, Vec3 at) {
        Vec3 d = at.subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private static Entity nearest(Minecraft client) {
        Entity best = null;
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity != client.player && entity instanceof net.minecraft.world.entity.LivingEntity
                && (best == null || entity.distanceTo(client.player) < best.distanceTo(client.player))) {
                best = entity;
            }
        }
        return best;
    }

    private void run() {
        this.h.hold(o -> o.keyUp);
        this.h.hold(o -> o.keySprint);
    }

    /** Runs around in a wobbly circle, so the player stays in the arena. */
    private void circle(int ticks) {
        this.h.ticks(ticks, (client, player, tick) -> {
            player.setYRot(player.getYRot() + 6 + this.random.nextFloat() * 6);
            player.setXRot(this.random.nextFloat() * 20 - 10);
        });
    }

    private void legitMovement() {
        this.h.legit("walk", () -> {
            this.h.hold(o -> o.keyUp);
            this.circle(60);
            this.h.hold(o -> o.keyRight);
            this.circle(30);
        });
        this.h.legit("sprint", () -> {
            this.run();
            this.circle(80);
            this.h.hold(o -> o.keyLeft);
            this.circle(40);
        });
        this.h.legit("sprint jump", () -> {
            this.run();
            this.h.hold(o -> o.keyJump);
            this.circle(120);
        });
        this.h.legit("sprint jump straight", () -> {
            this.h.command("tp @p 0.5 -60 -28.5 0 0");
            this.h.ticks(20);
            this.run();
            this.h.hold(o -> o.keyJump);
            this.h.ticks(110);
        });
        this.h.legit("teleported while running", () -> {
            for (boolean jump : new boolean[] {false, true}) {
                this.run();
                if (jump) {
                    this.h.hold(o -> o.keyJump);
                }
                for (int i = 0; i < 12; i++) {
                    this.h.ticks(15 + i);
                    this.h.command(i % 3 == 0 ? "execute as @p at @s run tp @s ~ ~ ~-5" : "tp @p 0.5 -60 0.5 0 0");
                }
            }
        });
        this.h.legit("low ceiling", () -> {
            this.h.command("fill -20 -58 -20 20 -58 20 stone");
            this.run();
            this.h.hold(o -> o.keyJump);
            this.circle(100);
        });
        for (String ice : new String[] {"ice", "blue_ice", "slime_block", "soul_sand", "honey_block"}) {
            this.h.legit("surface " + ice, () -> {
                this.h.command("fill -30 -61 -30 30 -61 30 " + ice);
                this.run();
                this.circle(60);
                this.h.hold(o -> o.keyJump);
                this.circle(80);
            });
        }
        this.h.legit("mixed ice and stone", () -> {
            for (int x = -30; x < 30; x += 4) {
                this.h.command("fill " + x + " -61 -30 " + (x + 1) + " -61 30 blue_ice");
            }
            this.run();
            this.circle(80);
            this.h.hold(o -> o.keyJump);
            this.circle(80);
        });
        this.h.legit("slabs and stairs", () -> {
            for (int x = -28; x < 28; x += 3) {
                this.h.command("fill " + x + " -60 -28 " + x + " -60 28 stone_slab", "fill " + (x + 1) + " -60 -28 " + (x + 1) + " -60 28 stone_stairs");
            }
            this.run();
            this.circle(100);
            this.h.hold(o -> o.keyJump);
            this.circle(60);
        });
        this.h.legit("fences and carpets", () -> {
            for (int x = -28; x < 28; x += 4) {
                this.h.command("fill " + x + " -60 -28 " + x + " -60 28 oak_fence", "fill " + (x + 1) + " -60 -28 " + (x + 2) + " -60 28 white_carpet");
            }
            this.h.command("fill -1 -59 -1 1 -59 1 stone", "tp @p 0.5 -58 0.5");
            this.h.ticks(10);
            this.run();
            this.h.hold(o -> o.keyJump);
            this.circle(100);
        });
        this.h.legit("sneak at an edge, then run off", () -> {
            this.h.command("fill -2 -55 -2 2 -55 2 stone", "tp @p 0.5 -54 0.5 0 0");
            this.h.ticks(10);
            this.h.hold(o -> o.keyShift);
            this.h.hold(o -> o.keyUp);
            this.h.ticks(50, (client, player, tick) -> player.setYRot(player.getYRot() + 3));
            this.h.release(o -> o.keyShift);
            this.h.hold(o -> o.keySprint);
            this.h.ticks(30);
        });
        this.h.legit("swim", () -> {
            this.h.command("fill -20 -63 -20 20 -61 20 water", "fill -20 -64 -20 20 -64 20 stone");
            this.run();
            this.circle(60);
            this.h.ticks(40, (client, player, tick) -> player.setXRot(tick % 30 < 15 ? 60 : -60));
            this.h.hold(o -> o.keyJump);
            this.h.ticks(120, (client, player, tick) -> player.setXRot(0));
        });
        this.h.legit("lava with fire resistance", () -> {
            this.h.command("effect give @p fire_resistance 100 0 true", "fill -20 -62 -20 20 -61 20 lava", "fill -20 -63 -20 20 -63 20 stone");
            this.run();
            this.circle(40);
            this.h.hold(o -> o.keyJump);
            this.circle(60);
            this.h.command("fill -20 -62 -20 20 -61 20 stone");
        });
        this.h.legit("bubble column", () -> {
            this.h.command("fill -1 -60 -1 2 -45 2 glass", "fill 0 -60 0 0 -46 0 water", "setblock 0 -61 0 soul_sand", "tp @p 0.5 -60 0.5");
            this.h.ticks(140);
        });
        this.h.legit("ladder", () -> {
            this.h.command("fill -1 -60 3 1 -48 3 stone", "fill 0 -60 2 0 -48 2 ladder[facing=north]", "tp @p 0.5 -60 1.5 0 0");
            this.h.hold(o -> o.keyUp);
            this.h.ticks(80);
            this.h.release(o -> o.keyUp);
            this.h.ticks(20);
            this.h.hold(o -> o.keyShift);
            this.h.ticks(20);
            this.h.release(o -> o.keyShift);
            this.h.ticks(40);
        });
        this.h.legit("scaffolding", () -> {
            this.h.command("fill 0 -60 0 0 -50 0 scaffolding[distance=0]", "tp @p 0.5 -60 0.5");
            this.h.hold(o -> o.keyJump);
            this.h.ticks(60);
            this.h.release(o -> o.keyJump);
            this.h.hold(o -> o.keyShift);
            this.h.ticks(50);
        });
        for (String bounce : new String[] {"slime_block", "red_bed", "hay_block"}) {
            this.h.legit("fall on " + bounce, () -> {
                this.h.command("fill -5 -61 -5 5 -61 5 " + bounce, "effect give @p resistance 100 4 true", "tp @p 0.5 -42 0.5");
                this.h.ticks(140);
            });
        }
        for (String sticky : new String[] {"cobweb", "sweet_berry_bush", "powder_snow"}) {
            this.h.legit("through " + sticky, () -> {
                this.h.command("effect give @p resistance 100 4 true", "fill -10 -60 3 10 -58 8 " + sticky);
                this.run();
                this.h.ticks(60);
                this.h.hold(o -> o.keyJump);
                this.h.ticks(60);
            });
        }
        this.h.legit("honey wall slide", () -> {
            this.h.command("fill -2 -60 2 2 -45 2 honey_block", "tp @p 0.5 -45.5 1.65 0 0");
            this.h.hold(o -> o.keyUp);
            this.h.ticks(100);
        });
        for (String effect : new String[] {"speed 3 4", "slowness 3 2", "jump_boost 3 3", "levitation 3 2", "slow_falling 3 0"}) {
            this.h.legit("effect " + effect, () -> {
                this.run();
                this.h.hold(o -> o.keyJump);
                this.h.command("effect give @p " + effect + " true");
                this.circle(130);
            });
        }
        this.h.legit("speed attribute changes", () -> {
            this.run();
            for (int i = 0; i < 4; i++) {
                this.h.command("attribute @p movement_speed base set " + (i % 2 == 0 ? "0.3" : "0.1"));
                this.circle(25);
            }
            this.h.command("attribute @p movement_speed base set 0.1");
            this.circle(15);
        });
        this.h.legit("knockback", () -> {
            for (int i = 0; i < 8; i++) {
                int turn = i;
                this.h.server(player -> {
                    player.knockback(0.4 + turn * 0.2, Math.sin(turn), Math.cos(turn));
                    player.hurtMarked = true;
                });
                if (i == 4) {
                    this.run();
                }
                this.circle(15);
            }
        });
        this.h.legit("wind charges", () -> {
            this.h.command("effect give @p resistance 100 4 true");
            for (int i = 0; i < 5; i++) {
                this.h.command("execute at @p run summon wind_charge ~ ~1 ~ {Motion:[0.0,-1.0,0.0]}");
                this.h.ticks(30);
            }
        });
        this.h.legit("tnt", () -> {
            this.h.command("effect give @p resistance 100 4 true");
            for (int i = 0; i < 3; i++) {
                this.h.command("execute at @p run summon tnt ~1 ~ ~ {fuse:2}");
                this.h.ticks(35);
            }
        });
        this.h.legit("teleports while moving", () -> {
            this.run();
            this.h.hold(o -> o.keyJump);
            for (int i = 0; i < 6; i++) {
                this.h.command("tp @p " + (i * 3 - 8) + ".5 " + (-60 + i) + " 0.5");
                this.circle(20);
            }
            this.h.command("tp @p 500 -60 500");
            this.h.ticks(60);
        });
        this.h.legit("game mode changes", () -> {
            this.h.command("gamemode creative @p");
            this.h.ticks(5);
            this.h.client((client, player, tick) -> {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            });
            this.run();
            this.h.hold(o -> o.keyJump);
            this.circle(30);
            this.h.command("gamemode survival @p", "effect give @p resistance 100 4 true");
            this.circle(60);
        });
        this.h.legit("death and respawn", () -> {
            this.run();
            this.h.ticks(5);
            this.h.command("kill @p");
            this.h.ticks(20);
            this.h.client((client, player, tick) -> player.respawn());
            this.h.ticks(60);
        });
        HeldTests.legit(this.h);
        this.h.legit("ground removed", () -> {
            this.h.command("fill -5 -55 -5 5 -55 5 stone", "tp @p 0.5 -54 0.5");
            this.h.hold(o -> o.keyJump);
            this.h.ticks(30);
            this.h.command("fill -5 -55 -5 5 -55 5 air");
            this.h.ticks(40);
        });
        this.h.legit("piston lift", () -> {
            this.h.command("setblock 0 -60 0 piston[facing=up]", "tp @p 0.5 -59 0.5");
            this.h.ticks(10);
            for (int i = 0; i < 5; i++) {
                this.h.command("setblock 1 -60 0 redstone_block");
                this.h.ticks(15);
                this.h.command("setblock 1 -60 0 air");
                this.h.ticks(15);
            }
        });
        this.h.legit("glide with rockets", () -> {
            this.h.command("item replace entity @p armor.chest with elytra", "give @p firework_rocket 16",
                "effect give @p resistance 100 4 true", "tp @p 0.5 60 0.5 0 0");
            this.h.ticks(20);
            this.h.hold(o -> o.keyJump);
            this.h.ticks(3);
            this.h.release(o -> o.keyJump);
            this.h.ticks(120, (client, player, tick) -> {
                player.setXRot((float) (Math.sin(tick / 15.0) * 40));
                player.setYRot(player.getYRot() + 4);
                if (tick == 40 || tick == 45 || tick == 80) {
                    client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                }
            });
            this.h.ticks(100, (client, player, tick) -> player.setXRot(20));
        });
        this.h.legit("riptide", () -> {
            this.h.command("fill -10 -62 -10 10 -61 10 water", "give @p trident[enchantments={riptide:3}]", "effect give @p resistance 100 4 true");
            this.h.ticks(15);
            for (int i = 0; i < 2; i++) {
                this.h.client((client, player, tick) -> player.setXRot(-50));
                this.h.hold(o -> o.keyUse);
                this.h.ticks(20);
                this.h.release(o -> o.keyUse);
                this.h.ticks(60);
                this.h.command("tp @p 0.5 -61 0.5");
                this.h.ticks(20);
            }
        });
        this.h.legit("boat", () -> {
            this.h.command("fill -20 -61 -20 20 -61 20 water", "fill -20 -62 -20 20 -62 20 stone", "summon oak_boat 0.5 -60 0.5",
                "ride @p mount @e[type=oak_boat,limit=1]");
            this.h.ticks(10);
            this.h.hold(o -> o.keyUp);
            this.h.ticks(80);
            this.h.release(o -> o.keyUp);
            this.h.hold(o -> o.keyShift);
            this.h.ticks(10);
            this.h.release(o -> o.keyShift);
            this.h.ticks(20);
        });
        this.h.legit("horse", () -> {
            this.h.command("summon horse 0.5 -60 0.5 {Tame:1b,equipment:{saddle:{id:\"saddle\",count:1}},attributes:[{id:\"jump_strength\",base:1.0}]}",
                "ride @p mount @e[type=horse,limit=1]");
            this.h.ticks(10);
            this.h.hold(o -> o.keyUp);
            this.circle(30);
            for (int i = 0; i < 2; i++) {
                this.h.hold(o -> o.keyJump);
                this.circle(12);
                this.h.release(o -> o.keyJump);
                this.circle(40);
            }
        });
    }

    private void legitActions() {
        this.h.legit("mine stone and dirt", () -> {
            this.h.command("fill -3 -60 2 3 -57 6 stone", "fill -3 -59 2 3 -59 6 dirt", "give @p diamond_pickaxe");
            this.h.ticks(5);
            this.h.hold(o -> o.keyAttack);
            this.h.ticks(150, (client, player, tick) -> {
                if (tick % 30 == 0) {
                    look(player, new Vec3(0.5 + tick / 30 % 3 - 1, -58.5 + tick / 90, 2.2));
                }
            });
        });
        this.h.legit("mine with haste ending", () -> {
            this.h.command("fill -3 -60 2 3 -57 6 stone", "give @p diamond_pickaxe", "effect give @p haste 3 2 true");
            this.h.hold(o -> o.keyAttack);
            this.h.ticks(120, (client, player, tick) -> look(player, new Vec3(0.5, -58.5 + tick / 10 % 2, 2.2)));
        });
        this.h.legit("bridge", () -> {
            this.h.command("fill 0 -55 0 0 -55 0 stone", "give @p stone 64", "tp @p 0.5 -54 0.5 180 78");
            this.h.ticks(10);
            this.h.hold(o -> o.keyShift);
            this.h.hold(o -> o.keyDown);
            this.h.hold(o -> o.keyUse);
            this.h.ticks(120);
        });
        this.h.legit("pillar up", () -> {
            this.h.command("give @p stone 64", "tp @p 0.5 -60 0.5 0 90");
            this.h.ticks(10);
            this.h.hold(o -> o.keyJump);
            this.h.hold(o -> o.keyUse);
            this.h.ticks(120);
        });
        this.h.legit("bridge backwards without sneaking", () -> {
            this.h.command("fill 0 -55 -25 0 -55 -25 stone", "give @p stone 64", "tp @p 0.5 -54 -24.5 180 82");
            this.h.ticks(10);
            this.h.hold(o -> o.keyDown);
            this.h.ticks(100, (client, player, tick) -> {
                player.setYRot(180 + this.random.nextFloat() * 2 - 1);
                player.setXRot(81.5F + this.random.nextFloat());
                clickUse(client, 2);
            });
        });
        this.h.legit("bridge upward in jumps", () -> {
            this.h.command("fill 0 -60 -10 0 -60 -10 stone", "give @p stone 64", "tp @p 0.5 -59 -9.5 180 80");
            this.h.ticks(10);
            this.h.hold(o -> o.keyJump);
            this.h.ticks(100, (client, player, tick) -> {
                player.setXRot(76 + this.random.nextFloat() * 8);
                player.setDeltaMovement(0, player.getDeltaMovement().y, 0.03);
                clickUse(client, 2);
            });
        });
        this.h.legit("pillar up while looking around", () -> {
            this.h.command("give @p stone 64", "tp @p 0.5 -60 0.5 0 90");
            this.h.ticks(10);
            this.h.hold(o -> o.keyJump);
            this.h.ticks(120, (client, player, tick) -> {
                player.setYRot(this.random.nextFloat() * 360);
                player.setXRot(70 + this.random.nextFloat() * 20);
                clickUse(client, 1);
            });
        });
        this.h.legit("pillar up while being hit", () -> {
            this.h.command("give @p stone 64", "tp @p 0.5 -60 0.5 0 90");
            this.h.ticks(10);
            this.h.hold(o -> o.keyJump);
            for (int i = 0; i < 15; i++) {
                // A hit in the air sends the server's own idea of the falling speed, which cuts the jump short.
                this.h.server(player -> {
                    player.setDeltaMovement(0, -0.0784, 0);
                    player.hurtMarked = true;
                });
                this.h.ticks(7 + i % 4, (client, player, tick) -> clickUse(client, 1));
            }
        });
        this.h.legit("fight a moving zombie", () -> {
            this.h.command("give @p stone_axe", "effect give @p resistance 100 4 true",
                "summon husk 0.5 -60 5 {attributes:[{id:\"max_health\",base:1000}],Health:1000f}");
            this.h.hold(o -> o.keyUp);
            this.h.ticks(240, (client, player, tick) -> {
                Entity target = nearest(client);
                if (target != null) {
                    Vec3 at = target.position().add(0, 1.2, 0);
                    look(player, at.add(this.random.nextGaussian() * 0.12, this.random.nextGaussian() * 0.15, this.random.nextGaussian() * 0.12));
                    if (this.random.nextInt(4) == 0) {
                        net.minecraft.client.KeyMapping.click(client.options.keyAttack.getDefaultKey());
                    }
                }
            });
        });
        this.h.legit("eat and block while walking", () -> {
            this.h.command("give @p golden_apple 8", "item replace entity @p weapon.offhand with shield");
            this.run();
            this.h.ticks(20);
            this.h.hold(o -> o.keyUse);
            this.circle(80);
            this.h.release(o -> o.keyUse);
            this.circle(20);
            this.h.command("item replace entity @p weapon.mainhand with stone_sword");
            this.h.ticks(10);
            this.h.hold(o -> o.keyUse);
            this.h.hold(o -> o.keyJump);
            this.circle(60);
        });
        this.h.legit("inventory while running", () -> {
            this.h.command("give @p stone 64", "give @p dirt 64");
            this.run();
            for (int i = 0; i < 4; i++) {
                this.h.ticks(15);
                this.h.client((client, player, tick) -> client.setScreen(new InventoryScreen(player)));
                this.h.ticks(6);
                this.h.client((client, player, tick) -> {
                    client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, 36, 0, ClickType.PICKUP, player);
                    client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, 38, 0, ClickType.PICKUP, player);
                });
                this.h.ticks(3);
                this.h.client((client, player, tick) -> player.closeContainer());
            }
        });
        this.h.legit("spear lunge", () -> {
            this.h.command("give @p iron_spear[enchantments={lunge:3}]");
            this.h.ticks(20);
            for (int i = 0; i < 4; i++) {
                this.h.client((client, player, tick) -> net.minecraft.client.KeyMapping.click(client.options.keyAttack.getDefaultKey()));
                this.h.ticks(35);
            }
        });
        this.h.legit("many keys in one tick", () -> {
            this.h.command("give @p stone 64", "give @p iron_spear", "give @p bow", "give @p arrow 64", "give @p bread 64",
                "effect give @p resistance 100 4 true");
            this.h.ticks(10);
            this.h.ticks(200, (client, player, tick) -> {
                net.minecraft.client.KeyMapping[] keys = {client.options.keyAttack, client.options.keyUse, client.options.keySwapOffhand,
                    client.options.keyPickItem, client.options.keyHotbarSlots[this.random.nextInt(5)]};
                for (int i = this.random.nextInt(6); i > 0; i--) {
                    net.minecraft.client.KeyMapping.click(keys[this.random.nextInt(keys.length)].getDefaultKey());
                }
                player.setXRot(60 + this.random.nextFloat() * 20);
            });
        });
    }

    private static void send(Minecraft client, net.minecraft.network.protocol.Packet<?> packet) {
        client.getConnection().send(packet);
    }

    private static void push(LocalPlayer player, double speed) {
        double yaw = Math.toRadians(player.getYRot());
        player.setDeltaMovement(-Math.sin(yaw) * speed, player.getDeltaMovement().y, Math.cos(yaw) * speed);
    }

    private void cheats() {
        String cow = "summon cow 0.5 -60 2.5 {NoAI:1b,attributes:[{id:\"max_health\",base:1000}],Health:1000f}";
        this.h.cheat("move, then hit in the same tick", PACKET_ORDER, () -> {
            this.h.command(cow);
            this.h.ticks(20);
            this.h.ticks(60, (client, player, tick) -> {
                look(player, nearest(client).getBoundingBox().getCenter());
                if (tick % 10 == 0) {
                    send(client, new ServerboundMovePlayerPacket.Pos(player.position(), true, false));
                    client.gameMode.attack(player, nearest(client));
                    player.swing(InteractionHand.MAIN_HAND);
                }
            });
        });
        this.h.cheat("switch slot, hit and switch back", PACKET_ORDER, () -> {
            this.h.command(cow, "give @p stone", "give @p diamond_sword");
            this.h.ticks(20);
            this.h.ticks(60, (client, player, tick) -> {
                look(player, nearest(client).getBoundingBox().getCenter());
                if (tick % 10 == 0) {
                    player.getInventory().setSelectedSlot(1);
                    client.gameMode.attack(player, nearest(client));
                    player.swing(InteractionHand.MAIN_HAND);
                    player.getInventory().setSelectedSlot(0);
                }
            });
        });
        this.h.cheat("sprint reset in one tick", PACKET_ORDER, () -> {
            this.run();
            this.h.ticks(60, (client, player, tick) -> {
                if (tick > 10 && tick % 8 == 0) {
                    send(client, new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
                    send(client, new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
                }
            });
        });
        this.h.cheat("hover", FLY, () -> {
            this.h.command("tp @p 0.5 -50 0.5");
            this.h.ticks(12);
            this.h.ticks(60, (client, player, tick) -> player.setDeltaMovement(0, 0, 0));
        });
        this.h.cheat("fly up slowly", FLY, () ->
            this.h.ticks(60, (client, player, tick) -> player.setDeltaMovement(0, 0.1, 0)));
        this.h.cheat("slow glide", FLY, () -> {
            this.h.command("tp @p 0.5 -45 0.5");
            this.h.ticks(12);
            this.h.ticks(80, (client, player, tick) -> player.setDeltaMovement(player.getDeltaMovement().x, -0.1, 0));
        });
        this.h.cheat("double jump", FLY, () -> {
            for (int i = 0; i < 6; i++) {
                this.h.ticks(12, (client, player, tick) -> {
                    if (tick == 0 || tick == 8) {
                        player.setDeltaMovement(0, 0.42, 0);
                    }
                });
                this.h.ticks(15);
            }
        });
        this.h.cheat("climb a bare wall", FLY, () -> {
            this.h.command("fill -3 -60 2 3 -45 2 stone");
            this.h.hold(o -> o.keyUp);
            this.h.ticks(60, (client, player, tick) -> {
                if (player.horizontalCollision) {
                    player.setDeltaMovement(player.getDeltaMovement().x, 0.2, player.getDeltaMovement().z);
                }
            });
        });
        this.h.cheat("walk on water", FLY, () -> {
            this.h.command("fill -20 -61 -20 20 -61 20 water", "tp @p 0.5 -59.9 0.5");
            this.h.ticks(60, (client, player, tick) -> {
                player.setPos(player.getX(), -60 + 0.2, player.getZ());
                player.setDeltaMovement(0, 0, 0);
                push(player, 0.2);
                player.setYRot(player.getYRot() + 10);
            });
        });
        this.h.cheat("speed on the ground x1.3", SPEED, () -> {
            this.run();
            this.h.ticks(80, (client, player, tick) -> {
                player.setYRot(player.getYRot() + 8);
                push(player, player.onGround() ? 0.24 : 0.2);
            });
        });
        this.h.cheat("air strafe speed", SPEED, () -> {
            this.run();
            this.h.hold(o -> o.keyJump);
            this.h.ticks(100, (client, player, tick) -> {
                player.setYRot(player.getYRot() + 10);
                push(player, 0.4);
            });
        });
        this.h.cheat("no item slowdown", NO_SLOW, () -> {
            this.h.command("give @p golden_apple 64");
            this.h.hold(o -> o.keyUp);
            this.h.hold(o -> o.keyUse);
            this.h.ticks(100, (client, player, tick) -> {
                player.setYRot(player.getYRot() + 8);
                if (tick > 5) {
                    push(player, 0.2);
                }
            });
        });
        this.h.cheat("no fall", NO_FALL, () -> {
            this.h.command("tp @p 0.5 -10 0.5");
            this.h.ticks(12);
            this.h.ticks(30, (client, player, tick) ->
                send(client, new ServerboundMovePlayerPacket.StatusOnly(true, false)));
        });
        this.h.cheat("anti knockback", VELOCITY, () -> {
            for (int i = 0; i < 10; i++) {
                this.h.server(player -> {
                    player.knockback(0.5, 1, 0);
                    player.hurtMarked = true;
                });
                this.h.ticks(12, (client, player, tick) -> player.setDeltaMovement(0, Math.min(player.getDeltaMovement().y, 0), 0));
            }
        });
        this.h.cheat("timer x1.25", TIMER, () -> {
            this.h.hold(o -> o.keyUp);
            this.h.ticks(260, (client, player, tick) -> {
                player.setYRot(player.getYRot() + 8);
                if (tick % 4 == 0) {
                    player.tick();
                    send(client, ServerboundClientTickEndPacket.INSTANCE);
                }
            });
        });
        this.h.cheat("sprint backwards", SPRINT, () -> {
            this.h.hold(o -> o.keyDown);
            this.h.ticks(80, (client, player, tick) -> {
                if (tick == 5) {
                    send(client, new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
                }
            });
        });
        this.h.cheat("elytra without falling", ELYTRA, () -> {
            this.h.command("item replace entity @p armor.chest with elytra", "tp @p 0.5 -45 0.5 0 0");
            this.h.ticks(12);
            this.h.hold(o -> o.keyJump);
            this.h.ticks(3);
            this.h.release(o -> o.keyJump);
            this.h.ticks(60, (client, player, tick) -> player.setDeltaMovement(0, 0, 0.8));
        });
        this.h.cheat("reach 4.5", REACH, () -> {
            this.h.command("summon husk 0.5 -60 5.3 {NoAI:1b,attributes:[{id:\"max_health\",base:1000}],Health:1000f}");
            this.h.ticks(20);
            this.hit(8, 12, 0);
        });
        this.h.cheat("hit without looking", HITBOX, () -> {
            this.h.command("summon husk 0.5 -60 2.5 {NoAI:1b,attributes:[{id:\"max_health\",base:1000}],Health:1000f}");
            this.h.ticks(20);
            this.hit(10, 12, 120);
        });
        this.h.cheat("hit through a wall", WALL_HIT, () -> {
            this.h.command("fill -3 -60 2 3 -55 2 stone",
                "summon husk 0.5 -60 3.4 {NoAI:1b,attributes:[{id:\"max_health\",base:1000}],Health:1000f}");
            this.h.ticks(20);
            this.hit(8, 12, 0);
        });
        this.h.cheat("two targets at once", KILL_AURA, () -> {
            this.h.command("summon husk 1.5 -60 2.5 {NoAI:1b}", "summon husk -0.5 -60 2.5 {NoAI:1b}");
            this.h.ticks(20);
            for (int i = 0; i < 3; i++) {
                this.h.client((client, player, tick) -> {
                    for (Entity entity : client.level.entitiesForRendering()) {
                        if (entity instanceof net.minecraft.world.entity.monster.Monster) {
                            client.gameMode.attack(player, entity);
                            player.swing(InteractionHand.MAIN_HAND);
                        }
                    }
                });
                this.h.ticks(12);
            }
        });
        this.h.cheat("auto clicker", CLICK_RHYTHM, () -> {
            this.h.client((client, player, tick) -> player.setXRot(-60));
            this.h.ticks(420, (client, player, tick) -> {
                if (tick % 2 == 0) {
                    player.swing(InteractionHand.MAIN_HAND);
                }
            });
        });
        this.h.cheat("aim bot", AIM_PRECISION, () -> {
            this.h.command("summon husk 0.5 -60 2.5 {NoAI:1b,attributes:[{id:\"max_health\",base:1000}],Health:1000f}");
            this.h.ticks(20);
            for (int i = 0; i < 60; i++) {
                boolean right = i % 2 == 0;
                this.h.hold(o -> right ? o.keyRight : o.keyLeft);
                this.h.ticks(6, (client, player, tick) -> {
                    Entity target = nearest(client);
                    look(player, target.position().add(0, 1, 0));
                    if (tick == 3) {
                        client.gameMode.attack(player, target);
                        player.swing(InteractionHand.MAIN_HAND);
                    }
                });
                this.h.release(o -> right ? o.keyRight : o.keyLeft);
            }
        });
        this.h.cheat("fast break", FAST_BREAK, () -> {
            this.h.command("fill -5 -60 2 5 -57 4 stone", "give @p iron_pickaxe");
            this.h.ticks(10);
            for (int i = 0; i < 8; i++) {
                BlockPos pos = new BlockPos(i % 3 - 1, -59 + i / 3, 2);
                this.h.client((client, player, tick) -> {
                    look(player, Vec3.atCenterOf(pos));
                    player.swing(InteractionHand.MAIN_HAND);
                    send(client, new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, Direction.NORTH, 0));
                });
                this.h.ticks(3);
                this.h.client((client, player, tick) ->
                    send(client, new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.NORTH, 0)));
                this.h.ticks(3);
            }
        });
        this.h.cheat("place in the air", IMPOSSIBLE_PLACE, () -> {
            this.h.command("give @p stone 64");
            this.h.ticks(10);
            for (int i = 0; i < 8; i++) {
                BlockPos pos = new BlockPos(0, -58, 3);
                this.h.client((client, player, tick) -> {
                    look(player, Vec3.atCenterOf(pos));
                    send(client, new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, -0.5), Direction.NORTH, pos, false), 0));
                });
                this.h.ticks(4);
                this.h.command("fill -5 -60 1 5 -55 5 air");
                this.h.ticks(2 + 2 * Integer.getInteger("anticheat.lag", 0));
            }
        });
        this.h.cheat("scaffold without looking", PLACE_AIM, () -> this.scaffold((client, player, face) -> {
            player.setXRot(30);
            place(client, player, face);
        }));
        this.h.cheat("scaffold that snaps back", PLACE_SNAP, () -> {
            // Two bridges, because the check counts in windows of 20 and an earlier situation may have started one.
            for (int i = 0; i < 2; i++) {
                this.scaffold((client, player, face) -> {
                    look(player, face.getLocation());
                    place(client, player, (BlockHitResult) player.pick(4.5, 1, false));
                });
            }
        });
        this.h.cheat("scaffold with two blocks a tick", MULTI_PLACE, () -> this.scaffold((client, player, face) -> {
            place(client, player, face);
            place(client, player, face.withPosition(face.getBlockPos().south()));
        }));
        this.h.cheat("fast tower", TOWER, () -> {
            this.h.command("give @p stone 64", "tp @p 0.5 -60 0.5 0 90");
            this.h.ticks(10);
            this.h.ticks(80, (client, player, tick) -> {
                if (tick % 4 == 0) {
                    player.setDeltaMovement(0, 0.42, 0);
                } else if (tick % 4 == 3) {
                    place(client, player, (BlockHitResult) player.pick(4.5, 1, false));
                    player.setDeltaMovement(0, -0.1, 0);
                }
            });
        });
        this.h.cheat("break behind the back", BLOCK_AIM, () -> {
            this.h.command("fill -5 -60 -3 5 -57 -3 dirt");
            this.h.ticks(10);
            this.h.ticks(40, (client, player, tick) -> {
                player.setYRot(0);
                if (tick % 4 == 0) {
                    BlockPos pos = new BlockPos(tick / 4 % 3 - 1, -59, -3);
                    send(client, new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, Direction.SOUTH, 0));
                }
            });
        });
        this.h.cheat("click in a menu while walking", INVENTORY_MOVE, () -> {
            this.h.command("give @p stone 64");
            this.h.hold(o -> o.keyUp);
            this.h.ticks(20);
            this.h.ticks(60, (client, player, tick) -> {
                player.setYRot(player.getYRot() + 8);
                if (tick % 5 == 0) {
                    client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, 36, 0, ClickType.PICKUP, player);
                }
            });
        });
        this.h.cheat("boat fly", VEHICLE, () -> {
            this.h.command("summon oak_boat 0.5 -50 0.5", "ride @p mount @e[type=oak_boat,limit=1]");
            this.h.ticks(5 + 2 * Integer.getInteger("anticheat.lag", 0));
            this.h.ticks(80, (client, player, tick) -> {
                if (player.getVehicle() != null) {
                    player.getVehicle().setDeltaMovement(0, 0.1, 0);
                }
            });
        });
    }

    private interface Placer {
        void place(Minecraft client, LocalPlayer player, BlockHitResult face);
    }

    /** Walks forward over nothing and calls the placer whenever a block is missing under the next step. */
    private void scaffold(Placer placer) {
        this.h.command("fill 0 -55 -24 0 -55 29 air", "fill 0 -55 -27 0 -55 -25 stone", "give @p stone 64", "tp @p 0.5 -54 -24.5 0 20");
        this.h.ticks(10 + 4 * Integer.getInteger("anticheat.lag", 0));
        this.h.hold(o -> o.keyUp);
        this.h.ticks(180, (client, player, tick) -> {
            player.setYRot(0);
            player.setXRot(20);
            BlockPos floor = BlockPos.containing(player.getX(), -55, player.getZ());
            double past = player.getZ() - floor.getZ();
            if (client.level.getBlockState(floor).isAir() && past > 0.03) {
                placer.place(client, player, new BlockHitResult(new Vec3(floor.getX() + 0.5, -54.5, floor.getZ()), Direction.SOUTH, floor.north(), false));
            }
        });
    }

    private static void place(Minecraft client, LocalPlayer player, BlockHitResult hit) {
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
    }

    /** Clicks the use button, like a fast finger. */
    private static void clickUse(Minecraft client, int times) {
        for (int i = 0; i < times; i++) {
            net.minecraft.client.KeyMapping.click(client.options.keyUse.getDefaultKey());
        }
    }

    private void hit(int times, int pause, float turnAway) {
        for (int i = 0; i < times; i++) {
            this.h.client((client, player, tick) -> {
                Entity target = nearest(client);
                look(player, target.position().add(0, 1, 0));
                player.setYRot(player.getYRot() + turnAway + this.random.nextFloat() * 4);
                client.gameMode.attack(player, target);
                player.swing(InteractionHand.MAIN_HAND);
            });
            this.h.ticks(pause);
        }
    }
}
