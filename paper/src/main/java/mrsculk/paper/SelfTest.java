package mrsculk.paper;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** CI only, never in the released jar: a real client joins, every feature is played and checked, the runner takes the pictures. */
public final class SelfTest {
    private record Step(int delay, Consumer<Player> run) {}

    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static int wait = 200;
    private static double before;
    private static Mob mob, other;
    private static Boss boss;
    private static Location home;

    public static void start() {
        script();
        Bukkit.getScheduler().runTaskTimer(Main.plugin, () -> {
            if (Bukkit.getOnlinePlayers().isEmpty() || wait-- > 0) return;
            Step s = STEPS.poll();
            if (s == null) return;
            wait = s.delay;
            try {
                s.run.accept(Bukkit.getOnlinePlayers().iterator().next());
            } catch (Throwable t) {
                System.out.println("TOUR FAIL exception " + t);
                t.printStackTrace();
            }
        }, 1, 1);
    }

    private static void step(int wait, Consumer<Player> c) {
        STEPS.add(new Step(wait, c));
    }

    private static void check(String n, boolean ok, Object got) {
        System.out.println("TOUR " + (ok ? "PASS " : "FAIL ") + n + " [" + got + "]");
    }

    private static void shot(String n) {
        step(24, p -> System.out.println("SHOT " + n));
    }

    private static <T extends Mob> T spawn(Player p, Class<T> c, double ahead, boolean ai) {
        Location l = p.getLocation().add(Fx.flat(p.getLocation().getDirection()).multiply(ahead));
        l.setPitch(0);
        l.setYaw(p.getYaw() + 180);
        return p.getWorld().spawn(l, c, m -> {
            m.setAI(ai);
            m.setPersistent(true);
        });
    }

    private static void clean(Player p) {
        for (Entity e : p.getWorld().getEntities()) if (e instanceof Mob || e instanceof Item) e.remove();
    }

    private static void hurt(LivingEntity v, double d, LivingEntity by) {
        v.setNoDamageTicks(0);
        v.damage(d, by);
    }

    /** Moves the player in front of the boss, looking at him. */
    private static void face(Player p) {
        Location l = boss.h.getLocation().add(0, 0, -9);
        l.setYaw(0);
        l.setPitch(-10);
        p.teleport(l);
        Location b = boss.h.getLocation();
        b.setYaw(180);
        boss.h.setRotation(180, 0);
        boss.h.setBodyYaw(180);
    }

