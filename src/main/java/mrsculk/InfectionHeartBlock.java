package mrsculk;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Beats forever and turns natural ground around it into sculk, never past the configured radius. */
final class InfectionHeartBlock extends Block {
    private static final MapCodec<InfectionHeartBlock> CODEC = simpleCodec(InfectionHeartBlock::new);
    private static final int BEAT = 30;

    InfectionHeartBlock(Properties p) {
        super(p);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
        level.scheduleTick(pos, this, BEAT);
    }

    /** The ritual: feed the Heart a Core and he comes. */
    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(MrSculk.CORE.get())) return super.useItemOn(stack, s, level, pos, player, hand, hit);
        if (level instanceof ServerLevel sl) {
            if (!player.getAbilities().instabuild) stack.shrink(1);
            level.removeBlock(pos, false);
            Boss.spawn(sl, pos.getBottomCenter());
        }
        return InteractionResult.SUCCESS;
    }

    // Structure-placed hearts skip onPlace, so a random tick restarts the beat.
    @Override
    protected boolean isRandomlyTicking(BlockState s) {
        return true;
    }

    @Override
    protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, BEAT);
    }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
        int max = Cfg.HEART_RADIUS.get();
        for (int i = 0; i < 6; i++) {
            // Squaring favours the middle, so the patch grows outward instead of appearing as noise.
            double d = r.nextDouble() * r.nextDouble() * max, a = r.nextDouble() * Math.PI * 2;
            BlockPos at = pos.offset((int) Math.round(Math.cos(a) * d), 3, (int) Math.round(Math.sin(a) * d));
            for (int y = 0; y < 8; y++) {
                if (Infection.corrupt(level, at.below(y))) break;
            }
        }
        level.sendParticles(ParticleTypes.SCULK_SOUL, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 2, 0.2, 0.1, 0.2, 0.02);
        if (r.nextInt(3) == 0) level.playSound(null, pos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.8f, 0.7f);
        level.scheduleTick(pos, this, BEAT);
    }
}
