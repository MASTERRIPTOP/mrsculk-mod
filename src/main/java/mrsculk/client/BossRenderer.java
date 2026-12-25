package mrsculk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mrsculk.Boss;
import mrsculk.ClientState;
import mrsculk.Form;
import mrsculk.MrSculk;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

/**
 * The dispatcher hands any AvatarRenderState to the stock player renderer, which would dress the boss as Steve.
 * So the state it sees is a plain holder, and the real humanoid renderer works inside.
 */
final class BossRenderer extends EntityRenderer<Boss, BossRenderer.Holder> {
    static final class Holder extends EntityRenderState {
        final AvatarRenderState body = new SculkModels.BossState();
    }

    private final Body body;

    BossRenderer(EntityRendererProvider.Context c) {
        super(c);
        body = new Body(c);
        shadowRadius = 1.4f;
    }

    @Override
    public Holder createRenderState() {
        return new Holder();
    }

    @Override
    public void extractRenderState(Boss b, Holder s, float partial) {
        super.extractRenderState(b, s, partial);
        body.extractRenderState(b, s.body, partial);
        s.body.lightCoords = s.lightCoords;
    }

    @Override
    public void submit(Holder s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        // While he climbs out, the part still underground stays under it.
        ClientState.View v = ClientState.get(s.body.id);
        float left = v == null ? 0 : v.left(v.state.emerge());
        pose.pushPose();
        pose.translate(0, -s.body.boundingBoxHeight * left / Form.EMERGE_TICKS, 0);
        body.submit(s.body, pose, out, camera);
        pose.popPose();
    }

    // Tentacles reach far past the body, so do not cull by the body alone.
    @Override
    protected AABB getBoundingBoxForCulling(Boss b) {
        return b.getBoundingBox().inflate(8);
    }

    private static final class Body extends LivingEntityRenderer<Boss, AvatarRenderState, PlayerModel> {
        private static final Identifier SKIN = MrSculk.id("textures/entity/boss.png");

        Body(EntityRendererProvider.Context c) {
            super(c, new SculkModels.BossBody(c.bakeLayer(ClientInit.BOSS)), 0.6f);
            addLayer(new SculkLayer(this, c.getModelSet(), true));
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

        @Override
        protected boolean shouldShowName(Boss b, double d) {
            return false;
        }
    }
}
