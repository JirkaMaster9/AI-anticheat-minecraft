package io.github.jirkamaster9.anticheat.test;

import static io.github.jirkamaster9.anticheat.CheckType.*;

import java.util.Locale;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Rides every vehicle that the client steers: first normally, then with cheats. */
final class VehiclePlay {
    private static final String SADDLE = "equipment:{saddle:{id:\"saddle\",count:1}}";

    private final Random random = new Random(5);
    private final Harness h;
    private double fastest;
    private double highest;
    private double lowest;
    private Vec3 last;

    VehiclePlay(Harness harness) {
        this.h = harness;
    }

    private static int lag() {
        return Integer.getInteger("anticheat.lag", 0);
    }

    /** Summons a vehicle and sits down on it. */
    private void ride(String type, String at, String data) {
        this.h.command("tp @p " + at, "summon " + type + " " + at + " {" + data + "}", "ride @p mount @e[type=" + type + ",limit=1]");
        this.h.ticks(12 + 2 * lag());
        this.fastest = 0;
        this.highest = -1000;
        this.lowest = 1000;
        this.last = null;
    }

    private void note(LocalPlayer player) {
        Entity vehicle = player.getVehicle();
        if (vehicle == null) {
            this.last = null;
            return;
        }
        Vec3 now = vehicle.position();
        if (this.last != null) {
            this.fastest = Math.max(this.fastest, now.subtract(this.last).horizontalDistance());
        }
        this.highest = Math.max(this.highest, now.y);
        this.lowest = Math.min(this.lowest, now.y);
        this.last = now;
    }

    /** Shows that the ride really happened. */
    private void summary() {
        System.out.println(String.format(Locale.ROOT, "[RIDE] fastest %.3f, height %.2f to %.2f", this.fastest, this.lowest, this.highest));
    }

    private void steer(int ticks, float turn) {
        this.steer(ticks, turn, (client, player, tick) -> {
        });
    }

    private void steer(int ticks, float turn, Harness.Step extra) {
        this.h.ticks(ticks, (client, player, tick) -> {
            player.setYRot(player.getYRot() + turn * (0.5F + this.random.nextFloat()));
            extra.run(client, player, tick);
            this.note(player);
        });
    }

    private void go() {
        this.h.hold(o -> o.keyUp);
    }

    /** Holds the jump key for a while and lets go. */
    private void leap(int charge, int after, float turn) {
        this.h.hold(o -> o.keyJump);
        this.steer(charge, turn);
        this.h.release(o -> o.keyJump);
        this.steer(after, turn);
    }

    private void ride(String name, Runnable script) {
        this.h.legit("ride " + name, () -> {
            script.run();
            this.summary();
        });
    }

    /** Puts every flag with its values and limits into the log. */
    private void explain() {
        if (!io.github.jirkamaster9.anticheat.AntiCheat.config().debug) {
            this.h.command("anticheat debug");
        }
    }

    void legit() {
        this.explain();
        this.boats();
        this.mounts();
    }

