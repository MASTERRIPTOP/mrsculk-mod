package mrsculk.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Tentacles, Core and ears (and for the boss a whole body) made of item displays riding the owner.
 * Maths is in the client's own model space: sixteenths of a block, y down, -z forward, feet at y 24.
 */
final class Rig {
    static final int NONE = 0, ROAR = 1, SLAM = 2, SONIC = 3, SWIPE = 4, STORM = 5, LEAP = 6, LAND = 7, DEATH = 8;
    static final String TAG = "mrsculk_rig";
    private static final int ARMS = 4, SEGMENTS = 7, STEP = 2;
    private static final float SEG = 5;
    private static final String[] BODY = {"boss_head", "boss_body", "boss_arm_r", "boss_arm_l", "boss_leg_r", "boss_leg_l"};

    private final LivingEntity owner;
    private final boolean boss;
    private final List<ItemDisplay> parts = new ArrayList<>();
    private int next;
    private List<Vector> strike = List.of();
    private long strikeAt = -100, animAt, tick;
    private int anim, flash;
    private double walked;
    private float stride;
    private Location last;
    boolean open;
    /** How far the ribs stand open, 0..1. */
    private float gap;
    /** 1 when wholly under the ground, 0 when standing. */
    float sunk;

    Rig(LivingEntity owner, boolean boss) {
        this.owner = owner;
        this.boss = boss;
        last = owner.getLocation();
        if (boss) for (String m : BODY) add(m);
        add("core");
        add("ribs_l");
        add("ribs_r");
        add("ear_l");
        add("ear_r");
        for (int a = 0; a < ARMS; a++) for (int i = 0; i < SEGMENTS; i++) add(i == 2 || i == 4 || i == 5 ? "seg_ear" : "seg");
        update();
    }

    private void add(String model) {
        parts.add(owner.getWorld().spawn(owner.getLocation(), ItemDisplay.class, d -> {
            d.setItemStack(Items.model(model));
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
            d.setInterpolationDuration(STEP);
            d.setViewRange(boss ? 3 : 1.5f);
            d.setDisplayWidth(16);
            d.setDisplayHeight(16);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        }));
        owner.addPassenger(parts.getLast());
    }

    boolean broken() {
        return parts.stream().anyMatch(d -> !d.isValid() || d.getVehicle() != owner);
    }

    void remove() {
        parts.forEach(Entity::remove);
    }

    void strike(List<Vector> ends) {
        strike = List.copyOf(ends);
        strikeAt = tick;
    }

    void anim(int a) {
        anim = a;
        animAt = tick;
    }

