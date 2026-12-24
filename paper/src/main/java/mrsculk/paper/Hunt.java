package mrsculk.paper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** One hunt at a time: a lobby, the arena, hunters against the monster, and everyone back home with their things. */
final class Hunt {
    private enum Stage { OFF, LOBBY, BUILDING, RUNNING }

    private static final NamespacedKey HOME = Main.key("home"), BEFORE = Main.key("before");
    private static final Set<UUID> hunters = new LinkedHashSet<>();
    private static Stage stage = Stage.OFF;
    private static UUID monster;
    private static UUID bossId;
    private static Arena arena;
    private static int ticks, deathAt = -1;
    private static BossBar timer;

    static boolean open(Player asMonster, int seconds) {
        if (stage != Stage.OFF) return false;
        stage = Stage.LOBBY;
        hunters.clear();
        bossId = null;
        monster = asMonster == null ? null : asMonster.getUniqueId();
        ticks = seconds * 20;
        Component c = Main.mm("<dark_aqua>" + (asMonster == null ? "Охота на MrSculk_M!" : "Охота! Монстр: " + asMonster.getName() + ".") + " Сбор: " + seconds + " сек.</dark_aqua> ");
        Bukkit.broadcast(c.append(Main.mm("<aqua><bold>[ВСТУПИТЬ]</bold></aqua>").clickEvent(ClickEvent.runCommand("/mrsculk join"))));
        return true;
    }

    static void join(Player p) {
        if (stage != Stage.LOBBY) Form.say(p, "<gray>Сейчас набора на охоту нет</gray>");
        else if (p.getUniqueId().equals(monster)) Form.say(p, "<red>Ты сегодня монстр</red>");
        else if (hunters.add(p.getUniqueId())) say("<aqua>" + p.getName() + "</aqua> идёт на охоту (охотников: " + hunters.size() + ")");
    }

    static void quit(Player p) {
        if (p.getUniqueId().equals(monster)) finish(true);
        else if (hunters.contains(p.getUniqueId())) out(p);
        else if (inArena(p)) home(p);
    }

    static void stop() {
        if (stage == Stage.OFF) return;
        say("Охота остановлена");
        close();
    }

    static void shutdown() {
        if (stage != Stage.OFF) close();
    }

    private static boolean inArena(Player p) {
        return p.getWorld().getName().equals(Arena.NAME);
    }

    static boolean playing(Entity e) {
        return stage == Stage.RUNNING && (e.getUniqueId().equals(monster) || hunters.contains(e.getUniqueId()));
    }

    static boolean isMonster(Entity e) {
        return stage == Stage.RUNNING && e.getUniqueId().equals(monster);
    }

    static void tick() {
        switch (stage) {
            case LOBBY -> {
                if (--ticks > 0) return;
                hunters.removeIf(u -> Bukkit.getPlayer(u) == null);
                if (hunters.isEmpty() || monster != null && Bukkit.getPlayer(monster) == null) {
                    say("Охота отменена: не хватает игроков");
                    close();
                    return;
                }
                say("Из глубины поднимается мёртвый город...");
                arena = new Arena(Arena.world(), ThreadLocalRandom.current().nextLong());
                stage = Stage.BUILDING;
            }
            case BUILDING -> {
                if (arena.step()) begin();
            }
            case RUNNING -> run();
            default -> { }
        }
    }

