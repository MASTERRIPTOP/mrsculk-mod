package mrsculk;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;

/** CI only, stripped from the jar: plays every feature with a real player, checks it and takes pictures. */
public final class Tour {
    private record Step(int delay, Runnable run) {}

    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static final Minecraft MC = Minecraft.getInstance();
    private static int wait, idle;
    private static float before;
    private static Mob mob, ally;
    private static java.util.List<net.minecraft.world.phys.Vec3> ends;

    public static void start() {
        script();
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> {
            if (MC.player == null || MC.screen != null && MC.player.tickCount < 40) {
                if (++idle % 100 == 0) System.out.println("TOUR waiting on " + MC.screen);
                // The copied server world makes the client offer a backup first; take "load without one".
                if (idle % 40 == 0 && MC.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen c) {
                    var buttons = c.children().stream().filter(b -> b instanceof net.minecraft.client.gui.components.Button)
                        .map(b -> (net.minecraft.client.gui.components.Button) b).toList();
                    buttons.forEach(b -> System.out.println("TOUR button " + b.getMessage().getString()));
                    buttons.get(1).onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
                }
                if (idle > 2400) finish();
                return;
            }
            if (MC.screen != null) MC.setScreen(null);
            if (wait-- > 0) return;
            Step s = STEPS.poll();
            if (s == null) return;
            wait = s.delay;
            s.run.run();
        });
    }

    private static void finish() {
        if (!STEPS.isEmpty()) System.out.println("TOUR FAIL never got into the world");
        idle = Integer.MIN_VALUE;
        System.out.println("TOUR END");
        MC.stop();
    }

    private static void server(int wait, Consumer<ServerPlayer> c) {
        STEPS.add(new Step(wait, () -> MC.getSingleplayerServer().execute(() -> {
            try {
                c.accept(MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst());
            } catch (Throwable t) {
                System.out.println("TOUR FAIL exception " + t);
                t.printStackTrace();
            }
        })));
    }

    private static void check(String name, boolean ok, Object got) {
        System.out.println("TOUR " + (ok ? "PASS " : "FAIL ") + name + " [" + got + "]");
    }

    private static void shot(String name) {
        STEPS.add(new Step(6, () -> Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), 1, c -> {})));
    }

    private static void cam(CameraType t) {
        STEPS.add(new Step(6, () -> MC.options.setCameraType(t)));
    }

    private static void cmd(ServerPlayer p, String c) {
        p.level().getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS), c);
    }

    private static Mob spawn(ServerPlayer p, EntityType<? extends Mob> type, double ahead, boolean ai) {
        Mob m = type.create(p.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(ahead));
        m.setPos(at.x, p.getY(), at.z);
        m.setNoAi(!ai);
        p.level().addFreshEntity(m);
        return m;
    }

    private static void face(ServerPlayer p, float yaw, float pitch) {
        p.teleportTo(p.level(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), yaw, pitch, true);
    }

    private static void script() {
        server(20, p -> {
            cmd(p, "gamerule spawn_mobs false");
            cmd(p, "gamerule advance_time false");
            cmd(p, "time set 13000");
            p.setGameMode(GameType.SURVIVAL);
            face(p, 0, 0);
        });
        cam(CameraType.THIRD_PERSON_FRONT);
        shot("00_human");
        server(5, p -> {
            BlockPos t = p.blockPosition().offset(2, 0, 0);
            p.level().setBlockAndUpdate(t, MrSculk.TABLE.get().defaultBlockState());
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MrSculk.CORE.get()));
            var hit = new net.minecraft.world.phys.BlockHitResult(t.getCenter(), net.minecraft.core.Direction.UP, t, false);
            p.gameMode.useItemOn(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            check("implant at table", Form.active(p), p.getMaxHealth());
            check("form health 40", p.getMaxHealth() == 40, p.getMaxHealth());
            check("core consumed", p.getMainHandItem().isEmpty(), p.getMainHandItem());
        });
        server(140, p -> check("client told", ClientState.get(p.getId()) != null, ClientState.get(p.getId())));
        shot("01_form_front");
        cam(CameraType.THIRD_PERSON_BACK);
        shot("02_form_back");

        server(2, p -> {
            Form.data(p).put("adapt", new net.minecraft.nbt.CompoundTag());
            p.setHealth(40);
            before = p.getHealth();
            p.hurtServer(p.level(), p.damageSources().cactus(), 4);
            before -= p.getHealth();
        });
        server(15, p -> {
            p.invulnerableTime = 0;
            for (int i = 0; i < 6; i++) { p.invulnerableTime = 0; p.hurtServer(p.level(), p.damageSources().cactus(), 1); }
            p.invulnerableTime = 0;
            float h = p.getHealth();
            p.hurtServer(p.level(), p.damageSources().cactus(), 4);
            check("adaptation lowers damage", h - p.getHealth() < before - 0.5f, before + " -> " + (h - p.getHealth()));
            before = p.getHealth();
        });
        server(60, p -> { });
        server(5, p -> check("regenerates", p.getHealth() > before, before + " -> " + p.getHealth()));

        server(4, p -> {
            face(p, 0, 0);
            mob = spawn(p, EntityType.HUSK, 8, false);
        });
        server(1, p -> { });
        server(4, p -> {
            before = mob.getHealth();
            Abilities.use(p, Abilities.TENTACLE);
            check("tentacles hurt", mob.getHealth() < before, before + " -> " + mob.getHealth());
        });
        shot("03_strike");
        // Lash at four marked points spread around the player: every tip must touch its lamp.
        server(4, p -> {
            face(p, 0, 0);
            ends = new java.util.ArrayList<>();
            int[][] at = {{5, 3, 3}, {-5, 3, 3}, {6, 0, 1}, {-6, 0, 1}};
            for (int[] o : at) {
                BlockPos b = p.blockPosition().offset(o[0], o[1], o[2]);
                p.level().setBlockAndUpdate(b, Blocks.SEA_LANTERN.defaultBlockState());
                ends.add(b.getCenter());
            }
        });
        server(10, p -> { });
        server(3, p -> Net.strike(p, ends));
        shot("03b_strike_marks");
        server(10, p -> ends.forEach(v -> p.level().removeBlock(BlockPos.containing(v), false)));
        cam(CameraType.THIRD_PERSON_BACK);
        server(20, p -> {
            before = Form.souls(p);
            mob.invulnerableTime = 0;
            mob.hurtServer(p.level(), p.damageSources().playerAttack(p), 500);
            check("kill gives souls", Form.souls(p) > before, before + " -> " + Form.souls(p));
            Form.addSouls(p, 90);
        });
        server(4, p -> { face(p, 0, 35); });
        server(3, p -> {
            before = (float) p.getZ();
            Abilities.use(p, Abilities.TENTACLE);
            check("grapple pulls", p.getDeltaMovement().length() > 0.3, p.getDeltaMovement());
        });
        shot("04_grapple");

        server(5, p -> { face(p, 0, 0); mob = spawn(p, EntityType.HUSK, 10, false); });
        server(3, p -> {
            before = mob.getHealth();
            Abilities.use(p, Abilities.SONIC);
            check("sonic boom hurts", mob.getHealth() < before || !mob.isAlive(), before + " -> " + mob.getHealth());
            Abilities.use(p, Abilities.ECHO);
            mob.discard();
            for (int i = 0; i < 3; i++) spawn(p, i == 1 ? EntityType.COW : EntityType.HUSK, 7 + i * 3, false);
        });
        server(30, p -> { });
        shot("05_echo");
        server(5, p -> cmd(p, "kill @e[type=!player]"));

        server(10, p -> {
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            Abilities.use(p, Abilities.WEAPON);
            check("soul blade", p.getMainHandItem().is(MrSculk.BLADE.get()), p.getMainHandItem());
        });
        cam(CameraType.THIRD_PERSON_FRONT);
        shot("06_blade");
        server(12, p -> Abilities.use(p, Abilities.WEAPON));
        shot("07_scythe");
        server(12, p -> { Abilities.use(p, Abilities.WEAPON); check("cycles to maul", p.getMainHandItem().is(MrSculk.MAUL.get()), p.getMainHandItem()); });
        shot("08_maul");

        for (int i = 1; i <= 3; i++) server(25, p -> { Form.addSouls(p, 50); Abilities.use(p, Abilities.MASS); });
        server(10, p -> {
            check("mass 3", Form.mass(p) == 3 && p.getScale() > 2, p.getScale());
            check("mass health 70", p.getMaxHealth() == 70, p.getMaxHealth());
            spawn(p, EntityType.HUSK, 4, false);
        });
        shot("09_giant");
        server(10, p -> { cmd(p, "kill @e[type=!player]"); Form.setMass(p, 0); });

        server(10, p -> { ally = spawn(p, EntityType.PIG, 3, true); });
        server(5, p -> {
            face(p, 0, 15);
            Abilities.use(p, Abilities.INFECT);
            check("pig infected", Infection.isAllyOf(ally, p), ally.getPersistentData());
            mob = spawn(p, EntityType.HUSK, 7, false);
            mob.hurtServer(p.level(), p.damageSources().playerAttack(p), 1);
            p.setLastHurtMob(mob);
            before = mob.getHealth();
        });
        server(120, p -> { });
        server(5, p -> check("ally fights", mob.getHealth() < before || !mob.isAlive(), before + " -> " + mob.getHealth()));
        shot("10_ally");
        server(10, p -> {
            cmd(p, "kill @e[type=!player]");
            cmd(p, "fill ~-7 ~-1 ~-7 ~7 ~-1 ~7 stone");
            int n = Infection.corruptArea(p.level(), p.blockPosition().below(), 5);
            check("ground corrupts", n > 40, n);
            BlockPos h = p.blockPosition().offset(0, 0, 4);
            p.level().setBlockAndUpdate(h, MrSculk.HEART.get().defaultBlockState());
        });
        server(150, p -> { });
        shot("11_infection");

        server(5, p -> {
            Form.data(p).putInt("exposed", 0);
            mob = spawn(p, EntityType.HUSK, 3, false);
            p.invulnerableTime = 0;
            p.hurtServer(p.level(), p.damageSources().mobAttack(mob), 10000);
            check("rises instead of dying", p.isAlive() && Form.live(p).emerge > 0, p.getHealth());
            check("core exposed after rising", Form.exposed(p) > 0, Form.exposed(p));
            float h = p.getHealth();
            p.invulnerableTime = 0;
            p.hurtServer(p.level(), p.damageSources().mobAttack(mob), 10);
            check("untouchable while rising", p.getHealth() == h, p.getHealth());
        });
        server(14, p -> { });
        shot("12_emerging");
        server(60, p -> { });
        shot("13_exposed");

        server(5, p -> {
            cmd(p, "place structure mrsculk:lab ~48 ~ ~48");
            BlockPos c = p.blockPosition();
            BlockPos found = null;
            int journals = 0;
            for (BlockPos b : BlockPos.betweenClosed(c.getX() + 10, -62, c.getZ() + 10, c.getX() + 90, 20, c.getZ() + 90)) {
                var s = p.level().getBlockState(b);
                if (s.is(MrSculk.TABLE.get())) found = b.immutable();
                if (s.is(Blocks.CHEST)) journals++;
            }
            check("lab generates", found != null && journals == 2, found + " chests " + journals);
            if (found != null) p.teleportTo(found.getX() + 0.5, found.getY(), found.getZ() - 4.5);
            var table = p.level().getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.LOOT_TABLE, MrSculk.id("chests/lab_journals")));
            var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(p.level())
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, p.position())
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
            long books = table.getRandomItems(params).stream().filter(i -> i.is(net.minecraft.world.item.Items.WRITTEN_BOOK)).count();
            check("four journals", books == 4, books);
        });
        cam(CameraType.FIRST_PERSON);
        server(40, p -> { });
        shot("14_lab");
        server(4, p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(p.level(), p.getX() - 5, p.getY() + 3, p.getZ() + 9.5, java.util.Set.of(), -125, 25, true); });
        server(40, p -> { });
        shot("15_lab_wide");
        server(20, p -> p.setGameMode(GameType.SURVIVAL));

        server(5, p -> {
            Form.live(p).emerge = 0;
            Form.data(p).putInt("exposed", 200);
            Form.data(p).put("adapt", new net.minecraft.nbt.CompoundTag());
            mob = spawn(p, EntityType.HUSK, 2, false);
            p.invulnerableTime = 0;
            p.hurtServer(p.level(), p.damageSources().mobAttack(mob), 500);
            check("broken core kills for good", !p.isAlive() && !Form.active(p), p.getHealth() + " active " + Form.active(p));
        });
        server(10, p -> { });
        STEPS.add(new Step(60, () -> MC.player.respawn()));
        server(10, p -> check("human after respawn", p.getMaxHealth() == 20 && !Form.active(p), p.getMaxHealth()));
        server(10, p -> { Form.become(p); p.kill(p.level()); });
        STEPS.add(new Step(60, () -> MC.player.respawn()));
        server(10, p -> check("/kill keeps the form", Form.active(p) && p.getMaxHealth() == 40, p.getMaxHealth()));
        STEPS.add(new Step(40, Tour::finish));
    }

    private Tour() {}
}
