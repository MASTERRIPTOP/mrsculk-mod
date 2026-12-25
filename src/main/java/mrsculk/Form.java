package mrsculk;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.BossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** The sculk form itself: its saved state, its body, its Core, and how it dies. */
public final class Form {
    public static final int MAX_MASS = 3;
    static final int EMERGE = 60, EXPOSED = 160;
    public static final int EMERGE_TICKS = EMERGE;
    private static final String KEY = "mrsculk";
    private static final float[] SCALE = {0f, 0.35f, 0.75f, 1.2f};

    /** State that need not survive a restart. */
    static final class Live {
        final int[] cooldown = new int[Abilities.COUNT];
        /** Core, souls and mass, shown with the game's own bar so the mod draws nothing over the HUD itself. */
        final ServerBossEvent bar = new ServerBossEvent(java.util.UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
        int emerge, storm, sinceHurt = 9999;
        boolean dirty = true;
    }

    /** Puts back the form a player had before a hunt changed it. */
    static void restore(ServerPlayer p, CompoundTag saved) {
        p.getPersistentData().put(KEY, saved.copy());
        forget(p);
        body(p);
        if (!active(p)) p.removeEffect(MobEffects.NIGHT_VISION);
        Net.sync(p);
    }

    private static final Map<UUID, Live> LIVE = new HashMap<>();

    static Live live(Player p) {
        return LIVE.computeIfAbsent(p.getUUID(), u -> new Live());
    }

    static void forget(Player p) {
        Live l = LIVE.remove(p.getUUID());
        if (l != null) l.bar.removeAllPlayers();
    }

    static CompoundTag data(Player p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(KEY)) root.put(KEY, new CompoundTag());
        return root.getCompoundOrEmpty(KEY);
    }

    static void copy(Player from, Player to) {
        if (from.getPersistentData().contains(KEY))
            to.getPersistentData().put(KEY, from.getPersistentData().getCompoundOrEmpty(KEY).copy());
    }

    private static CompoundTag sub(CompoundTag d, String key) {
        if (!d.contains(key)) d.put(key, new CompoundTag());
        return d.getCompoundOrEmpty(key);
    }

    public static boolean active(Entity e) {
        return e instanceof Player p && p.getPersistentData().getCompoundOrEmpty(KEY).getBooleanOr("on", false);
    }

    public static int souls(Player p) {
        return data(p).getIntOr("souls", 0);
    }

    public static int mass(Player p) {
        return data(p).getIntOr("mass", 0);
    }

    public static float core(Player p) {
        return Math.min(data(p).getFloatOr("core", Cfg.CORE_HEALTH.get()), Cfg.CORE_HEALTH.get());
    }

    public static int exposed(Player p) {
        return data(p).getIntOr("exposed", 0);
    }

    static void addSouls(Player p, int n) {
        data(p).putInt("souls", Math.clamp(souls(p) + n, 0, Cfg.MAX_SOULS.get()));
        live(p).dirty = true;
    }

    static boolean spend(ServerPlayer p, int cost) {
        if (p.isCreative()) return true;
        if (souls(p) < cost) {
            say(p, Component.translatable("msg.mrsculk.no_souls", cost));
            return false;
        }
        addSouls(p, -cost);
        return true;
    }

    static void say(ServerPlayer p, Component c) {
        p.sendOverlayMessage(c);
    }

    static void sound(ServerPlayer p, SoundEvent s, float volume, float pitch) {
        p.level().playSound(null, p.blockPosition(), s, SoundSource.PLAYERS, volume, pitch);
    }

    // ---- becoming and ceasing to be

