package mrsculk.paper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class Abilities {
    static final int TENTACLE = 0, ECHO = 1, SONIC = 2, MASS = 3, WEAPON = 4, INFECT = 5, STORM = 6;
    static final String[] NAMES = {"Щупальца", "Эхо", "Залп", "Масса", "Оружие", "Заражение", "Шторм"};
    private static final int[] COOLDOWN = {16, 160, 160, 20, 10, 20, 900};
    private static final Random RND = new Random();

    static void use(Player p, int id) {
        Form f = Form.get(p);
        if (f == null || id < 0 || id >= NAMES.length || p.isDead() || f.emerge > 0 || f.ready[id] > Bukkit.getCurrentTick()) return;
        boolean done = switch (id) {
            case TENTACLE -> tentacles(p, f);
            case ECHO -> echo(p);
            case SONIC -> sonic(p);
            case MASS -> mass(p);
            case WEAPON -> weapon(p, f);
            case INFECT -> infect(p, f);
            default -> storm(p, f);
        };
        if (done) f.ready[id] = Bukkit.getCurrentTick() + COOLDOWN[id];
    }

    private static double dmg(double v) {
        return v * Main.cfg().getDouble("ability-damage");
    }

    private static boolean foe(Player p, LivingEntity e) {
        return !Infection.isAllyOf(e, p) && !(e instanceof Player && !p.getWorld().getPVP());
    }

    static void lash(Rig rig, LivingEntity from, List<Vector> ends) {
        if (rig != null) rig.strike(ends);
        Vector chest = from.getLocation().toVector().add(new Vector(0, from.getHeight() * 0.7, 0));
        for (Vector end : ends) {
            int n = (int) Math.max(4, chest.distance(end) * 2);
            for (int i = 1; i <= n; i++) {
                Vector at = chest.clone().add(end.clone().subtract(chest).multiply(i / (double) n));
                from.getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, at.toLocation(from.getWorld()), 1, 0.05, 0.05, 0.05, 0);
            }
        }
    }

    private static boolean tentacles(Player p, Form f) {
        int m = Form.mass(p);
        double reach = 16 + 2 * m;
        Vector eye = p.getEyeLocation().toVector(), look = p.getEyeLocation().getDirection();
        List<Vector> ends = new ArrayList<>();
        for (LivingEntity e : Fx.near(p, reach, e -> {
            Vector to = e.getBoundingBox().getCenter().subtract(eye);
            double d = to.length();
            return foe(p, e) && (d < 2.5 || to.multiply(1 / d).dot(look) > 0.86) && p.hasLineOfSight(e);
        })) {
            if (ends.size() == 4) break;
            ends.add(e.getBoundingBox().getCenter());
            Fx.hit(e, dmg(8 + 2 * m), p);
            Vector pull = p.getLocation().toVector().subtract(e.getLocation().toVector());
            double d = pull.length();
            if (d > 2) e.setVelocity(pull.multiply(Math.min(1.6, d * 0.16) / d).add(new Vector(0, 0.25, 0)));
        }
        if (ends.isEmpty()) {
            var h = p.getWorld().rayTraceBlocks(p.getEyeLocation(), look, reach + 8, FluidCollisionMode.NEVER, true);
            if (h == null) return false;
            for (int i = 0; i < 4; i++) ends.add(h.getHitPosition().clone().add(new Vector((i % 2 - 0.5) * 0.8, (i / 2 - 0.5) * 0.8, 0)));
            Vector pull = h.getHitPosition().clone().subtract(p.getLocation().toVector());
            double d = pull.length();
            p.setVelocity(pull.multiply(Math.min(2.4, 0.5 + d * 0.13) / Math.max(1, d)).add(new Vector(0, 0.35, 0)));
            p.setFallDistance(0);
        }
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1.4f, 1.2f);
        lash(f.rig, p, ends);
        return true;
    }

    // ---- echolocation: glowing silhouettes that only this player can see

    private record Echo(List<ItemDisplay> marks, int until) {}

    private static final Map<UUID, Echo> ECHOES = new HashMap<>();

    private static boolean echo(Player p) {
        endEcho(p);
        List<ItemDisplay> marks = new ArrayList<>();
        for (LivingEntity e : p.getLocation().getNearbyLivingEntities(48)) {
            if (e == p || marks.size() == 80 || !e.isValid()) continue;
            float w = (float) e.getWidth(), h = (float) e.getHeight();
            ItemDisplay d = e.getWorld().spawn(e.getLocation(), ItemDisplay.class, x -> {
                x.setVisibleByDefault(false);
                x.setPersistent(false);
                x.addScoreboardTag(Rig.TAG);
                x.setItemStack(Items.model("echo_mark"));
                x.setGlowing(true);
                x.setGlowColorOverride(e instanceof Player ? Color.fromRGB(0xFF5A5A) : Color.fromRGB(0x29DFEB));
                x.setTeleportDuration(3);
                x.setTransformation(new Transformation(new Vector3f(0, h / 2, 0), new Quaternionf(), new Vector3f(w, h, w), new Quaternionf()));
                x.getPersistentDataContainer().set(Main.key("of"), org.bukkit.persistence.PersistentDataType.STRING, e.getUniqueId().toString());
            });
            p.showEntity(Main.plugin, d);
            marks.add(d);
        }
        ECHOES.put(p.getUniqueId(), new Echo(marks, Bukkit.getCurrentTick() + 200));
        Fx.shriek(p.getLocation().add(0, 0.3, 0), 3);
        Fx.sound(p.getLocation(), Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, 1, 1.5f);
        Form.say(p, "<dark_aqua>Услышано живых: " + marks.size() + "</dark_aqua>");
        return true;
    }

    static void tickEcho(Player p) {
        Echo e = ECHOES.get(p.getUniqueId());
        if (e == null) return;
        if (Bukkit.getCurrentTick() > e.until) {
            endEcho(p);
            return;
        }
        if (Bukkit.getCurrentTick() % 2 != 0) return;
        for (ItemDisplay d : e.marks) {
            if (!d.isValid()) continue;
            Entity of = Bukkit.getEntity(UUID.fromString(d.getPersistentDataContainer().get(Main.key("of"), org.bukkit.persistence.PersistentDataType.STRING)));
            if (of == null || !of.isValid() || of.getWorld() != d.getWorld()) d.remove();
            else d.teleport(new Location(of.getWorld(), of.getX(), of.getY(), of.getZ()));
        }
    }

    static void endEcho(Player p) {
        Echo e = ECHOES.remove(p.getUniqueId());
        if (e != null) e.marks.forEach(Entity::remove);
    }

    // ---- the rest

    private static boolean sonic(Player p) {
        if (!Form.spend(p, 6)) return false;
        boom(p, p.getEyeLocation().subtract(0, 0.3, 0), p.getEyeLocation().getDirection(), 22, dmg(18 + 4 * Form.mass(p)), e -> foe(p, e));
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 3, 1);
        return true;
    }

    static void boom(LivingEntity from, Location at, Vector dir, int length, double damage, java.util.function.Predicate<LivingEntity> ok) {
        List<LivingEntity> done = new ArrayList<>();
        for (int i = 1; i <= length; i++) {
            Location l = at.clone().add(dir.clone().multiply(i));
            l.getWorld().spawnParticle(Particle.SONIC_BOOM, l, 1, 0, 0, 0, 0, null, true);
            for (LivingEntity e : l.getNearbyLivingEntities(1.3)) {
                if (e == from || done.contains(e) || !Fx.playable(e) || !ok.test(e)) continue;
                done.add(e);
                Fx.sonic(e, damage, from);
                Fx.push(e, dir.getX() * 1.6, 0.4, dir.getZ() * 1.6);
            }
        }
    }

    private static boolean mass(Player p) {
        int m = Form.mass(p);
        if (p.isSneaking() || m >= Form.MAX_MASS) {
            if (m == 0) return false;
            Form.setMass(p, 0);
            Fx.sound(p.getLocation(), Sound.BLOCK_SCULK_BREAK, 2, 0.5f);
            return true;
        }
        if (!Form.spend(p, 5 * (m + 1))) return false;
        Form.setMass(p, m + 1);
        p.heal(10);
        Fx.puff(Fx.mid(p), Particle.SCULK_SOUL, 40, 0.8, 0.05);
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_ANGRY, 2, 0.7f);
        return true;
    }

    /** Ability mode parks the hand on slot 9, so the weapon goes to the slot the player will return to. */
    private static boolean weapon(Player p, Form f) {
        int slot = f.mode >= 0 ? f.mode : p.getInventory().getHeldItemSlot();
        ItemStack held = p.getInventory().getItem(slot);
        String id = Items.id(held);
        if (Items.isWeapon(id)) {
            if (p.isSneaking()) {
                p.getInventory().setItem(slot, null);
                Form.addSouls(p, 2);
            } else {
                p.getInventory().setItem(slot, Items.byId(id.equals("soul_blade") ? "soul_scythe" : id.equals("soul_scythe") ? "soul_maul" : "soul_blade"));
            }
        } else if (held == null || held.isEmpty()) {
            if (!Form.spend(p, 4)) return false;
            p.getInventory().setItem(slot, Items.byId("soul_blade"));
        } else {
            Form.say(p, "<red>Освободи руку</red>");
            return false;
        }
        Fx.sound(p.getLocation(), Sound.BLOCK_SCULK_CATALYST_BLOOM, 2, 0.9f);
        return true;
    }

    private static boolean infect(Player p, Form f) {
        if (p.isSneaking()) {
            if (!Main.cfg().getBoolean("world-infection")) {
                Form.say(p, "<red>Заражение мира выключено на этом сервере</red>");
                return false;
            }
            if (!Form.spend(p, 3)) return false;
            Infection.corruptArea(p, p.getLocation().subtract(0, 1, 0), 4 + Form.mass(p));
            Fx.sound(p.getLocation(), Sound.BLOCK_SCULK_SPREAD, 3, 0.7f);
            return true;
        }
        Vector eye = p.getEyeLocation().toVector(), look = p.getEyeLocation().getDirection();
        LivingEntity best = null;
        double dot = 0.93;
        for (LivingEntity e : Fx.near(p, 9, e -> foe(p, e) && p.hasLineOfSight(e))) {
            double d = e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look);
            if (d > dot) {
                dot = d;
                best = e;
            }
        }
        if (best == null) {
            Form.say(p, "<red>Некого заражать</red>");
            return false;
        }
        if (best instanceof Mob mob && Infection.owner(mob) == null) {
            double max = Fx.max(mob);
            String no = max > 100 || Boss.of(mob) != null ? "Слишком силён для заражения" : max > 24 && mob.getHealth() > max * 0.5 ? "Сначала ослабь цель до половины здоровья"
                : Infection.allies(p) >= Main.cfg().getInt("max-allies") ? "Больше союзников не удержать" : null;
            if (no != null) {
                Form.say(p, "<red>" + no + "</red>");
                return false;
            }
            if (!Form.spend(p, 2)) return false;
            Infection.convert(mob, p);
        } else {
            if (!Form.spend(p, 2)) return false;
            best.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 160, 0));
            best.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 160, 0));
            best.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 160, 1));
            Fx.sound(p.getLocation(), Sound.BLOCK_SCULK_SPREAD, 2, 0.6f);
        }
        lash(f.rig, p, List.of(best.getBoundingBox().getCenter()));
        return true;
    }

    private static boolean storm(Player p, Form f) {
        if (!Form.spend(p, 30)) return false;
        f.storm = 160;
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_ROAR, 3, 0.9f);
        Fx.puff(Fx.mid(p), Particle.SCULK_SOUL, 90, 1.5, 0.1);
        return true;
    }

    static void tickStorm(Form f, int left) {
        if (left % 8 != 0) return;
        Player p = f.p;
        List<Vector> ends = new ArrayList<>();
        for (LivingEntity e : Fx.near(p, 12 + 2 * Form.mass(p), e -> foe(p, e) && p.hasLineOfSight(e))) {
            if (ends.size() == 8) break;
            ends.add(e.getBoundingBox().getCenter());
            Fx.hit(e, dmg(7 + Form.mass(p)), p);
            p.heal(1);
        }
        while (ends.size() < 4) ends.add(p.getLocation().toVector().add(new Vector(RND.nextGaussian() * 6, RND.nextDouble() * 3, RND.nextGaussian() * 6)));
        lash(f.rig, p, ends);
        Fx.sound(p.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1.2f, 1.4f);
    }

    private Abilities() {}
}