    private void boats() {
        for (String boat : new String[] {"oak_boat", "bamboo_raft", "spruce_chest_boat"}) {
            this.ride(boat + " on water", () -> {
                this.h.command("fill -28 -62 -28 28 -61 28 water");
                this.ride(boat, "0.5 -60 0.5", "");
                this.go();
                this.steer(50, 0);
                this.h.hold(o -> o.keyRight);
                this.steer(40, 0);
                this.h.release(o -> o.keyUp);
                this.steer(20, 0);
                this.h.release(o -> o.keyRight);
                this.h.hold(o -> o.keyDown);
                this.steer(30, 0);
            });
        }
        for (String floor : new String[] {"grass_block", "ice", "blue_ice", "slime_block", "soul_sand", "honey_block"}) {
            this.ride("boat on " + floor, () -> {
                this.h.command("fill -30 -61 -30 30 -61 30 " + floor);
                this.ride("oak_boat", "0.5 -60 -27.5", "");
                this.go();
                this.steer(28, 0);
                this.h.hold(o -> o.keyLeft);
                this.steer(60, 0);
                this.h.release(o -> o.keyUp);
                this.steer(20, 0);
            });
        }
        this.ride("boat over ice and stone stripes", () -> {
            for (int z = -26; z < 30; z += 6) {
                this.h.command("fill -30 -61 " + z + " 30 -61 " + (z + 3) + " blue_ice");
            }
            this.ride("oak_boat", "0.5 -60 -27.5", "");
            this.go();
            this.steer(90, 0);
            this.h.hold(o -> o.keyRight);
            this.steer(40, 0);
        });
        this.ride("boat off a cliff into water", () -> {
            this.h.command("fill -4 -50 -28 4 -50 -10 blue_ice", "fill -28 -62 -9 28 -61 28 water");
            this.ride("oak_boat", "0.5 -49 -26.5", "");
            this.go();
            this.steer(110, 0);
        });
        this.ride("boat off a cliff onto land and slime", () -> {
            this.h.command("fill -4 -50 -28 4 -50 -10 ice", "fill -30 -61 -9 30 -61 5 slime_block");
            this.ride("oak_boat", "0.5 -49 -26.5", "");
            this.go();
            this.steer(150, 0);
        });
        this.ride("boat down flowing water", () -> {
            this.h.command("fill -3 -60 -20 3 -52 -20 stone", "fill -2 -53 -19 2 -53 -14 stone", "fill -2 -52 -19 2 -52 -19 water",
                "fill -3 -52 -19 -3 -52 -14 stone", "fill 3 -52 -19 3 -52 -14 stone");
            this.h.ticks(80);
            this.ride("oak_boat", "0.5 -51 -17.5", "");
            this.go();
            this.steer(120, 0);
        });
        this.ride("boat in a bubble column", () -> {
            this.h.command("fill -3 -60 -3 3 -48 3 glass", "fill -2 -60 -2 2 -48 2 water", "fill -2 -61 -2 2 -61 2 soul_sand");
            this.h.ticks(30);
            this.ride("oak_boat", "0.5 -47 0.5", "");
            this.steer(150, 0);
        });
        this.ride("boat falling through a rising bubble column", () -> {
            this.h.command("fill -3 -60 -3 3 -50 3 glass", "fill -2 -60 -2 2 -50 2 water", "fill -2 -61 -2 2 -61 2 magma_block");
            this.h.ticks(30);
            this.ride("oak_boat", "0.5 -49 0.5", "");
            this.steer(150, 0);
        });
        this.ride("boat hit by explosions and moved by commands", () -> {
            this.h.command("fill -28 -62 -28 28 -61 28 water");
            this.ride("oak_boat", "0.5 -60 0.5", "");
            this.go();
            this.steer(20, 0);
            this.h.command("execute at @p run summon wind_charge ~ ~2 ~1 {Motion:[0.0,-1.0,0.0]}");
            this.steer(30, 0);
            this.h.command("tp @e[type=oak_boat] 0.5 -56 -10.5");
            this.steer(40, 0);
            this.h.command("tp @e[type=oak_boat] ~ ~ ~5");
            this.steer(30, 0);
        });
        this.ride("boat between cows, get off and on", () -> {
            this.ride("oak_boat", "0.5 -60 0.5", "");
            for (int i = 0; i < 6; i++) {
                this.h.command("summon cow " + (i - 3) + " -60 5");
            }
            this.go();
            this.steer(50, 0);
            this.h.release(o -> o.keyUp);
            this.h.hold(o -> o.keyShift);
            this.steer(10, 0);
            this.h.release(o -> o.keyShift);
            this.h.command("ride @p mount @e[type=oak_boat,limit=1]");
            this.go();
            this.steer(40, 4);
        });
        this.ride("boat whose ground is removed", () -> {
            this.h.command("fill -6 -55 -28 6 -55 28 ice");
            this.ride("oak_boat", "0.5 -54 -20.5", "");
            this.go();
            this.steer(15, 0);
            this.h.command("fill -6 -55 -28 6 -55 28 air");
            this.steer(60, 0);
        });
    }

