package mrsculk;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/** One hunt at a time: a lobby, the arena, hunters against the monster, and everyone back home with their things. */
final class Hunt {
    private enum Stage { OFF, LOBBY, BUILDING, RUNNING }

    private static final String HOME = "mrsculk_hunt";

    private static Stage stage = Stage.OFF;
    private static final Set<UUID> hunters = new LinkedHashSet<>();
    private static UUID monster;
    private static Boss boss;
    private static Arena arena;
    private static int ticks, joined;
    private static ServerBossEvent timer;

    static boolean open(MinecraftServer s, ServerPlayer asMonster, int lobbySeconds) {
        if (stage != Stage.OFF) return false;
        stage = Stage.LOBBY;
        hunters.clear();
        boss = null;
        monster = asMonster == null ? null : asMonster.getUUID();
        ticks = lobbySeconds * 20;
        say(s, Component.translatable(asMonster == null ? "hunt.mrsculk.open_boss" : "hunt.mrsculk.open_player",
            asMonster == null ? Component.empty() : asMonster.getDisplayName(), lobbySeconds).append(" ")
            .append(Component.translatable("hunt.mrsculk.join_button").withStyle(st -> st.withColor(ChatFormatting.AQUA).withBold(true)
                .withClickEvent(new ClickEvent.RunCommand("/mrsculk join")))));
        return true;
    }

    static void join(ServerPlayer p) {
        if (stage != Stage.LOBBY) p.sendSystemMessage(Component.translatable("hunt.mrsculk.no_lobby"));
        else if (p.getUUID().equals(monster)) p.sendSystemMessage(Component.translatable("hunt.mrsculk.you_are_prey"));
        else if (hunters.add(p.getUUID())) say(p.level().getServer(), Component.translatable("hunt.mrsculk.joined", p.getDisplayName(), hunters.size()));
    }

    /** Leaves the lobby, or walks out of a running hunt. */
    static void quit(ServerPlayer p) {
        MinecraftServer s = p.level().getServer();
        if (p.getUUID().equals(monster)) finish(s, stage == Stage.RUNNING);
        else if (hunters.contains(p.getUUID())) out(p);
        else if (p.level().dimension() == Arena.DIM) home(p);
    }

    static boolean stop(MinecraftServer s) {
        if (stage == Stage.OFF) return false;
        say(s, Component.translatable("hunt.mrsculk.stopped"));
        close(s);
        return true;
    }

    static boolean playing(Entity e) {
        return stage == Stage.RUNNING && (e.getUUID().equals(monster) || hunters.contains(e.getUUID()));
    }

    static boolean isMonster(Entity e) {
        return stage == Stage.RUNNING && e.getUUID().equals(monster);
    }

    static void tick(MinecraftServer s) {
        switch (stage) {
            case LOBBY -> {
                if (--ticks > 0) return;
                hunters.removeIf(u -> s.getPlayerList().getPlayer(u) == null);
                if (hunters.isEmpty() || monster != null && s.getPlayerList().getPlayer(monster) == null) {
                    say(s, Component.translatable("hunt.mrsculk.nobody"));
                    close(s);
                    return;
                }
                say(s, Component.translatable("hunt.mrsculk.building"));
                arena = new Arena(s.getLevel(Arena.DIM), s.overworld().random.nextLong());
                stage = Stage.BUILDING;
            }
            case BUILDING -> {
                if (arena.step()) begin(s);
            }
            case RUNNING -> run(s);
            default -> { }
        }
    }

    private static void begin(MinecraftServer s) {
        arena = null;
        stage = Stage.RUNNING;
        ServerLevel l = s.getLevel(Arena.DIM);
        ticks = Cfg.HUNT_MINUTES.get() * 1200;
        timer = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
        int i = 0;
        for (UUID u : hunters) {
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (p == null) continue;
            enter(p, Arena.spawn(l, (i % 3 - 1) * 2 + 0.5, 48.5 - i / 3 * 2), 180);
            i++;
            title(p, "hunt.mrsculk.title_hunter");
        }
        joined = i;
        hunters.removeIf(u -> s.getPlayerList().getPlayer(u) == null);
        ServerPlayer m = monster == null ? null : s.getPlayerList().getPlayer(monster);
        if (monster != null) {
            if (m == null) {
                finish(s, true);
                return;
            }
            enter(m, Arena.spawn(l, 0.5, -40.5), 0);
            m.getPersistentData().getCompoundOrEmpty(HOME).put("form", Form.data(m).copy());
            Form.become(m);
            Form.addSouls(m, 60 + 10 * joined);
            title(m, "hunt.mrsculk.title_monster");
        } else {
            boss = Boss.spawn(l, Arena.spawn(l, 0.5, -28.5));
            // More hunters, more to chew through.
            var hp = boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            hp.setBaseValue(Math.min(1024, 450 + 150 * joined));
            boss.setHealth(boss.getMaxHealth());
        }
    }

