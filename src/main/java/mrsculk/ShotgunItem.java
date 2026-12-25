package mrsculk;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The hunters' answer to the monster: a spread of shot that is deadly close up and needs a breath between blasts. */
final class ShotgunItem extends Item {
    static final int PELLETS = 8, COOLDOWN = 45;
    static final float PELLET_DAMAGE = 2.5f;
    static final double RANGE = 16, SPREAD = 0.07;

    ShotgunItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResult use(Level level, Player p, InteractionHand hand) {
        ItemStack s = p.getItemInHand(hand);
        if (p.getCooldowns().isOnCooldown(s)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel l && p instanceof ServerPlayer sp) fire(l, sp);
        p.getCooldowns().addCooldown(s, COOLDOWN);
        return InteractionResult.SUCCESS;
    }

    /** Every pellet flies its own way; what several of them reach takes them all as one blow. */
    static void fire(ServerLevel level, ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Map<LivingEntity, Integer> hits = new HashMap<>();
        for (int i = 0; i < PELLETS; i++) {
            Vec3 dir = look.add(p.getRandom().nextGaussian() * SPREAD, p.getRandom().nextGaussian() * SPREAD, p.getRandom().nextGaussian() * SPREAD).normalize();
            Vec3 end = eye.add(dir.scale(RANGE));
            HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
            LivingEntity best = null;
            double near = eye.distanceToSqr(end);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1), e -> e != p && e.isAlive() && !e.isSpectator())) {
                Optional<Vec3> at = e.getBoundingBox().inflate(0.15).clip(eye, end);
                if (at.isPresent() && at.get().distanceToSqr(eye) < near) {
                    near = at.get().distanceToSqr(eye);
                    best = e;
                }
            }
            if (best != null) hits.merge(best, 1, Integer::sum);
            double reach = Math.sqrt(near);
            for (double d = 1.2; d < reach; d += 1.6) {
                Vec3 at = eye.add(dir.scale(d));
                level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
        hits.forEach((e, n) -> {
            e.invulnerableTime = 0;
            e.hurtServer(level, p.damageSources().playerAttack(p), n * PELLET_DAMAGE);
            e.push(look.x * 0.12 * n, 0.05 * n, look.z * 0.12 * n);
            e.hurtMarked = true;
        });
        Vec3 muzzle = eye.add(look.scale(1.1)).add(0, -0.2, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 8, 0.15, 0.15, 0.15, 0.02);
        level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 6, 0.1, 0.1, 0.1, 0.03);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 2.5f, 0.55f);
        p.push(-look.x * 0.3, 0.06, -look.z * 0.3);
        p.hurtMarked = true;
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, TooltipDisplay d, Consumer<Component> out, TooltipFlag f) {
        out.accept(Component.translatable("item.mrsculk.hunter_shotgun.hint").withStyle(ChatFormatting.GRAY));
    }
}
