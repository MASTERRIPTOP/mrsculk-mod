package mrsculk;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;

/** The hunting ground: a ruined sculk city inside a ring of rock, raised a few chunks per tick. */
final class Arena {
    static final ResourceKey<Level> DIM = ResourceKey.create(Registries.DIMENSION, MrSculk.id("depths"));
    private static final ResourceKey<LootTable> SUPPLIES = ResourceKey.create(Registries.LOOT_TABLE, MrSculk.id("chests/hunt_supplies"));
    private static final int R = 64, N = 129, Y0 = 58, H = 52;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final ServerLevel level;
    private final BlockState[] cells = new BlockState[N * N * H];
    private final int[] top = new int[N * N];
    private final Random r;
    private int chunk;

    Arena(ServerLevel level, long seed) {
        this.level = level;
        r = new Random(seed);
        terrain();
        for (int i = 0; i < 26; i++) house();
        for (int i = 0; i < 24; i++) pillar();
        for (int i = 0; i < 110; i++) lamp();
        for (int z = 18; z < 56; z += 9) for (int side : new int[] {-5, 5}) for (int end : new int[] {-1, 1}) lamp(side, z * end);
        for (int i = 0; i < 40; i++) growth();
    }

    private void put(int x, int y, int z, Block b) {
        put(x, y, z, b.defaultBlockState());
    }

    private void put(int x, int y, int z, BlockState s) {
        if (x < -R || x > R || z < -R || z > R || y < Y0 || y >= Y0 + H) return;
        cells[((x + R) * N + z + R) * H + y - Y0] = s;
    }

    private int top(int x, int z) {
        return top[(Math.clamp(x, -R, R) + R) * N + Math.clamp(z, -R, R) + R];
    }

    private static double wave(double x, double z, double p) {
        return Math.sin(x * 0.071 + p) * Math.cos(z * 0.083 - p) + 0.5 * Math.sin(x * 0.17 - z * 0.13 + p * 2);
    }

    private Block brick() {
        double q = r.nextDouble();
        return q < 0.5 ? Blocks.DEEPSLATE_BRICKS : q < 0.8 ? Blocks.CRACKED_DEEPSLATE_BRICKS : q < 0.9 ? Blocks.DEEPSLATE_TILES : Blocks.COBBLED_DEEPSLATE;
    }