    private static void script() {
        step(20, p -> {
            p.getWorld().setTime(6000);
            p.setGameMode(GameMode.SURVIVAL);
            Location l = p.getLocation();
            l.setYaw(0);
            l.setPitch(0);
            p.teleport(l);
            Blocks.place(l.getBlock().getRelative(3, 0, 5), "implant_table");
            Blocks.place(l.getBlock().getRelative(-3, 0, 5), "infection_heart");
            check("custom block known", "implant_table".equals(Blocks.at(l.getBlock().getRelative(3, 0, 5))), Blocks.at(l.getBlock().getRelative(3, 0, 5)));
            for (String id : Items.IDS) p.getInventory().addItem(Items.byId(id));
        });
        shot("01_items_blocks");
        step(10, p -> {
            p.getInventory().clear();
            check("implant", Form.implant(p) && Form.active(p), Fx.max(p));
            check("health 40", Fx.max(p) == 40, Fx.max(p));
            check("sculk skin worn", Items.id(p.getInventory().getItem(EquipmentSlot.CHEST)).equals("skin"), p.getInventory().getItem(EquipmentSlot.CHEST));
        });
        shot("02_form_first_person");
        step(5, p -> { });
        step(70, p -> System.out.println("KEY F5"));
        shot("03_form_back");
        step(40, p -> System.out.println("KEY F5"));
        shot("04_form_front");
        step(5, p -> Form.get(p).exposed = 200);
        shot("04b_core_open");
        step(5, p -> Form.get(p).exposed = 0);
        step(40, p -> System.out.println("KEY F5"));
        step(5, p -> {
            Location l = p.getLocation().add(4, 0, 0);
            check("teleport with a rig", p.teleport(l) && p.getLocation().distance(l) < 0.5, p.getLocation());
        });
        step(5, p -> {
            before = p.getHealth();
            p.setNoDamageTicks(0);
            p.damage(4, DamageSource.builder(DamageType.CACTUS).build());
            before -= p.getHealth();
            for (int i = 0; i < 6; i++) {
                p.setNoDamageTicks(0);
                p.damage(1, DamageSource.builder(DamageType.CACTUS).build());
            }
            p.setNoDamageTicks(0);
            double h = p.getHealth();
            p.damage(4, DamageSource.builder(DamageType.CACTUS).build());
            check("adaptation", h - p.getHealth() < before - 0.5, before + " -> " + (h - p.getHealth()));
            before = p.getHealth();
        });
        step(60, p -> { });
        step(5, p -> check("regeneration", p.getHealth() > before, p.getHealth()));
        step(70, p -> System.out.println("KEY f"));
        step(20, p -> check("F opens ability mode", Form.get(p).mode >= 0, Form.get(p).mode));
        shot("05_ability_mode");
        step(10, p -> mob = spawn(p, Husk.class, 8, false));
        step(40, p -> System.out.println("KEY 1"));
        step(5, p -> check("key 1 lashes", mob.getHealth() < 20, mob.getHealth()));
        step(2, p -> { mob.setHealth(20); Form.get(p).ready[0] = 0; System.out.println("SHOT 06_lash"); });
        step(5, p -> { });
        step(5, p -> Abilities.use(p, Abilities.TENTACLE));
        step(30, p -> {
            before = Form.souls(p);
            hurt(mob, 500, p);
            check("kill gives souls", Form.souls(p) > before, Form.souls(p));
            Form.addSouls(p, 90);
        });
        step(5, p -> {
            mob = spawn(p, Husk.class, 10, false);
            Abilities.use(p, Abilities.SONIC);
            check("sonic boom", mob.isDead() || mob.getHealth() < 20, mob.getHealth());
            clean(p);
            for (int i = 0; i < 3; i++) { if (i == 1) spawn(p, Cow.class, 10, false); else spawn(p, Husk.class, 7 + i * 3, false); }
            Abilities.use(p, Abilities.ECHO);
        });
        step(20, p -> { });
        shot("07_echo");
        step(20, p -> { clean(p); Abilities.use(p, Abilities.WEAPON); });
        step(5, p -> check("soul blade in the real slot", Items.id(p.getInventory().getItem(Form.get(p).mode)).equals("soul_blade"), Form.get(p).mode));
        step(70, p -> System.out.println("KEY f"));
        step(5, p -> check("F closes it, blade in hand", Form.get(p).mode < 0 && Items.id(p.getInventory().getItemInMainHand()).equals("soul_blade"), p.getInventory().getHeldItemSlot()));
        shot("08_blade");
        for (int i = 0; i < 3; i++) step(24, p -> { Form.addSouls(p, 60); Abilities.use(p, Abilities.MASS); });
        step(5, p -> check("mass 3", Form.mass(p) == 3 && p.getAttribute(Attribute.SCALE).getValue() > 2, Fx.max(p)));
        step(5, p -> Form.setMass(p, 0));
        step(5, p -> {
            other = spawn(p, Pig.class, 4, true);
            Location l = p.getLocation();
            l.setPitch(20);
            p.teleport(l);
        });
        step(5, p -> {
            Abilities.use(p, Abilities.INFECT);
            check("pig infected", Infection.isAllyOf(other, p), "");
            mob = spawn(p, Husk.class, 8, false);
            hurt(mob, 1, p);
            before = mob.getHealth();
        });
        step(160, p -> { });
        step(5, p -> { check("ally fights", mob.isDead() || mob.getHealth() < before, before + " -> " + mob.getHealth()); clean(p); });
        step(5, p -> {
            Location l = p.getLocation().subtract(0, 1, 0);
            for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) l.getBlock().getRelative(x, 0, z).setType(Material.STONE);
            int n = Infection.corruptArea(p, l, 5);
            check("ground corrupts", n > 40, n);
        });
        step(5, p -> {
            p.getInventory().setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            mob = spawn(p, Husk.class, 3, false);
            hurt(p, 10000, mob);
            check("rises instead of dying, totem kept", !p.isDead() && Form.get(p).emerge > 0 && p.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING, p.getHealth());
            clean(p);
        });
        step(80, p -> { });
        step(5, p -> {
            p.getInventory().setItemInOffHand(null);
            Form.get(p).exposed = 0;
            mob = spawn(p, Villager.class, 5, true);
            other = spawn(p, IronGolem.class, 14, true);
            before = mob.getLocation().distance(p.getLocation());
        });
        step(50, p -> { });
        step(5, p -> {
            check("villager flees", mob.getLocation().distance(p.getLocation()) > before + 1.5, before + " -> " + mob.getLocation().distance(p.getLocation()));
            check("golem attacks", other.getTarget() == p, other.getTarget());
            clean(p);
            p.setHealth(Fx.max(p));
        });
        step(5, p -> {
            Form.addSouls(p, 90);
            for (int i = 0; i < 5; i++) mob = p.getWorld().spawn(p.getLocation().add(Math.cos(i * 1.26) * 6, 0, Math.sin(i * 1.26) * 6), Husk.class, m -> m.setAI(false));
            Abilities.use(p, Abilities.STORM);
        });
        step(60, p -> { });
        step(10, p -> { check("storm", mob.isDead() || mob.getHealth() < 20, mob.getHealth()); clean(p); });
        step(5, p -> {
            Form.get(p).exposed = 200;
            Form.get(p).adapt.clear();
            p.getInventory().setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            mob = spawn(p, Husk.class, 3, false);
            hurt(p, 5000, mob);
        });
        step(5, p -> { });
        step(20, p -> { check("broken Core kills, totem or not", p.isDead() && !Form.active(p), p.getHealth()); clean(p); p.spigot().respawn(); });
        step(5, p -> check("human again", !p.isDead() && Fx.max(p) == 20 && Items.id(p.getInventory().getChestplate()).isEmpty(), p.isDead() + " " + p.getInventory().getChestplate()));

