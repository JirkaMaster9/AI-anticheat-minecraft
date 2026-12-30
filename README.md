# AI Anti-Cheat for Minecraft

A server-side anti-cheat for Fabric 1.21.11. Players install nothing. "AI" means that it was made with AI. It does not
use machine learning.

## Two parts

- **Modified client:** things an unmodified game cannot do, such as flying, speed, extra reach, fast mining,
  emptying a chest at once and impossible packets.
- **Human inputs:** whether clicks and aim could come from a person, such as clicking with a machine's rhythm
  or replacing totems and armour faster than a person can react.

It also hides buried ores from everyone, so X-ray has nothing to show.

## Proofs

The rules are written once and used twice: the server runs them, and the [Z3](https://github.com/Z3Prover/z3) solver
proves statements about them for all inputs. The proofs run on every push, and the jar is not built unless they pass.

- **Proved for modified-client rules with a proof:** if the assumptions hold, an unmodified client never crosses the
  limit, and a cheat above the stated size always does.
- **Proved for human-input rules:** if people behave as assumed, a false alarm happens at most once in a billion
  windows. That people behave so cannot be proved.
- **Only assumed:** that the formulas describe Mojang's code correctly. They were copied by hand from the 1.21.11 server.
- **Not proved:** the code around the rules, such as reading blocks, and these checks: gliding, vehicles, no-fall,
  knockback, sprint, wall hits, hitbox and packets. Testing covers those.
- **Fake lag:** a player who holds back movement but still answers the server is caught by proof, whatever the connection
  is like, as long as their game handles one frame's pings within 250 ms. Holding back everything alike looks exactly
  like a bad connection. There the only sign is lag that starts with fights, which is counted over 20 fights.

No anti-cheat catches everything. A cheat that stays inside the limits of the normal game cannot be told apart by them.

## Build

```
./gradlew build
```

Java 21 is needed. The jar appears in `build/libs`. Put it in the server's `mods` folder. Fabric API is not needed.

## Settings

The first start creates `config/aianticheat.json`. After a change, run `/anticheat reload`.

- `action`: `ALERT` (default), `KICK` or `BAN`. Each check can have its own `action`, `alertAt` and `punishAt`.
- `debug`: for testing. Shows every single flag to everyone in chat, with the measured value, the limit, ping,
  position, movement state and effects. Off by default. `/anticheat debug` switches it without a restart.
- `blockCheats`: also undo impossible moves and ignore impossible hits. Off by default.
- `hideOres`: send stone in place of buried ores. On by default.
- `staffPermissionLevel`: who sees alerts and may use the command. 2 by default.

Alerts also go to `logs/anticheat.log`.

## Commands

- `/anticheat status <player>`: points per check
- `/anticheat alerts`: turn alerts on or off for yourself
- `/anticheat debug`: turn debug mode on or off
- `/anticheat clear <player>`: remove a player's points
- `/anticheat exempt <player>`: stop or resume checking a player, until the server restarts
- `/anticheat reload`: read the settings again

New checks: see [docs/ADDING_A_CHECK.md](docs/ADDING_A_CHECK.md).
