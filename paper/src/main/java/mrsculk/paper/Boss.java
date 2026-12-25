package mrsculk.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.CaveSpider;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** MrSculk_M the boss: an unseen husk does the walking, the rig on top of it is what everyone fights. */
final class Boss {
    private static final String TAG = "mrsculk_boss", MINION = "mrsculk_minion";
    static final int SLAM = 0, PULL = 1, SONIC = 2, SPIKE = 3, SUMMON = 4, LEAP = 5, STORM = 6;
    private static final Map<UUID, Boss> ALL = new HashMap<>();
    private static final Random RND = new Random();

    final Husk h;
    private Rig rig;
    private final BossBar bar = BossBar.bossBar(Main.mm("<aqua>MrSculk_M, порождение тишины</aqua>"), 1, BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_12);
    private final List<Player> watching = new ArrayList<>();
    private final Map<String, Double> adapt = new HashMap<>();
    private final int[] wait = {60, 80, 160, 120, 200, 140, 400};
    private final List<Spike> spikes = new ArrayList<>();
    private int phase, emerge, exposed, act = -1, actTick, quiet, age, dying = -1;
    private boolean roared;
    private Vector aim = new Vector(0, 0, 1);
    /** Whoever killed a cat in front of him, and for how long he remembers. */
    private java.util.UUID grudge;
    private int grudgeTicks;

    private record Spike(Location at, int due) {}

    private Boss(Husk h) {
        this.h = h;
        phase = h.getPersistentDataContainer().getOrDefault(Main.key("phase"), PersistentDataType.INTEGER, -1);
        roared = phase >= 0;
        phase = Math.max(0, phase);
        if (!roared) emerge = Form.EMERGE;
        ALL.put(h.getUniqueId(), this);
    }

    static Boss of(Entity e) {
        return ALL.get(e.getUniqueId());
    }

    static Boss spawn(Location at) {
        at = at.clone();
        at.setPitch(0);
        Husk h = at.getWorld().spawn(at, Husk.class, x -> {
            x.setAdult();
            x.addScoreboardTag(TAG);
            x.getEquipment().clear();
            x.setCanPickupItems(false);
            x.setInvisible(true);
            x.setSilent(true);
            x.setRemoveWhenFarAway(false);
            x.setPersistent(true);
            x.setCollidable(false);
            Fx.base(x, Attribute.MAX_HEALTH, 600);
            Fx.base(x, Attribute.ATTACK_DAMAGE, 14);
            Fx.base(x, Attribute.ATTACK_KNOCKBACK, 1.5);
            Fx.base(x, Attribute.ARMOR, 8);
            Fx.base(x, Attribute.FOLLOW_RANGE, 72);
            Fx.base(x, Attribute.KNOCKBACK_RESISTANCE, 1);
            Fx.base(x, Attribute.STEP_HEIGHT, 2.1);
            Fx.base(x, Attribute.MOVEMENT_SPEED, 0.3);
            Fx.base(x, Attribute.FALL_DAMAGE_MULTIPLIER, 0);
            Fx.base(x, Attribute.SPAWN_REINFORCEMENTS, 0);
            Fx.base(x, Attribute.SCALE, 2.6);
            x.setHealth(600);
        });
        Boss b = new Boss(h);
        Fx.sound(at, Sound.ENTITY_WARDEN_EMERGE, 5, 0.7f);
        return b;
    }

    static void tickAll() {
        if (Bukkit.getCurrentTick() % 40 == 0)
            for (World w : Bukkit.getWorlds())
                for (Husk h : w.getEntitiesByClass(Husk.class)) if (h.getScoreboardTags().contains(TAG) && of(h) == null) new Boss(h);
        // The arena holds one boss, the hunt's own. A leftover from an interrupted hunt goes as soon as it wakes.
        for (Boss b : List.copyOf(ALL.values()))
            if (b.h.isValid() && b.h.getWorld().getName().equals(Arena.NAME) && !Hunt.owns(b.h)) b.discard();
        for (Boss b : List.copyOf(ALL.values())) {
            if (b.h.isValid()) b.tick();
            else b.gone();
        }
    }

