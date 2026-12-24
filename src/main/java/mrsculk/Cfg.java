package mrsculk;

import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.ForgeConfigSpec;

/** Server-tunable balance, in config/mrsculk-common.toml. */
public final class Cfg {
    private static final ForgeConfigSpec.Builder B = new ForgeConfigSpec.Builder();

    static final ForgeConfigSpec.ConfigValue<List<? extends String>> ALLOWED = B
        .comment("Nicknames that may become MrSculk_M. Empty = everyone.",
                 "Ники, которым доступна форма. Пусто = всем. Пример: [\"MrSculk_M\"]")
        .defineListAllowEmpty("allowedPlayers", List.of(), o -> o instanceof String);
    static final ForgeConfigSpec.BooleanValue IMMORTAL = B
        .comment("Rise again on death while the Core is intact / Возрождаться, пока цело Ядро")
        .define("immortalWhileCoreIntact", true);
    static final ForgeConfigSpec.IntValue CORE_HEALTH = B
        .comment("Core durability / Прочность Ядра").defineInRange("coreHealth", 60, 1, 10000);
    static final ForgeConfigSpec.DoubleValue MAX_ADAPT = B
        .comment("Highest resistance gained by adaptation / Предел адаптации к урону")
        .defineInRange("maxAdaptation", 0.75, 0.0, 0.95);
    static final ForgeConfigSpec.DoubleValue DAMAGE = B
        .comment("Ability damage multiplier / Множитель урона способностей")
        .defineInRange("abilityDamage", 1.0, 0.0, 20.0);
    static final ForgeConfigSpec.IntValue MAX_SOULS = B
        .comment("Soul capacity / Максимум душ").defineInRange("maxSouls", 100, 10, 10000);
    static final ForgeConfigSpec.IntValue MAX_ALLIES = B
        .comment("Infected allies per player / Максимум заражённых союзников").defineInRange("maxAllies", 12, 0, 100);
    static final ForgeConfigSpec.BooleanValue WORLD_INFECTION = B
        .comment("Allow turning blocks into sculk / Разрешить заражение блоков")
        .define("worldInfection", true);
    static final ForgeConfigSpec.IntValue HEART_RADIUS = B
        .comment("How far an Infection Heart spreads / Радиус Сердца заражения")
        .defineInRange("infectionHeartRadius", 16, 1, 64);

    static final ForgeConfigSpec.BooleanValue NO_TOTEMS = B
        .comment("The form cannot use totems / Тотемы не спасают скалк-форму").define("blockTotems", true);
    static final ForgeConfigSpec.BooleanValue VILLAGERS_FEAR = B
        .comment("Villagers flee / Жители убегают от скалк-формы").define("villagersFear", true);
    static final ForgeConfigSpec.BooleanValue GOLEMS_HOSTILE = B
        .comment("Iron golems attack / Железные големы нападают на скалк-форму").define("golemsHostile", true);
    static final ForgeConfigSpec.IntValue HUNT_MINUTES = B
        .comment("Length of a hunt / Длительность охоты, минут").defineInRange("huntMinutes", 15, 1, 120);

    static final ForgeConfigSpec.DoubleValue HUNT_DAMAGE = B
        .comment("Hunters' damage to the monster during a hunt / Множитель урона охотников по монстру на охоте")
        .defineInRange("huntHunterDamage", 1.5, 0.1, 20.0);
    static final ForgeConfigSpec.DoubleValue HUNT_ADAPT = B
        .comment("Adaptation limit of the monster during a hunt / Предел адаптации монстра на охоте")
        .defineInRange("huntMaxAdaptation", 0.35, 0.0, 0.95);
    static final ForgeConfigSpec.IntValue HUNT_LIVES = B
        .comment("Lives of each hunter / Жизней у каждого охотника").defineInRange("huntLives", 2, 1, 20);
    static final ForgeConfigSpec.BooleanValue HUNT_KIT = B
        .comment("Give hunters gear for the hunt, taken back afterwards / Выдавать охотникам снаряжение на время охоты")
        .define("huntKit", true);
    static final ForgeConfigSpec.IntValue BELL_COOLDOWN = B
        .comment("Seconds before an arena bell can open the Core again / Перезарядка колокола на арене, сек")
        .defineInRange("bellCooldownSeconds", 40, 5, 600);

    static final ForgeConfigSpec SPEC = B.build();

    static boolean allowed(Player p) {
        List<? extends String> l = ALLOWED.get();
        return l.isEmpty() || l.stream().anyMatch(n -> n.equalsIgnoreCase(p.getScoreboardName()));
    }

    private Cfg() {}
}