    private void mounts() {
        String strong = "Tame:1b," + SADDLE + ",attributes:[{id:\"jump_strength\",base:1.0},{id:\"movement_speed\",base:0.3375}]";
        for (String horse : new String[] {"horse", "donkey", "skeleton_horse", "zombie_horse"}) {
            this.ride(horse + " runs and jumps", () -> {
                this.ride(horse, "0.5 -60 0.5", strong);
                this.go();
                this.steer(40, 9);
                this.leap(14, 45, 9);
                this.leap(11, 45, 9);
                this.leap(4, 30, 9);
                this.leap(1, 20, 9);
                this.h.release(o -> o.keyUp);
                this.h.hold(o -> o.keyDown);
                this.h.hold(o -> o.keyLeft);
                this.steer(20, 5);
            });
        }
        this.ride("horse straight ahead at full speed", () -> {
            this.ride("horse", "0.5 -60 -28.5", strong);
            this.go();
            this.steer(20, 0);
            this.leap(11, 40, 0);
        });
        for (String floor : new String[] {"ice", "blue_ice", "slime_block", "soul_sand", "honey_block"}) {
            this.ride("horse on " + floor, () -> {
                this.h.command("fill -30 -61 -30 30 -61 30 " + floor);
                this.ride("horse", "0.5 -60 0.5", strong);
                this.go();
                this.steer(50, 9);
                this.leap(11, 60, 9);
            });
        }
        this.ride("horse over slabs, stairs, fences and carpets", () -> {
            for (int x = -28; x < 28; x += 7) {
                this.h.command("fill " + x + " -60 -28 " + x + " -60 28 stone_slab", "fill " + (x + 1) + " -60 -28 " + (x + 1) + " -60 28 stone",
                    "fill " + (x + 4) + " -60 -28 " + (x + 4) + " -60 28 oak_fence", "fill " + (x + 5) + " -60 -28 " + (x + 5) + " -60 28 white_carpet");
            }
            this.ride("horse", "0.5 -58 0.5", strong);
            this.go();
            this.steer(80, 9);
            this.leap(11, 50, 9);
            this.leap(11, 50, 9);
        });
        this.ride("horse under a low ceiling", () -> {
            this.h.command("fill -28 -57 -28 28 -57 28 stone");
            this.ride("horse", "0.5 -60 0.5", strong);
            this.go();
            this.leap(11, 30, 9);
            this.leap(11, 30, 9);
        });
        for (String horse : new String[] {"horse", "skeleton_horse", "camel"}) {
            this.ride(horse + " in water", () -> {
                this.h.command("fill -20 -63 -20 20 -61 20 water", "fill -20 -64 -20 20 -64 20 stone");
                this.ride(horse, "0.5 -60 0.5", strong);
                this.go();
                this.steer(100, 7);
                this.leap(11, 40, 7);
                this.steer(60, 0);
                this.leap(11, 40, 0);
            });
        }
        this.ride("horse with changing effects", () -> {
            this.ride("horse", "0.5 -60 0.5", strong);
            this.go();
            this.h.command("effect give @e[type=horse] speed 3 3 true", "effect give @e[type=horse] jump_boost 4 2 true");
            this.steer(40, 12);
            this.leap(11, 50, 12);
            this.h.command("effect give @e[type=horse] slow_falling 4 0 true");
            this.leap(11, 90, 12);
            this.h.command("effect give @e[type=horse] levitation 1 2 true");
            this.steer(80, 12);
        });
        this.ride("horse knocked, bombed and moved by commands", () -> {
            this.ride("horse", "0.5 -60 0.5", strong);
            this.go();
            this.steer(20, 9);
            for (int i = 0; i < 4; i++) {
                this.h.command("execute at @p run summon wind_charge ~1 ~3 ~ {Motion:[0.0,-1.0,0.0]}");
                this.steer(20, 9);
                this.h.server(player -> {
                    if (player.getVehicle() instanceof net.minecraft.world.entity.LivingEntity mount) {
                        mount.knockback(1, this.random.nextDouble() - 0.5, this.random.nextDouble() - 0.5);
                    }
                });
                this.steer(20, 9);
            }
            this.h.command("tp @e[type=horse] 0.5 -50 0.5");
            this.steer(40, 9);
            this.h.command("tp @e[type=horse] ~ ~ ~4");
            this.steer(30, 9);
        });
        this.ride("horse through cobweb and berry bushes", () -> {
            this.h.command("fill -10 -60 3 10 -58 5 cobweb", "fill -10 -60 9 10 -60 12 sweet_berry_bush");
            this.ride("horse", "0.5 -60 0.5", strong);
            this.go();
            this.steer(120, 0);
        });
        for (String camel : new String[] {"camel", "camel_husk"}) {
            this.ride(camel + " sprints and dashes", () -> {
                this.ride(camel, "0.5 -60 0.5", "Tame:1b," + SADDLE);
                this.go();
                this.h.hold(o -> o.keySprint);
                this.steer(60, 5);
                this.leap(11, 70, 5);
                this.leap(12, 70, 5);
                this.leap(4, 30, 5);
            });
        }
        this.ride("pig with boosts", () -> {
            this.h.command("item replace entity @p weapon.mainhand with carrot_on_a_stick");
            this.ride("pig", "0.5 -60 0.5", SADDLE);
            this.steer(40, 6);
            for (int i = 0; i < 3; i++) {
                this.h.hold(o -> o.keyUse);
                this.steer(2, 6);
                this.h.release(o -> o.keyUse);
                this.steer(150, 6);
            }
        });
        this.ride("pig, putting the stick away and back", () -> {
            this.h.command("item replace entity @p hotbar.0 with carrot_on_a_stick");
            this.ride("pig", "0.5 -60 0.5", SADDLE);
            for (int i = 0; i < 4; i++) {
                int slot = i % 2 == 0 ? 3 : 0;
                this.steer(25, 6);
                this.h.client((client, player, tick) -> player.getInventory().setSelectedSlot(slot));
            }
            this.steer(40, 6);
        });
        this.ride("strider on lava and land", () -> {
            this.h.command("effect give @p fire_resistance 100 0 true", "fill -28 -62 0 28 -61 28 lava",
                "item replace entity @p weapon.mainhand with warped_fungus_on_a_stick");
            this.ride("strider", "0.5 -60 -5.5", SADDLE);
            this.steer(60, 0);
            this.h.hold(o -> o.keyUse);
            this.steer(2, 0);
            this.h.release(o -> o.keyUse);
            this.steer(100, 3);
            this.steer(100, 6);
            this.h.command("fill -28 -62 0 28 -61 28 stone");
        });
        this.ride("happy ghast in every direction", () -> {
            this.ride("happy_ghast", "0.5 -52 0.5", "equipment:{body:{id:\"white_harness\",count:1}}");
            this.steer(30, 0);
            this.go();
            this.steer(60, 4);
            this.h.hold(o -> o.keyJump);
            this.h.hold(o -> o.keyLeft);
            this.steer(40, 4, (client, player, tick) -> player.setXRot(-60));
            this.h.release(o -> o.keyJump);
            this.steer(60, 4, (client, player, tick) -> player.setXRot(80));
            this.h.release(o -> o.keyLeft);
            this.steer(40, 0, (client, player, tick) -> player.setXRot(20));
        });
        for (String nautilus : new String[] {"nautilus", "zombie_nautilus"}) {
            this.ride(nautilus + " swims, dashes and leaps out", () -> {
                this.h.command("fill -16 -63 -16 16 -56 16 water");
                this.h.ticks(20);
                this.ride(nautilus, "0.5 -60 0.5", "Tame:1b," + SADDLE);
                this.h.command("data modify entity @e[type=" + nautilus + ",limit=1] Owner set from entity @p UUID");
                this.go();
                this.steer(50, 6, (client, player, tick) -> player.setXRot(tick % 40 < 20 ? 30 : -30));
                this.leap(11, 50, 6);
                this.steer(1, 0, (client, player, tick) -> player.setXRot(-70));
                this.leap(11, 60, 0);
                this.leap(12, 60, 3);
                this.h.command("fill -16 -63 -16 16 -56 16 air", "fill -16 -63 -16 16 -61 16 stone");
                this.steer(50, 5);
                this.leap(11, 60, 5);
            });
        }
    }

