package mrsculk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mrsculk.Boss;
import mrsculk.MrSculk;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;

final class BossRenderer extends LivingEntityRenderer<Boss, AvatarRenderState, PlayerModel> {
    private static final Identifier SKIN = MrSculk.id("textures/entity/boss.png");

    BossRenderer(EntityRendererProvider.Context c) {
        super(c, new SculkModels.BossBody(c.bakeLayer(ClientInit.BOSS)), 0.6f);
        addLayer(new SculkLayer(this, c.getModelSet(), false));
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new SculkModels.BossState();
    }

    @Override
    public void extractRenderState(Boss b, AvatarRenderState s, float partial) {
        super.extractRenderState(b, s, partial);
        HumanoidMobRenderer.extractHumanoidRenderState(b, s, partial, itemModelResolver);
        s.id = b.getId();
        s.attackTime = 0;
        s.showHat = s.showJacket = s.showLeftPants = s.showRightPants = s.showLeftSleeve = s.showRightSleeve = true;
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState s) {
        return SKIN;
    }

    @Override
    protected void scale(AvatarRenderState s, PoseStack p) {
        p.scale(0.9375f, 0.9375f, 0.9375f);
    }

    // He kneels and falls by his own animation instead of tipping over.
    @Override
    protected float getFlipDegrees() {
        return 0;
    }

    // Tentacles reach far past the body, so do not cull by the body alone.
    @Override
    protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(Boss b) {
        return b.getBoundingBox().inflate(8);
    }

    @Override
    protected boolean shouldShowName(Boss b, double d) {
        return false;
    }
}
