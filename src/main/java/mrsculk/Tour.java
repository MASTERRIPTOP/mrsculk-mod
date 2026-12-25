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
import net.minecraft.world.entity.EntityTypes;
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
    private static Boss boss;
    private static ServerPlayer hunter;
    private static boolean loadedSeen = true;
    private static net.minecraft.world.phys.Vec3 home;
    private static java.util.List<net.minecraft.world.phys.Vec3> ends;

    public static void start() {
        script();
        net.minecraftforge.event.entity.living.LivingDeathEvent.BUS.addListener((net.minecraftforge.event.entity.living.LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                var k = e.getSource().getEntity();
                System.out.println("TOUR note death of player hp=" + p.getHealth() + " by " + e.getSource().type().msgId() + " from " + k
                    + (k == null ? "" : " age=" + k.tickCount + " removed=" + k.isRemoved() + " same=" + (k == boss) + " dist=" + k.distanceTo(p))
                    + " bosses=" + p.level().getEntitiesOfClass(Boss.class, p.getBoundingBox().inflate(200)).size() + " steps left " + STEPS.size()
                    + " inv=" + p.isInvulnerable() + " mode=" + p.gameMode());
            }
            return false;
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> {
            if (MC.player == null || MC.gui.screen() != null && MC.player.tickCount < 40) {
                if (++idle % 100 == 0) System.out.println("TOUR waiting on " + MC.gui.screen());
                // The copied server world makes the client offer a backup first; take "load without one".
                if (idle % 40 == 0 && MC.gui.screen() instanceof net.minecraft.client.gui.screens.BackupConfirmScreen c) {
                    var buttons = c.children().stream().filter(b -> b instanceof net.minecraft.client.gui.components.Button)
                        .map(b -> (net.minecraft.client.gui.components.Button) b).toList();
                    buttons.forEach(b -> System.out.println("TOUR button " + b.getMessage().getString()));
                    buttons.get(1).onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
                }
                if (idle > 2400) finish();
                return;
            }
            if (MC.gui.screen() != null) { System.out.println("TOUR note closing " + MC.gui.screen().getClass().getSimpleName() + " steps left " + STEPS.size()); MC.gui.setScreen(null); }
            var sp = MC.getSingleplayerServer() == null ? null : MC.getSingleplayerServer().getPlayerList().getPlayer(MC.player.getUUID());
            if (sp != null && sp.connection.hasClientLoaded() != loadedSeen) { loadedSeen = !loadedSeen; System.out.println("TOUR note loaded=" + loadedSeen + " steps left " + STEPS.size() + " dead=" + sp.isDeadOrDying() + " world=" + sp.level().dimension().identifier()); }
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
        STEPS.add(new Step(6, () -> Screenshot.grab(MC.gameDirectory, name + ".png", MC.gameRenderer.mainRenderTarget(), 1, c -> {})));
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
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(t), net.minecraft.core.Direction.UP, t, false);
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
            p.damageCooldownTime = 0;
            for (int i = 0; i < 6; i++) { p.damageCooldownTime = 0; p.hurtServer(p.level(), p.damageSources().cactus(), 1); }
            p.damageCooldownTime = 0;
            float h = p.getHealth();
            p.hurtServer(p.level(), p.damageSources().cactus(), 4);
            check("adaptation lowers damage", h - p.getHealth() < before - 0.5f, before + " -> " + (h - p.getHealth()));
            before = p.getHealth();
        });
        server(60, p -> { });
        server(5, p -> check("regenerates", p.getHealth() > before, before + " -> " + p.getHealth()));

        server(4, p -> {
            face(p, 0, 0);
            mob = spawn(p, EntityTypes.HUSK, 8, false);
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
                ends.add(net.minecraft.world.phys.Vec3.atCenterOf(b));
            }
        });
        server(10, p -> { });
        server(3, p -> Net.strike(p, ends));
        shot("03b_strike_marks");
        server(10, p -> ends.forEach(v -> p.level().removeBlock(BlockPos.containing(v), false)));
        cam(CameraType.THIRD_PERSON_BACK);
        server(20, p -> {
            before = Form.souls(p);
            mob.damageCooldownTime = 0;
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

        server(5, p -> { face(p, 0, 0); mob = spawn(p, EntityTypes.HUSK, 10, false); });
        server(3, p -> {
            before = mob.getHealth();
            Abilities.use(p, Abilities.SONIC);
            check("sonic boom hurts", mob.getHealth() < before || !mob.isAlive(), before + " -> " + mob.getHealth());
            Abilities.use(p, Abilities.ECHO);
            mob.discard();
            for (int i = 0; i < 3; i++) spawn(p, i == 1 ? EntityTypes.COW : EntityTypes.HUSK, 7 + i * 3, false);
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
            spawn(p, EntityTypes.HUSK, 4, false);
        });
        shot("09_giant");
        server(10, p -> { cmd(p, "kill @e[type=!player]"); Form.setMass(p, 0); });

        server(10, p -> { ally = spawn(p, EntityTypes.PIG, 3, true); });
        server(5, p -> {
            face(p, 0, 15);
            Abilities.use(p, Abilities.INFECT);
            check("pig infected", Infection.isAllyOf(ally, p), ally.getPersistentData());
            mob = spawn(p, EntityTypes.HUSK, 7, false);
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
            mob = spawn(p, EntityTypes.HUSK, 3, false);
            p.damageCooldownTime = 0;
            p.hurtServer(p.level(), p.damageSources().mobAttack(mob), 10000);
            check("rises instead of dying", p.isAlive() && Form.live(p).emerge > 0, p.getHealth());
            check("core exposed after rising", Form.exposed(p) > 0, Form.exposed(p));
            float h = p.getHealth();
            p.damageCooldownTime = 0;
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
            mob = spawn(p, EntityTypes.HUSK, 2, false);
            p.damageCooldownTime = 0;
            p.hurtServer(p.level(), p.damageSources().mobAttack(mob), 500);
            check("broken core kills for good", !p.isAlive() && !Form.active(p), p.getHealth() + " active " + Form.active(p));
        });
        server(10, p -> { });
        STEPS.add(new Step(60, () -> MC.player.respawn()));
        server(10, p -> check("human after respawn", p.getMaxHealth() == 20 && !Form.active(p), p.getMaxHealth()));
        server(10, p -> { Form.become(p); p.kill(p.level()); });
        STEPS.add(new Step(60, () -> MC.player.respawn()));
        server(10, p -> check("/kill keeps the form", Form.active(p) && p.getMaxHealth() == 40, p.getMaxHealth()));
        cam(CameraType.THIRD_PERSON_BACK);
        STEPS.add(new Step(10, () -> { MC.options.guiScale().set(4); MC.resizeGui(); }));
        shot("16_hud_scale4");
        STEPS.add(new Step(5, () -> { MC.options.guiScale().set(2); MC.resizeGui(); }));
        server(5, p -> {
            cmd(p, "kill @e[type=!player]");
            face(p, 0, 5);
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
            mob = spawn(p, EntityTypes.HUSK, 3, false);
            p.damageCooldownTime = 0;
            p.hurtServer(p.level(), p.damageSources().mobAttack(mob), 10000);
            check("totem refused", p.getInventory().contains(new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) && p.getOffhandItem().isEmpty() && Form.live(p).emerge > 0 && p.getHealth() > 0,
                p.getOffhandItem() + " " + p.getHealth());
            Form.live(p).emerge = 0;
            Form.data(p).putInt("exposed", 0);
            p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            mob.discard();
            mob = spawn(p, EntityTypes.VILLAGER, 5, true);
            ally = spawn(p, EntityTypes.IRON_GOLEM, 12, true);
            before = mob.distanceTo(p);
        });
        server(70, p -> { });
        shot("17_fear");
        server(5, p -> {
            check("villager flees", mob.distanceTo(p) > before + 1.5, before + " -> " + mob.distanceTo(p));
            check("golem attacks", ally.getTarget() == p, ally.getTarget());
            cmd(p, "kill @e[type=!player]");
            p.setHealth(p.getMaxHealth());
        });
        server(5, p -> {
            Form.addSouls(p, 90);
            for (int i = 0; i < 5; i++) {
                Mob m = spawn(p, EntityTypes.HUSK, 5, false);
                m.setPos(p.getX() + Math.cos(i * 1.26) * 6, p.getY(), p.getZ() + Math.sin(i * 1.26) * 6);
                mob = m;
            }
            Abilities.use(p, Abilities.STORM);
        });
        server(16, p -> { });
        shot("18_storm");
        server(30, p -> { });
        server(5, p -> { check("storm hurts all round", mob.getHealth() < 20, mob.getHealth()); cmd(p, "kill @e[type=!player]"); Form.leave(p); });

        // ---- the boss
        server(10, p -> {
            p.setPermanentlyInvulnerable(true);
            face(p, 0, -8);
            boss = Boss.spawn(p.level(), p.position().add(0, 0, 11));
            boss.setNoAi(true);
            boss.setYRot(180);
            boss.setYBodyRot(180);
            boss.setYHeadRot(180);
        });
        cam(CameraType.FIRST_PERSON);
        server(26, p -> { });
        shot("20_boss_rise");
        server(34, p -> { });
        shot("21_boss_roar");
        server(50, p -> {
            check("boss climbs out", boss.emerging() == 0 && boss.getHealth() == 600, boss.emerging());
            back(p);
        });
        shot("22_boss_idle");
        server(9, p -> { back(p); boss.force(0); });
        shot("23_boss_slam_up");
        server(1, p -> { });
        shot("24_boss_slam_down");
        server(24, p -> { back(p); boss.force(2); });
        shot("25_boss_sonic");
        server(50, p -> { });
        server(12, p -> { back(p); boss.force(6); });
        shot("26_boss_storm");
        server(80, p -> { });
        server(3, p -> { back(p); Net.anim(boss, Net.SWIPE); });
        shot("27_boss_swipe");
        server(5, p -> {
            boss.hurtServer(p.level(), p.damageSources().playerAttack(p), 10000);
            check("first life lost", boss.isAlive() && boss.phase() == 1 && boss.getHealth() == 400, boss.phase() + " " + boss.getHealth());
            boss.damageCooldownTime = 0;
            check("safe while underground", !boss.hurtServer(p.level(), p.damageSources().playerAttack(p), 50), boss.getHealth());
            boss.force(-1);
            boss.hurtServer(p.level(), p.damageSources().playerAttack(p), 10000);
            check("second life lost", boss.isAlive() && boss.phase() == 2 && boss.getHealth() == 200, boss.phase() + " " + boss.getHealth());
            boss.force(-1);
            boss.damageCooldownTime = 0;
            boss.setPos(p.getX(), p.getY(), p.getZ() + 10);
        });
        server(20, p -> {
            boss.damageCooldownTime = 0;
            boss.hurtServer(p.level(), p.damageSources().playerAttack(p), 10000);
            check("boss dies at last", boss.isDeadOrDying(), boss.getHealth());
        });
        server(6, p -> { });
        shot("28_boss_kneel");
        server(60, p -> { });
        server(20, p -> {
            check("boss gone, Core dropped", boss.isRemoved() && !p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                p.getBoundingBox().inflate(40), i -> i.getItem().is(MrSculk.CORE.get())).isEmpty(), boss.isRemoved());
            boss = Boss.spawn(p.level(), p.position().add(0, 0, 14));
            boss.force(-1);
            p.setPermanentlyInvulnerable(false);
            p.setHealth(20);
            before = 20;
        });
        // Left to himself he must find, reach and hurt the player.
        server(160, p -> java.util.Arrays.fill(new int[1], 0));
        shot("29_boss_hunting");
        server(5, p -> {
            check("boss fights on its own", p.getHealth() < 20 || !p.isAlive() || boss.distanceTo(p) < 8, p.getHealth() + " at " + boss.distanceTo(p));
            boss.discard();
            cmd(p, "kill @e[type=!player]");
        });
        STEPS.add(new Step(60, () -> { if (MC.player.isDeadOrDying()) MC.player.respawn(); }));

        // ---- the hunters' shotgun
        server(20, p -> {
            p.setHealth(20);
            face(p, 0, 0);
            mob = spawn(p, EntityTypes.HUSK, 3, false);
        });
        server(10, p -> {
            ShotgunItem.fire(p.level(), p);
            check("shotgun hurts what stands in front", mob.getHealth() < mob.getMaxHealth() - 5, mob.getHealth());
            mob.discard();
        });

        // ---- the cat
        server(20, p -> {
            // He only keeps a target he could really go for: not an invulnerable or creative player.
            p.setPermanentlyInvulnerable(false);
            p.setGameMode(GameType.SURVIVAL);
            p.setHealth(20);
            boss = Boss.spawn(p.level(), p.position().add(0, 0, 12));
            boss.force(-1);
            boss.setNoAi(true);
            check("boss can be hit over his whole height", boss.getBbHeight() > 4.5f && boss.getBbWidth() > 1.4f, boss.getBbHeight() + " x " + boss.getBbWidth());
            Mob cat = spawn(p, EntityTypes.CAT, 2, false);
            cat.hurtServer(p.level(), p.damageSources().playerAttack(p), 100);
            var adv = p.level().getServer().getAdvancements().get(MrSculk.id("masochist"));
            check("the cat is avenged", adv != null && p.getAdvancements().getOrStartProgress(adv).isDone() && boss.getTarget() == p,
                adv + " target " + boss.getTarget());
        });
        server(30, p -> { });
        shot("36_masochist");
        server(5, p -> {
            boss.discard();
            cmd(p, "kill @e[type=!player]");
            p.setPermanentlyInvulnerable(false);
        });

        STEPS.add(new Step(60, () -> { if (MC.player.isDeadOrDying()) MC.player.respawn(); }));

        // ---- hunt against the boss
        server(5, p -> {
            p.setHealth(20);
            home = p.position();
            check("lobby opens", Hunt.open(p.level().getServer(), null, 1), true);
            Hunt.join(p);
        });
        server(360, p -> { });
        server(5, p -> {
            check("hunter is in the arena", p.level().dimension() == Arena.DIM && Hunt.playing(p), p.level().dimension() + " " + p.position());
            p.setPermanentlyInvulnerable(true);
            int lent = 0;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (Hunt.isLent(p.getInventory().getItem(i))) lent++;
            check("hunter is given gear", lent == 11, lent);
            check("a lone hunter hits harder", Hunt.hunterDamage(p, Hunt.boss()) == 2.25f, Hunt.hunterDamage(p, Hunt.boss()));
            check("nine bells stand", Arena.BELLS.size() == 9 && p.level().getBlockState(Arena.BELLS.get(0)).is(net.minecraft.world.level.block.Blocks.BELL)
                && p.level().getBlockState(Arena.BELLS.get(8)).is(net.minecraft.world.level.block.Blocks.BELL), Arena.BELLS);
            // A boss left over from an interrupted hunt must not stay beside the real one.
            Boss.spawn(p.level(), p.position().add(6, 0, 0));
        });
        shot("30_arena_start");
        server(5, p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(p.level(), 62, 109, 62, java.util.Set.of(), 135, 38, true); });
        server(80, p -> { });
        shot("31_arena_above");
        server(5, p -> p.teleportTo(p.level(), 22, 72, 4, java.util.Set.of(), 60, 5, true));
        server(40, p -> { });
        shot("32_arena_street");
        server(5, p -> p.teleportTo(p.level(), 0.5, 50, 9.5, java.util.Set.of(), 0, 4, true));
        server(40, p -> { });
        shot("33_catacombs");
        server(5, p -> p.teleportTo(p.level(), 32.5, 66, 2.5, java.util.Set.of(), 0, 32, true));
        server(40, p -> { });
        shot("34_stairs_down");
        server(5, p -> p.teleportTo(p.level(), 3.5, 76, 51, java.util.Set.of(), -70, 12, true));
        server(40, p -> { });
        shot("35_gallery");
        server(5, p -> p.teleportTo(p.level(), 0.5, 68, 68.5, java.util.Set.of(), 180, 0, true));
        server(40, p -> { });
        shot("35b_ramp");
        server(5, p -> {
            var l = p.level().getEntitiesOfClass(Boss.class, new net.minecraft.world.phys.AABB(-96, 44, -96, 96, 110, 96));
            check("one boss in the arena", l.size() == 1 && l.getFirst() == Hunt.boss(), l);
            boss = Hunt.boss();
            boss.force(-1);
            boss.setNoAi(true);
            var bell = Arena.BELLS.get(0);
            boss.teleportTo(bell.getX() + 4.5, bell.getY() - 1, bell.getZ() + 0.5);
            p.teleportTo(p.level(), bell.getX() - 5.5, bell.getY() + 2, bell.getZ() - 5.5, java.util.Set.of(), -45, 12, true);
        });
        server(20, p -> {
            if (p.level().getBlockEntity(Arena.BELLS.get(0)) instanceof net.minecraft.world.level.block.entity.BellBlockEntity b) b.onHit(net.minecraft.core.Direction.NORTH);
        });
        server(8, p -> check("the bell opens the Core", boss.exposed() > 150, boss.exposed()));
        shot("35c_bell");
        server(5, p -> {
            p.setGameMode(GameType.SURVIVAL);
            boss.kill(p.level());
        });
        server(260, p -> { });
        server(20, p -> {
            check("boss loot follows home", p.getInventory().contains(new ItemStack(MrSculk.CORE.get())), "");
            check("everyone returns home", p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && p.position().distanceTo(home) < 1.5, p.position());
            int lent = 0;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (Hunt.isLent(p.getInventory().getItem(i))) lent++;
            check("lent gear is taken back", lent == 0, lent);
            p.setPermanentlyInvulnerable(false);
        });

        // ---- hunt with a player as the monster, and a stand-in hunter
        server(5, p -> {
            hunter = mock(p);
            Hunt.open(p.level().getServer(), p, 1);
            Hunt.join(hunter);
        });
        server(360, p -> { });
        server(5, p -> {
            check("prey becomes the monster", Hunt.isMonster(p) && Form.active(p) && p.level().dimension() == Arena.DIM, p.position());
            check("hunter arrives", hunter.level().dimension() == Arena.DIM, hunter.position());
            hunter.die(hunter.damageSources().playerAttack(p)); // the stand-in has no client, so ordinary damage skips it
            check("hunter does not really die", hunter.isAlive(), hunter.getHealth());
        });
        server(20, p -> {
            check("first death costs a life, not the hunt", Hunt.playing(hunter) && hunter.level().dimension() == Arena.DIM, hunter.position());
            // Adaptation is capped for a hunted monster.
            for (int i = 0; i < 40; i++) Form.adapt(p, p.damageSources().playerAttack(hunter), 1);
            check("hunted monster adapts less", Math.abs(Form.adapt(p, p.damageSources().playerAttack(hunter), 100) - 65) < 0.01,
                Form.adapt(p, p.damageSources().playerAttack(hunter), 100));
            var bell = Arena.BELLS.get(0);
            p.teleportTo(bell.getX() + 3.5, bell.getY() - 1, bell.getZ() + 0.5);
            Form.data(p).putInt("exposed", 0);
        });
        server(10, p -> {
            if (p.level().getBlockEntity(Arena.BELLS.get(0)) instanceof net.minecraft.world.level.block.entity.BellBlockEntity b) b.onHit(net.minecraft.core.Direction.NORTH);
        });
        server(8, p -> {
            check("the bell opens the prey's Core", Form.exposed(p) > 150, Form.exposed(p));
            Form.data(p).putInt("exposed", 0);
            hunter.die(hunter.damageSources().playerAttack(p));
        });
        server(20, p -> { });
        server(20, p -> check("monster wins, form undone, home", p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && !Form.active(p)
            && hunter.level().dimension() == net.minecraft.world.level.Level.OVERWORLD, Form.active(p) + " " + p.position()));
        server(5, p -> { Hunt.open(p.level().getServer(), p, 1); Hunt.join(hunter); });
        server(360, p -> { });
        server(20, p -> {
            Form.data(p).putInt("exposed", 200);
            p.damageCooldownTime = 0;
            var blow = p.damageSources().playerAttack(hunter);
            System.out.println("TOUR note before emerge=" + Form.live(p).emerge + " invTo=" + p.isInvulnerableTo(p.level(), blow) + " changing=" + p.isChangingDimension()
                + " loaded=" + p.connection.hasClientLoaded() + " ability=" + p.getAbilities().invulnerable + " dying=" + p.isDeadOrDying() + " hp=" + p.getHealth()
                + " cool=" + p.damageCooldownTime + " using=" + p.isUsingItem() + " blocking=" + p.isBlocking() + " hunterDamage=" + Hunt.hunterDamage(hunter, p));
            boolean hit = p.hurtServer(p.level(), blow, 5000);
            System.out.println("TOUR note core blow landed=" + hit + " canHarm=" + p.canHarmPlayer(hunter) + " invulnerable=" + p.isInvulnerable()
                + " temp=" + p.isTemporarilyInvulnerable() + " exposed=" + Form.exposed(p) + " mode=" + p.gameMode() + " hunterWorld=" + hunter.level().dimension().identifier());
        });
        server(20, p -> check("hunters win by the Core, prey survives", p.isAlive() && !Form.active(p)
            && p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD, p.getHealth() + " " + p.level().dimension()));
        STEPS.add(new Step(40, Tour::finish));
    }

    private static void back(ServerPlayer p) {
        p.teleportTo(p.level(), boss.getX(), boss.getY(), boss.getZ() - 10, java.util.Set.of(), 0, -8, true);
        boss.setYRot(180);
        boss.setYBodyRot(180);
        boss.setYHeadRot(180);
    }

    /** A second, connectionless player, made the way vanilla's own game tests do it. */
    private static ServerPlayer mock(ServerPlayer p) {
        var server = p.level().getServer();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
            new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Hunter"), false);
        ServerPlayer m = new ServerPlayer(server, p.level(), cookie.gameProfile(), cookie.clientInformation());
        var c = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(c);
        server.getPlayerList().placeNewPlayer(c, m, cookie);
        m.setGameMode(GameType.SURVIVAL);
        return m;
    }

    private Tour() {}
}