    private void terrain() {
        double p = r.nextDouble() * 6;
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double d = Math.sqrt(x * x + z * z);
                double flat = Math.clamp((d - 15) / 8, 0, 1);
                int h = 65 + (int) Math.round(wave(x, z, p) * 2.4 * flat);
                top[(x + R) * N + z + R] = h;
                boolean wall = d > 59 + wave(x * 2, z * 2, p);
                int cap = wall ? 65 + 26 + (int) (wave(x * 3, z * 3, p + 1) * 6) : h;
                boolean sculk = wave(x * 1.7, z * 1.7, p + 3) > 0.15;
                for (int y = Y0; y < Math.min(cap, Y0 + H); y++)
                    put(x, y, z, y == Y0 ? Blocks.BEDROCK : y == cap - 1 && sculk ? Blocks.SCULK
                        : r.nextInt(6) == 0 ? Blocks.TUFF : r.nextInt(8) == 0 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE);
                if (d > 61) for (int y = Math.min(cap, Y0 + H); y < Y0 + H; y++) put(x, y, z, Blocks.BARRIER);
                // The two old streets that cross at the lab.
                if (!wall && d > 14 && (Math.abs(x) < 3 || Math.abs(z) < 3) && r.nextInt(5) > 0) put(x, h - 1, z, brick());
            }
    }

    private int[] spot(double min, double max) {
        double a = r.nextDouble() * Math.PI * 2, d = min + Math.sqrt(r.nextDouble()) * (max - min);
        return new int[] {(int) (Math.cos(a) * d), (int) (Math.sin(a) * d)};
    }

    private void house() {
        int[] c = spot(20, 50);
        int w = 3 + r.nextInt(3), l = 3 + r.nextInt(4), h = 5 + r.nextInt(6), y = top(c[0], c[1]);
        if (Math.abs(c[0]) < w + 7 || Math.abs(c[1]) < l + 3) return;
        boolean floor2 = h > 7;
        for (int x = -w; x <= w; x++)
            for (int z = -l; z <= l; z++) {
                boolean edge = Math.abs(x) == w || Math.abs(z) == l, corner = Math.abs(x) == w && Math.abs(z) == l;
                for (int k = -3; k < 0; k++) put(c[0] + x, y + k, c[1] + z, k == -1 && !edge ? r.nextInt(4) == 0 ? Blocks.SCULK : Blocks.POLISHED_DEEPSLATE : brick());
                // Ruin: walls lose height unevenly, corners stand longest.
                int stand = corner ? h : h - (int) Math.abs(wave(x * 9 + c[0], z * 9 + c[1], 1) * h * 0.55);
                for (int k = 0; k < h + 1; k++) {
                    boolean door = (x == 0 && Math.abs(z) == l || z == 0 && Math.abs(x) == w) && k < 3;
                    boolean window = edge && !corner && k % 4 == 2 && (x + z) % 3 == 0;
                    if (edge && k < stand && !door && !window) put(c[0] + x, y + k, c[1] + z, corner ? Blocks.POLISHED_BASALT : brick());
                    else if (floor2 && k == 4 && !edge && r.nextInt(5) > 0 && !(x == w - 1)) put(c[0] + x, y + k, c[1] + z, Blocks.DARK_OAK_PLANKS);
                    else put(c[0] + x, y + k, c[1] + z, AIR);
                }
            }
        if (floor2) for (int k = 0; k < 5; k++) for (int q = 0; q <= k; q++) if (k - l + 1 < l) put(c[0] + w - 1, y + q, c[1] - l + 1 + k, brick());
        if (r.nextInt(5) < 3) put(c[0] - w + 1, y, c[1] + l - 1, Blocks.CHEST);
        put(c[0] - w + 1, y, c[1] - l + 1, r.nextBoolean() ? Blocks.SOUL_LANTERN : Blocks.COBWEB);
    }

    private void pillar() {
        int[] c = spot(18, 54);
        if (Math.abs(c[0]) < 8) return; // the avenue where everyone arrives stays open
        int y = top(c[0], c[1]), h = 9 + r.nextInt(16);
        for (int k = -2; k < h; k++) {
            int w = k < 2 || k > h - 3 ? 2 : 1;
            for (int x = -w; x <= w; x++)
                for (int z = -w; z <= w; z++)
                    if (Math.abs(x) + Math.abs(z) <= w + 1 && (k < h - 4 || r.nextInt(3) > 0))
                        put(c[0] + x, y + k, c[1] + z, k == h - 1 || r.nextInt(7) == 0 ? Blocks.SCULK : brick());
        }
    }

    private void lamp() {
        int[] c = spot(16, 56);
        if (Math.abs(c[0]) > 4) lamp(c[0], c[1]);
    }

    private void lamp(int x, int z) {
        int[] c = {x, z};
        int y = top(x, z);
        put(c[0], y - 1, c[1], Blocks.POLISHED_DEEPSLATE);
        put(c[0], y, c[1], Blocks.POLISHED_DEEPSLATE);
        put(c[0], y + 1, c[1], Blocks.CHISELED_DEEPSLATE);
        put(c[0], y + 2, c[1], Blocks.SOUL_LANTERN);
    }

    private void growth() {
        int[] c = spot(16, 56);
        int y = top(c[0], c[1]);
        put(c[0], y - 1, c[1], Blocks.SCULK);
        put(c[0], y, c[1], r.nextInt(3) == 0 ? Blocks.SCULK_CATALYST : Blocks.SCULK_SENSOR);
    }

    /** Places a few chunks; true once the ground is ready. */
    boolean step() {
        int side = 9;
        for (int n = 0; n < 5 && chunk < side * side; n++, chunk++) {
            int cx = chunk / side - 4, cz = chunk % side - 4;
            level.getChunk(cx, cz);
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = Math.max(-R, cx * 16); x <= Math.min(R, cx * 16 + 15); x++)
                for (int z = Math.max(-R, cz * 16); z <= Math.min(R, cz * 16 + 15); z++)
                    for (int y = Y0; y < Y0 + H; y++) {
                        BlockState s = cells[((x + R) * N + z + R) * H + y - Y0];
                        if (s == null) s = AIR;
                        p.set(x, y, z);
                        if (level.getBlockState(p) != s) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                        if (s.is(Blocks.CHEST) && level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity c) {
                            c.clearContent();
                            c.setLootTable(SUPPLIES, level.random.nextLong());
                        }
                    }
        }
        if (chunk < side * side) return false;
        level.getStructureManager().get(MrSculk.id("lab")).ifPresent(t -> {
            BlockPos at = new BlockPos(-8, 64, -7);
            t.placeInWorld(level, at, at, new StructurePlaceSettings(), level.random, Block.UPDATE_CLIENTS);
        });
        return true;
    }

    /** Hunters start on the southern street, the monster at the lab's far side. */
    static Vec3 spawn(ServerLevel level, double x, double z) {
        for (int y = Y0 + H - 1; y > Y0; y--) {
            BlockPos p = BlockPos.containing(x, y, z);
            if (!level.getBlockState(p).isAir() && !level.getBlockState(p).is(Blocks.BARRIER)) return new Vec3(x, y + 1, z);
        }
        return new Vec3(x, 80, z);
    }
}
