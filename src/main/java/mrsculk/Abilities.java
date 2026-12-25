package mrsculk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ShriekParticleOption;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The six active abilities. Everything is decided on the server; clients only send which key was pressed. */
public final class Abilities {
    public static final int TENTACLE = 0, ECHO = 1, SONIC = 2, MASS = 3, WEAPON = 4, INFECT = 5, STORM = 6, COUNT = 7;
    public static final int[] COOLDOWN = {16, 160, 160, 20, 10, 20, 900};
    private static final double REACH = 16;

    static void use(ServerPlayer p, int id) {
        if (id < 0 || id >= COUNT || !Form.active(p) || !p.isAlive() || p.isSpectator()) return;
        Form.Live l = Form.live(p);
        if (l.emerge > 0) return;
        if (l.cooldown[id] > 0) {
            if (l.cooldown[id] > 10) Form.say(p, Component.translatable("msg.mrsculk.cooldown", Component.translatable("key.mrsculk." + id), (l.cooldown[id] + 19) / 20));
            return;
        }
        boolean done = switch (id) {
            case TENTACLE -> tentacles(p);
            case ECHO -> echo(p);
            case SONIC -> sonic(p);
            case MASS -> mass(p);
            case WEAPON -> weapon(p);
            case STORM -> storm(p);
            default -> infect(p);
        };
        if (done) {
            l.cooldown[id] = COOLDOWN[id];
            l.dirty = true;
        }
    }

    private static float dmg(double v) {
        return (float) (v * Cfg.DAMAGE.get());
    }

    private static boolean hittable(ServerPlayer p, Entity e) {
        return e instanceof LivingEntity le && e != p && le.isAlive() && !Infection.isAllyOf(le, p)
            && !(e instanceof Player o && (o.isCreative() || o.isSpectator() || !p.canHarmPlayer(o)));
    }

