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
    /**
     * The sculk that grows over a player. It has to clear the skin's own second layer everywhere (0.25 on the body
     * and limbs, 0.5 on the head), or the two fight for the same pixels and hair pokes through the growth.
     */
    static LayerDefinition skin(boolean slim) {
        MeshDefinition mesh = PlayerModel.createMesh(new CubeDeformation(0.42f), slim);
        // Replacing the head keeps its "hat" child, which the overlay texture leaves empty.
        mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
            .addBox(-4, -8, -4, 8, 8, 8, new CubeDeformation(0.66f)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Marks a boss, whose whole skeleton is animated here and not by vanilla. */
    static final class BossState extends AvatarRenderState {}

    static class Posed extends PlayerModel {
        Posed(ModelPart root, boolean slim) {
            super(root, slim);
        }

        @Override
        public void setupAnim(AvatarRenderState s) {
            super.setupAnim(s);
            if (s instanceof BossState) act(this, s);
        }
    }

    static final class BossBody extends Posed {
        // He wears MrSculk_M's own skin, which is drawn for the slim-armed model.
        BossBody(ModelPart root) {
            super(root, true);
        }

        static LayerDefinition layer() {
            return LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, true), 64, 64);
        }
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 0 to 1 over [a, b], held, then back to 0 over [c, d]. */
    private static float hold(float t, float a, float b, float c, float d) {
        return ease((t - a) / (b - a)) * (1 - ease((t - c) / (d - c)));
    }

    /** Leans the whole figure around its feet, x forward and z sideways. */
    private static void lean(ModelPart root, float x, float z) {
        root.xRot = x;
        root.zRot = z;
        root.y += 24 - 24 * Mth.cos(x) * Mth.cos(z);
        root.z += -24 * Mth.sin(x);
        root.x += 24 * Mth.sin(z);
    }

    private static void arms(PlayerModel m, float k, float xr, float zr, float xl, float zl) {
        m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, xr);
        m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, zr);
        m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, xl);
        m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, zl);
    }

    private static void act(PlayerModel m, AvatarRenderState s) {
        ClientState.View v = ClientState.get(s.id);
        float age = s.ageInTicks, w = Math.min(1, s.walkAnimationSpeed), stride = s.walkAnimationPos * 0.45f;
        ModelPart root = m.root();
        // Resting: slow breath, hanging heavy arms, a lurching tread.
        float breath = Mth.sin(age * 0.09f);
        m.rightArm.zRot += 0.16f + breath * 0.04f;
        m.leftArm.zRot -= 0.16f + breath * 0.04f;
        m.rightArm.xRot += -0.12f + breath * 0.03f;
        m.leftArm.xRot += -0.12f - breath * 0.03f;
        m.head.xRot += 0.1f + breath * 0.02f;
        m.head.zRot = Mth.sin(age * 0.05f) * 0.07f;
        float leanX = 0.1f + w * 0.14f, leanZ = Mth.sin(stride) * 0.09f * w;
        if (v != null && v.anim != mrsculk.Net.NONE) {
            float t = v.animTime();
            switch (v.anim) {
                case mrsculk.Net.ROAR -> {
                    float k = hold(t, 0, 0.35f, 1.7f, 2.3f), shake = Mth.sin(t * 60) * 0.05f * k;
                    arms(m, k, -0.5f + shake, 1.75f, -0.5f - shake, -1.75f);
                    m.head.xRot = Mth.lerp(k, m.head.xRot, -0.75f + shake);
                    leanX = Mth.lerp(k, leanX, t < 0.35f ? 0.3f : -0.28f);
                    leanZ += shake;
                }
                case mrsculk.Net.SLAM -> {
                    float up = hold(t, 0, 0.45f, 0.52f, 0.62f), down = hold(t, 0.52f, 0.62f, 0.8f, 1.15f);
                    arms(m, up, -3.0f, 0.25f, -3.0f, -0.25f);
                    arms(m, down, -0.75f, 0.2f, -0.75f, -0.2f);
                    leanX += -0.3f * up + 0.75f * down;
                    m.head.xRot += -0.4f * up - 0.35f * down;
                    root.y += 3f * down;
                }
                case mrsculk.Net.SONIC -> {
                    float charge = hold(t, 0, 1.2f, 1.62f, 1.72f), fire = hold(t, 1.62f, 1.72f, 2.0f, 2.4f), shake = Mth.sin(t * 70) * 0.04f * charge;
                    arms(m, charge, 0.9f + shake, 0.7f, 0.9f - shake, -0.7f);
                    arms(m, fire, -0.3f, 1.3f, -0.3f, -1.3f);
                    leanX += -0.4f * charge + 0.45f * fire;
                    m.head.xRot += 0.3f * charge - 0.6f * fire;
                }
                case mrsculk.Net.SWIPE -> {
                    float back = hold(t, 0, 0.1f, 0.14f, 0.24f), cut = hold(t, 0.14f, 0.24f, 0.3f, 0.6f);
                    arms(m, back, -1.7f, 1.2f, 0.3f, -0.3f);
                    arms(m, cut, -1.1f, -0.7f, 0.5f, -0.4f);
                    root.yRot = 0.5f * back - 0.6f * cut;
                    leanX += 0.25f * cut;
                }
                case mrsculk.Net.STORM -> {
                    float k = hold(t, 0, 0.4f, 3.7f, 4.3f), q = Mth.sin(t * 9) * 0.15f * k;
                    arms(m, k, -0.2f + q, 1.5f + q, -0.2f - q, -1.5f + q);
                    m.head.xRot = Mth.lerp(k, m.head.xRot, -0.5f);
                    root.y -= (5 + Mth.sin(t * 4) * 1.5f) * k;
                    m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, 0.35f);
                    m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, 0.1f);
                    leanX = Mth.lerp(k, leanX, -0.12f);
                }
                case mrsculk.Net.LEAP -> {
                    float k = ease(t / 0.2f);
                    arms(m, k, -2.8f, 0.3f, -2.8f, -0.3f);
                    m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, 0.9f);
                    m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, 0.5f);
                    leanX = Mth.lerp(k, leanX, 0.35f);
                }
                case mrsculk.Net.LAND -> {
                    float k = hold(t, 0, 0.05f, 0.25f, 0.7f);
                    arms(m, k, -0.7f, 0.3f, -0.7f, -0.3f);
                    root.y += 4f * k;
                    leanX += 0.7f * k;
                }
                case mrsculk.Net.DEATH -> {
                    float kneel = ease(t / 1.1f), fall = ease((t - 2.4f) / 0.9f), shake = Mth.sin(t * 45) * 0.06f * kneel * (1 - fall);
                    arms(m, kneel, -0.9f + shake, -0.35f, -0.9f - shake, 0.35f); // clutching the Core
                    m.rightLeg.xRot = Mth.lerp(kneel, m.rightLeg.xRot, 1.5f);
                    m.leftLeg.xRot = Mth.lerp(kneel, m.leftLeg.xRot, 1.5f);
                    m.head.xRot = Mth.lerp(kneel, m.head.xRot, 0.7f + shake);
                    root.y += 10 * kneel;
                    leanX = 0.15f * kneel + 1.35f * fall;
                    leanZ = shake;
                }
                default -> { }
            }
        }
        lean(root, leanX, leanZ);
    }

    /** Core, sensor ears and back tentacles, hung on an otherwise empty player skeleton so they follow every pose. */
    static final class Growth extends Posed {
        static final int ARMS = 4, SEGMENTS = 9;
        static final float SEG = 4f;

        /** Root position and rotation of each rib, as in his own model: x, y, z, then degrees about x, y, z. */
        private static final float[][] RIBS = {
            {3.7f, 8.0f, -1.0f, 347, 49, 2}, {-3.3f, 8.7f, -1.4f, 15, 55, 180}, {3.6f, 6.3f, -1.0f, 350, 45, 358}, {-3.3f, 6.9f, -1.4f, 18, 41, 185},
            {3.6f, 4.3f, -1.0f, 353, 44, 345}, {-3.3f, 5.0f, -1.4f, 19, 39, 201}, {3.6f, 2.5f, -1.0f, 351, 57, 333}, {-3.3f, 3.4f, -1.4f, 28, 34, 217}};
        private static final float CURL = 15 * Mth.DEG_TO_RAD;

        private final ModelPart core, earL, earR;
        private final ModelPart[] ribs = new ModelPart[RIBS.length];
        private final ModelPart[][] arms = new ModelPart[ARMS][SEGMENTS];

        static LayerDefinition layer() {
            MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
            PartDefinition root = mesh.getRoot();
            root.clearRecursively();
            PartDefinition body = root.getChild("body"), head = root.getChild("head");
            // MrSculk_M's own ribs: four a side, each a chain of three bones that curls across the Core.
            for (int i = 0; i < RIBS.length; i++) {
                float[] r = RIBS[i];
                PartDefinition root1 = body.addOrReplaceChild("rib" + i, CubeListBuilder.create().texOffs(32, 16).addBox(-0.5f, 0, -1.5f, 1, 1, 1.5f),
                    PartPose.offsetAndRotation(r[0], r[1], r[2] - 1, r[3] * Mth.DEG_TO_RAD, r[4] * Mth.DEG_TO_RAD, r[5] * Mth.DEG_TO_RAD));
                PartDefinition mid = root1.addOrReplaceChild("mid", CubeListBuilder.create().texOffs(40, 16).addBox(-0.4f, -0.4f, -1f, 0.8f, 0.8f, 1.1f),
                    PartPose.offsetAndRotation(0, 0.5f, -1.5f, 0, CURL, 0));
                mid.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(48, 16).addBox(-0.3f, -0.3f, -0.8f, 0.6f, 0.6f, 0.9f),
                    PartPose.offsetAndRotation(0, 0, -1f, 0, CURL, 0));
            }
            body.addOrReplaceChild("core", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5f, -1.5f, -1.5f, 3, 3, 3), PartPose.offset(0, 5.6f, -1.5f));
            // His antlers: a flat sheet each side of the head, front and back drawn separately so both read right.
            head.addOrReplaceChild("ear_l", CubeListBuilder.create().texOffs(0, 32).addBox(0, -5.7f, 0, 10, 10, 0.01f), PartPose.offset(4, -6.28f, -1));
            head.addOrReplaceChild("ear_r", CubeListBuilder.create().texOffs(0, 32).mirror().addBox(-10, -5.7f, 0, 10, 10, 0.01f), PartPose.offset(-4, -6.28f, -1));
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
            for (int i = 0; i < ribs.length; i++) ribs[i] = body.getChild("rib" + i);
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
            // Closed, the ribs lie across the Core. When it can be hurt they swing wide and it pushes out between them.
            float gap = v.ribs(open);
            for (ModelPart rib : ribs) {
                rib.yRot = Mth.lerp(gap, rib.yRot, -0.6f);
                ModelPart mid = rib.getChild("mid");
                mid.yRot = Mth.lerp(gap, CURL, -0.1f);
                mid.getChild("tip").yRot = Mth.lerp(gap, CURL, -0.1f);
            }
            float size = Mth.lerp(gap, 0.8f, 1.3f) + beat * (open ? 0.4f : 0.15f);
            core.xScale = core.yScale = core.zScale = size;
            core.z -= gap * 1.6f;
            core.zRot = open ? t * 0.15f : 0.785f;

            float twitch = Mth.sin(t * 0.13f) * 0.08f + (float) Math.pow(Math.max(0, Mth.sin(t * 0.05f)), 20) * 0.4f;
            earL.xScale = earL.yScale = earR.xScale = earR.yScale = 0.6f;
            earL.yRot = -0.12f - twitch * 0.6f;
            earR.yRot = 0.12f + twitch * 0.6f;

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
