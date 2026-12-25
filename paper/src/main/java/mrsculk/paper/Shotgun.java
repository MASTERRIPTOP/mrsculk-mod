package mrsculk.paper;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** The hunters' answer to the monster: a spread of shot that is deadly close up and needs a breath between blasts. */
final class Shotgun {
    static final String ID = "hunter_shotgun";
    static final int PELLETS = 8, COOLDOWN = 45;
    static final double PELLET_DAMAGE = 2.5, RANGE = 16, SPREAD = 0.07;
    private static final Map<java.util.UUID, Integer> READY = new HashMap<>();

    /** Fires if the gun has had its breath; false while it has not. */
    static boolean pull(Player p) {
        int now = org.bukkit.Bukkit.getCurrentTick();
        if (READY.getOrDefault(p.getUniqueId(), 0) > now) return false;
        READY.put(p.getUniqueId(), now + COOLDOWN);
        p.setCooldown(p.getInventory().getItemInMainHand(), COOLDOWN);
        fire(p);
        return true;
    }

    /** Every pellet flies its own way; what several of them reach takes them all as one blow. */
    static void fire(Player p) {
        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection();
        java.util.Random r = java.util.concurrent.ThreadLocalRandom.current();
        Map<LivingEntity, Integer> hits = new HashMap<>();
        for (int i = 0; i < PELLETS; i++) {
            Vector dir = look.clone().add(new Vector(r.nextGaussian() * SPREAD, r.nextGaussian() * SPREAD, r.nextGaussian() * SPREAD)).normalize();
            RayTraceResult hit = p.getWorld().rayTrace(eye, dir, RANGE, FluidCollisionMode.NEVER, true, 0.15,
                e -> e != p && e instanceof LivingEntity l && Fx.playable(l));
            double reach = hit == null ? RANGE : hit.getHitPosition().distance(eye.toVector());
            if (hit != null && hit.getHitEntity() instanceof LivingEntity l) hits.merge(l, 1, Integer::sum);
            for (double d = 1.2; d < reach; d += 1.6) p.getWorld().spawnParticle(Particle.CRIT, eye.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0);
        }
        hits.forEach((e, n) -> {
            Fx.hit(e, n * PELLET_DAMAGE, p);
            Fx.push(e, look.getX() * 0.12 * n, 0.05 * n, look.getZ() * 0.12 * n);
        });
        Location muzzle = eye.clone().add(look.clone().multiply(1.1)).add(0, -0.2, 0);
        p.getWorld().spawnParticle(Particle.LARGE_SMOKE, muzzle, 8, 0.15, 0.15, 0.15, 0.02);
        p.getWorld().spawnParticle(Particle.FLAME, muzzle, 6, 0.1, 0.1, 0.1, 0.03);
        Fx.sound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 2.5f, 0.55f);
        Fx.push(p, -look.getX() * 0.3, 0.06, -look.getZ() * 0.3);
    }

    private Shotgun() {}
}