        // ---- the boss
        step(30, p -> {
            clean(p);
            p.setInvulnerable(true);
            boss = Boss.spawn(p.getLocation().add(0, 0, 10));
            boss.h.setAI(false);
            face(p);
        });
        shot("20_boss_rise");
        step(20, p -> { });
        step(5, p -> check("boss climbs out", boss.emerging() == 0 && boss.h.getHealth() == 600, boss.emerging()));
        shot("21_boss_roar");
        step(30, p -> face(p));
        shot("22_boss_idle");
        step(8, p -> boss.force(Boss.SLAM));
        shot("23_boss_slam");
        step(24, p -> { face(p); boss.force(Boss.SONIC); });
        shot("24_boss_sonic");
        step(20, p -> { });
        step(20, p -> { face(p); boss.force(Boss.STORM); });
        shot("25_boss_storm");
        step(60, p -> { });
        step(5, p -> {
            boss.force(-1);
            hurt(boss.h, 10000, p);
            check("first life", boss.h.isValid() && boss.phase() == 1 && boss.h.getHealth() == 400, boss.phase() + " " + boss.h.getHealth());
            hurt(boss.h, 50, p);
            check("safe underground", boss.h.getHealth() == 400, boss.h.getHealth());
        });
        step(5, p -> { boss.force(-1); hurt(boss.h, 10000, p); check("second life", boss.phase() == 2 && boss.h.getHealth() == 200, boss.h.getHealth()); });
        step(5, p -> { });
        step(20, p -> { boss.force(-1); face(p); });
        step(16, p -> { hurt(boss.h, 10000, p); check("boss falls", boss.dying(), ""); });
        shot("26_boss_kneel");
        step(80, p -> { });
        step(5, p -> {
            boolean core = p.getInventory().containsAtLeast(Items.byId("warden_core"), 1) || p.getWorld().getEntitiesByClass(Item.class).stream().anyMatch(i -> Items.id(i.getItemStack()).equals("warden_core"));
            check("boss gone, Core dropped", !boss.h.isValid() && core, boss.h.isValid());
            clean(p);
            p.getInventory().clear();
            p.setInvulnerable(false);
            p.setHealth(20);
            boss = Boss.spawn(p.getLocation().add(0, 0, 14));
        });
        step(220, p -> { });
        step(5, p -> {
            check("boss fights on his own", p.isDead() || p.getHealth() < 20, p.getHealth());
            // The body he shows is turned by his body's heading, so that heading has to be towards his prey.
            double want = Math.toDegrees(Math.atan2(-(p.getX() - boss.h.getX()), p.getZ() - boss.h.getZ()));
            double off = Math.abs(((boss.h.getBodyYaw() - want) % 360 + 540) % 360 - 180);
            check("boss faces his prey", off < 70 || boss.h.getLocation().distance(p.getLocation()) < 1.5, off);
            boss.discard();
            clean(p);
            if (p.isDead()) p.spigot().respawn();
        });

