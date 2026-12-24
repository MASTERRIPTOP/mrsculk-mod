package mrsculk;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** Weapons grown out of absorbed souls. They crumble in anyone else's hands. */
public final class SoulWeapon extends Item {
    enum Kind {
        BLADE(5f, -2.2f), SCYTHE(6f, -2.8f), MAUL(11f, -3.3f);

        final float damage, speed;

        Kind(float damage, float speed) {
            this.damage = damage;
            this.speed = speed;
        }

        Item.Properties apply(Item.Properties p) {
            return p.sword(ToolMaterial.NETHERITE, damage, speed);
        }
    }

    final Kind kind;

    SoulWeapon(Kind kind, Properties p) {
        super(p);
        this.kind = kind;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity holder, EquipmentSlot slot) {
        if (holder instanceof Player p && !Form.active(p) && !p.getAbilities().instabuild) {
            stack.setCount(0);
            level.playSound(null, p.blockPosition(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1f, 0.7f);
        }
    }

    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity user) {
        super.postHurtEnemy(stack, target, user);
        if (!(user.level() instanceof ServerLevel level) || !(user instanceof Player p)) return;
        switch (kind) {
            case BLADE -> user.heal(1.5f);
            case SCYTHE -> {
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(3))) {
                    if (e == target || e == user || Infection.isAllyOf(e, p)) continue;
                    e.hurtServer(level, level.damageSources().indirectMagic(user, user), 5f);
                }
                level.sendParticles(ParticleTypes.SCULK_SOUL, target.getX(), target.getY(0.5), target.getZ(), 16, 1.5, 0.4, 1.5, 0.03);
            }
            case MAUL -> {
                target.push(0, 0.55, 0);
                target.hurtMarked = true;
                level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, target.getX(), target.getY(), target.getZ(), 30, 0.8, 0.1, 0.8, 0.08);
                level.playSound(null, target.blockPosition(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.PLAYERS, 1f, 0.8f);
            }
        }
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, TooltipDisplay d, Consumer<Component> out, TooltipFlag f) {
        out.accept(Component.translatable(getDescriptionId() + ".hint").withStyle(ChatFormatting.DARK_AQUA));
    }
}
