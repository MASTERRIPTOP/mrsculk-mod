package mrsculk.paper;

import java.util.List;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** The table and the Heart: ordinary blocks wearing a display that carries both the look and the meaning. */
final class Blocks implements Listener {
    static final String TAG = "mrsculk_block_";
    private static final Random RND = new Random();

    /** "implant_table", "infection_heart" or null. */
    static String at(Block b) {
        ItemDisplay d = marker(b);
        if (d == null) return null;
        for (String t : d.getScoreboardTags()) if (t.startsWith(TAG)) return t.substring(TAG.length());
        return null;
    }

    private static ItemDisplay marker(Block b) {
        if (b.getType() != Material.LODESTONE && b.getType() != Material.SCULK_CATALYST) return null;
        for (ItemDisplay d : b.getLocation().toCenterLocation().getNearbyEntitiesByType(ItemDisplay.class, 0.4))
            if (d.getScoreboardTags().stream().anyMatch(t -> t.startsWith(TAG))) return d;
        return null;
    }

    static void place(Block b, String id) {
        b.setType(id.equals("implant_table") ? Material.LODESTONE : Material.SCULK_CATALYST);
        b.getWorld().spawn(b.getLocation().toCenterLocation(), ItemDisplay.class, d -> {
            d.addScoreboardTag(TAG + id);
            d.setItemStack(Items.model(id));
            // A hair larger than the block beneath, so it covers it without flicker.
            d.setTransformationMatrix(new org.joml.Matrix4f().scale(1.004f));
            d.setBrightness(new org.bukkit.entity.Display.Brightness(9, 9));
        });
    }

    private static void clear(Block b, boolean drop) {
        String id = at(b);
        if (id == null) return;
        marker(b).remove();
        b.setType(Material.AIR);
        if (drop) b.getWorld().dropItemNaturally(b.getLocation().toCenterLocation(), Items.byId(id));
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    void onPlace(BlockPlaceEvent e) {
        String id = Items.id(e.getItemInHand());
        if (id.equals("implant_table") || id.equals("infection_heart")) place(e.getBlockPlaced(), id);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    void onEggPlace(BlockPlaceEvent e) {
        if (Items.id(e.getItemInHand()).equals("boss_spawn_egg")) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    void onBreak(BlockBreakEvent e) {
        if (at(e.getBlock()) == null) return;
        e.setDropItems(false);
        e.setExpToDrop(0);
        boolean drop = e.getPlayer().getGameMode() != GameMode.CREATIVE;
        clear(e.getBlock(), drop);
    }

    @EventHandler(ignoreCancelled = true)
    void onExplode(EntityExplodeEvent e) {
        explode(e.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    void onExplode(BlockExplodeEvent e) {
        explode(e.blockList());
    }

    private static void explode(List<Block> l) {
        l.removeIf(b -> {
            if (at(b) == null) return false;
            clear(b, true);
            return true;
        });
    }

    @EventHandler(ignoreCancelled = true)
    void onPiston(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> at(b) != null)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    void onPiston(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> at(b) != null)) e.setCancelled(true);
    }

    @EventHandler
    void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;
        ItemStack held = e.getItem();
        String item = Items.id(held);
        Block b = e.getClickedBlock();
        boolean free = e.getPlayer().getGameMode() == GameMode.CREATIVE;
        if (item.equals("boss_spawn_egg")) {
            e.setCancelled(true);
            if (!free) held.subtract();
            Boss.spawn(b.getRelative(e.getBlockFace()).getLocation().add(0.5, 0, 0.5));
            return;
        }
        String id = at(b);
        if (id == null) return;
        if (id.equals("implant_table")) {
            e.setCancelled(true);
            if (!item.equals("warden_core")) e.getPlayer().sendActionBar(Main.mm("<dark_aqua>Нужно Ядро Вардена</dark_aqua>"));
            else if (Form.implant(e.getPlayer()) && !free) held.subtract();
        } else if (item.equals("warden_core")) {
            e.setCancelled(true);
            if (!free) held.subtract();
            clear(b, false);
            Boss.spawn(b.getLocation().add(0.5, 0, 0.5));
        }
    }

    /** Hearts beat and spread, favouring the middle so the patch grows outward. */
    static void beat() {
        int max = Main.cfg().getInt("heart-radius");
        for (World w : Bukkit.getWorlds())
            for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                if (!d.getScoreboardTags().contains(TAG + "infection_heart")) continue;
                Block c = d.getLocation().getBlock();
                if (c.getType() != Material.SCULK_CATALYST) {
                    d.remove();
                    continue;
                }
                for (int i = 0; i < 6; i++) {
                    double r = RND.nextDouble() * RND.nextDouble() * max, a = RND.nextDouble() * Math.PI * 2;
                    Block top = c.getRelative((int) Math.round(Math.cos(a) * r), 3, (int) Math.round(Math.sin(a) * r));
                    for (int y = 0; y < 8; y++) if (Infection.corrupt(d, top.getRelative(0, -y, 0))) break;
                }
                w.spawnParticle(Particle.SCULK_SOUL, c.getLocation().add(0.5, 1.1, 0.5), 2, 0.2, 0.1, 0.2, 0.02);
                if (RND.nextInt(3) == 0) Fx.sound(c.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 0.8f, 0.7f);
            }
    }
}