        // ---- the hunters' shotgun
        step(40, p -> {
            p.setHealth(Fx.max(p));
            Location l = p.getLocation();
            l.setYaw(0);
            l.setPitch(0);
            p.teleport(l);
            mob = spawn(p, Husk.class, 3, false);
        });
        step(10, p -> {
            Shotgun.fire(p);
            check("shotgun hurts what stands in front", mob.getHealth() < Fx.max(mob) - 5, mob.getHealth());
            check("shotgun can be handed out", Items.id(Items.byId(Shotgun.ID)).equals(Shotgun.ID), "");
            clean(p);
        });

        // ---- the cat
        step(40, p -> {
            p.setInvulnerable(false);
            p.setHealth(Fx.max(p));
            boss = Boss.spawn(p.getLocation().add(0, 0, 12));
            boss.h.setAI(false);
            boss.force(-1);
            hurt(spawn(p, org.bukkit.entity.Cat.class, 2, false), 100, p);
            var adv = Bukkit.getAdvancement(Main.key("masochist"));
            check("the cat is avenged", adv != null && p.getAdvancementProgress(adv).isDone() && boss.h.getTarget() == p, (adv != null && p.getAdvancementProgress(adv).isDone()) + " target " + boss.h.getTarget());
        });
        shot("36_masochist");
        step(5, p -> { boss.discard(); clean(p); p.setInvulnerable(false); });

