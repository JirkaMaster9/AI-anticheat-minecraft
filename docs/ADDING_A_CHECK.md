# Adding a check

A check has three parts. Each goes in its own new file, so several people can work at once.

| Part | Where | What it holds |
| --- | --- | --- |
| Rule | `core/src/main/java/.../core/<Name>Rule.java` | The formula. Plain Java, no Minecraft. |
| Proof | `core/src/test/java/.../proofs/<Name>Proofs.java` | Theorems about the rule, checked by the Z3 solver. |
| Check | `src/main/java/.../check/<Name>Check.java` | Reads the game, calls the rule, adds points. |

## Steps

1. Read the vanilla code that the check is about. Write down what an unmodified client does.
2. Write the rule against `Arith<T>`. The server runs it with `DoubleArith`. The proof runs the same method with
   symbolic numbers, so rule and proof cannot drift apart. `MotionRules` is an example.
3. Prove two things with `Prover`:
   - **No false alarm:** under the assumptions, an unmodified client always passes.
   - **No escape:** the cheat, described as a formula, always fails. State from which size on.
4. Extend `Check` and use its hooks: `onPacket`, `onClientTickEnd` and `onServerTick`. `SprintCheck` is an example.
5. Add one line to `CheckType` and one to `Checks`. Settings, alerts, kicks and bans then work by themselves.
6. Run `./gradlew :core:test` for the proofs and `./gradlew build` for the jar.

## What the base gives you

- `data.clientTick`: the client's own tick count. Use it instead of wall-clock time, because lag does not change it.
- `data.latency.nextId()`: remember this when the server changes something. Once `confirmedId()` reaches it, the
  client has certainly seen the change. Until then it may or may not have.
- `data.motion.position()` and `lastDistance()`: where the client says it is, and how far it moved last tick.
- `EntityHistory.hull(entity, tick)`: the box around every place where the client may have drawn an entity.
- `blocks(packet)`: override it to stop a move, attack, mining, block use or menu click.
- `flag(type, weight, detail)`: adds points. It returns true when the settings ask to block the action.

## Rules for checks

- **Two parts.** `MODIFIED_CLIENT` checks are for things the game cannot do, and need a proof of no false alarms.
  `HUMAN_INPUT` checks are statistics about people. They need a limit on the false alarm rate, and never block.
- **State assumptions.** A proof covers the formula, not Mojang's code. Write in the proof's comment what is assumed.
- **Never prove the empty case.** `Prover.prove` fails when the assumptions contradict each other. Keep it that way.
- **Real play decides.** A proof that passes and a real player who gets flagged means that an assumption is wrong.
- **No fixed paths.** Files are found through the Fabric loader, relative to the server's own folder.
- **Shared files** (`PlayerData`, `Latency`, `MotionChecks`, the mixins) are changed in their own pull request.
