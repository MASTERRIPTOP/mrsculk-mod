package mrsculk.paper;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** A player's sculk form: saved numbers, body, Core, and how it dies. */
final class Form {
    static final int MAX_MASS = 3, EMERGE = 60;
    private static final double[] SCALE = {0, 0.35, 0.75, 1.2};
    private static final EquipmentSlot[] SKIN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static final Map<UUID, Form> LIVE = new HashMap<>();
    private static final Random RND = new Random();

    final Player p;
    Rig rig;
    final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
    final long[] ready = new long[Abilities.NAMES.length];
    final Map<String, Double> adapt = new HashMap<>();
    int emerge, exposed, storm, sinceHurt = 9999, age;
    /** Slot to go back to when ability mode ends, or -1 when it is off. */
    int mode = -1;

    private Form(Player p) {
        this.p = p;
    }

    static Form get(Player p) {
        return LIVE.get(p.getUniqueId());
    }

    static boolean active(Object e) {
        return e instanceof Player p && LIVE.containsKey(p.getUniqueId());
    }

    private static PersistentDataContainer pdc(Player p) {
        return p.getPersistentDataContainer();
    }

    static int num(Player p, String k, int def) {
        return pdc(p).getOrDefault(Main.key(k), PersistentDataType.INTEGER, def);
    }

    static void put(Player p, String k, double v) {
        pdc(p).set(Main.key(k), PersistentDataType.INTEGER, (int) Math.round(v));
    }

    static int souls(Player p) {
        return num(p, "souls", 0);
    }

    static int mass(Player p) {
        return num(p, "mass", 0);
    }

    static int coreMax() {
        return Main.cfg().getInt("core-health");
    }

    static double core(Player p) {
        return Math.min(coreMax(), pdc(p).getOrDefault(Main.key("core"), PersistentDataType.DOUBLE, (double) coreMax()));
    }

    static void core(Player p, double v) {
        pdc(p).set(Main.key("core"), PersistentDataType.DOUBLE, Math.clamp(v, 0, coreMax()));
    }

    static void addSouls(Player p, int n) {
        put(p, "souls", Math.clamp(souls(p) + n, 0, Main.cfg().getInt("max-souls")));
    }

    static boolean spend(Player p, int cost) {
        if (p.getGameMode() == GameMode.CREATIVE) return true;
        if (souls(p) < cost) {
            say(p, "<red>Не хватает душ, нужно " + cost + "</red>");
            return false;
        }
        addSouls(p, -cost);
        return true;
    }

    static void say(Player p, String s) {
        p.sendMessage(Main.mm(s));
    }

    // ---- becoming and ceasing to be

