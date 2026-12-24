package mrsculk;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

final class InfectionEffect extends MobEffect {
    InfectionEffect() {
        super(MobEffectCategory.HARMFUL, 0x0A6C74, ParticleTypes.SCULK_CHARGE_POP);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true; // paced by the entity's own age, because allies carry it forever
    }

    @Override
    public boolean applyEffectTick(ServerLevel level, LivingEntity e, int amplifier) {
        if (e.tickCount % 40 == 0) {
            if (Infection.isInfected(e)) e.heal(1f);
            else e.hurtServer(level, level.damageSources().magic(), 1f + amplifier);
        }
        return true;
    }
}
