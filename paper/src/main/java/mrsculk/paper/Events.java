package mrsculk.paper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.EquipmentSlot;

final class Events implements Listener {
    private record Fight(LivingEntity with, int at) {}

    private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
    private boolean echoing;

    /** Whoever this player last traded blows with, for ten seconds. */
    static LivingEntity enemyOf(Player p) {
        Fight f = FIGHTS.get(p.getUniqueId());
        return f == null || Bukkit.getCurrentTick() - f.at > 200 || !f.with.isValid() ? null : f.with;
    }

    private static LivingEntity attacker(EntityDamageEvent e) {
        if (e.getDamageSource().getCausingEntity() instanceof LivingEntity l) return l;
        if (!(e instanceof EntityDamageByEntityEvent b)) return null;
        Entity d = b.getDamager() instanceof Projectile q && q.getShooter() instanceof Entity s ? s : b.getDamager();
        return d instanceof LivingEntity l ? l : null;
    }

    private static boolean unstoppable(EntityDamageEvent e) {
        return e.getCause() == EntityDamageEvent.DamageCause.KILL || e.getCause() == EntityDamageEvent.DamageCause.VOID || e.getCause() == EntityDamageEvent.DamageCause.WORLD_BORDER;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    void scale(EntityDamageEvent e) {
        if (unstoppable(e) || !(e.getEntity() instanceof LivingEntity v)) return;
        LivingEntity a = attacker(e);
        if (a instanceof Player p && Form.active(p) && v != p) e.setDamage(e.getDamage() * Form.hunterBonus(p, v));
        if (a instanceof Player p) e.setDamage(e.getDamage() * Hunt.hunterDamage(p, v));
        if (v instanceof Player p && Form.active(p)) {
            Form f = Form.get(p);
            if (f.emerge > 0) e.setCancelled(true);
            else e.setDamage(f.adapted(e.getCause().name(), e.getDamage()));
        }
        Boss b = Boss.of(v);
        if (b != null) b.before(e, a);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    void land(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof LivingEntity v)) return;
        LivingEntity a = attacker(e);
        if (a != null && a != v) {
            if (a instanceof Player p) FIGHTS.put(p.getUniqueId(), new Fight(v, Bukkit.getCurrentTick()));
            if (v instanceof Player p) FIGHTS.put(p.getUniqueId(), new Fight(a, Bukkit.getCurrentTick()));
        }
        if (a != null && Boss.of(a) != null && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) Boss.of(a).swipe();
        Boss b = Boss.of(v);
        if (b != null) {
            b.landing(e, unstoppable(e));
            return;
        }
        if (!(v instanceof Player p)) return;
        boolean lethal = e.getFinalDamage() >= p.getHealth();
        Form f = Form.get(p);
        if (f != null && !unstoppable(e)) {
            if (f.hitCore(e.getFinalDamage(), a != null && a != p)) {
                e.setCancelled(true);
                Form.shatter(p);
                if (!Hunt.died(p)) Main.later(1, () -> { if (p.isOnline()) p.setHealth(0); });
                return;
            }
            if (lethal && Main.cfg().getBoolean("immortal")) {
                e.setCancelled(true);
                f.rise();
                return;
            }
        }
        if (lethal && Hunt.died(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    void weapon(EntityDamageByEntityEvent e) {
        if (echoing || !(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity v)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        switch (Items.id(p.getInventory().getItemInMainHand())) {
            case "soul_blade" -> p.heal(1.5);
            case "soul_scythe" -> {
                echoing = true;
                try {
                    for (LivingEntity o : Fx.near(v, 3, o -> o != p && !Infection.isAllyOf(o, p) && !(o instanceof Player && !p.getWorld().getPVP()))) o.damage(5, p);
                } finally {
                    echoing = false;
                }
                Fx.puff(Fx.mid(v), Particle.SCULK_SOUL, 16, 1.2, 0.03);
            }
            case "soul_maul" -> {
                Main.later(1, () -> Fx.push(v, 0, 0.55, 0));
                Fx.puff(v.getLocation(), Particle.SCULK_CHARGE_POP, 30, 0.8, 0.08);
                Fx.sound(v.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1, 0.8f);
            }
            default -> { }
        }
    }

    @EventHandler
    void trigger(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) return;
        if (!Items.id(e.getPlayer().getInventory().getItemInMainHand()).equals(Shotgun.ID)) return;
        e.setCancelled(true);
        Shotgun.pull(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    void bell(org.bukkit.event.block.BellRingEvent e) {
        Hunt.bell(e.getBlock());
    }

    /** Without the pack the tentacles and the boss are plain items, so the player is told why and what to do. */
    @EventHandler
    void pack(org.bukkit.event.player.PlayerResourcePackStatusEvent e) {
        switch (e.getStatus()) {
            case DECLINED -> e.getPlayer().sendMessage(Main.mm("<yellow>Ресурспак MrSculk_M отклонён: щупальца, босс и предметы будут выглядеть неправильно. "
                + "В списке серверов выбери этот сервер, «Настроить», «Наборы ресурсов: включены» и зайди снова.</yellow>"));
            case FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL -> {
                e.getPlayer().sendMessage(Main.mm("<yellow>Ресурспак MrSculk_M не загрузился (" + e.getStatus() + "): щупальца, босс и предметы будут выглядеть неправильно. "
                    + "Скорее всего, у тебя не открывается ссылка на набор. Скажи админу сервера.</yellow>"));
                Main.plugin.getLogger().warning("Resource pack " + e.getStatus() + " for " + e.getPlayer().getName() + ": check resource-pack-url in config.yml");
            }
            default -> { }
        }
    }

    @EventHandler
    void totem(EntityResurrectEvent e) {
        if (Main.cfg().getBoolean("block-totems") && Form.active(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    void death(EntityDeathEvent e) {
        LivingEntity v = e.getEntity();
        Boss b = Boss.of(v);
        if (b != null) {
            b.died(e);
            return;
        }
        LivingEntity k = e.getDamageSource().getCausingEntity() instanceof LivingEntity l ? l : v.getKiller();
        if (v.getType() == org.bukkit.entity.EntityType.CAT && k instanceof Player p) Boss.catKilled(v, p);
        if (k != null && !(k instanceof Player) && Infection.owner(k) != null) k = Bukkit.getPlayer(Infection.owner(k));
        if (k instanceof Player p && p != v && Form.active(p)) {
            Form.addSouls(p, v instanceof Player ? 15 : (int) Math.max(1, Math.round(Fx.max(v) / 10)));
            Form.learn(p, v);
            Infection.corruptArea(p, v.getLocation().subtract(0, 1, 0), 1);
        }
    }

    @EventHandler
    void playerDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(s -> Items.id(s).equals("skin") || Items.isWeapon(Items.id(s)));
        Form.unload(e.getPlayer());
    }

    @EventHandler
    void respawn(PlayerRespawnEvent e) {
        Main.later(1, () -> {
            Player p = e.getPlayer();
            Form.load(p);
            if (Form.active(p)) p.setHealth(Fx.max(p));
        });
    }

    @EventHandler
    void join(PlayerJoinEvent e) {
        // A crash can leave last session's flesh in the armour slots.
        for (EquipmentSlot s : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET))
            if (Items.id(e.getPlayer().getInventory().getItem(s)).equals("skin")) e.getPlayer().getInventory().setItem(s, null);
        Form.load(e.getPlayer());
        Hunt.login(e.getPlayer());
        Main.plugin.sendPack(e.getPlayer());
    }

    @EventHandler
    void quit(PlayerQuitEvent e) {
        Hunt.logout(e.getPlayer());
        Form.unload(e.getPlayer());
        FIGHTS.remove(e.getPlayer().getUniqueId());
    }

    // ---- controls: F opens ability mode, number keys fire

    @EventHandler(ignoreCancelled = true)
    void swap(PlayerSwapHandItemsEvent e) {
        Form f = Form.get(e.getPlayer());
        if (f == null || e.getPlayer().isSneaking() && f.mode < 0) return;
        e.setCancelled(true);
        f.mode(f.mode < 0);
    }

    @EventHandler(ignoreCancelled = true)
    void number(PlayerItemHeldEvent e) {
        Form f = Form.get(e.getPlayer());
        if (f == null || f.mode < 0) return;
        e.setCancelled(true);
        if (e.getNewSlot() < Abilities.NAMES.length) Abilities.use(e.getPlayer(), e.getNewSlot());
    }

    @EventHandler(ignoreCancelled = true)
    void click(InventoryClickEvent e) {
        if (Items.id(e.getCurrentItem()).equals("skin")) e.setCancelled(true);
        // Soul weapons stay with their owner.
        boolean outside = e.getView().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING;
        if (outside && (Items.isWeapon(Items.id(e.getCurrentItem())) || Items.isWeapon(Items.id(e.getCursor())))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    void drop(PlayerDropItemEvent e) {
        String id = Items.id(e.getItemDrop().getItemStack());
        if (Items.isWeapon(id) || id.equals("skin")) e.getItemDrop().remove();
    }

    // ---- mobs

    @EventHandler(ignoreCancelled = true)
    void target(EntityTargetEvent e) {
        UUID o = Infection.owner(e.getEntity());
        if (o != null && e.getTarget() != null && (e.getTarget().getUniqueId().equals(o) || o.equals(Infection.owner(e.getTarget())))) e.setCancelled(true);
        // He leaves his own kind alone, unless they fight him or killed a cat in front of him.
        Boss b = Boss.of(e.getEntity());
        if (b != null && e.getTarget() instanceof Player p && Form.active(p) && enemyOf(p) != e.getEntity() && !b.resents(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    void transform(EntityTransformEvent e) {
        if (Boss.of(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    void burn(EntityCombustEvent e) {
        if (Boss.of(e.getEntity()) != null) e.setCancelled(true);
    }

    /** Journals and Cores are put in by code, so they are always the real items whatever the datapack does. */
    @EventHandler
    void loot(LootGenerateEvent e) {
        List<org.bukkit.inventory.ItemStack> loot = new java.util.ArrayList<>(e.getLoot());
        switch (e.getLootTable().getKey().toString()) {
            case "mrsculk:chests/lab_journals" -> loot.addAll(Books.all());
            case "mrsculk:chests/lab_core" -> loot.add(Items.byId("warden_core"));
            case "minecraft:chests/ancient_city" -> {
                double q = Math.random();
                if (q < 0.02) loot.add(Items.byId("warden_core"));
                else if (q < 0.25) loot.add(Books.any());
            }
            default -> {
                return;
            }
        }
        e.setLoot(loot);
    }
}