    static boolean implant(ServerPlayer p) {
        if (active(p)) {
            if (core(p) >= Cfg.CORE_HEALTH.get()) {
                say(p, Component.translatable("msg.mrsculk.core_full"));
                return false;
            }
            data(p).putFloat("core", Cfg.CORE_HEALTH.get());
            live(p).dirty = true;
            say(p, Component.translatable("msg.mrsculk.core_healed"));
            return true;
        }
        if (!Cfg.allowed(p)) {
            say(p, Component.translatable("msg.mrsculk.rejected"));
            return false;
        }
        become(p);
        p.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 120));
        return true;
    }

    public static void become(ServerPlayer p) {
        CompoundTag d = data(p);
        d.putBoolean("on", true);
        d.putFloat("core", Cfg.CORE_HEALTH.get());
        d.putInt("exposed", 0);
        d.putInt("mass", 0);
        if (souls(p) < 10) d.putInt("souls", 10);
        body(p);
        p.setHealth(p.getMaxHealth());
        ServerLevel level = p.level();
        level.sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY(0.5), p.getZ(), 60, 0.5, 0.9, 0.5, 0.06);
        sound(p, SoundEvents.WARDEN_ROAR, 2f, 0.8f);
        p.sendSystemMessage(Component.translatable("msg.mrsculk.become"));
        Object[] keys = new Object[Abilities.COUNT];
        for (int i = 0; i < keys.length; i++) keys[i] = Component.keybind("key.mrsculk." + i).withStyle(ChatFormatting.AQUA);
        p.sendSystemMessage(Component.translatable("msg.mrsculk.keys", keys).withStyle(ChatFormatting.GRAY));
        Net.sync(p);
    }

    public static void leave(ServerPlayer p) {
        data(p).putBoolean("on", false);
        data(p).putInt("mass", 0);
        data(p).putInt("exposed", 0);
        live(p).bar.removeAllPlayers();
        body(p);
        p.removeEffect(MobEffects.NIGHT_VISION);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        Net.sync(p);
    }

    /** Puts on, or takes off, every attribute the form changes. */
    static void body(ServerPlayer p) {
        boolean on = active(p);
        int m = mass(p);
        var add = AttributeModifier.Operation.ADD_VALUE;
        var mul = AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
        mod(p, Attributes.MAX_HEALTH, on, 20 + 10 * m, add);
        mod(p, Attributes.ATTACK_DAMAGE, on, 3 + 2 * m, add);
        mod(p, Attributes.SCALE, on, SCALE[m], add);
        mod(p, Attributes.STEP_HEIGHT, on, 0.5 + 0.4 * m, add);
        mod(p, Attributes.ENTITY_INTERACTION_RANGE, on, 0.5 + m, add);
        mod(p, Attributes.BLOCK_INTERACTION_RANGE, on, m, add);
        mod(p, Attributes.KNOCKBACK_RESISTANCE, on, 0.3 + 0.2 * m, add);
        mod(p, Attributes.MOVEMENT_SPEED, on, 0.2, mul);
        mod(p, Attributes.JUMP_STRENGTH, on, 0.1 + 0.12 * m, mul);
        mod(p, Attributes.FALL_DAMAGE_MULTIPLIER, on, -0.8, mul);
        mod(p, Attributes.CAMERA_DISTANCE, on, 0.4 * m, mul);
    }

    private static void mod(ServerPlayer p, Holder<Attribute> a, boolean on, double v, AttributeModifier.Operation op) {
        AttributeInstance i = p.getAttribute(a);
        if (i == null) return;
        if (on) i.addOrUpdateTransientModifier(new AttributeModifier(MrSculk.id("form"), v, op));
        else i.removeModifier(MrSculk.id("form"));
    }

    // ---- every tick

    static void tick(ServerPlayer p) {
        Live l = live(p);
        CompoundTag d = data(p);
        ServerLevel level = p.level();
        for (int i = 0; i < l.cooldown.length; i++) if (l.cooldown[i] > 0) l.cooldown[i]--;
        l.sinceHurt++;
        if (l.emerge > 0) {
            l.emerge--;
            p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
            if (p.tickCount % 2 == 0)
                level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.getX(), p.getY() + 0.1, p.getZ(), 10, 0.6, 0.1, 0.6, 0.05);
            if (l.emerge == 0) l.dirty = true;
        }
        if (l.storm > 0) Abilities.tickStorm(p, --l.storm);
        if (p.tickCount % 5 == 0) Infection.scare(level, p);
        int ex = exposed(p);
        if (ex > 0) {
            d.putInt("exposed", ex - 1);
            if (ex % 20 == 0) sound(p, SoundEvents.WARDEN_HEARTBEAT, 2f, 1.3f);
            if (ex == 1) l.dirty = true;
        }
        if (p.tickCount % 20 == 0) second(p, l, d, level);
        if (l.dirty || p.tickCount % 10 == 0) {
            l.dirty = false;
            bar(p, l);
            Net.sync(p);
        }
    }

    private static void bar(ServerPlayer p, Live l) {
        // A respawn makes a new player object; the bar must follow it.
        if (!l.bar.getPlayers().contains(p)) {
            l.bar.removeAllPlayers();
            l.bar.addPlayer(p);
        }
        int ex = exposed(p);
        l.bar.setProgress(Math.clamp(core(p) / Cfg.CORE_HEALTH.get(), 0f, 1f));
        l.bar.setColor(ex > 0 ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.BLUE);
        l.bar.setName(ex > 0 ? Component.translatable("hud.mrsculk.bar_exposed", (ex + 19) / 20, souls(p), mass(p))
            : Component.translatable("hud.mrsculk.bar", souls(p), mass(p)));
    }

    private static void second(ServerPlayer p, Live l, CompoundTag d, ServerLevel level) {
        body(p);
        MobEffectInstance nv = p.getEffect(MobEffects.NIGHT_VISION);
        if (nv == null || nv.endsWithin(300))
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0, true, false, false));
        p.removeEffect(MobEffects.DARKNESS);
        p.removeEffect(MobEffects.BLINDNESS);

        boolean onSculk = level.getBlockState(p.getOnPos()).is(Blocks.SCULK);
        // Hunted, the body mends slower and not at all in the thick of a fight.
        boolean hunted = Hunt.isMonster(p);
        if (p.getHealth() < p.getMaxHealth() && (!hunted || l.sinceHurt > 100)) {
            p.heal(exposed(p) > 0 ? 0.5f : (onSculk ? 4f : 2f) * (hunted ? 0.5f : 1f));
            level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.getX(), p.getY(0.5), p.getZ(), 4, 0.3, 0.5, 0.3, 0.01);
        }
        if (l.sinceHurt > 400 && core(p) < Cfg.CORE_HEALTH.get())
            d.putFloat("core", Math.min(Cfg.CORE_HEALTH.get(), core(p) + 1));
        CompoundTag adapt = sub(d, "adapt");
        for (String k : adapt.keySet().toArray(String[]::new)) {
            float v = adapt.getFloatOr(k, 0) - 0.002f;
            if (v <= 0) adapt.remove(k);
            else adapt.putFloat(k, v);
        }
        int m = mass(p);
        if (m > 0 && p.tickCount % 200 == 0 && !p.isCreative()) {
            if (souls(p) >= m) addSouls(p, -m);
            else setMass(p, m - 1);
        }
    }

    static void setMass(ServerPlayer p, int m) {
        data(p).putInt("mass", Math.clamp(m, 0, MAX_MASS));
        body(p);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        live(p).dirty = true;
    }

    // ---- damage, adaptation, the Core

    /** Before armour: resist what it has met before, and remember this one. */
    static float adapt(ServerPlayer p, DamageSource src, float amount) {
        CompoundTag a = sub(data(p), "adapt");
        String key = src.getMsgId();
        float cap = (float) (Hunt.isMonster(p) ? Math.min(Cfg.MAX_ADAPT.get(), Cfg.HUNT_ADAPT.get()) : Cfg.MAX_ADAPT.get());
        float level = Math.min(cap, a.getFloatOr(key, 0));
        a.putFloat(key, Math.min(cap, level + 0.05f));
        live(p).sinceHurt = 0;
        return amount * (1 - level);
    }

    static float adaptation(Player p, String key) {
        return sub(data(p), "adapt").getFloatOr(key, 0);
    }

    /** Learns a species by killing it: 2% more damage per kill, up to 50%. */
    static float hunterBonus(Player p, LivingEntity victim) {
        return 1 + Math.min(25, sub(data(p), "kills").getIntOr(species(victim), 0)) * 0.02f;
    }

    static void learn(Player p, LivingEntity victim) {
        CompoundTag k = sub(data(p), "kills");
        k.putInt(species(victim), k.getIntOr(species(victim), 0) + 1);
    }

    private static String species(LivingEntity e) {
        return e.getType().getDescriptionId();
    }

    /** After armour. Returns the damage to deal, which is lethal once the Core breaks. */
    static float hitCore(ServerPlayer p, DamageSource src, float amount) {
        if (amount <= 0) return amount;
        ServerLevel level = p.level();
        if (exposed(p) > 0 && src.getEntity() != null && src.getEntity() != p) {
            float core = core(p) - amount;
            data(p).putFloat("core", Math.max(0, core));
            live(p).dirty = true;
            level.sendParticles(ParticleTypes.SONIC_BOOM, p.getX(), p.getY(0.65), p.getZ(), 1, 0, 0, 0, 0);
            sound(p, SoundEvents.AMETHYST_BLOCK_BREAK, 2f, 0.5f);
            if (core <= 0) {
                shatter(p);
                return p.getHealth() + p.getAbsorptionAmount() + 1000f;
            }
        } else if (exposed(p) == 0 && p.getHealth() - amount < p.getMaxHealth() * 0.3f) {
            expose(p, EXPOSED);
        }
        return amount;
    }

    /**
     * Slips totems out of the hands just before a lethal blow lands. Cancelling LivingUseTotemEvent is no good:
     * this Forge then skips death as well, and the player is stuck at zero health.
     */
    static void rejectTotems(ServerPlayer p) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = p.getItemInHand(hand);
            if (!s.has(DataComponents.DEATH_PROTECTION)) continue;
            p.setItemInHand(hand, ItemStack.EMPTY);
            int free = -1;
            for (int i = 35; i >= 0 && free < 0; i--)
                if (i != p.getInventory().getSelectedSlot() && p.getInventory().getItem(i).isEmpty()) free = i;
            if (free >= 0) p.getInventory().setItem(free, s);
            else MrSculk.hand(p, s);
            p.sendSystemMessage(Component.translatable("msg.mrsculk.totem"));
        }
    }

    static void expose(ServerPlayer p, int ticks) {
        data(p).putInt("exposed", ticks);
        live(p).dirty = true;
        sound(p, SoundEvents.WARDEN_TENDRIL_CLICKS, 3f, 0.6f);
        say(p, Component.translatable("msg.mrsculk.exposed"));
    }

    private static void shatter(ServerPlayer p) {
        ServerLevel level = p.level();
        level.sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY(0.6), p.getZ(), 150, 0.6, 0.8, 0.6, 0.15);
        sound(p, SoundEvents.WARDEN_DEATH, 4f, 0.8f);
        if (!Hunt.playing(p)) p.spawnAtLocation(level, new ItemStack(Items.ECHO_SHARD, 3));
        leave(p);
        data(p).putInt("souls", 0);
        level.getServer().getPlayerList().broadcastSystemMessage(
            Component.translatable("msg.mrsculk.shattered", p.getDisplayName()), false);
    }

    /** Instead of dying, sink and rise somewhere close. */
    static void rise(ServerPlayer p) {
        // In a hunt every return costs the Core a quarter, so the prey can be worn down.
        if (Hunt.isMonster(p)) data(p).putFloat("core", Math.max(1, core(p) - Cfg.CORE_HEALTH.get() * 0.25f));
        ServerLevel level = p.level();
        level.sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY(0.4), p.getZ(), 80, 0.6, 0.6, 0.6, 0.08);
        sound(p, SoundEvents.WARDEN_DIG, 2f, 1f);
        p.removeAllEffects();
        p.clearFire();
        p.stopRiding();
        p.fallDistance = 0;
        BlockPos to = burrow(p);
        if (to != null) p.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        p.setHealth(p.getMaxHealth() * 0.5f);
        Infection.corruptArea(level, p.blockPosition().below(), 2);
        live(p).emerge = EMERGE;
        data(p).putInt("exposed", EMERGE + 100);
        sound(p, SoundEvents.WARDEN_EMERGE, 3f, 1f);
        say(p, Component.translatable("msg.mrsculk.rise"));
        Net.sync(p);
    }

    private static BlockPos burrow(ServerPlayer p) {
        ServerLevel level = p.level();
        BlockPos at = p.blockPosition();
        for (int i = 0; i < 40; i++) {
            BlockPos c = at.offset(level.getRandom().nextInt(21) - 10, 5, level.getRandom().nextInt(21) - 10);
            if (!level.isLoaded(c)) continue;
            for (int y = 0; y < 12; y++) {
                BlockPos f = c.below(y);
                AABB box = p.getBoundingBox().move(f.getX() + 0.5 - p.getX(), f.getY() + 0.01 - p.getY(), f.getZ() + 0.5 - p.getZ());
                if (level.getBlockState(f.below()).isCollisionShapeFullBlock(level, f.below())
                    && level.noCollision(p, box) && !level.containsAnyLiquid(box)) return f;
            }
        }
        return null;
    }

    private Form() {}
}