    // ---- Cheats -------------------------------------------------------------------------------------------------

    private static void velocity(LocalPlayer player, double x, double y, double z) {
        if (player.getVehicle() != null) {
            player.getVehicle().setDeltaMovement(x, y, z);
        }
    }

    /** Speeds a vehicle up in the direction it already moves. */
    private static Harness.Step faster(double speed) {
        return (Minecraft client, LocalPlayer player, int tick) -> {
            double yaw = Math.toRadians(player.getYRot());
            double y = player.getVehicle() == null ? 0 : player.getVehicle().getDeltaMovement().y;
            velocity(player, -Math.sin(yaw) * speed, y, Math.cos(yaw) * speed);
        };
    }

    void cheats() {
        this.explain();
        String horse = "Tame:1b," + SADDLE;
        this.h.cheat("boat fly up", VEHICLE_FLY, () -> {
            this.ride("oak_boat", "0.5 -50 0.5", "");
            this.steer(60, 0, (client, player, tick) -> velocity(player, 0, 0.14, 0));
            this.summary();
        });
        this.h.cheat("boat fly up while blocking", VEHICLE_FLY, () -> {
            io.github.jirkamaster9.anticheat.AntiCheat.config().blockCheats = true;
            this.ride("oak_boat", "0.5 -50 0.5", "");
            this.steer(100, 0, (client, player, tick) -> velocity(player, 0, 0.14, 0));
            this.summary();
            io.github.jirkamaster9.anticheat.AntiCheat.config().blockCheats = false;
            // Without blocking it climbs 100 * 0.1 blocks.
            this.h.server(player -> {
                if (player.getY() > -46) {
                    throw new AssertionError("The boat got up to " + player.getY());
                }
            });
        });
        this.h.cheat("boat slow glide", VEHICLE_FLY, () -> {
            this.ride("oak_boat", "0.5 -44 0.5", "");
            this.steer(60, 0, (client, player, tick) -> velocity(player, 0.2, -0.02, 0));
            this.summary();
        });
        this.h.cheat("boat speed on land", VEHICLE_SPEED, () -> {
            this.ride("oak_boat", "0.5 -60 0.5", "");
            this.steer(60, 12, faster(0.5));
            this.summary();
        });
        this.h.cheat("boat speed on water", VEHICLE_SPEED, () -> {
            this.h.command("fill -28 -62 -28 28 -61 28 water");
            this.ride("oak_boat", "0.5 -60 0.5", "");
            this.steer(60, 12, faster(0.8));
            this.summary();
        });
        this.h.cheat("boat hover after its water was removed", VEHICLE_FLY, () -> {
            this.h.command("fill -4 -62 -4 4 -60 4 water");
            this.ride("oak_boat", "0.5 -59 0.5", "");
            this.steer(30, 0);
            this.h.command("fill -4 -62 -4 4 -60 4 air");
            this.steer(100, 0, (client, player, tick) -> velocity(player, 0, 0.02, 0));
            this.summary();
        });
        this.h.cheat("horse hover", VEHICLE_FLY, () -> {
            this.ride("horse", "0.5 -60 0.5", horse);
            this.steer(80, 0, (client, player, tick) -> velocity(player, 0, tick < 15 ? 0.3 : 0, 0));
            this.summary();
        });
        this.h.cheat("horse speed x1.5", VEHICLE_SPEED, () -> {
            this.ride("horse", "0.5 -60 0.5", horse + ",attributes:[{id:\"movement_speed\",base:0.225}]");
            this.steer(80, 12, faster(0.75));
            this.summary();
        });
        this.h.cheat("horse jump without charging", VEHICLE_JUMP, () -> {
            this.ride("horse", "0.5 -60 0.5", horse);
            for (int i = 0; i < 5; i++) {
                this.h.client((client, player, tick) -> player.connection.send(
                    new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_RIDING_JUMP, 100)));
                this.steer(20, 0);
            }
        });
        this.h.cheat("pig speed", VEHICLE_SPEED, () -> {
            this.h.command("item replace entity @p weapon.mainhand with carrot_on_a_stick");
            this.ride("pig", "0.5 -60 0.5", SADDLE);
            this.steer(80, 12, faster(0.4));
            this.summary();
        });
        this.h.cheat("strider fly", VEHICLE_FLY, () -> {
            this.h.command("item replace entity @p weapon.mainhand with warped_fungus_on_a_stick");
            this.ride("strider", "0.5 -55 0.5", SADDLE);
            this.steer(50, 0, (client, player, tick) -> velocity(player, 0, 0.1, 0));
            this.summary();
        });
        this.h.cheat("camel speed", VEHICLE_SPEED, () -> {
            this.ride("camel", "0.5 -60 0.5", horse);
            this.steer(80, 12, faster(0.7));
            this.summary();
        });
        this.h.cheat("happy ghast speed", VEHICLE_SPEED, () -> {
            this.ride("happy_ghast", "0.5 -52 0.5", "equipment:{body:{id:\"white_harness\",count:1}}");
            this.steer(80, 0, (client, player, tick) -> velocity(player, Math.sin(tick * 0.1) * 0.6, 0, Math.cos(tick * 0.1) * 0.6));
            this.summary();
        });
        this.h.cheat("nautilus speed", VEHICLE_SPEED, () -> {
            this.h.command("fill -16 -63 -16 16 -56 16 water");
            this.ride("nautilus", "0.5 -59 0.5", SADDLE);
            this.h.command("data modify entity @e[type=nautilus,limit=1] Owner set from entity @p UUID",
                "item replace entity @e[type=nautilus,limit=1] saddle with saddle");
            this.h.ticks(10 + 2 * lag());
            this.steer(80, 0, (client, player, tick) -> velocity(player, Math.sin(tick * 0.1) * 0.7, 0, Math.cos(tick * 0.1) * 0.7));
            this.summary();
        });
    }
}