    private static void run(MinecraftServer s) {
        ServerLevel l = s.getLevel(Arena.DIM);
        ticks--;
        if (boss != null && boss.isRemoved() && !boss.isDeadOrDying()) boss = l.getEntity(boss.getUUID()) instanceof Boss b ? b : boss;
        if (ticks % 20 == 0) {
            timer.setName(Component.translatable("hunt.mrsculk.timer", hunters.size(), String.format("%d:%02d", ticks / 1200, ticks / 20 % 60)));
            timer.setProgress(Math.clamp(ticks / (Cfg.HUNT_MINUTES.get() * 1200f), 0f, 1f));
            for (ServerPlayer p : members(s)) {
                timer.addPlayer(p);
                if (p.level().dimension() != Arena.DIM) {
                    if (isMonster(p)) {
                        finish(s, true);
                        return;
                    }
                    out(p);
                } else if (p.getY() < 50) {
                    Vec3 v = Arena.spawn(l, 0.5, 46.5);
                    p.teleportTo(v.x, v.y, v.z);
                }
            }
        }
        // Once a minute the prey shows through walls for a few seconds, so nobody can hide for the whole hunt.
        if (ticks % 1200 == 0 && monster != null && s.getPlayerList().getPlayer(monster) instanceof ServerPlayer m) {
            m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80));
            for (ServerPlayer p : members(s)) p.displayClientMessage(Component.translatable("hunt.mrsculk.seen"), true);
        }
        if (stage == Stage.RUNNING && hunters.isEmpty()) finish(s, false);
        else if (stage == Stage.RUNNING && ticks <= 0) finish(s, false);
    }

    /** A death inside the hunt costs the round, never the inventory. */
    static boolean died(ServerPlayer p) {
        if (!playing(p)) return false;
        MinecraftServer s = p.level().getServer();
        p.setHealth(p.getMaxHealth());
        if (isMonster(p)) {
            later(() -> finish(s, true));
        } else {
            say(s, Component.translatable("hunt.mrsculk.fell", p.getDisplayName(), hunters.size() - 1));
            hunters.remove(p.getUUID());
            later(() -> out(p));
        }
        return true;
    }

    static void bossDied(Boss b) {
        if (stage == Stage.RUNNING && b == boss) {
            MinecraftServer s = b.level().getServer();
            // Time for the fall to play out and for the loot to be picked up.
            ticks = Math.max(ticks, 600);
            deathAt = s.getTickCount() + 200;
        }
    }

    private static int deathAt = -1;
    private static final List<Runnable> LATER = new ArrayList<>();

    /** Moving a player between worlds in the middle of a damage event is unsafe, so it waits for the tick to end. */
    private static void later(Runnable r) {
        LATER.add(r);
    }

    static void flush(MinecraftServer s) {
        if (!LATER.isEmpty()) {
            List<Runnable> now = List.copyOf(LATER);
            LATER.clear();
            now.forEach(Runnable::run);
        }
        if (deathAt >= 0 && s.getTickCount() >= deathAt) {
            deathAt = -1;
            if (stage == Stage.RUNNING) finish(s, true);
        }
        tick(s);
    }

    private static void finish(MinecraftServer s, boolean huntersWon) {
        if (stage != Stage.RUNNING) {
            stop(s);
            return;
        }
        List<ServerPlayer> all = members(s);
        for (ServerPlayer p : all) {
            boolean won = isMonster(p) != huntersWon;
            title(p, won ? "hunt.mrsculk.won" : "hunt.mrsculk.lost");
            p.level().playSound(null, p.blockPosition(), won ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.WARDEN_DEATH, SoundSource.PLAYERS, 1f, 1f);
            if (won) {
                ItemStack prize = new ItemStack(Items.ECHO_SHARD, 4);
                if (!p.getInventory().add(prize)) p.drop(prize, false);
                p.giveExperiencePoints(300);
            }
        }
        say(s, Component.translatable(huntersWon ? "hunt.mrsculk.end_hunters" : "hunt.mrsculk.end_monster"));
        close(s);
    }

    private static void close(MinecraftServer s) {
        List<ServerPlayer> all = members(s);
        stage = Stage.OFF;
        deathAt = -1;
        arena = null;
        if (timer != null) timer.removeAllPlayers();
        timer = null;
        all.forEach(Hunt::home);
        if (boss != null && !boss.isRemoved()) boss.discard();
        ServerLevel l = s.getLevel(Arena.DIM);
        if (l != null) {
            // Copy first: discarding while walking the live list leaves holes in it.
            List<Entity> left = new ArrayList<>();
            for (Entity e : l.getAllEntities()) if (e != null && !(e instanceof Player)) left.add(e);
            int i = 0;
            for (Entity e : left) {
                // Whatever still lies on the ground goes home with the players.
                if (e instanceof ItemEntity item && !all.isEmpty()) {
                    ServerPlayer p = all.get(i++ % all.size());
                    ItemStack s2 = item.getItem().copy();
                    if (!p.getInventory().add(s2)) p.drop(s2, false);
                }
                e.discard();
            }
        }
        boss = null;
        monster = null;
        hunters.clear();
    }

    private static List<ServerPlayer> members(MinecraftServer s) {
        List<ServerPlayer> l = new ArrayList<>();
        for (UUID u : hunters) if (s.getPlayerList().getPlayer(u) instanceof ServerPlayer p) l.add(p);
        if (monster != null && s.getPlayerList().getPlayer(monster) instanceof ServerPlayer m) l.add(m);
        return l;
    }

    private static void enter(ServerPlayer p, Vec3 at, float yaw) {
        CompoundTag t = new CompoundTag();
        t.putString("dim", p.level().dimension().identifier().toString());
        t.putDouble("x", p.getX());
        t.putDouble("y", p.getY());
        t.putDouble("z", p.getZ());
        t.putFloat("yaw", p.getYRot());
        p.getPersistentData().put(HOME, t);
        p.stopRiding();
        p.teleportTo(p.level().getServer().getLevel(Arena.DIM), at.x, at.y, at.z, Set.of(), yaw, 0, true);
        p.setHealth(p.getMaxHealth());
        p.getFoodData().eat(20, 1f);
    }

    private static void out(ServerPlayer p) {
        hunters.remove(p.getUUID());
        if (timer != null) timer.removePlayer(p);
        home(p);
    }

    /** Back to where the player came from; also cleans up anyone who logs in inside an arena that is no longer running. */
    static void home(ServerPlayer p) {
        CompoundTag t = p.getPersistentData().getCompoundOrEmpty(HOME);
        if (t.contains("form")) {
            Form.restore(p, t.getCompoundOrEmpty("form"));
        }
        p.getPersistentData().remove(HOME);
        if (p.level().dimension() != Arena.DIM) return;
        MinecraftServer s = p.level().getServer();
        ServerLevel l = t.contains("dim")
            ? s.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(t.getStringOr("dim", "minecraft:overworld")))) : null;
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.clearFire();
        if (l != null) p.teleportTo(l, t.getDoubleOr("x", 0), t.getDoubleOr("y", 80), t.getDoubleOr("z", 0), Set.of(), t.getFloatOr("yaw", 0), 0, true);
        else p.teleport(TeleportTransition.createDefault(p, TeleportTransition.DO_NOTHING));
        p.setHealth(p.getMaxHealth());
    }

    static void login(ServerPlayer p) {
        if (!playing(p) && (p.level().dimension() == Arena.DIM || p.getPersistentData().contains(HOME))) later(() -> home(p));
    }

    static void logout(ServerPlayer p) {
        MinecraftServer s = p.level().getServer();
        if (stage == Stage.OFF) return;
        boolean prey = p.getUUID().equals(monster);
        hunters.remove(p.getUUID());
        if (prey) {
            // The body stays in the arena; login() walks it home next time.
            monster = null;
            later(() -> finish(s, true));
        }
    }

    private static void title(ServerPlayer p, String key) {
        p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable(key)));
    }

    private static void say(MinecraftServer s, Component c) {
        s.getPlayerList().broadcastSystemMessage(c, false);
    }

    private Hunt() {}
}
