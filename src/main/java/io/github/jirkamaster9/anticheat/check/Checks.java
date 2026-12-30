package io.github.jirkamaster9.anticheat.check;

import io.github.jirkamaster9.anticheat.PlayerData;
import java.util.List;
import java.util.function.Function;

/** The list of stand-alone checks. Adding a check means adding one line here and one in {@code CheckType}. */
public final class Checks {
    private static final List<Function<PlayerData, Check>> ALL = List.of(
        UseCheck::new,
        TotemCheck::new,
        ArmorCheck::new,
        EatCheck::new,
        SprintCheck::new,
        ScaffoldCheck::new,
        TowerCheck::new,
        MenuSpeedCheck::new,
        PacketOrderCheck::new,
        MouseStepCheck::new,
        HeldPacketsCheck::new,
        FakeLagCheck::new
    );

    private Checks() {
    }

    public static List<Check> create(PlayerData data) {
        return ALL.stream().map(check -> check.apply(data)).toList();
    }
}
