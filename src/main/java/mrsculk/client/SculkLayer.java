package mrsculk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mrsculk.ClientState;
import mrsculk.MrSculk;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

final class SculkLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier SKIN = MrSculk.id("textures/entity/sculk_skin.png");
    private static final Identifier SKIN_GLOW = MrSculk.id("textures/entity/sculk_skin_glow.png");
    private static final Identifier BOSS_GLOW = MrSculk.id("textures/entity/boss_glow.png");
    private static final Identifier GROWTH = MrSculk.id("textures/entity/growth.png");
    private static final Identifier GROWTH_GLOW = MrSculk.id("textures/entity/growth_glow.png");

    private final PlayerModel skin;
    private final SculkModels.Growth growth;

    SculkLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models, boolean slim) {
        super(parent);
        skin = new SculkModels.Posed(models.bakeLayer(slim ? ClientInit.SKIN_SLIM : ClientInit.SKIN), slim);
        growth = new SculkModels.Growth(models.bakeLayer(ClientInit.GROWTH));
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState s, float yRot, float xRot) {
        if (s.isInvisible || s.isSpectator || ClientState.get(s.id) == null) return;
        int overlay = LivingEntityRenderer.getOverlayCoords(s, 0);
        boolean boss = s instanceof SculkModels.BossState;
        // The boss's skin is sculk already: nothing is grown over it, and what shines on it is lit on the body itself.
        if (!boss) out.submitModel(skin, s, pose, RenderTypes.entityCutoutNoCull(SKIN), light, overlay, s.outlineColor, null);
        out.submitModel(growth, s, pose, RenderTypes.entityCutoutNoCull(GROWTH), light, overlay, s.outlineColor, null);
        if (boss) out.submitModel(getParentModel(), s, pose, RenderTypes.eyes(BOSS_GLOW), light, overlay, 0, null);
        else out.submitModel(skin, s, pose, RenderTypes.eyes(SKIN_GLOW), light, overlay, 0, null);
        out.submitModel(growth, s, pose, RenderTypes.eyes(GROWTH_GLOW), light, overlay, 0, null);
    }
}