    void flash() {
        flash = 4;
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float hold(float t, float a, float b, float c, float d) {
        return ease((t - a) / (b - a)) * (1 - ease((t - c) / (d - c)));
    }

    private static float lerp(float k, float a, float b) {
        return a + (b - a) * k;
    }

    private static float sin(double x) {
        return (float) Math.sin(x);
    }

    /** Pivot and rotation of one limb. */
    private static final class Bone {
        float x, y, z, rx, ry, rz;

        Bone(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        Matrix4f on(Matrix4f m) {
            return new Matrix4f(m).translate(x, y, z).rotateZ(rz).rotateY(ry).rotateX(rx);
        }

        void to(float k, float ax, float az) {
            rx = lerp(k, rx, ax);
            rz = lerp(k, rz, az);
        }
    }

    void tick() {
        tick++;
        Location now = owner.getLocation();
        if (now.getWorld() == last.getWorld()) walked = lerp(0.35f, (float) walked, (float) Math.min(1, Math.hypot(now.getX() - last.getX(), now.getZ() - last.getZ()) * 4));
        stride += (float) walked * 0.55f;
        last = now;
        if (flash > 0 && --flash % 2 == 0) parts.subList(0, boss ? BODY.length : 0).forEach(d -> d.setGlowing(flash > 0));
        if (tick % STEP == 0) update();
    }

    private void update() {
        next = 0;
        float t = tick, scale = (float) owner.getAttribute(org.bukkit.attribute.Attribute.SCALE).getValue();
        Location at = owner.getLocation();
        float yaw = (float) Math.toRadians(owner.getBodyYaw());
        // Displays sit at the riding point; everything is measured from the feet instead.
        float seat = parts.isEmpty() ? 0 : (float) (parts.getFirst().getY() - at.getY());
        Matrix4f base = new Matrix4f().translate(0, -seat - sunk * (float) owner.getHeight(), 0).rotateY((float) Math.PI - yaw)
            .scale(scale * 0.9375f / 16).rotateZ((float) Math.PI).translate(0, -24.016f, 0);

        Bone root = new Bone(0, 0, 0), head = new Bone(0, 0, 0), body = new Bone(0, 0, 0);
        Bone ar = new Bone(-5, 2, 0), al = new Bone(5, 2, 0), lr = new Bone(-1.9f, 12, 0), ll = new Bone(1.9f, 12, 0);
        head.ry = (float) Math.toRadians(wrap(at.getYaw() - owner.getBodyYaw()));
        head.rx = (float) Math.toRadians(at.getPitch());
        if (boss) act(t, root, head, body, ar, al, lr, ll);
        else if (owner instanceof Player p && p.isSneaking()) {
            body.rx = 0.5f;
            body.y = 3.2f;
            head.y = 4.2f;
        }
        Matrix4f r = root.on(base), b = body.on(r), h = head.on(r);
        if (boss) {
            put(new Matrix4f(h));
            put(new Matrix4f(b));
            put(ar.on(r));
            put(al.on(r));
            put(lr.on(r));
            put(ll.on(r));
        }

        float beat = (float) Math.pow(Math.max(0, sin(t * (open ? 0.6 : 0.22))), 4);
        // Closed, the ribs lie across the Core. When it can be hurt they swing wide and it pushes out between them.
        gap += ((open ? 1 : 0) - gap) * 0.35f;
        put(new Matrix4f(b).translate(0, 5.6f, -1.5f - gap * 1.6f).rotateZ(open ? t * 0.15f : 0.785f).scale(0.8f + gap * 0.5f + beat * (open ? 0.4f : 0.15f)));
        put(new Matrix4f(b).translate(3.6f, 0, -2.1f).rotateY(-1.9f * gap));
        put(new Matrix4f(b).translate(-3.6f, 0, -2.1f).rotateY(1.9f * gap));
        float twitch = sin(t * 0.13) * 0.08f + (float) Math.pow(Math.max(0, sin(t * 0.05)), 20) * 0.4f;
        put(new Matrix4f(h).translate(4, -6.28f, -1).rotateY(-0.12f - twitch * 0.6f));
        put(new Matrix4f(h).translate(-4, -6.28f, -1).rotateY(0.12f + twitch * 0.6f));

        float s = (tick - strikeAt) / 9f;
        float reach = s < 0 || s >= 1 || strike.isEmpty() ? 0 : sin(s * Math.PI), aim = Math.min(1, reach * 2.5f);
        Matrix4f toBody = new Matrix4f(b).invert();
        float w = (float) walked;
        for (int a = 0; a < ARMS; a++) {
            float side = a % 2 == 0 ? -1 : 1, up = a < 2 ? 1 : -1, ph = a * 1.7f;
            float px = side * 2.4f, py = a < 2 ? 2 : 6.5f, pz = 1.6f, k = 1;
            float x = 0.75f * (up > 0 ? 1 : -0.15f) + sin(t * 0.07 + ph) * 0.12f - w * 0.3f;
            float y = side * (0.75f + (float) Math.cos(t * 0.06 + ph) * 0.12f - w * 0.25f);
            if (aim > 0) {
                px = lerp(aim, px, side * (up > 0 ? 6.5f : 9.5f));
                py = lerp(aim, py, up > 0 ? -1.5f : 8);
                Vector end = strike.get(a % strike.size());
                Vector3f d = toBody.transformPosition(new Vector3f((float) (end.getX() - at.getX()), (float) (end.getY() - at.getY()) - seat, (float) (end.getZ() - at.getZ()))).sub(px, py, pz);
                float len = Math.max(0.01f, d.length()), turn = (float) Math.atan2(d.x, d.z);
                if (turn * side < 0) turn += side * 2 * (float) Math.PI;
                if (Math.abs(turn) > 4.5f) turn -= side * 2 * (float) Math.PI;
                x = lerp(aim, x, (float) Math.asin(Math.clamp(-d.y / len, -1, 1)));
                y = lerp(aim, y, turn);
                k = lerp(reach, 1, len / (SEG * SEGMENTS));
            }
            Matrix4f m = new Matrix4f(b).translate(px, py, pz).rotateY(y).rotateX(x);
            for (int i = 0; i < SEGMENTS; i++) {
                if (i > 0) {
                    float q = 1 - aim;
                    m.translate(0, 0, SEG * k)
                        .rotateY(q * (side * (i < 3 ? 0.03f : 0.25f) + (float) Math.cos(t * 0.09 - i * 0.6 + ph) * 0.15f))
                        .rotateX(q * (up * 0.17f + sin(t * 0.11 - i * 0.7 + ph) * 0.17f));
                }
                float thick = lerp(i / (SEGMENTS - 1f), 1.4f, 0.45f);
                put(new Matrix4f(m).scale(thick, thick, k));
            }
        }
    }

    /** Models are authored in limb space around the item centre; the client turns item displays half round, which is undone here. */
    private void put(Matrix4f m) {
        ItemDisplay d = parts.get(next++);
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(STEP);
        d.setTransformationMatrix(m.scale(16).rotateY((float) Math.PI));
    }

    private static float wrap(float a) {
        a %= 360;
        return a > 180 ? a - 360 : a < -180 ? a + 360 : a;
    }

    /** The boss's whole body language. */
    private void act(float age, Bone root, Bone head, Bone body, Bone ar, Bone al, Bone lr, Bone ll) {
        float w = (float) walked, breath = sin(age * 0.09), swing = sin(stride);
        lr.rx = swing * 0.9f * w;
        ll.rx = -swing * 0.9f * w;
        ar.rx = -swing * 0.6f * w - 0.12f + breath * 0.03f;
        al.rx = swing * 0.6f * w - 0.12f - breath * 0.03f;
        ar.rz = 0.16f + breath * 0.04f;
        al.rz = -0.16f - breath * 0.04f;
        head.rx += 0.1f + breath * 0.02f;
        head.rz = sin(age * 0.05) * 0.07f;
        float lean = 0.1f + w * 0.14f, tilt = sin(stride) * 0.09f * w, t = (tick - animAt) / 20f;
        switch (anim) {
            case ROAR -> {
                float k = hold(t, 0, 0.35f, 1.7f, 2.3f), q = sin(t * 60) * 0.05f * k;
                ar.to(k, -0.5f + q, 1.75f);
                al.to(k, -0.5f - q, -1.75f);
                head.rx = lerp(k, head.rx, -0.75f + q);
                lean = lerp(k, lean, t < 0.35f ? 0.3f : -0.28f);
                tilt += q;
            }
            case SLAM -> {
                float up = hold(t, 0, 0.45f, 0.52f, 0.62f), down = hold(t, 0.52f, 0.62f, 0.8f, 1.15f);
                ar.to(up, -3, 0.25f);
                al.to(up, -3, -0.25f);
                ar.to(down, -0.75f, 0.2f);
                al.to(down, -0.75f, -0.2f);
                lean += -0.3f * up + 0.75f * down;
                head.rx += -0.4f * up - 0.35f * down;
                root.y += 3 * down;
            }
            case SONIC -> {
                float c = hold(t, 0, 1.2f, 1.62f, 1.72f), f = hold(t, 1.62f, 1.72f, 2, 2.4f), q = sin(t * 70) * 0.04f * c;
                ar.to(c, 0.9f + q, 0.7f);
                al.to(c, 0.9f - q, -0.7f);
                ar.to(f, -0.3f, 1.3f);
                al.to(f, -0.3f, -1.3f);
                lean += -0.4f * c + 0.45f * f;
                head.rx += 0.3f * c - 0.6f * f;
            }
            case SWIPE -> {
                float back = hold(t, 0, 0.1f, 0.14f, 0.24f), cut = hold(t, 0.14f, 0.24f, 0.3f, 0.6f);
                ar.to(back, -1.7f, 1.2f);
                ar.to(cut, -1.1f, -0.7f);
                al.to(cut, 0.5f, -0.4f);
                root.ry = 0.5f * back - 0.6f * cut;
                lean += 0.25f * cut;
            }
            case STORM -> {
                float k = hold(t, 0, 0.4f, 3.7f, 4.3f), q = sin(t * 9) * 0.15f * k;
                ar.to(k, -0.2f + q, 1.5f + q);
                al.to(k, -0.2f - q, -1.5f + q);
                head.rx = lerp(k, head.rx, -0.5f);
                root.y -= (5 + sin(t * 4) * 1.5f) * k;
                lr.rx = lerp(k, lr.rx, 0.35f);
                ll.rx = lerp(k, ll.rx, 0.1f);
                lean = lerp(k, lean, -0.12f);
            }
            case LEAP -> {
                float k = ease(t / 0.2f);
                ar.to(k, -2.8f, 0.3f);
                al.to(k, -2.8f, -0.3f);
                lr.rx = lerp(k, lr.rx, 0.9f);
                ll.rx = lerp(k, ll.rx, 0.5f);
                lean = lerp(k, lean, 0.35f);
            }
            case LAND -> {
                float k = hold(t, 0, 0.05f, 0.25f, 0.7f);
                ar.to(k, -0.7f, 0.3f);
                al.to(k, -0.7f, -0.3f);
                root.y += 4 * k;
                lean += 0.7f * k;
            }
            case DEATH -> {
                float kneel = ease(t / 1.1f), fall = ease((t - 2.4f) / 0.9f), q = sin(t * 45) * 0.06f * kneel * (1 - fall);
                ar.to(kneel, -0.9f + q, -0.35f);
                al.to(kneel, -0.9f - q, 0.35f);
                lr.rx = lerp(kneel, lr.rx, 1.5f);
                ll.rx = lerp(kneel, ll.rx, 1.5f);
                head.rx = lerp(kneel, head.rx, 0.7f + q);
                root.y += 10 * kneel;
                lean = 0.15f * kneel + 1.35f * fall;
                tilt = q;
            }
            default -> { }
        }
        // Lean around the feet, not the neck.
        root.rx = lean;
        root.rz = tilt;
        root.y += 24 - 24 * (float) (Math.cos(lean) * Math.cos(tilt));
        root.z += -24 * sin(lean);
        root.x += 24 * sin(tilt);
    }
}
