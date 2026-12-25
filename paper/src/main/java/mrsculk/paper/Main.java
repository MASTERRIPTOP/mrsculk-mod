package mrsculk.paper;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class Main extends JavaPlugin {
    static Main plugin;
    /** The pack this jar was built with; its hash is baked in, so no other file will do. */
    private static final String PACK = "https://raw.githubusercontent.com/MASTERRIPTOP/mrsculk-mod/v1/paper/pack/mrsculk-pack-2.zip";
    private String packHash = "";

    @Override
    public void onEnable() {
        plugin = this;
        saveDefaultConfig();
        try (InputStream in = getResource("pack.sha1")) {
            packHash = new String(in.readAllBytes()).trim();
        } catch (Exception x) {
            getLogger().warning("No resource pack hash: " + x);
        }
        Items.recipes();
        Bukkit.getPluginManager().registerEvents(new Events(), this);
        Bukkit.getPluginManager().registerEvents(new Blocks(), this);
        Bukkit.getScheduler().runTaskTimer(this, Form::tickAll, 1, 1);
        Bukkit.getScheduler().runTaskTimer(this, Infection::tick, 10, 10);
        Bukkit.getScheduler().runTaskTimer(this, Blocks::beat, 30, 30);
        Bukkit.getScheduler().runTaskTimer(this, Boss::tickAll, 1, 1);
        Bukkit.getScheduler().runTaskTimer(this, Hunt::tick, 1, 1);
        registerCommand("mrsculk", "MrSculk_M", new Cmd());
        Bukkit.getOnlinePlayers().forEach(Form::load);
        getLogger().info("MrSculk " + getPluginMeta().getVersion() + " готов. Сервер: " + Bukkit.getName() + " " + Bukkit.getMinecraftVersion()
            + ", Java " + System.getProperty("java.version") + ". Команда: /mrsculk");
        if (Boolean.getBoolean("mrsculk.test")) {
            try {
                Class.forName("mrsculk.paper.SelfTest").getMethod("start").invoke(null);
            } catch (ReflectiveOperationException x) {
                throw new IllegalStateException(x);
            }
        }
    }

    @Override
    public void onDisable() {
        Hunt.shutdown();
        Boss.shutdown();
        Form.shutdown();
    }

    static NamespacedKey key(String s) {
        return new NamespacedKey("mrsculk", s);
    }

    static FileConfiguration cfg() {
        return plugin.getConfig();
    }

    static Component mm(String s) {
        return MiniMessage.miniMessage().deserialize(s);
    }

    static void later(int ticks, Runnable r) {
        Bukkit.getScheduler().runTaskLater(plugin, r, ticks);
    }

    void sendPack(Player p) {
        String url = getConfig().getString("resource-pack-url", "");
        if (url.isEmpty()) return;
        // A config.yml written by an older version still names the older pack, whose hash this jar does not carry.
        if (url.matches("https://raw\\.githubusercontent\\.com/MASTERRIPTOP/mrsculk-mod/.*/mrsculk-pack-\\d+\\.zip")) url = PACK;
        ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(UUID.nameUUIDFromBytes(url.getBytes()), URI.create(url), packHash);
        p.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(info).required(getConfig().getBoolean("resource-pack-required"))
            .prompt(mm("<dark_aqua>Ресурспак MrSculk_M: щупальца, босс и предметы</dark_aqua>")).build());
    }

    private static final class Cmd implements BasicCommand {
        @Override
        public void execute(CommandSourceStack src, String[] a) {
            CommandSender s = src.getSender();
            Player self = s instanceof Player p ? p : null;
            String sub = a.length == 0 ? "help" : a[0];
            if (self != null && sub.equals("join")) {
                Hunt.join(self);
                return;
            }
            if (self != null && sub.equals("leave")) {
                Hunt.quit(self);
                return;
            }
            if (!s.hasPermission("mrsculk.admin")) {
                s.sendMessage(mm("<gray>/mrsculk join, /mrsculk leave</gray>"));
                return;
            }
            Player target = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : self;
            switch (sub) {
                case "on", "off", "souls", "give" -> {
                    if (target == null) {
                        s.sendMessage(mm("<red>Игрок не найден</red>"));
                        return;
                    }
                    switch (sub) {
                        case "on" -> Form.become(target);
                        case "off" -> Form.leave(target);
                        case "souls" -> {
                            if (a.length > 2 && a[2].matches("\\d{1,6}")) Form.addSouls(target, Integer.parseInt(a[2]) - Form.souls(target));
                        }
                        default -> {
                            var item = a.length > 2 ? Items.byId(a[2]) : null;
                            if (item == null) {
                                s.sendMessage(mm("<gray>/mrsculk give ник " + String.join("|", Items.IDS) + "</gray>"));
                                return;
                            }
                            target.give(item);
                        }
                    }
                    s.sendMessage(mm("<dark_aqua>Готово: " + target.getName() + ", душ " + Form.souls(target) + "</dark_aqua>"));
                }
                case "boss" -> Boss.spawn(src.getLocation());
                case "reload" -> {
                    plugin.reloadConfig();
                    s.sendMessage(mm("<dark_aqua>Настройки перечитаны</dark_aqua>"));
                }
                case "hunt" -> {
                    String how = a.length > 1 ? a[1] : "";
                    Player m = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
                    if (how.equals("stop")) Hunt.stop();
                    else if (how.equals("boss") || how.equals("player") && m != null) {
                        if (!Hunt.open(how.equals("boss") ? null : m, cfg().getInt("hunt-lobby-seconds"))) s.sendMessage(mm("<red>Охота уже идёт</red>"));
                    } else s.sendMessage(mm("<gray>/mrsculk hunt boss | player ник | stop</gray>"));
                }
                default -> s.sendMessage(mm("<dark_aqua>/mrsculk</dark_aqua> <gray>on|off ник, souls ник число, give ник предмет, boss, hunt boss|player ник|stop, reload, join, leave</gray>"));
            }
        }

        @Override
        public Collection<String> suggest(CommandSourceStack src, String[] a) {
            boolean op = src.getSender().hasPermission("mrsculk.admin");
            String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase();
            Stream<String> names = Bukkit.getOnlinePlayers().stream().map(Player::getName);
            Stream<String> all = a.length <= 1 ? (op ? Stream.of("join", "leave", "on", "off", "souls", "give", "boss", "hunt", "reload") : Stream.of("join", "leave"))
                : !op ? Stream.empty()
                : a.length == 2 ? a[0].equals("hunt") ? Stream.of("boss", "player", "stop") : names
                : a[0].equals("give") ? Items.IDS.stream() : a[0].equals("hunt") ? names : Stream.empty();
            return all.filter(x -> x.toLowerCase().startsWith(last)).toList();
        }
    }
}
