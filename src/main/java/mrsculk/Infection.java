package mrsculk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

/** Turning ground into sculk and mobs into allies. */
public final class Infection {
    private static final String OWNER = "mrsculk_owner";

    static boolean corrupt(ServerLevel level, BlockPos pos) {
        if (!Cfg.WORLD_INFECTION.get() || !level.getGameRules().get(GameRules.MOB_GRIEFING) || !level.isLoaded(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (s.is(Blocks.SCULK) || !s.is(BlockTags.SCULK_REPLACEABLE)) return false;
        BlockPos up = pos.above();
        if (level.getBlockState(up).isCollisionShapeFullBlock(level, up)) return false;
        level.setBlock(pos, Blocks.SCULK.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockState(up).isAir() && level.getRandom().nextInt(24) == 0)
            level.setBlock(up, Blocks.SCULK_SENSOR.defaultBlockState(), Block.UPDATE_ALL);
        level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 3, 0.3, 0.05, 0.3, 0.02);
        return true;
    }

    static int corruptArea(ServerLevel level, BlockPos center, int radius) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -2, -radius), center.offset(radius, 1, radius))) {
            double dx = p.getX() - center.getX(), dz = p.getZ() - center.getZ();
            if (dx * dx + dz * dz <= (radius + 0.4) * (radius + 0.4) && corrupt(level, p.immutable())) n++;
        }
        return n;
    }

    public static boolean isInfected(LivingEntity e) {
        return e.getPersistentData().contains(OWNER);
    }

    static UUID owner(LivingEntity e) {
        String s = e.getPersistentData().getStringOr(OWNER, "");
        return s.isEmpty() ? null : UUID.fromString(s);
    }

    static boolean isAllyOf(LivingEntity e, Player p) {
        return e != p && p.getUUID().equals(owner(e));
    }

    static int allies(ServerPlayer p) {
        return p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(96), m -> isAllyOf(m, p)).size();
    }

    static void convert(ServerLevel level, Mob mob, ServerPlayer owner) {
        mob.getPersistentData().putString(OWNER, owner.getStringUUID());
        mob.setPersistenceRequired();
        mob.setTarget(null);
        mob.addEffect(new MobEffectInstance(MrSculk.INFECTION.getHolder().get(), MobEffectInstance.INFINITE_DURATION, 0, false, true));
        mob.setHealth(mob.getMaxHealth());
        level.sendParticles(ParticleTypes.SCULK_SOUL, mob.getX(), mob.getY(0.6), mob.getZ(), 24, 0.4, 0.5, 0.4, 0.04);
        level.playSound(null, mob.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 1.5f, 0.6f);
    }

    /** Works for any mob, passive ones included, so it drives movement and hits itself. */
    static void tickAlly(ServerLevel level, Mob mob) {
        if (mob.tickCount % 10 != 0) return;
        if (!(level.getPlayerByUUID(owner(mob)) instanceof ServerPlayer owner) || !owner.isAlive()) return;
        LivingEntity target = pick(mob, owner, owner.getLastHurtByMob());
        if (target == null) target = pick(mob, owner, owner.getLastHurtMob());
        if (target != null) {
            if (mob.getTarget() != target) mob.setTarget(target);
            mob.getNavigation().moveTo(target, 1.35);
            double reach = mob.getBbWidth() + target.getBbWidth() + 0.8;
            if (mob.tickCount % 20 == 0 && mob.distanceToSqr(target) < reach * reach) {
                var attr = mob.getAttribute(Attributes.ATTACK_DAMAGE);
                target.hurtServer(level, level.damageSources().mobAttack(mob), attr == null ? 3f : (float) Math.max(3, attr.getValue()));
                level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, target.getX(), target.getY(0.5), target.getZ(), 6, 0.3, 0.3, 0.3, 0.03);
            }
            return;
        }
        if (mob.getTarget() != null && !mob.getTarget().isAlive()) mob.setTarget(null);
        double d = mob.distanceToSqr(owner);
        if (d > 32 * 32 && owner.onGround()) mob.teleportTo(owner.getX(), owner.getY(), owner.getZ());
        else if (d > 8 * 8 && mob.getTarget() == null) mob.getNavigation().moveTo(owner, 1.2);
    }

    private static LivingEntity pick(Mob mob, ServerPlayer owner, LivingEntity t) {
        if (t == null || t == mob || t == owner || !t.isAlive() || t.level() != mob.level()) return null;
        if (isAllyOf(t, owner) || mob.distanceToSqr(t) > 28 * 28) return null;
        return t instanceof Player p && (p.isCreative() || p.isSpectator()) ? null : t;
    }

    /** Villagers run, iron golems come for the monster. */
    static void scare(ServerLevel level, LivingEntity monster) {
        if (Cfg.VILLAGERS_FEAR.get())
            for (Villager v : level.getEntitiesOfClass(Villager.class, monster.getBoundingBox().inflate(14), v -> !isInfected(v) && v.hasLineOfSight(monster)))
                v.getBrain().setMemoryWithExpiry(MemoryModuleType.NEAREST_HOSTILE, monster, 60);
        if (Cfg.GOLEMS_HOSTILE.get() && !(monster instanceof Player p && (p.isCreative() || p.isSpectator())))
            for (IronGolem g : level.getEntitiesOfClass(IronGolem.class, monster.getBoundingBox().inflate(24), g -> !isInfected(g) && g.getTarget() == null && g.hasLineOfSight(monster)))
                g.setTarget(monster);
    }

    private Infection() {}
}
