package mrsculk.paper;

import java.util.Random;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

final class Infection {
    private static final Random RND = new Random();
    static final String ALLY = "mrsculk_ally";

    /** With a culprit the change is announced first, so region plugins can forbid it. */
    static boolean corrupt(Entity by, Block b) {
        if (!Main.cfg().getBoolean("world-infection") || !b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) return false;
        if (!Boolean.TRUE.equals(b.getWorld().getGameRuleValue(GameRules.MOB_GRIEFING))) return false;
        if (b.getType() == Material.SCULK || !Tag.SCULK_REPLACEABLE.isTagged(b.getType())) return false;
        Block up = b.getRelative(BlockFace.UP);
        if (up.getType().isOccluding()) return false;
        if (by != null && !new EntityChangeBlockEvent(by, b, Material.SCULK.createBlockData()).callEvent()) return false;
        b.setType(Material.SCULK);
        if (up.getType().isAir() && RND.nextInt(24) == 0) up.setType(Material.SCULK_SENSOR);
        b.getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, b.getLocation().add(0.5, 1.1, 0.5), 3, 0.3, 0.05, 0.3, 0.02);
        return true;
    }

    static int corruptArea(Entity by, Location c, int r) {
        int n = 0;
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                if (x * x + z * z <= (r + 0.4) * (r + 0.4))
                    for (int y = 1; y >= -2; y--) if (corrupt(by, c.getBlock().getRelative(x, y, z))) n++;
        return n;
    }

    static UUID owner(Entity e) {
        String s = e.getPersistentDataContainer().get(Main.key("owner"), PersistentDataType.STRING);
        return s == null ? null : UUID.fromString(s);
    }

    static boolean isAllyOf(Entity e, Player p) {
        return p.getUniqueId().equals(owner(e));
    }

    static int allies(Player p) {
        return p.getLocation().getNearbyEntitiesByType(Mob.class, 96, m -> isAllyOf(m, p)).size();
    }

    static void convert(Mob m, Player owner) {
        m.getPersistentDataContainer().set(Main.key("owner"), PersistentDataType.STRING, owner.getUniqueId().toString());
        m.addScoreboardTag(ALLY);
        m.setRemoveWhenFarAway(false);
        m.setTarget(null);
        m.setHealth(Fx.max(m));
        Fx.puff(Fx.mid(m), Particle.SCULK_SOUL, 24, 0.5, 0.04);
        Fx.sound(m.getLocation(), Sound.BLOCK_SCULK_CATALYST_BLOOM, 1.5f, 0.6f);
    }

    /** Every half second: allies follow, defend and attack for their owner, whatever kind of mob they are. */
    static void tick() {
        for (World w : Bukkit.getWorlds())
            for (Mob m : w.getEntitiesByClass(Mob.class)) {
                if (!m.getScoreboardTags().contains(ALLY)) continue;
                UUID u = owner(m);
                Player o = u == null ? null : Bukkit.getPlayer(u);
                w.spawnParticle(Particle.SCULK_CHARGE_POP, Fx.mid(m), 2, 0.3, 0.3, 0.3, 0.01);
                if (o == null || o.getWorld() != w || o.isDead()) continue;
                LivingEntity t = Events.enemyOf(o);
                if (t != null && t != m && !isAllyOf(t, o) && Fx.playable(t) && t.getWorld() == w && t.getLocation().distanceSquared(m.getLocation()) < 28 * 28) {
                    if (m.getTarget() != t) m.setTarget(t);
                    m.getPathfinder().moveTo(t, 1.35);
                    double reach = m.getWidth() + t.getWidth() + 0.8;
                    if (Bukkit.getCurrentTick() % 20 < 10 && m.getLocation().distanceSquared(t.getLocation()) < reach * reach) {
                        var a = m.getAttribute(Attribute.ATTACK_DAMAGE);
                        t.damage(a == null ? 3 : Math.max(3, a.getValue()), m);
                    }
                    continue;
                }
                double d = m.getLocation().distanceSquared(o.getLocation());
                if (d > 32 * 32 && o.isOnGround()) m.teleport(o.getLocation());
                else if (d > 8 * 8 && m.getTarget() == null) m.getPathfinder().moveTo(o, 1.2);
            }
    }

    /** Villagers run, iron golems come for the monster. */
    static void scare(LivingEntity monster) {
        Location at = monster.getLocation();
        if (Main.cfg().getBoolean("villagers-fear"))
            for (Villager v : at.getNearbyEntitiesByType(Villager.class, 14, v -> owner(v) == null && v.hasLineOfSight(monster))) {
                if (v.isSleeping()) v.wakeup();
                Vector away = Fx.flat(v.getLocation().toVector().subtract(at.toVector()));
                for (int turn = 0; turn < 5; turn++) {
                    // Straight away if possible, otherwise fan out to either side.
                    Vector d = away.clone().rotateAroundY((turn + 1) / 2 * 0.7 * (turn % 2 == 0 ? 1 : -1));
                    if (v.getPathfinder().moveTo(v.getLocation().add(d.multiply(9)), 0.95)) break;
                }
                if (RND.nextInt(6) == 0) v.getWorld().spawnParticle(Particle.SPLASH, v.getEyeLocation(), 6, 0.2, 0.1, 0.2);
            }
        if (Main.cfg().getBoolean("golems-hostile") && Fx.playable(monster))
            for (IronGolem g : at.getNearbyEntitiesByType(IronGolem.class, 24, g -> owner(g) == null && g.getTarget() == null && g.hasLineOfSight(monster)))
                g.setTarget(monster);
    }

    private Infection() {}
}