    static boolean implant(Player p) {
        if (active(p)) {
            if (core(p) >= coreMax()) {
                say(p, "<dark_aqua>Ядро и так цело</dark_aqua>");
                return false;
            }
            core(p, coreMax());
            say(p, "<dark_aqua>Ядро снова цело</dark_aqua>");
            return true;
        }
        var allowed = Main.cfg().getStringList("allowed-players");
        if (!allowed.isEmpty() && allowed.stream().noneMatch(p.getName()::equalsIgnoreCase)) {
            say(p, "<red>Ядро отвергает твоё тело</red>");
            return false;
        }
        become(p);
        p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 120, 0));
        return true;
    }

    static void become(Player p) {
        put(p, "on", 1);
        put(p, "mass", 0);
        core(p, coreMax());
        if (souls(p) < 10) put(p, "souls", 10);
        load(p);
        p.setHealth(Fx.max(p));
        Fx.puff(Fx.mid(p), Particle.SCULK_SOUL, 60, 0.6, 0.06);
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_ROAR, 2, 0.8f);
        say(p, "<dark_aqua>Сердце остановилось. Вместо него бьётся Ядро. Ты больше не человек.</dark_aqua>");
        say(p, "<gray>Нажми <aqua>F</aqua>, чтобы открыть способности, и цифры <aqua>1-7</aqua>. Shift+F меняет руки как обычно.</gray>");
    }

    /** Starts the live side for a player whose saved data says the form is on. */
    static void load(Player p) {
        if (num(p, "on", 0) == 0 || active(p)) return;
        Form f = new Form(p);
        LIVE.put(p.getUniqueId(), f);
        f.body();
        p.showBossBar(f.bar);
    }

    static void leave(Player p) {
        put(p, "on", 0);
        put(p, "mass", 0);
        unload(p);
    }

    static void unload(Player p) {
        Form f = LIVE.remove(p.getUniqueId());
        if (f == null) return;
        if (f.rig != null) f.rig.remove();
        f.mode(false);
        p.hideBossBar(f.bar);
        for (Attribute a : MODS) {
            var i = p.getAttribute(a);
            if (i != null) i.removeModifier(Main.key("form"));
        }
        for (EquipmentSlot s : SKIN) if (Items.id(p.getInventory().getItem(s)).equals("skin")) p.getInventory().setItem(s, null);
        p.removePotionEffect(PotionEffectType.NIGHT_VISION);
        if (p.getHealth() > Fx.max(p)) p.setHealth(Fx.max(p));
        Abilities.endEcho(p);
    }

    static void shutdown() {
        for (Form f : java.util.List.copyOf(LIVE.values())) unload(f.p);
    }

    private static final Attribute[] MODS = {Attribute.MAX_HEALTH, Attribute.ATTACK_DAMAGE, Attribute.SCALE, Attribute.STEP_HEIGHT,
        Attribute.ENTITY_INTERACTION_RANGE, Attribute.BLOCK_INTERACTION_RANGE, Attribute.KNOCKBACK_RESISTANCE, Attribute.MOVEMENT_SPEED,
        Attribute.JUMP_STRENGTH, Attribute.FALL_DAMAGE_MULTIPLIER};

    private void body() {
        int m = mass(p);
        double[] v = {20 + 10 * m, 3 + 2 * m, SCALE[m], 0.5 + 0.4 * m, 0.5 + m, m, 0.3 + 0.2 * m, 0.2, 0.1 + 0.12 * m, -0.8};
        for (int i = 0; i < MODS.length; i++) {
            var a = p.getAttribute(MODS[i]);
            if (a == null) continue;
            var old = a.getModifier(Main.key("form"));
            if (old != null && old.getAmount() == v[i]) continue;
            a.removeModifier(Main.key("form"));
            a.addTransientModifier(new AttributeModifier(Main.key("form"), v[i], i < 7 ? AttributeModifier.Operation.ADD_NUMBER : AttributeModifier.Operation.ADD_SCALAR));
        }
        // Sculk grows only where the player wears nothing of their own.
        for (EquipmentSlot s : SKIN) {
            ItemStack has = p.getInventory().getItem(s);
            if (has == null || has.isEmpty()) p.getInventory().setItem(s, Items.skin(s));
        }
    }

    static void setMass(Player p, int m) {
        put(p, "mass", Math.clamp(m, 0, MAX_MASS));
        get(p).body();
        if (p.getHealth() > Fx.max(p)) p.setHealth(Fx.max(p));
    }

    void mode(boolean on) {
        if (on == mode >= 0) return;
        if (on) {
            int was = p.getInventory().getHeldItemSlot();
            p.getInventory().setHeldItemSlot(8);
            mode = was;
        } else {
            int back = mode;
            mode = -1;
            p.getInventory().setHeldItemSlot(back);
            p.sendActionBar(Component.empty());
        }
    }

    // ---- every tick

    static void tickAll() {
        for (Form f : java.util.List.copyOf(LIVE.values())) if (f.p.isOnline() && !f.p.isDead()) f.tick();
    }

    private void tick() {
        age++;
        sinceHurt++;
        if (rig == null || rig.broken()) {
            if (rig != null) rig.remove();
            rig = p.getGameMode() == GameMode.SPECTATOR ? null : new Rig(p, false);
        }
        if (rig != null) {
            rig.open = exposed > 0;
            rig.tick();
        }
        if (emerge > 0) {
            emerge--;
            if (age % 2 == 0) Fx.puff(p.getLocation(), Particle.SCULK_CHARGE_POP, 10, 0.5, 0.05);
        }
        if (exposed > 0 && --exposed % 20 == 0) Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 2, 1.3f);
        if (storm > 0) Abilities.tickStorm(this, --storm);
        Abilities.tickEcho(p);
        if (age % 10 == 0) {
            Infection.scare(p);
            hud();
        }
        if (age % 20 == 0) second();
    }

    private void hud() {
        bar.progress((float) Math.clamp(core(p) / coreMax(), 0, 1));
        bar.color(exposed > 0 ? BossBar.Color.RED : BossBar.Color.BLUE);
        bar.name(Main.mm((exposed > 0 ? "<red>ЯДРО ОТКРЫТО " + (exposed + 19) / 20 + "</red>" : "<aqua>Ядро</aqua>")
            + "   <white>Души: " + souls(p) + "   Масса: " + mass(p) + "</white>" + (mode < 0 ? "   <gray>F: способности</gray>" : "")));
        if (mode < 0) return;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Abilities.NAMES.length; i++) {
            long left = ready[i] - Bukkit.getCurrentTick();
            s.append(left > 0 ? "<dark_gray>" : "<aqua>").append(i + 1).append(left > 0 ? "</dark_gray><dark_gray> " : "</aqua><white> ")
                .append(Abilities.NAMES[i]).append(left > 20 ? " " + left / 20 : "").append(left > 0 ? "</dark_gray>  " : "</white>  ");
        }
        p.sendActionBar(Main.mm(s.toString().trim()));
    }

    private void second() {
        body();
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 600, 0, true, false, false));
        p.removePotionEffect(PotionEffectType.DARKNESS);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        double max = Fx.max(p);
        // Hunted, the body mends slower and not at all in the thick of a fight.
        boolean hunted = Hunt.isMonster(p);
        if (p.getHealth() < max && (!hunted || sinceHurt > 100)) {
            boolean onSculk = p.getLocation().subtract(0, 0.2, 0).getBlock().getType() == Material.SCULK;
            p.heal(exposed > 0 ? 0.5 : (onSculk ? 4 : 2) * (hunted ? 0.5 : 1));
            Fx.puff(Fx.mid(p), Particle.SCULK_CHARGE_POP, 4, 0.4, 0.01);
        }
        if (sinceHurt > 400) core(p, core(p) + 1);
        adapt.replaceAll((k, v) -> v - 0.002);
        adapt.values().removeIf(v -> v <= 0);
        int m = mass(p);
        if (m > 0 && age % 200 == 0 && p.getGameMode() != GameMode.CREATIVE) {
            if (souls(p) >= m) addSouls(p, -m);
            else setMass(p, m - 1);
        }
    }

    // ---- damage and the Core

    double adapted(String cause, double damage) {
        double cap = Main.cfg().getDouble("max-adaptation");
        if (Hunt.isMonster(p)) cap = Math.min(cap, Main.cfg().getDouble("hunt-max-adaptation"));
        double known = Math.min(cap, adapt.getOrDefault(cause, 0.0));
        adapt.put(cause, Math.min(cap, known + 0.05));
        sinceHurt = 0;
        return damage * (1 - known);
    }

    /** A bell's resonance lays the Core open. */
    void resonate(int ticks) {
        exposed = Math.max(exposed, ticks);
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_TENDRIL_CLICKS, 3, 0.6f);
        say(p, "<red>Колокол! Ядро открыто!</red>");
    }

    static double hunterBonus(Player p, LivingEntity victim) {
        return 1 + Math.min(25, num(p, "kills_" + victim.getType().getKey().getKey(), 0)) * 0.02;
    }

    static void learn(Player p, LivingEntity victim) {
        String k = "kills_" + victim.getType().getKey().getKey();
        put(p, k, num(p, k, 0) + 1);
    }

    /** True when this blow broke the Core. */
    boolean hitCore(double damage, boolean attacked) {
        if (exposed > 0 && attacked) {
            core(p, core(p) - damage);
            Fx.puff(Fx.mid(p), Particle.SONIC_BOOM, 1, 0, 0);
            Fx.sound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 2, 0.5f);
            return core(p) <= 0;
        }
        if (exposed == 0 && p.getHealth() - damage < Fx.max(p) * 0.3) {
            exposed = 160;
            Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_TENDRIL_CLICKS, 3, 0.6f);
            say(p, "<red>Ядро открыто!</red>");
        }
        return false;
    }

    static void shatter(Player p) {
        Fx.puff(Fx.mid(p), Particle.SCULK_SOUL, 150, 0.7, 0.15);
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_DEATH, 4, 0.8f);
        if (!Hunt.playing(p)) p.getWorld().dropItemNaturally(p.getLocation(), new ItemStack(Material.ECHO_SHARD, 3));
        leave(p);
        put(p, "souls", 0);
        Bukkit.broadcast(Main.mm("<dark_aqua>Ядро " + p.getName() + " разбито. Наступила тишина.</dark_aqua>"));
    }

    /** Instead of dying, sink and rise somewhere close. */
    void rise() {
        if (Hunt.isMonster(p)) core(p, Math.max(1, core(p) - coreMax() * 0.25));
        Fx.puff(Fx.mid(p), Particle.SCULK_SOUL, 80, 0.6, 0.08);
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_DIG, 2, 1);
        p.setHealth(Fx.max(p) * 0.5);
        emerge = EMERGE;
        exposed = EMERGE + 100;
        // Moving a player in the middle of a damage event is unsafe, so the burrowing waits a tick.
        Main.later(1, () -> {
            if (!p.isOnline() || !active(p)) return;
            p.clearActivePotionEffects();
            p.setFireTicks(0);
            p.setFallDistance(0);
            Location to = burrow();
            if (to != null) p.teleport(to);
            Infection.corruptArea(p, p.getLocation().subtract(0, 1, 0), 2);
            Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_EMERGE, 3, 1);
            say(p, "<dark_aqua>Глубина возвращает тебя</dark_aqua>");
        });
    }

    private Location burrow() {
        int tall = (int) Math.ceil(p.getHeight());
        for (int i = 0; i < 40; i++) {
            Location c = p.getLocation().toBlockLocation().add(RND.nextInt(21) - 10 + 0.5, 5, RND.nextInt(21) - 10 + 0.5);
            search:
            for (int y = 0; y < 12; y++) {
                Location f = c.clone().subtract(0, y, 0);
                if (!f.clone().subtract(0, 1, 0).getBlock().getType().isOccluding()) continue;
                for (int x = -1; x <= 1; x++)
                    for (int z = -1; z <= 1; z++)
                        for (int k = 0; k < tall; k++) {
                            var b = f.clone().add(x * 0.6, k, z * 0.6).getBlock();
                            if (b.isSolid() || b.isLiquid()) continue search;
                        }
                f.setYaw(p.getYaw());
                f.setPitch(p.getPitch());
                return f;
            }
        }
        return null;
    }
}