        // ---- hunts
        step(40, p -> {
            p.setHealth(Fx.max(p));
            home = p.getLocation();
            check("lobby opens", Hunt.open(null, 1), "");
            Hunt.join(p);
        });
        step(400, p -> { });
        step(5, p -> {
            check("hunter in the arena", p.getWorld().getName().equals(Arena.NAME) && Hunt.playing(p), p.getLocation());
            p.setInvulnerable(true);
            int lent = 0;
            for (ItemStack i : p.getInventory().getContents()) if (Hunt.isLent(i)) lent++;
            check("hunter is given gear", lent == 11, lent);
            check("a lone hunter hits harder", Hunt.boss() != null && Hunt.hunterDamage(p, Hunt.boss().h) == 2.25, Hunt.boss());
            check("nine bells stand", Arena.BELLS.size() == 9 && Arena.BELLS.stream().allMatch(b -> p.getWorld().getBlockAt(b[0], b[1], b[2]).getType() == Material.BELL), Arena.BELLS.size());
            // A boss left over from an interrupted hunt must not stay beside the real one.
            Boss.spawn(p.getLocation().add(6, 0, 0));
        });
        shot("30_arena_start");
        step(80, p -> { p.setGameMode(GameMode.SPECTATOR); p.teleport(new Location(p.getWorld(), 62, 109, 62, 135, 38)); });
        shot("31_arena_above");
        step(40, p -> p.teleport(new Location(p.getWorld(), 0.5, 50, 9.5, 0, 4)));
        shot("33_catacombs");
        step(40, p -> p.teleport(new Location(p.getWorld(), 0.5, 68, 68.5, 180, 0)));
        shot("35b_ramp");
        step(5, p -> {
            var l = p.getWorld().getEntitiesByClass(Husk.class).stream().filter(h -> Boss.of(h) != null).toList();
            check("one boss in the arena", l.size() == 1 && Boss.of(l.getFirst()) == Hunt.boss(), l);
            boss = Hunt.boss();
            boss.force(-1);
            boss.h.setAI(false);
            int[] b = Arena.BELLS.get(0);
            boss.h.teleport(new Location(p.getWorld(), b[0] + 4.5, b[1] - 1, b[2] + 0.5));
            p.teleport(new Location(p.getWorld(), b[0] - 5.5, b[1] + 2, b[2] - 5.5, -45, 12));
        });
        step(20, p -> {
            int[] b = Arena.BELLS.get(0);
            ((org.bukkit.block.Bell) p.getWorld().getBlockAt(b[0], b[1], b[2]).getState()).ring();
            check("the bell opens the Core", boss.exposed() > 150, boss.exposed());
        });
        shot("35c_bell");
        step(5, p -> {
            p.setGameMode(GameMode.SURVIVAL);
            boss.h.setAI(true);
            var l = p.getWorld().getEntitiesByClass(Husk.class).stream().filter(h -> Boss.of(h) != null).toList();
            check("boss waits there", l.size() == 1, l);
            check("lab stands there", p.getWorld().getEntitiesByClass(ItemDisplay.class).stream().anyMatch(d -> "implant_table".equals(Blocks.at(d.getLocation().getBlock()))), "");
            boss = Boss.of(l.getFirst());
            for (int i = 0; i < 3; i++) { boss.force(-1); hurt(boss.h, 100000, p); }
            check("arena boss falls", boss.dying(), boss.phase());
        });
        step(240, p -> { });
        step(5, p -> { check("home with the loot", p.getWorld() == home.getWorld() && p.getLocation().distance(home) < 1.5 && p.getInventory().containsAtLeast(Items.byId("warden_core"), 1), p.getLocation()); p.setInvulnerable(false); });
        step(5, p -> {
            int lent = 0;
            for (ItemStack i : p.getInventory().getContents()) if (Hunt.isLent(i)) lent++;
            check("lent gear is taken back", lent == 0, lent);
        });
        // One client only, so the hunters' side of a player hunt is played here by a hunter who joins and leaves at once.
        step(5, p -> { Hunt.open(null, 1); Hunt.join(p); });
        step(400, p -> { });
        step(20, p -> { p.setNoDamageTicks(0); p.setHealth(1); p.damage(1000); check("hunter does not really die", !p.isDead(), p.getHealth()); });
        step(20, p -> {
            check("first death costs a life, not the hunt", Hunt.playing(p) && p.getWorld().getName().equals(Arena.NAME), p.getLocation());
            p.setNoDamageTicks(0);
            p.setHealth(1);
            p.damage(1000);
        });
        step(5, p -> check("fallen hunter goes home", p.getWorld() == home.getWorld() && !p.isDead(), p.getLocation()));

        // ---- lab
        step(60, p -> {
            Location l = p.getLocation().add(30, 0, 0);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "execute in minecraft:overworld run place structure mrsculk:lab " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
        });
        step(60, p -> {
            var t = p.getWorld().getEntitiesByClass(ItemDisplay.class).stream().filter(d -> d.getScoreboardTags().contains(Blocks.TAG + "implant_table") && d.getY() > p.getY() + 5).findFirst();
            check("lab generates with its table", t.isPresent(), t);
            t.ifPresent(d -> { Location l = d.getLocation().add(0, -0.5, -4.5); l.setYaw(0); l.setPitch(5); p.teleport(l); });
            int cores = 0, books = 0;
            if (t.isPresent()) for (int x = -16; x <= 16; x++) for (int y = -4; y <= 8; y++) for (int z = -16; z <= 16; z++)
                if (t.get().getLocation().getBlock().getRelative(x, y, z).getState(false) instanceof org.bukkit.block.Chest c) {
                    c.getBlockInventory().getItem(0); // looking inside is what fills it
                    for (ItemStack i : c.getBlockInventory().getContents()) {
                        if (Items.id(i).equals("warden_core")) cores++;
                        if (i != null && i.getType() == Material.WRITTEN_BOOK && ((org.bukkit.inventory.meta.BookMeta) i.getItemMeta()).getPageCount() == 2) books++;
                    }
                }
            check("lab chests hold a Core and four journals", cores == 1 && books == 4, cores + " " + books);
        });
        shot("40_lab");
        step(20, p -> System.out.println("TOUR END"));
        step(5, p -> Bukkit.shutdown());
    }

    private SelfTest() {}
}
