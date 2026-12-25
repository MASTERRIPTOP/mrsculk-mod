package mrsculk.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.structure.Structure;

/**
 * The hunting ground: a ruined sculk city inside a ring of rock, raised a few chunks per tick in a world of its own.
 * Three levels: catacombs under the streets, the city itself, and a gallery that circles above the roofs.
 */
final class Arena {
    static final String NAME = "mrsculk_hunt";
    private static final int R = 96, N = 2 * R + 1, Y0 = 44, H = 66;
    /** Catacomb floor block, its headroom, and the gallery's deck block. */
    private static final int CF = 48, CH = 6, DECK = 73;
    private static final int[] GRID = {-64, -32, 0, 32, 64};
    /** Anyone below this has fallen out of the world. */
    static final int FLOOR = Y0 + 1;
    /** Bells of the arena that stands now, as {x, y, z}; ringing one opens the monster's Core. */
    static final List<int[]> BELLS = new ArrayList<>();
    private static final BlockData AIR = Material.AIR.createBlockData();

    private final World world;
    private final BlockData[] cells = new BlockData[N * N * H];
    private final int[] top = new int[N * N];
    private final List<int[]> bells = new ArrayList<>();
    private final Random r;
    private int chunk;

    static World world() {
        World w = Bukkit.getWorld(NAME);
        if (w != null) return w;
        w = new WorldCreator(NAME).generateStructures(false).generator(new ChunkGenerator() { }).biomeProvider(new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo i, int x, int y, int z) {
                return Biome.DEEP_DARK;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo i) {
                return List.of(Biome.DEEP_DARK);
            }
        }).createWorld();
        w.setGameRule(GameRules.ADVANCE_TIME, false);
        w.setGameRule(GameRules.ADVANCE_WEATHER, false);
        w.setGameRule(GameRules.SPAWN_MOBS, false);
        w.setTime(18000);
        w.setDifficulty(Difficulty.NORMAL);
        w.setSpawnLocation(0, 80, 70);
        return w;
    }

    Arena(World world, long seed) {
        this.world = world;
        r = new Random(seed);
        terrain();
        catacombs();
        for (int i = 0; i < 56; i++) house();
        for (int i = 0; i < 46; i++) pillar();
        for (int s : new int[] {-1, 1}) {
            flight(32, 8 * s, 0, s);
            flight(-32, 8 * s, 0, s);
            flight(8 * s, 32, s, 0);
            flight(8 * s, -32, s, 0);
        }
        for (int[] g : new int[][] {{64, 0}, {-64, 0}, {0, 64}, {0, -64}, {64, 32}, {-64, -32}, {-32, 64}, {32, -64}}) shaft(g[0] + 3, g[1] + 3);
        gallery();
        for (int i = 0; i < 220; i++) lamp();
        for (int z = 18; z < 86; z += 9)
            for (int side : new int[] {-5, 5})
                for (int end : new int[] {-1, 1}) {
                    lamp(side, z * end);
                    lamp(z * end, side);
                }
        for (int i = 0; i < 90; i++) growth();
        for (int[] b : new int[][] {{24, 24}, {-24, 24}, {-24, -24}, {24, -24}, {59, 34}, {-34, 59}, {-59, -34}, {34, -59}}) bell(b[0], top(b[0], b[1]), b[1]);
        bell(0, CF + 1, 0);
    }

    private void put(int x, int y, int z, Material b) {
        put(x, y, z, b.createBlockData());
    }

    private void put(int x, int y, int z, BlockData s) {
        if (x < -R || x > R || z < -R || z > R || y < Y0 || y >= Y0 + H) return;
        cells[((x + R) * N + z + R) * H + y - Y0] = s;
    }

    private int top(int x, int z) {
        return top[(Math.clamp(x, -R, R) + R) * N + Math.clamp(z, -R, R) + R];
    }

    private static double wave(double x, double z, double p) {
        return Math.sin(x * 0.071 + p) * Math.cos(z * 0.083 - p) + 0.5 * Math.sin(x * 0.17 - z * 0.13 + p * 2);
    }

    private Material brick() {
        double q = r.nextDouble();
        return q < 0.5 ? Material.DEEPSLATE_BRICKS : q < 0.8 ? Material.CRACKED_DEEPSLATE_BRICKS : q < 0.9 ? Material.DEEPSLATE_TILES : Material.COBBLED_DEEPSLATE;
    }

    private void terrain() {
        double p = r.nextDouble() * 6;
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double d = Math.sqrt(x * x + z * z);
                double flat = Math.clamp((d - 15) / 8, 0, 1);
                int h = 65 + (int) Math.round(wave(x, z, p) * 2.4 * flat);
                top[(x + R) * N + z + R] = h;
                boolean wall = d > 90 + wave(x * 2, z * 2, p);
                int cap = wall ? 65 + 26 + (int) (wave(x * 3, z * 3, p + 1) * 6) : h;
                boolean sculk = wave(x * 1.7, z * 1.7, p + 3) > 0.15;
                for (int y = Y0; y < Math.min(cap, Y0 + H); y++)
                    put(x, y, z, y == Y0 ? Material.BEDROCK : y == cap - 1 && sculk ? Material.SCULK
                        : r.nextInt(6) == 0 ? Material.TUFF : r.nextInt(8) == 0 ? Material.COBBLED_DEEPSLATE : Material.DEEPSLATE);
                if (d > 92) for (int y = Math.min(cap, Y0 + H); y < Y0 + H; y++) put(x, y, z, Material.BARRIER);
                // The two old streets that cross at the lab.
                if (!wall && d > 14 && (Math.abs(x) < 3 || Math.abs(z) < 3) && r.nextInt(5) > 0) put(x, h - 1, z, brick());
            }
    }

    private int[] spot(double min, double max) {
        double a = r.nextDouble() * Math.PI * 2, d = min + Math.sqrt(r.nextDouble()) * (max - min);
        return new int[] {(int) (Math.cos(a) * d), (int) (Math.sin(a) * d)};
    }

    private void house() {
        int[] c = spot(20, 82);
        int w = 3 + r.nextInt(3), l = 3 + r.nextInt(4), h = 5 + r.nextInt(6), y = top(c[0], c[1]);
        if (Math.abs(c[0]) < w + 7 || Math.abs(c[1]) < l + 3) return;
        boolean floor2 = h > 7;
        for (int x = -w; x <= w; x++)
            for (int z = -l; z <= l; z++) {
                boolean edge = Math.abs(x) == w || Math.abs(z) == l, corner = Math.abs(x) == w && Math.abs(z) == l;
                for (int k = -3; k < 0; k++) put(c[0] + x, y + k, c[1] + z, k == -1 && !edge ? r.nextInt(4) == 0 ? Material.SCULK : Material.POLISHED_DEEPSLATE : brick());
                // Ruin: walls lose height unevenly, corners stand longest.
                int stand = corner ? h : h - (int) Math.abs(wave(x * 9 + c[0], z * 9 + c[1], 1) * h * 0.55);
                for (int k = 0; k < h + 1; k++) {
                    boolean door = (x == 0 && Math.abs(z) == l || z == 0 && Math.abs(x) == w) && k < 3;
                    boolean window = edge && !corner && k % 4 == 2 && (x + z) % 3 == 0;
                    if (edge && k < stand && !door && !window) put(c[0] + x, y + k, c[1] + z, corner ? Material.POLISHED_BASALT : brick());
                    else if (floor2 && k == 4 && !edge && r.nextInt(5) > 0 && !(x == w - 1)) put(c[0] + x, y + k, c[1] + z, Material.DARK_OAK_PLANKS);
                    else put(c[0] + x, y + k, c[1] + z, AIR);
                }
            }
        if (floor2) for (int k = 0; k < 5; k++) for (int q = 0; q <= k; q++) if (k - l + 1 < l) put(c[0] + w - 1, y + q, c[1] - l + 1 + k, brick());
        if (r.nextInt(5) < 3) put(c[0] - w + 1, y, c[1] + l - 1, Material.CHEST);
        put(c[0] - w + 1, y, c[1] - l + 1, r.nextBoolean() ? Material.SOUL_LANTERN : Material.COBWEB);
    }

    private void pillar() {
        int[] c = spot(18, 84);
        if (Math.abs(c[0]) < 8) return; // the avenue where everyone arrives stays open
        int y = top(c[0], c[1]), h = 9 + r.nextInt(16);
        for (int k = -2; k < h; k++) {
            int w = k < 2 || k > h - 3 ? 2 : 1;
            for (int x = -w; x <= w; x++)
                for (int z = -w; z <= w; z++)
                    if (Math.abs(x) + Math.abs(z) <= w + 1 && (k < h - 4 || r.nextInt(3) > 0))
                        put(c[0] + x, y + k, c[1] + z, k == h - 1 || r.nextInt(7) == 0 ? Material.SCULK : brick());
        }
    }

    private void lamp() {
        int[] c = spot(16, 86);
        if (Math.abs(c[0]) > 4 && Math.abs(c[1]) > 4) lamp(c[0], c[1]);
    }

    private void lamp(int x, int z) {
        int[] c = {x, z};
        int y = top(x, z);
        put(c[0], y - 1, c[1], Material.POLISHED_DEEPSLATE);
        put(c[0], y, c[1], Material.POLISHED_DEEPSLATE);
        put(c[0], y + 1, c[1], Material.CHISELED_DEEPSLATE);
        put(c[0], y + 2, c[1], Material.SOUL_LANTERN);
    }

    private void growth() {
        int[] c = spot(16, 86);
        int y = top(c[0], c[1]);
        put(c[0], y - 1, c[1], Material.SCULK);
        put(c[0], y, c[1], r.nextInt(3) == 0 ? Material.SCULK_CATALYST : Material.SCULK_SENSOR);
    }

    // ---- the level below

    private static int at(int x, int z) {
        return (x + R) * N + z + R;
    }

    /** Wide corridors under the streets, a room at every crossing and a crypt under the lab. */
    private void catacombs() {
        boolean[] open = new boolean[N * N];
        for (int g : GRID)
            for (int t = -78; t <= 78; t++) {
                if (g * g + t * t > 78 * 78) continue;
                for (int w = -2; w <= 2; w++) {
                    open[at(g + w, t)] = true;
                    open[at(t, g + w)] = true;
                }
            }
        for (int gx : GRID)
            for (int gz : GRID) {
                if (gx * gx + gz * gz > 78 * 78) continue;
                int half = gx == 0 && gz == 0 ? 7 : 4;
                for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) open[at(gx + x, gz + z)] = true;
            }
        for (int x = -R + 1; x < R; x++)
            for (int z = -R + 1; z < R; z++) {
                boolean beside = false;
                for (int i = -1; i <= 1 && !beside; i++) for (int k = -1; k <= 1; k++) beside |= open[at(x + i, z + k)];
                if (open[at(x, z)]) {
                    put(x, CF, z, r.nextInt(7) == 0 ? Material.SCULK : r.nextInt(3) == 0 ? Material.DEEPSLATE_TILES : Material.POLISHED_DEEPSLATE);
                    for (int y = CF + 1; y <= CF + CH; y++) put(x, y, z, AIR);
                    put(x, CF + CH + 1, z, brick());
                } else if (beside) {
                    for (int y = CF; y <= CF + CH + 1; y++) put(x, y, z, brick());
                }
            }
        for (int g : GRID)
            for (int t = -72; t <= 72; t += 16) {
                if (g * g + t * t > 76 * 76) continue;
                put(g + 2, CF + 1, t + 8, Material.SOUL_LANTERN);
                put(t + 8, CF + 1, g + 2, Material.SOUL_LANTERN);
            }
        for (int gx : GRID)
            for (int gz : GRID) {
                if (gx * gx + gz * gz > 78 * 78 || gx == 0 && gz == 0) continue;
                put(gx - 3, CF + 1, gz - 3, Material.SOUL_LANTERN);
                put(gx - 3, CF + 1, gz + 3, Material.SOUL_LANTERN);
                if (r.nextInt(5) < 3) put(gx + 3, CF + 1, gz - 3, Material.CHEST);
            }
        for (int x : new int[] {-6, 6}) for (int z : new int[] {-6, 6}) put(x, CF + 1, z, Material.SOUL_LANTERN);
    }

    private static BlockData facing(Material m, int dx, int dz) {
        BlockData d = m.createBlockData();
        ((Directional) d).setFacing(dz > 0 ? BlockFace.SOUTH : dz < 0 ? BlockFace.NORTH : dx > 0 ? BlockFace.EAST : BlockFace.WEST);
        return d;
    }

    /** A flight of stairs from the street into the corridor below; (dx, dz) is the way down. */
    private void flight(int x, int z, int dx, int dz) {
        BlockData step = facing(Material.DEEPSLATE_BRICK_STAIRS, -dx, -dz);
        int y = top(x, z);
        for (int i = 0; y - 1 - i > CF; i++) {
            int sy = y - 1 - i;
            for (int w = -1; w <= 1; w++) {
                int px = x + dx * i + dz * w, pz = z + dz * i + dx * w;
                if (sy <= CF + CH + 1) for (int k = CF + 1; k < sy; k++) put(px, k, pz, brick());
                put(px, sy, pz, step);
                for (int k = sy + 1; k <= sy + 5; k++) put(px, k, pz, AIR);
            }
        }
        lamp(x - dx * 2 + dz * 3, z - dz * 2 + dx * 3);
        lamp(x - dx * 2 - dz * 3, z - dz * 2 - dx * 3);
    }

    /** A narrow well with a ladder, down into a room. */
    private void shaft(int x, int z) {
        BlockData ladder = facing(Material.LADDER, 0, -1);
        int y = top(x, z);
        for (int k = CF + 1; k < y; k++) {
            put(x, k, z, ladder);
            put(x, k, z + 1, brick());
        }
        for (int k = y; k < y + 3; k++) put(x, k, z, AIR);
        put(x, y, z + 1, Material.CHISELED_DEEPSLATE);
        put(x, y + 1, z + 1, Material.SOUL_LANTERN);
    }

    // ---- the level above

    /** A walkway around the city over the rooftops, on pillars, with a ramp from each street. */
    private void gallery() {
        for (int x = -54; x <= 54; x++)
            for (int z = -54; z <= 54; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d >= 49.5 && d < 52.5) {
                    put(x, DECK, z, r.nextInt(30) == 0 ? Material.AIR : r.nextInt(4) == 0 ? Material.DEEPSLATE_TILES : Material.POLISHED_DEEPSLATE);
                    for (int k = 1; k <= 4; k++) put(x, DECK + k, z, AIR);
                } else if (d >= 48.5 && d < 53.5) {
                    put(x, DECK, z, brick());
                    put(x, DECK + 1, z, r.nextInt(3) == 0 ? Material.DEEPSLATE_BRICK_WALL : Material.AIR);
                }
            }
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(15 + 30 * i);
            int cx = (int) Math.round(Math.cos(a) * 51), cz = (int) Math.round(Math.sin(a) * 51);
            for (int y = top(cx, cz) - 2; y < DECK; y++)
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x == 0 || z == 0) put(cx + x, y, cz + z, y % 5 == 0 ? Material.POLISHED_BASALT : brick());
        }
        ramp(0, 1);
        ramp(0, -1);
        ramp(1, 0);
        ramp(-1, 0);
    }

    /** Climbs from the street towards the centre and lands on the gallery; (dx, dz) points outwards. */
    private void ramp(int dx, int dz) {
        BlockData step = facing(Material.DEEPSLATE_BRICK_STAIRS, -dx, -dz);
        int y = top(dx * 60, dz * 60), n = DECK - y;
        // Stairs at y..DECK, then one flat block through the parapet.
        for (int i = 0; i <= n + 1; i++) {
            int d = 54 + n - i, by = Math.min(y + i, DECK);
            for (int w = -1; w <= 1; w++) {
                int px = dx * d + dz * w, pz = dz * d + dx * w;
                for (int k = y - 2; k < by; k++) put(px, k, pz, brick());
                put(px, by, pz, i > n ? Material.POLISHED_DEEPSLATE.createBlockData() : step);
                for (int k = by + 1; k <= by + 4; k++) put(px, k, pz, AIR);
            }
        }
    }

    /** A bell on a plinth, lit so it can be found. */
    private void bell(int x, int y, int z) {
        for (int i = -1; i <= 1; i++)
            for (int k = -1; k <= 1; k++) {
                put(x + i, y - 1, z + k, Material.POLISHED_DEEPSLATE);
                for (int q = 0; q < 4; q++) put(x + i, y + q, z + k, AIR);
            }
        put(x, y, z, Material.CHISELED_DEEPSLATE);
        put(x, y + 1, z, Material.BELL);
        put(x + 1, y, z, Material.SOUL_LANTERN);
        put(x - 1, y, z, Material.SOUL_LANTERN);
        bells.add(new int[] {x, y + 1, z});
    }

    /** Places a few chunks; true once the ground is ready. */
    boolean step() {
        int side = 13;
        for (int n = 0; n < 3 && chunk < side * side; n++, chunk++) {
            int cx = chunk / side - 6, cz = chunk % side - 6;
            world.getChunkAt(cx, cz);
            for (int x = Math.max(-R, cx * 16); x <= Math.min(R, cx * 16 + 15); x++)
                for (int z = Math.max(-R, cz * 16); z <= Math.min(R, cz * 16 + 15); z++)
                    for (int y = Y0; y < Y0 + H; y++) {
                        BlockData s = cells[((x + R) * N + z + R) * H + y - Y0];
                        if (s == null) s = AIR;
                        Block b = world.getBlockAt(x, y, z);
                        // Stairs and ladders also have to face the right way, so those are compared in full.
                        if (s.getMaterial() != b.getType() || s instanceof Directional && !b.getBlockData().matches(s)) b.setBlockData(s, false);
                        if (s.getMaterial() == Material.CHEST && b.getState(false) instanceof Chest c) {
                            c.getInventory().clear();
                            c.setLootTable(Bukkit.getLootTable(Main.key("chests/hunt_supplies")), r.nextLong());
                        }
                    }
        }
        if (chunk < side * side) return false;
        // Nothing of an earlier hunt may be left standing: an old boss beside the new one was a real bug.
        // This runs before the lab goes in, because the lab's two special blocks are entities too.
        for (org.bukkit.entity.Entity e : world.getEntities()) {
            if (e instanceof org.bukkit.entity.Player) continue;
            Boss old = Boss.of(e);
            if (old != null) old.discard();
            else e.remove();
        }
        Structure lab = Bukkit.getStructureManager().loadStructure(Main.key("lab"), false);
        if (lab != null) lab.place(new Location(world, -8, 64, -7), true, StructureRotation.NONE, Mirror.NONE, 0, 1, r);
        BELLS.clear();
        BELLS.addAll(bells);
        return true;
    }

    static Location spawn(World w, double x, double z, float yaw) {
        for (int y = Y0 + H - 1; y > Y0; y--) {
            Block b = w.getBlockAt((int) Math.floor(x), y, (int) Math.floor(z));
            if (!b.getType().isAir() && b.getType() != Material.BARRIER) return new Location(w, x, y + 1, z, yaw, 0);
        }
        return new Location(w, x, 80, z, yaw, 0);
    }
}
