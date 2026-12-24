package mrsculk.client;

import mrsculk.ClientState;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class SculkModels {
    static LayerDefinition skin(boolean slim) {
        return LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(0.32f), slim), 64, 64);
    }

    /** Core, sensor ears and back tentacles, hung on an otherwise empty player skeleton so they follow every pose. */
    static final class Growth extends PlayerModel {
        static final int ARMS = 4, SEGMENTS = 9;
        static final float SEG = 4f;

        private final ModelPart core, earL, earR;
        private final ModelPart[][] arms = new ModelPart[ARMS][SEGMENTS];

        static LayerDefinition layer() {
            MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
            PartDefinition root = mesh.getRoot();
            root.clearRecursively();
            PartDefinition body = root.getChild("body"), head = root.getChild("head");
            body.addOrReplaceChild("ribs", CubeListBuilder.create()
                .texOffs(32, 0).addBox(-3.5f, 1.5f, -2.9f, 7, 1, 1)
                .texOffs(32, 0).addBox(-3.5f, 7.5f, -2.9f, 7, 1, 1)
                .texOffs(32, 2).addBox(-4f, 2.5f, -2.8f, 1, 5, 1)
                .texOffs(32, 2).addBox(3f, 2.5f, -2.8f, 1, 5, 1), PartPose.ZERO);
            body.addOrReplaceChild("core", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5f, -1.5f, -1.5f, 3, 3, 3), PartPose.offset(0, 5, -2.2f));
            head.addOrReplaceChild("ear_l", CubeListBuilder.create().texOffs(0, 32).addBox(0, -10, 0, 8, 11, 0.01f), PartPose.offset(3.6f, -6, 0));
            head.addOrReplaceChild("ear_r", CubeListBuilder.create().texOffs(0, 32).mirror().addBox(-8, -10, 0, 8, 11, 0.01f), PartPose.offset(-3.6f, -6, 0));
            for (int a = 0; a < ARMS; a++) {
                PartDefinition at = body;
                for (int i = 0; i < SEGMENTS; i++) {
                    float w = Mth.lerp(i / (SEGMENTS - 1f), 2.8f, 0.8f);
                    CubeListBuilder c = CubeListBuilder.create().texOffs(0, 8).addBox(-w / 2, -w / 2, 0, w, w, SEG + 0.3f);
                    // Little sensor ears along the tentacle, as the lore asks.
                    if (i == 3 || i == 5 || i == 7) c.texOffs(20, 8).addBox(-w / 2 - 1.6f, -w / 2 - 2.2f, 1.5f, w + 3.2f, 2.4f, 0.01f);
                    at = at.addOrReplaceChild(i == 0 ? "arm" + a : "seg", c, i == 0
                        ? PartPose.offset(a % 2 == 0 ? -2.4f : 2.4f, a < 2 ? 2f : 6.5f, 1.6f) : PartPose.offset(0, 0, SEG));
                }
            }
            return LayerDefinition.create(mesh, 64, 64);
        }

        Growth(ModelPart root) {
            super(root, false);
            core = body.getChild("core");
            earL = head.getChild("ear_l");
            earR = head.getChild("ear_r");
            for (int a = 0; a < ARMS; a++) {
                ModelPart at = body;
                for (int i = 0; i < SEGMENTS; i++) arms[a][i] = at = at.getChild(i == 0 ? "arm" + a : "seg");
            }
        }

        @Override
        public void setupAnim(AvatarRenderState s) {
            super.setupAnim(s);
            ClientState.View v = ClientState.get(s.id);
            if (v == null) return;
            float t = s.ageInTicks;
            boolean open = v.left(v.state.exposed()) > 0;
            float beat = (float) Math.pow(Math.max(0, Mth.sin(t * (open ? 0.6f : 0.22f))), 4);
            float size = (open ? 1.35f : 0.95f) + beat * (open ? 0.4f : 0.2f);
            core.xScale = core.yScale = core.zScale = size;
            core.zRot = open ? t * 0.15f : 0.785f;

            float twitch = Mth.sin(t * 0.13f) * 0.08f + (float) Math.pow(Math.max(0, Mth.sin(t * 0.05f)), 20) * 0.4f;
            earL.yRot = -0.35f - twitch;
            earR.yRot = 0.35f + twitch;

            float strike = v.striking();
            float reach = strike < 0 ? 0 : Mth.sin(strike * Mth.PI);
            float aim = Math.min(1, reach * 2.5f);
            for (int a = 0; a < ARMS; a++) {
                ModelPart base = arms[a][0];
                float side = a % 2 == 0 ? -1 : 1, up = a < 2 ? 1 : -1, ph = a * 1.7f;
                float walk = Math.min(1, s.walkAnimationSpeed);
                float x = 0.75f * (up > 0 ? 1 : -0.15f) + Mth.sin(t * 0.07f + ph) * 0.12f - walk * 0.3f;
                float y = side * (0.75f + Mth.cos(t * 0.06f + ph) * 0.12f - walk * 0.25f);
                if (aim > 0) {
                    // Slide the roots out past the shoulders, so a lash runs beside the body and not through it.
                    base.x = Mth.lerp(aim, base.x, side * (up > 0 ? 6.5f : 9.5f));
                    base.y = Mth.lerp(aim, base.y, up > 0 ? -1.5f : 8f);
                    Vec3 d = local(s, v.strike.get(a % v.strike.size())).subtract(base.x, base.y, base.z);
                    double len = Math.max(0.01, d.length());
                    base.xRot = Mth.lerp(aim, x, (float) Math.asin(Mth.clamp(-d.y / len, -1, 1)));
                    // Swing round the player's own side instead of through the chest.
                    float yaw = (float) Mth.atan2(d.x, d.z);
                    if (yaw * side < 0) yaw += side * Mth.TWO_PI;
                    if (Math.abs(yaw) > 4.5f) yaw -= side * Mth.TWO_PI;
                    base.yRot = Mth.lerp(aim, y, yaw);
                    base.zScale = Mth.lerp(reach, 1, (float) len / (SEG * SEGMENTS));
                } else {
                    base.xRot = x;
                    base.yRot = y;
                }
                for (int i = 1; i < SEGMENTS; i++) {
                    float k = 1 - aim;
                    // Out and up first, then the tips curl forward over the shoulders.
                    arms[a][i].xRot = k * (up * 0.13f + Mth.sin(t * 0.11f - i * 0.55f + ph) * 0.13f);
                    arms[a][i].yRot = k * (side * (i < 4 ? 0.02f : 0.2f) + Mth.cos(t * 0.09f - i * 0.5f + ph) * 0.12f);
                }
            }
        }

        /** World position to the body's model space, in sixteenths, undoing what the player renderer applies. */
        private static Vec3 local(AvatarRenderState s, Vec3 world) {
            double dx = world.x - s.x, dy = world.y - s.y, dz = world.z - s.z;
            double b = Math.toRadians(s.bodyRot), sin = Math.sin(b), cos = Math.cos(b);
            double forward = -dx * sin + dz * cos, right = -dx * cos - dz * sin;
            double unit = 16 / (0.9375 * s.scale);
            return new Vec3(-right * unit, 24.016 - dy * unit, -forward * unit);
        }
    }

    private SculkModels() {}
}
