package mrsculk.paper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Small shared helpers for effects, targeting and damage. */
final class Fx {
    static void sound(Location l, Sound s, float volume, float pitch) {
        l.getWorld().playSound(l, s, SoundCategory.PLAYERS, volume, pitch);
    }

    static void puff(Location l, Particle p, int n, double spread, double speed) {
        l.getWorld().spawnParticle(p, l, n, spread, spread, spread, speed);
    }

    static void ring(Location c, double r) {
        int n = (int) Math.max(10, r * 5);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            c.getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, c.getX() + Math.cos(a) * r, c.getY() + 0.15, c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    static void shriek(Location l, int waves) {
        for (int i = 0; i < waves; i++) l.getWorld().spawnParticle(Particle.SHRIEK, l, 1, 0, 0, 0, 0, i * 6);
    }

    static Location mid(Entity e) {
        return e.getBoundingBox().getCenter().toLocation(e.getWorld());
    }

    static void push(Entity e, double x, double y, double z) {
        e.setVelocity(e.getVelocity().add(new Vector(x, y, z)));
    }

    static Vector flat(Vector v) {
        v = v.clone().setY(0);
        return v.lengthSquared() < 1e-6 ? new Vector(1, 0, 0) : v.normalize();
    }

    static boolean playable(Entity e) {
        return e instanceof LivingEntity l && l.isValid() && !l.isDead() && !(e instanceof ArmorStand)
            && !(e instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR));
    }

    static List<LivingEntity> near(Entity c, double r, java.util.function.Predicate<LivingEntity> ok) {
        Location at = c.getLocation();
        List<LivingEntity> l = new ArrayList<>(at.getNearbyLivingEntities(r + 1, e -> e != c && playable(e) && e.getLocation().distance(at) <= r + 1 && ok.test(e)));
        l.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(at)));
        return l;
    }

    static void hit(LivingEntity target, double damage, LivingEntity from) {
        target.setNoDamageTicks(0);
        target.damage(damage, from);
    }

    static void sonic(LivingEntity target, double damage, LivingEntity from) {
        target.setNoDamageTicks(0);
        target.damage(damage, DamageSource.builder(DamageType.SONIC_BOOM).withCausingEntity(from).withDirectEntity(from).build());
    }

    static double max(LivingEntity e) {
        return e.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    static void base(LivingEntity e, Attribute a, double v) {
        AttributeInstance i = e.getAttribute(a);
        if (i == null) {
            e.registerAttribute(a);
            i = e.getAttribute(a);
        }
        i.setBaseValue(v);
    }

    private Fx() {}
}
