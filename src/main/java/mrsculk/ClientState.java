package mrsculk;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.phys.Vec3;

/** Last word from the server about each player's form. Holds no client classes, so a dedicated server can load it. */
public final class ClientState {
    public static final int STRIKE_MS = 420;

    public static final class View {
        public Net.State state;
        public long at;
        public List<Vec3> strike = List.of();
        public long strikeAt;
        public int anim;
        public long animAt;

        /** Seconds since the current animation began. */
        public float animTime() {
            return (System.currentTimeMillis() - animAt) / 1000f;
        }

        /** Ticks left on a server timer, counted down locally between updates. */
        public float left(int ticks) {
            return Math.max(0, ticks - (System.currentTimeMillis() - at) / 50f);
        }

        private float ribs;
        private long ribsAt;

        /** How far the ribs stand open, 0..1, eased towards where the Core's state wants them. */
        public float ribs(boolean open) {
            long now = System.currentTimeMillis();
            float step = Math.min(1, (now - ribsAt) / 380f);
            ribsAt = now;
            ribs = open ? Math.min(1, ribs + step) : Math.max(0, ribs - step);
            return ribs * ribs * (3 - 2 * ribs);
        }

        /** 0..1 through the current lash, or -1. */
        public float striking() {
            float t = (System.currentTimeMillis() - strikeAt) / (float) STRIKE_MS;
            return t >= 0 && t < 1 && !strike.isEmpty() ? t : -1;
        }
    }

    private static final Map<Integer, View> VIEWS = new ConcurrentHashMap<>();

    static void accept(Net.State s) {
        if (!s.on()) {
            VIEWS.remove(s.entity());
            return;
        }
        View v = VIEWS.computeIfAbsent(s.entity(), i -> new View());
        v.state = s;
        v.at = System.currentTimeMillis();
    }

    static void accept(Net.Strike s) {
        View v = VIEWS.get(s.entity());
        if (v == null) return;
        v.strike = s.ends();
        v.strikeAt = System.currentTimeMillis();
    }

    static void accept(Net.Anim a) {
        View v = VIEWS.get(a.entity());
        if (v == null) return;
        v.anim = a.anim();
        v.animAt = System.currentTimeMillis();
    }

    public static void forget(int entity) {
        VIEWS.remove(entity);
    }

    public static View get(int entity) {
        return VIEWS.get(entity);
    }

    public static void clear() {
        VIEWS.clear();
    }

    private ClientState() {}
}