    /** Lashes up to four enemies in front and drags them in; with nobody there, grabs a block and pulls itself. */
    private static boolean tentacles(ServerPlayer p) {
        ServerLevel level = p.level();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double reach = REACH + 2 * Form.mass(p);
        List<LivingEntity> hit = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach), e -> {
            if (!hittable(p, e)) return false;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double d = to.length();
            return d < reach && (d < 2.5 || to.scale(1 / d).dot(look) > 0.86) && p.hasLineOfSight(e);
        }));
        List<Vec3> ends = new ArrayList<>();
        if (!hit.isEmpty()) {
            hit.sort(Comparator.comparingDouble(p::distanceToSqr));
            for (LivingEntity e : hit.subList(0, Math.min(4, hit.size()))) {
                Vec3 c = e.getBoundingBox().getCenter();
                ends.add(c);
                e.hurtServer(level, level.damageSources().playerAttack(p), dmg(8 + 2 * Form.mass(p)));
                Vec3 pull = p.position().subtract(e.position());
                double d = pull.length();
                if (d > 2) {
                    e.setDeltaMovement(pull.scale(Math.min(1.6, d * 0.16) / d).add(0, 0.25, 0));
                    MrSculk.jolt(e);
                }
            }
            Form.sound(p, SoundEvents.WARDEN_ATTACK_IMPACT, 1.4f, 1.2f);
        } else {
            HitResult h = level.clip(new ClipContext(eye, eye.add(look.scale(reach + 8)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (h.getType() == HitResult.Type.MISS) return false;
            Vec3 at = h.getLocation();
            for (int i = 0; i < 4; i++) ends.add(at.add((i % 2 - 0.5) * 0.8, (i / 2 - 0.5) * 0.8, 0));
            Vec3 pull = at.subtract(p.position());
            double d = pull.length();
            p.setDeltaMovement(pull.scale(Math.min(2.4, 0.5 + d * 0.13) / Math.max(1, d)).add(0, 0.35, 0));
            MrSculk.jolt(p);
            p.fallDistance = 0;
            Form.sound(p, SoundEvents.SCULK_SHRIEKER_STEP, 1.5f, 0.6f);
        }
        Vec3 chest = p.position().add(0, p.getBbHeight() * 0.7, 0);
        for (Vec3 end : ends) {
            int n = (int) Math.max(4, chest.distanceTo(end) * 2.5);
            for (int i = 1; i <= n; i++) {
                Vec3 at = chest.lerp(end, i / (double) n);
                level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
            }
        }
        Net.strike(p, ends);
        return true;
    }

    // ---- storm: eight seconds of lashing at everything around

    private static boolean storm(ServerPlayer p) {
        if (!Form.spend(p, 30)) return false;
        Form.live(p).storm = 160;
        Form.sound(p, SoundEvents.WARDEN_ROAR, 3f, 0.9f);
        p.level().sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY(0.5), p.getZ(), 90, 1.5, 1, 1.5, 0.1);
        return true;
    }

    static void tickStorm(ServerPlayer p, int left) {
        if (left % 7 != 0) return;
        ServerLevel level = p.level();
        double r = 12 + 2 * Form.mass(p);
        List<LivingEntity> near = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r), e -> hittable(p, e) && p.hasLineOfSight(e)));
        near.sort(Comparator.comparingDouble(p::distanceToSqr));
        List<Vec3> ends = new ArrayList<>();
        for (LivingEntity e : near.subList(0, Math.min(8, near.size()))) {
            ends.add(e.getBoundingBox().getCenter());
            e.hurtServer(level, level.damageSources().playerAttack(p), dmg(7 + Form.mass(p)));
            p.heal(1);
        }
        while (ends.size() < 4) ends.add(p.position().add(level.getRandom().nextGaussian() * 6, level.getRandom().nextDouble() * 3, level.getRandom().nextGaussian() * 6));
        Net.strike(p, ends);
        Form.sound(p, SoundEvents.WARDEN_ATTACK_IMPACT, 1.2f, 1.4f);
    }

    // ---- echolocation

    private record Echo(ServerLevel level, List<Entity> seen, int until) {}

    private static final Map<UUID, Echo> ECHOES = new HashMap<>();

    private static boolean echo(ServerPlayer p) {
        ServerLevel level = p.level();
        endEcho(p);
        List<Entity> seen = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48), e -> e != p && e.isAlive()));
        ECHOES.put(p.getUUID(), new Echo(level, seen, p.tickCount + 200));
        glow(p, seen, true);
        for (int i = 0; i < 3; i++)
            level.sendParticles(new ShriekParticleOption(i * 6), p.getX(), p.getY() + 0.3, p.getZ(), 1, 0, 0, 0, 0);
        Form.sound(p, SoundEvents.SCULK_SHRIEKER_SHRIEK, 1f, 1.5f);
        Form.say(p, Component.translatable("msg.mrsculk.echo", seen.size()));
        return true;
    }

    static void tickEcho(ServerPlayer p) {
        Echo e = ECHOES.get(p.getUUID());
        if (e == null) return;
        if (e.level != p.level() || p.tickCount > e.until || p.tickCount < e.until - 400) endEcho(p);
        else if (p.tickCount % 10 == 0) glow(p, e.seen, true);
    }

    static void endEcho(ServerPlayer p) {
        Echo e = ECHOES.remove(p.getUUID());
        if (e != null && e.level == p.level()) glow(p, e.seen, false);
    }

    /** Outlines entities for this one player only, by sending them a doctored copy of the shared flags. */
    private static void glow(ServerPlayer p, List<Entity> list, boolean on) {
        for (Entity e : list) {
            if (e.isRemoved()) continue;
            int f = (e.isOnFire() ? 1 : 0) | (e.isShiftKeyDown() ? 2 : 0) | (e.isSprinting() ? 8 : 0) | (e.isSwimming() ? 16 : 0)
                | (e.isInvisible() ? 32 : 0) | (on || e.isCurrentlyGlowing() ? 64 : 0)
                | (e instanceof LivingEntity le && le.isFallFlying() ? 128 : 0);
            p.connection.send(new ClientboundSetEntityDataPacket(e.getId(),
                List.of(new SynchedEntityData.DataValue<>(0, EntityDataSerializers.BYTE, (byte) f))));
        }
    }

    // ---- the rest

    private static boolean sonic(ServerPlayer p) {
        if (!Form.spend(p, 6)) return false;
        ServerLevel level = p.level();
        Vec3 from = p.getEyePosition().add(0, -0.3 * p.getScale(), 0), look = p.getLookAngle();
        List<Entity> done = new ArrayList<>();
        for (int i = 1; i <= 22; i++) {
            Vec3 at = from.add(look.scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, true, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(1.3))) {
                if (done.contains(e) || !hittable(p, e)) continue;
                done.add(e);
                e.hurtServer(level, level.damageSources().sonicBoom(p), dmg(18 + 4 * Form.mass(p)));
                e.push(look.x * 1.6, 0.4, look.z * 1.6);
                MrSculk.jolt(e);
            }
        }
        Form.sound(p, SoundEvents.WARDEN_SONIC_BOOM, 3f, 1f);
        return true;
    }

    private static boolean mass(ServerPlayer p) {
        int m = Form.mass(p);
        if (p.isShiftKeyDown() || m >= Form.MAX_MASS) {
            if (m == 0) return false;
            Form.setMass(p, 0);
            Form.sound(p, SoundEvents.SCULK_BLOCK_BREAK, 2f, 0.5f);
            return true;
        }
        if (!Form.spend(p, 5 * (m + 1))) return false;
        Form.setMass(p, m + 1);
        p.heal(10);
        p.level().sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY(0.5), p.getZ(), 40, 0.6, 1, 0.6, 0.05);
        Form.sound(p, SoundEvents.WARDEN_ANGRY, 2f, 0.7f);
        return true;
    }

    private static boolean weapon(ServerPlayer p) {
        ItemStack held = p.getMainHandItem();
        if (held.getItem() instanceof SoulWeapon w) {
            if (p.isShiftKeyDown()) {
                held.setCount(0);
                Form.addSouls(p, 2);
            } else {
                Item next = switch (w.kind) {
                    case BLADE -> MrSculk.SCYTHE.get();
                    case SCYTHE -> MrSculk.MAUL.get();
                    case MAUL -> MrSculk.BLADE.get();
                };
                p.getInventory().setItem(p.getInventory().getSelectedSlot(), new ItemStack(next));
            }
        } else if (held.isEmpty()) {
            if (!Form.spend(p, 4)) return false;
            p.getInventory().setItem(p.getInventory().getSelectedSlot(), new ItemStack(MrSculk.BLADE.get()));
        } else {
            Form.say(p, Component.translatable("msg.mrsculk.free_hand"));
            return false;
        }
        Form.sound(p, SoundEvents.SCULK_CATALYST_BLOOM, 2f, 0.9f);
        return true;
    }

    private static boolean infect(ServerPlayer p) {
        ServerLevel level = p.level();
        if (p.isShiftKeyDown()) {
            if (!Cfg.WORLD_INFECTION.get()) {
                Form.say(p, Component.translatable("msg.mrsculk.infection_off"));
                return false;
            }
            if (!Form.spend(p, 3)) return false;
            Infection.corruptArea(level, p.blockPosition().below(), 4 + Form.mass(p));
            Form.sound(p, SoundEvents.SCULK_BLOCK_SPREAD, 3f, 0.7f);
            return true;
        }
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        LivingEntity best = null;
        double bestDot = 0.93;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(8), e -> hittable(p, e) && p.hasLineOfSight(e))) {
            double dot = e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look);
            if (dot > bestDot) {
                bestDot = dot;
                best = e;
            }
        }
        if (best == null) {
            Form.say(p, Component.translatable("msg.mrsculk.no_target"));
            return false;
        }
        if (best instanceof Mob mob && !Infection.isInfected(mob)) {
            if (mob.getMaxHealth() > 100) {
                Form.say(p, Component.translatable("msg.mrsculk.too_strong"));
                return false;
            }
            if (mob.getMaxHealth() > 24 && mob.getHealth() > mob.getMaxHealth() * 0.5f) {
                Form.say(p, Component.translatable("msg.mrsculk.weaken"));
                return false;
            }
            if (Infection.allies(p) >= Cfg.MAX_ALLIES.get()) {
                Form.say(p, Component.translatable("msg.mrsculk.max_allies"));
                return false;
            }
            if (!Form.spend(p, 2)) return false;
            Infection.convert(level, mob, p);
            Net.strike(p, List.of(mob.getBoundingBox().getCenter()));
            return true;
        }
        if (!Form.spend(p, 2)) return false;
        best.addEffect(new MobEffectInstance(MrSculk.INFECTION.getHolder().get(), 300), p);
        Net.strike(p, List.of(best.getBoundingBox().getCenter()));
        Form.sound(p, SoundEvents.SCULK_BLOCK_SPREAD, 2f, 0.6f);
        return true;
    }

    private Abilities() {}
}