    static void shutdown() {
        for (Boss b : List.copyOf(ALL.values())) b.gone();
    }

    private void gone() {
        ALL.remove(h.getUniqueId());
        if (rig != null) rig.remove();
        List.copyOf(watching).forEach(p -> p.hideBossBar(bar));
        watching.clear();
    }

    void discard() {
        gone();
        h.remove();
    }

    // ---- brain

    private void tick() {
        age++;
        if (rig == null || rig.broken()) {
            if (rig != null) rig.remove();
            rig = new Rig(h, true);
        }
        rig.open = exposed > 0 || dying >= 0;
        rig.sunk = emerge / (float) Form.EMERGE;
        rig.tick();
        if (age % 10 == 1) watch();
        if (dying >= 0) {
            fall();
            return;
        }
        bar.progress((float) Math.clamp(h.getHealth() / Fx.max(h), 0, 1));
        bar.color(exposed > 0 ? BossBar.Color.RED : BossBar.Color.BLUE);
        if (emerge > 0) {
            emerge--;
            still();
            Fx.puff(h.getLocation(), Particle.SCULK_CHARGE_POP, 14, 1.2, 0.05);
            if (emerge == 0) {
                h.setAware(true);
                if (!roared) roar();
            }
            return;
        }
        if (age % 10 == 0) Infection.scare(h);
        if (exposed > 0 && --exposed % 20 == 0) noise(Sound.ENTITY_WARDEN_HEARTBEAT, 3, 1.4f);
        if (age % 90 == 0) noise(Sound.ENTITY_WARDEN_AMBIENT, 3, 0.7f);
        spikes();
        for (int i = 0; i < wait.length; i++) if (wait[i] > 0) wait[i]--;
        if (grudgeTicks > 0 && --grudgeTicks % 10 == 0 && Bukkit.getPlayer(grudge) instanceof Player g && Fx.playable(g)
            && g.getWorld() == h.getWorld() && g.getLocation().distance(h.getLocation()) < 72 && h.getTarget() != g) h.setTarget(g);
        LivingEntity t = h.getTarget();
        quiet = t == null ? quiet + 1 : 0;
        if (quiet > 400 && age % 20 == 0) h.heal(10);
        if (phase > 0 && age % 160 == 0) for (Player p : players(40)) p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 100, 0));
        if (act >= 0) {
            actTick++;
            if (act != LEAP) still();
            if (t != null) h.lookAt(t, 40, 40);
            perform(t);
        } else if (t != null && !t.isDead() && age % 8 == 0 && t.getWorld() == h.getWorld()) {
            choose(t);
        }
    }

    private void still() {
        h.getPathfinder().stopPathfinding();
        h.setVelocity(new Vector(0, Math.min(0, h.getVelocity().getY()), 0));
    }

    private void watch() {
        List<Player> now = new ArrayList<>(h.getLocation().getNearbyPlayers(64));
        for (Player p : List.copyOf(watching)) if (!now.contains(p)) {
            p.hideBossBar(bar);
            watching.remove(p);
        }
        for (Player p : now) if (!watching.contains(p)) {
            p.showBossBar(bar);
            watching.add(p);
        }
    }

    private List<Player> players(double r) {
        return h.getLocation().getNearbyPlayers(r, Fx::playable).stream().toList();
    }

    private boolean foe(LivingEntity e) {
        return e != h && !e.getScoreboardTags().contains(MINION);
    }

    private void choose(LivingEntity t) {
        double d = t.getLocation().distance(h.getLocation());
        boolean sees = h.hasLineOfSight(t);
        if (phase == 2 && wait[STORM] == 0 && d < 14) begin(STORM, Rig.STORM, 460);
        else if (phase > 0 && wait[SUMMON] == 0) summon();
        else if (d > 13 && wait[LEAP] == 0 && h.isOnGround()) leap(t);
        else if (wait[SONIC] == 0 && d > 5 && d < 34 && sees) {
            begin(SONIC, Rig.SONIC, phase == 2 ? 110 : 180);
            noise(Sound.ENTITY_WARDEN_SONIC_CHARGE, 4, 1);
        } else if (wait[SLAM] == 0 && d < 8) begin(SLAM, Rig.SLAM, phase == 2 ? 50 : 90);
        else if (wait[PULL] == 0 && d < 26 && sees) pull();
        else if (phase > 0 && wait[SPIKE] == 0) {
            wait[SPIKE] = phase == 2 ? 70 : 120;
            for (Player p : players(34))
                for (int i = 0; i < 3 + phase; i++)
                    spikes.add(new Spike(ground(p.getLocation().add(RND.nextGaussian() * i * 1.5, 0, RND.nextGaussian() * i * 1.5)), age + 24 + i * 7));
        }
    }

    private void begin(int what, int anim, int cooldown) {
        act = what;
        actTick = 0;
        wait[what] = cooldown;
        if (rig != null) rig.anim(anim);
    }

    private void finish(int open) {
        act = -1;
        if (open <= 0) return;
        exposed = Math.max(exposed, open);
        noise(Sound.ENTITY_WARDEN_TENDRIL_CLICKS, 3, 0.6f);
    }

    private void perform(LivingEntity t) {
        switch (act) {
            case SLAM -> {
                if (actTick == 1) Fx.ring(h.getLocation(), 8);
                if (actTick == 12) shockwave(8.5, 16);
                if (actTick >= 20) finish(0);
            }
            case SONIC -> {
                Location from = h.getLocation().add(0, h.getHeight() * 0.7, 0);
                // He stops tracking a moment before firing: that is the window to sidestep.
                if (actTick <= 28 && t != null) aim = t.getBoundingBox().getCenter().subtract(from.toVector()).normalize();
                if (actTick == 34) {
                    Abilities.boom(h, from, aim, 37, 18 + 3 * phase, this::foe);
                    noise(Sound.ENTITY_WARDEN_SONIC_BOOM, 5, 0.9f);
                }
                if (actTick >= 44) finish(phase == 0 ? 60 : 80);
            }
            case STORM -> {
                if (actTick % 8 == 0) {
                    List<Vector> ends = new ArrayList<>();
                    for (LivingEntity e : Fx.near(h, 14, this::foe)) {
                        if (ends.size() == 8) break;
                        ends.add(e.getBoundingBox().getCenter());
                        Fx.hit(e, 7, h);
                        Vector in = Fx.flat(h.getLocation().toVector().subtract(e.getLocation().toVector())).multiply(0.35);
                        Fx.push(e, in.getX(), 0, in.getZ());
                    }
                    while (ends.size() < 4) ends.add(ground(h.getLocation().add(RND.nextGaussian() * 9, 0, RND.nextGaussian() * 9)).toVector());
                    Abilities.lash(rig, h, ends);
                    noise(Sound.ENTITY_WARDEN_ATTACK_IMPACT, 2, 1.3f);
                }
                if (actTick >= 80) finish(130);
            }
            case LEAP -> {
                if (actTick > 6 && h.isOnGround() || actTick > 60) {
                    rig.anim(Rig.LAND);
                    shockwave(7, 14);
                    finish(0);
                }
            }
            default -> finish(0);
        }
    }

    // ---- attacks

    /** A bell's resonance: the Core lies open and he needs a moment before his next move. */
    void resonate(int ticks) {
        if (emerge > 0 || dying >= 0) return;
        exposed = Math.max(exposed, ticks);
        for (int i = 0; i < wait.length; i++) wait[i] = Math.max(wait[i], 50);
        noise(Sound.ENTITY_WARDEN_HURT, 4, 0.6f);
    }

    int exposed() {
        return exposed;
    }

    boolean resents(Player p) {
        return grudgeTicks > 0 && p.getUniqueId().equals(grudge);
    }

    /** Drops everything and goes for one player. */
    void provoke(Player who) {
        grudge = who.getUniqueId();
        grudgeTicks = 900;
        h.setTarget(who);
        wait[LEAP] = wait[SLAM] = wait[PULL] = 0;
        wait[SONIC] = Math.min(wait[SONIC], 30);
        noise(Sound.ENTITY_WARDEN_ANGRY, 5, 0.8f);
    }

    /** He had one soft spot. Killing a cat within his sight makes it personal, and earns the advancement. */
    static void catKilled(LivingEntity cat, Player killer) {
        boolean seen = false;
        for (Boss b : List.copyOf(ALL.values()))
            if (b.h.isValid() && b.dying < 0 && b.h.getWorld() == cat.getWorld() && b.h.getLocation().distance(cat.getLocation()) < 32) {
                b.provoke(killer);
                seen = true;
            }
        for (Player m : cat.getWorld().getPlayers())
            if (m != killer && Form.active(m) && m.getLocation().distance(cat.getLocation()) < 32) {
                seen = true;
                killer.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 600, 0));
                Form.say(m, "<dark_red>" + killer.getName() + " убил кошку у тебя на глазах. Теперь его видно сквозь стены.</dark_red>");
            }
        if (!seen) return;
        killer.sendMessage(Main.mm("<dark_red>«Кошку?.. Зря.»</dark_red>"));
        var adv = Bukkit.getAdvancement(Main.key("masochist"));
        if (adv != null) killer.getAdvancementProgress(adv).awardCriteria("cat");
    }

    private void roar() {
        roared = true;
        save();
        rig.anim(Rig.ROAR);
        noise(Sound.ENTITY_WARDEN_ROAR, 5, 0.7f);
        Fx.shriek(Fx.mid(h), 4);
        for (Player p : players(16)) {
            Vector away = Fx.flat(p.getLocation().toVector().subtract(h.getLocation().toVector()));
            Fx.push(p, away.getX() * 1.4, 0.5, away.getZ() * 1.4);
        }
        for (int i = 0; i < wait.length; i++) wait[i] = Math.max(wait[i], 45);
    }

    private void leap(LivingEntity t) {
        Vector to = t.getLocation().toVector().subtract(h.getLocation().toVector());
        begin(LEAP, Rig.LEAP, 150);
        h.setVelocity(new Vector(to.getX() * 0.085, 0.95 + Math.clamp(to.getY() * 0.06, -0.2, 0.6), to.getZ() * 0.085));
        noise(Sound.ENTITY_WARDEN_AGITATED, 3, 0.7f);
    }

    private void pull() {
        wait[PULL] = phase == 2 ? 45 : 80;
        List<Vector> ends = new ArrayList<>();
        for (LivingEntity e : Fx.near(h, 26, e -> foe(e) && h.hasLineOfSight(e))) {
            if (ends.size() == 4) break;
            ends.add(e.getBoundingBox().getCenter());
            Fx.hit(e, 8, h);
            Vector pull = h.getLocation().toVector().subtract(e.getLocation().toVector());
            double d = Math.max(1, pull.length());
            e.setVelocity(pull.multiply(Math.min(2, d * 0.14) / d).add(new Vector(0, 0.35, 0)));
        }
        if (ends.isEmpty()) return;
        Abilities.lash(rig, h, ends);
        noise(Sound.ENTITY_WARDEN_ATTACK_IMPACT, 3, 0.9f);
    }

    private void shockwave(double r, double damage) {
        noise(Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 3, 0.6f);
        for (double q = 1; q <= r; q += 1.2) Fx.ring(h.getLocation(), q);
        h.getWorld().spawnParticle(Particle.EXPLOSION, h.getLocation().add(0, 0.3, 0), 6, r / 3, 0.1, r / 3, 0);
        for (LivingEntity e : Fx.near(h, r, this::foe)) {
            if (Math.abs(e.getY() - h.getY()) > 3) continue; // jumping onto something high dodges it
            Fx.hit(e, damage, h);
            Vector away = Fx.flat(e.getLocation().toVector().subtract(h.getLocation().toVector()));
            Fx.push(e, away.getX() * 0.9, 0.75, away.getZ() * 0.9);
        }
        Infection.corruptArea(h, h.getLocation().subtract(0, 1, 0), 4);
    }

    private void summon() {
        wait[SUMMON] = 420;
        int have = h.getLocation().getNearbyEntitiesByType(Mob.class, 48, m -> m.getScoreboardTags().contains(MINION)).size();
        for (int i = have; i < Math.min(8, have + 2 + phase); i++) {
            Location at = ground(h.getLocation().add(RND.nextGaussian() * 5, 0, RND.nextGaussian() * 5));
            Class<? extends Mob> kind = i % 3 == 2 ? CaveSpider.class : Husk.class;
            Mob m = at.getWorld().spawn(at, kind, x -> {
                x.addScoreboardTag(MINION);
                x.customName(Main.mm("<dark_aqua>Заражённый</dark_aqua>"));
                x.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 2400, 0));
            });
            m.setTarget(h.getTarget());
            Fx.puff(at, Particle.SCULK_SOUL, 20, 0.5, 0.05);
        }
        rig.anim(Rig.ROAR);
        noise(Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, 4, 0.6f);
    }

    private void spikes() {
        spikes.removeIf(s -> {
            int left = s.due - age;
            if (left > 0) {
                if (left % 4 == 0) Fx.ring(s.at, 1.7);
                return false;
            }
            for (int y = 0; y < 5; y++) Fx.puff(s.at.clone().add(0, y * 0.6, 0), Particle.SCULK_CHARGE_POP, 10, 0.5 - y * 0.08, 0.04);
            Fx.sound(s.at, Sound.BLOCK_SCULK_SHRIEKER_BREAK, 2, 0.6f);
            for (LivingEntity e : s.at.getNearbyLivingEntities(1.7, 3, e -> foe(e) && Fx.playable(e))) {
                Fx.hit(e, 12, h);
                Fx.push(e, 0, 0.8, 0);
            }
            return true;
        });
    }

    private static Location ground(Location l) {
        Block b = l.getBlock().getRelative(0, 4, 0);
        for (int i = 0; i < 12; i++, b = b.getRelative(0, -1, 0))
            if (b.isPassable() && b.getRelative(0, -1, 0).isSolid()) {
                l = l.clone();
                l.setY(b.getY());
                return l;
            }
        return l;
    }

    private void noise(Sound s, float volume, float pitch) {
        Fx.sound(h.getLocation(), s, volume, pitch);
    }

    // ---- being hurt

    void swipe() {
        if (act < 0 && rig != null) rig.anim(Rig.SWIPE);
    }

    void before(EntityDamageEvent e, LivingEntity by) {
        if (emerge > 0 || dying >= 0 || by != null && (by == h || by.getScoreboardTags().contains(MINION))) {
            e.setCancelled(true);
            return;
        }
        String key = e.getCause().name();
        double known = adapt.getOrDefault(key, 0.0);
        adapt.put(key, Math.min(Hunt.owns(h) ? Main.cfg().getDouble("hunt-max-adaptation") : 0.6, known + 0.02));
        e.setDamage(exposed > 0 ? e.getDamage() * 1.75 : e.getDamage() * (1 - known));
    }

    void landing(EntityDamageEvent e, boolean unstoppable) {
        if (unstoppable) return;
        rig.flash();
        noise(Sound.ENTITY_WARDEN_HURT, 2, 0.8f);
        double left = h.getHealth() - e.getFinalDamage();
        if (phase < 2 && left <= floor()) {
            e.setCancelled(true);
            shift();
        } else if (left <= 0) {
            e.setCancelled(true);
            die();
        }
    }

    private double floor() {
        return Fx.max(h) * (2 - phase) / 3;
    }

    private void save() {
        h.getPersistentDataContainer().set(Main.key("phase"), PersistentDataType.INTEGER, phase);
    }

    /** One life spent: sinks, and climbs out next to whoever he hunts. */
    private void shift() {
        h.setHealth(floor());
        phase++;
        save();
        adapt.clear();
        spikes.clear();
        act = -1;
        emerge = Form.EMERGE;
        exposed = 220;
        roared = false;
        h.setAware(false);
        Fx.puff(Fx.mid(h), Particle.SCULK_SOUL, 120, 1.5, 0.05);
        noise(Sound.ENTITY_WARDEN_DIG, 4, 0.8f);
        Fx.base(h, Attribute.MOVEMENT_SPEED, 0.3 + 0.045 * phase);
        for (Player p : watching) p.sendMessage(Main.mm(phase == 1 ? "<dark_aqua>«Ты режешь меня. Я учусь.»</dark_aqua>" : "<dark_red>«Тишина. Для всех.»</dark_red>"));
        LivingEntity t = h.getTarget();
        Main.later(1, () -> {
            if (!h.isValid()) return;
            if (t != null && t.getWorld() == h.getWorld()) {
                Location to = ground(t.getLocation().add(RND.nextGaussian() * 4, 0, RND.nextGaussian() * 4));
                if (room(to)) {
                    rig.remove();
                    h.teleport(to);
                }
            }
            Infection.corruptArea(h, h.getLocation().subtract(0, 1, 0), 5);
            noise(Sound.ENTITY_WARDEN_EMERGE, 4, 0.8f);
        });
    }

    private static boolean room(Location l) {
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++)
                for (int y = 0; y < 5; y++) if (l.getBlock().getRelative(x, y, z).isSolid()) return false;
        return true;
    }

    private void die() {
        dying = 0;
        act = -1;
        h.setAware(false);
        h.setHealth(1);
        bar.progress(0);
        rig.anim(Rig.DEATH);
        noise(Sound.ENTITY_WARDEN_DEATH, 5, 0.6f);
        reward();
    }

    private void reward() {
        for (Mob m : h.getLocation().getNearbyEntitiesByType(Mob.class, 64, m -> m.getScoreboardTags().contains(MINION))) m.setHealth(0);
        Location l = h.getLocation().add(0, 1, 0);
        for (ItemStack s : List.of(Items.byId("warden_core"), new ItemStack(Material.ECHO_SHARD, 8 + RND.nextInt(9)), new ItemStack(Material.NETHERITE_INGOT, 1 + RND.nextInt(3)),
            new ItemStack(Material.DIAMOND, 6 + RND.nextInt(9)), RND.nextInt(3) == 0 ? new ItemStack(Material.ENCHANTED_GOLDEN_APPLE) : Items.byId("infection_heart")))
            l.getWorld().dropItemNaturally(l, s);
        l.getWorld().spawn(l, ExperienceOrb.class, o -> o.setExperience(500));
        Hunt.bossDied(this);
    }

    private void fall() {
        dying++;
        still();
        if (dying % 3 == 0) Fx.puff(Fx.mid(h), Particle.SCULK_SOUL, 10 + dying / 2, 1.2, 0.08);
        if (dying % 12 == 0) noise(Sound.ENTITY_WARDEN_HEARTBEAT, 4, 1.5f - dying / 80f);
        if (dying < 80) return;
        Fx.puff(Fx.mid(h), Particle.SONIC_BOOM, 8, 1, 0);
        noise(Sound.ENTITY_WARDEN_SONIC_BOOM, 5, 0.5f);
        discard();
    }

    /** Only /kill and the void get here; ordinary deaths go through die(). */
    void died(EntityDeathEvent e) {
        e.getDrops().clear();
        e.setDroppedExp(0);
        if (dying < 0) reward();
        Main.later(1, this::gone);
    }

    // ---- for the self-test

    int phase() {
        return phase;
    }

    int emerging() {
        return emerge;
    }

    boolean dying() {
        return dying >= 0;
    }

    Rig rig() {
        return rig;
    }

    void force(int what) {
        emerge = 0;
        roared = true;
        Arrays.fill(wait, 9999);
        if (what == SLAM) begin(SLAM, Rig.SLAM, 9999);
        if (what == SONIC) begin(SONIC, Rig.SONIC, 9999);
        if (what == STORM) begin(STORM, Rig.STORM, 9999);
    }
}