    private static void begin() {
        arena = null;
        stage = Stage.RUNNING;
        World w = Arena.world();
        ticks = Main.cfg().getInt("hunt-minutes") * 1200;
        timer = BossBar.bossBar(Component.empty(), 1, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        hunters.removeIf(u -> Bukkit.getPlayer(u) == null);
        int i = 0;
        for (UUID u : hunters) {
            Player p = Bukkit.getPlayer(u);
            enter(p, Arena.spawn(w, (i % 3 - 1) * 2 + 0.5, 48.5 - i / 3 * 2, 180));
            title(p, "<aqua>Найди и разбей Ядро</aqua>");
            i++;
        }
        if (monster == null) {
            Boss boss = Boss.spawn(Arena.spawn(w, 0.5, -28.5, 0));
            bossId = boss.h.getUniqueId();
            // More hunters, more to chew through.
            double hp = Math.min(1024, 450 + 150 * i);
            Fx.base(boss.h, Attribute.MAX_HEALTH, hp);
            boss.h.setHealth(hp);
            return;
        }
        Player m = Bukkit.getPlayer(monster);
        if (m == null) {
            finish(true);
            return;
        }
        // Form on/off, souls, mass and Core come back exactly as they were.
        m.getPersistentDataContainer().set(BEFORE, PersistentDataType.STRING, Form.num(m, "on", 0) + ";" + Form.souls(m) + ";" + Form.mass(m) + ";" + Form.core(m));
        enter(m, Arena.spawn(w, 0.5, -40.5, 0));
        Form.become(m);
        Form.addSouls(m, 60 + 10 * i);
        title(m, "<dark_red>Они пришли за тобой</dark_red>");
    }

    private static void run() {
        ticks--;
        if (deathAt >= 0 && Bukkit.getCurrentTick() >= deathAt) {
            finish(true);
            return;
        }
        if (ticks % 20 == 0) {
            timer.name(Main.mm("Охотников: " + hunters.size() + "   Осталось " + String.format("%d:%02d", ticks / 1200, ticks / 20 % 60)));
            timer.progress(Math.clamp(ticks / (Main.cfg().getInt("hunt-minutes") * 1200f), 0f, 1f));
            for (Player p : members()) {
                p.showBossBar(timer);
                if (!inArena(p)) {
                    if (isMonster(p)) {
                        finish(true);
                        return;
                    }
                    out(p);
                } else if (p.getY() < 50) p.teleport(Arena.spawn(p.getWorld(), 0.5, 46.5, 180));
            }
        }
        // Once a minute the prey shows through walls for a few seconds, so nobody can hide for the whole hunt.
        if (ticks % 1200 == 0 && monster != null && Bukkit.getPlayer(monster) instanceof Player m) {
            m.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0));
            for (Player p : members()) p.sendMessage(Main.mm("<red>Монстр выдал себя!</red>"));
        }
        if (stage == Stage.RUNNING && (hunters.isEmpty() || ticks <= 0)) finish(false);
    }

    /** A death inside the hunt costs the round, never the inventory. */
    static boolean died(Player p) {
        if (!playing(p)) return false;
        p.setHealth(Fx.max(p));
        if (isMonster(p)) Main.later(1, () -> finish(true));
        else {
            hunters.remove(p.getUniqueId());
            if (timer != null) p.hideBossBar(timer);
            say("<gray>" + p.getName() + " выбывает. Осталось охотников: " + hunters.size() + "</gray>");
            Main.later(1, () -> out(p));
        }
        return true;
    }

    static void bossDied(Boss b) {
        // Time for the fall to play out and for the loot to be picked up.
        if (stage == Stage.RUNNING && b.h.getUniqueId().equals(bossId)) {
            ticks = Math.max(ticks, 600);
            deathAt = Bukkit.getCurrentTick() + 200;
        }
    }

    private static void finish(boolean huntersWon) {
        if (stage != Stage.RUNNING) {
            stop();
            return;
        }
        for (Player p : members()) {
            boolean won = p.getUniqueId().equals(monster) != huntersWon;
            title(p, won ? "<aqua>Победа</aqua>" : "<dark_red>Поражение</dark_red>");
            Fx.sound(p.getLocation(), won ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_WARDEN_DEATH, 1, 1);
            if (won) {
                p.give(new ItemStack(Material.ECHO_SHARD, 4));
                p.giveExp(300);
            }
        }
        say(huntersWon ? "<aqua>Охотники победили: Ядро разбито</aqua>" : "<dark_red>Монстр победил: город снова молчит</dark_red>");
        close();
    }

    private static void close() {
        List<Player> all = members();
        stage = Stage.OFF;
        deathAt = -1;
        arena = null;
        if (timer != null) for (Player p : all) p.hideBossBar(timer);
        all.forEach(Hunt::home);
        World w = Bukkit.getWorld(Arena.NAME);
        int i = 0;
        if (w != null) for (Entity e : w.getEntities()) {
            if (e instanceof Player) continue;
            // Whatever still lies on the ground goes home with the players.
            if (e instanceof Item item && !all.isEmpty()) all.get(i++ % all.size()).give(item.getItemStack());
            e.remove();
        }
        bossId = null;
        monster = null;
        timer = null;
        hunters.clear();
    }

    private static List<Player> members() {
        List<Player> l = new ArrayList<>();
        for (UUID u : hunters) if (Bukkit.getPlayer(u) instanceof Player p) l.add(p);
        if (monster != null && Bukkit.getPlayer(monster) instanceof Player m) l.add(m);
        return l;
    }

    private static void enter(Player p, Location to) {
        Location l = p.getLocation();
        p.getPersistentDataContainer().set(HOME, PersistentDataType.STRING, String.join(";", l.getWorld().getKey().toString(),
            "" + l.getX(), "" + l.getY(), "" + l.getZ(), "" + l.getYaw(), "" + l.getPitch()));
        p.leaveVehicle();
        p.teleport(to);
        p.setHealth(Fx.max(p));
        p.setFoodLevel(20);
    }

    private static void out(Player p) {
        hunters.remove(p.getUniqueId());
        if (timer != null) p.hideBossBar(timer);
        home(p);
    }

    /** Back to where the player came from; also cleans up anyone who logs in inside an arena that is no longer running. */
    private static void home(Player p) {
        var d = p.getPersistentDataContainer();
        String before = d.get(BEFORE, PersistentDataType.STRING), home = d.get(HOME, PersistentDataType.STRING);
        d.remove(BEFORE);
        d.remove(HOME);
        if (before != null) {
            String[] b = before.split(";");
            Form.leave(p);
            Form.put(p, "souls", Double.parseDouble(b[1]));
            if (b[0].equals("1")) {
                Form.put(p, "on", 1);
                Form.put(p, "mass", Double.parseDouble(b[2]));
                Form.core(p, Double.parseDouble(b[3]));
                Form.load(p);
            }
        }
        if (!inArena(p)) return;
        Location to = Bukkit.getWorlds().getFirst().getSpawnLocation();
        if (home != null) {
            String[] h = home.split(";");
            World w = Bukkit.getWorld(NamespacedKey.fromString(h[0]));
            if (w != null) to = new Location(w, Double.parseDouble(h[1]), Double.parseDouble(h[2]), Double.parseDouble(h[3]), Float.parseFloat(h[4]), Float.parseFloat(h[5]));
        }
        p.setFallDistance(0);
        p.setFireTicks(0);
        p.teleport(to);
        p.setHealth(Fx.max(p));
    }

    static void login(Player p) {
        if (!playing(p) && (inArena(p) || p.getPersistentDataContainer().has(HOME))) Main.later(5, () -> { if (p.isOnline()) home(p); });
    }

    static void logout(Player p) {
        if (stage == Stage.OFF) return;
        hunters.remove(p.getUniqueId());
        if (p.getUniqueId().equals(monster)) {
            // The body stays in the arena; login() walks it home next time.
            monster = null;
            Main.later(1, () -> finish(true));
        }
    }

    private static void title(Player p, String s) {
        p.showTitle(Title.title(Main.mm(s), Component.empty()));
    }

    private static void say(String s) {
        Bukkit.broadcast(Main.mm(s));
    }

    private Hunt() {}
}
