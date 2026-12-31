package dev.poxshapes.creative;

import dev.poxshapes.Generators;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CactusBlock;
import net.minecraft.block.CarpetBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.SugarCaneBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The ground brushes: every step looks at the columns under the brush and works out which blocks change. The top layer
 * (grass, sand, snow ...) stays on top, plants move along, trees stay where they are.
 */
public final class Terrain {
    private Terrain() {}

    public static final int RAISE = 0, LOWER = 1, SMOOTH = 2, FLATTEN = 3, ROUGHEN = 4, PAINT = 5, PLANTS = 6, SCATTER = 7;
    public static final String[] MODES = {"Raise", "Lower", "Smooth", "Flatten", "Roughen", "Paint the ground", "Plants", "Scatter builds"};
    public static final int MAX_RADIUS = 32;
    static final int NONE = Integer.MIN_VALUE;

    /** What stands where (the world, or the plan on top of it). */
    public interface Ground { BlockState at(int x, int y, int z); }

    // ------------------------------------------------------------------ kinds of blocks
    private static final Map<Block, Boolean> NATURAL = new HashMap<>();

    /** Ground the world was made of, not something built. */
    public static boolean natural(BlockState st) {
        return NATURAL.computeIfAbsent(st.getBlock(), b -> {
            BlockState d = b.getDefaultState();
            if (d.isIn(BlockTags.DIRT) || d.isIn(BlockTags.SAND) || d.isIn(BlockTags.BASE_STONE_OVERWORLD) || d.isIn(BlockTags.BASE_STONE_NETHER)
                    || d.isIn(BlockTags.NYLIUM) || d.isIn(BlockTags.ICE) || d.isIn(BlockTags.SNOW) || d.isIn(BlockTags.BADLANDS_TERRACOTTA)) return true;
            String n = Registries.BLOCK.getId(b).getPath();
            return n.endsWith("_ore") || switch (n) {
                case "gravel", "clay", "sandstone", "red_sandstone", "calcite", "dripstone_block", "end_stone", "soul_sand", "soul_soil", "smooth_basalt",
                     "dirt_path", "farmland", "bedrock", "obsidian", "magma_block", "cobblestone", "mossy_cobblestone", "raw_iron_block", "raw_copper_block" -> true;
                default -> false;
            };
        });
    }

    static boolean tree(BlockState st) { return st.isIn(BlockTags.LOGS) || st.isIn(BlockTags.LEAVES); }

    /** Lies or grows on the ground and moves with it. */
    static boolean cover(BlockState st) {
        if (st.isAir() || st.isLiquid()) return false;
        if (st.getBlock() instanceof CarpetBlock || st.getBlock() instanceof SnowBlock) return true;
        return !tree(st) && st.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty();
    }

    /** Grows there (rails, torches and signs do not). */
    static boolean plant(BlockState st) {
        Block b = st.getBlock();
        return !st.isAir() && !st.isLiquid() && !tree(st) && (b instanceof PlantBlock || b instanceof SnowBlock || b instanceof SugarCaneBlock || b instanceof CactusBlock
                || b instanceof CarpetBlock && st.isOf(Blocks.MOSS_CARPET) || st.isReplaceable());
    }

    static boolean solid(BlockState st) { return !st.isAir() && !st.isLiquid() && !tree(st) && !cover(st); }

    static boolean open(BlockState st) { return st.isAir() || st.isLiquid() || cover(st); }

    private static BlockState under(BlockState top) {
        return top.isOf(Blocks.GRASS_BLOCK) || top.isOf(Blocks.PODZOL) || top.isOf(Blocks.MYCELIUM) || top.isOf(Blocks.DIRT_PATH) || top.isOf(Blocks.FARMLAND) || top.isOf(Blocks.SNOW_BLOCK)
                ? Blocks.DIRT.getDefaultState() : top;
    }

    // ================================================================== one stroke
    /** From pressing to letting go. It remembers what it changed, because the world shows it a little later. */
    public static final class Stroke {
        private final Ground world;
        private final Long2ObjectOpenHashMap<BlockState> mine = new Long2ObjectOpenHashMap<>();
        /** Exact height of the columns (parts of blocks add up) and the height they have now. */
        private final Long2DoubleOpenHashMap exact = new Long2DoubleOpenHashMap();
        private final Long2IntOpenHashMap height = new Long2IntOpenHashMap();
        private final LongOpenHashSet used = new LongOpenHashSet();
        private final int from;
        final long seed;
        /** Buildings are left alone: only columns whose top is natural ground. */
        public boolean naturalOnly = true;
        /** The plan on top of a real world: the old top layer stays where it is when it gets covered. */
        public boolean keepOld;
        /** Flatten: to this height (the block's y). */
        public int flat;
        private Changes out;

        public Stroke(Ground world, int y, long seed) { this.world = world; this.from = y; this.flat = y; this.seed = seed; }

        public BlockState at(int x, int y, int z) {
            BlockState m = mine.get(Changes.key(x, y, z));
            return m != null ? m : world.at(x, y, z);
        }

        private void put(int x, int y, int z, BlockState st) {
            if (at(x, y, z) == st) return;
            mine.put(Changes.key(x, y, z), st);
            out.set(x, y, z, st);
        }

        /** The y of the highest ground block of a column, NONE without ground there. */
        public int top(int x, int z) {
            long k = Changes.key(x, 0, z);
            if (height.containsKey(k)) return height.get(k);
            int h = NONE;
            for (int y = from + 40; y >= from - 40; y--) {
                BlockState st = at(x, y, z);
                if (!solid(st)) continue;
                if (!naturalOnly || natural(st)) h = y;
                break;
            }
            height.put(k, h);
            return h;
        }

        private double exact(int x, int z) {
            long k = Changes.key(x, 0, z);
            if (exact.containsKey(k)) return exact.get(k);
            int t = top(x, z);
            return t == NONE ? Double.NaN : t;
        }

        /** 1 in the middle, 0 at the rim. {@code soft} 0 .. 1: how much of the radius fades out. */
        static double fade(double d, double r, double soft) {
            if (d > r) return 0;
            double in = r * (1 - soft);
            if (d <= in || soft <= 0) return 1;
            double t = (r - d) / Math.max(1e-6, r - in);
            return t * t * (3 - 2 * t);
        }

        /**
         * One step of the brush.
         * @param by how much: blocks for Raise / Lower / Roughen / Flatten, 0 .. 1 for Smooth
         */
        public Changes shape(int mode, int cx, int cz, double r, double by, double soft) {
            out = new Changes();
            int n = (int) Math.ceil(r);
            List<int[]> cols = new ArrayList<>();
            List<Double> next = new ArrayList<>();
            for (int dx = -n; dx <= n; dx++) for (int dz = -n; dz <= n; dz++) {
                double f = fade(Math.sqrt(dx * dx + dz * dz), r + 0.3, soft);
                if (f <= 0) continue;
                int x = cx + dx, z = cz + dz;
                double h = exact(x, z);
                if (Double.isNaN(h)) continue;
                double t = switch (mode) {
                    case RAISE -> h + by * f;
                    case LOWER -> h - by * f;
                    case FLATTEN -> h + Math.max(-by * f, Math.min(by * f, flat - h));
                    case ROUGHEN -> h + by * f * (Generators.noise(x * 0.31, 0, z * 0.31, seed) * 1.2 + Generators.noise(x * 0.83, 7, z * 0.83, seed) * 0.5);
                    default -> {
                        double sum = 0, w = 0;
                        for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) {
                            double o = exact(x + a, z + b);
                            if (Double.isNaN(o)) continue;
                            double g = 1.0 / (1 + a * a + b * b);
                            sum += o * g; w += g;
                        }
                        yield w == 0 ? h : h + (sum / w - h) * Math.min(1, by) * f;
                    }
                };
                cols.add(new int[]{x, z});
                next.add(t);
            }
            for (int i = 0; i < cols.size(); i++) {       // after all have been worked out from the old heights
                int[] c = cols.get(i);
                exact.put(Changes.key(c[0], 0, c[1]), (double) next.get(i));
                int now = top(c[0], c[1]), to = (int) Math.round(next.get(i));
                if (to != now) move(c[0], c[1], now, to);
            }
            return out;
        }

        /** Moves the top of a column with its top layer and what grows on it. */
        private void move(int x, int z, int h, int to) {
            BlockState top = at(x, h, z), below = at(x, h - 1, z);
            BlockState soil = under(natural(below) && solid(below) ? below : top);
            BlockState c1 = at(x, h + 1, z), c2 = at(x, h + 2, z);
            if (c1.hasBlockEntity()) return;              // a sign: not with its text
            boolean plant = cover(c1), tall = plant && c1.getBlock() instanceof TallPlantBlock && c2.getBlock() == c1.getBlock();
            BlockState free = Changes.AIR;
            for (int y = h + 1; y <= h + 3; y++) if (at(x, y, z).isLiquid()) { free = at(x, y, z); break; }
            if (to > h) {
                // soil as deep as it was, below that what the ground is made of
                int depth = 1;
                BlockState deep = soil;
                while (depth < 6 && at(x, h - depth, z).getBlock() == soil.getBlock()) depth++;
                if (depth < 6 && solid(at(x, h - depth, z)) && natural(at(x, h - depth, z))) deep = at(x, h - depth, z);
                for (int y = h + 1; y <= to; y++) if (tree(at(x, y, z)) || naturalOnly && solid(at(x, y, z)) && !natural(at(x, y, z))) { to = y - 1; break; }
                if (to <= h) return;
                if (!keepOld) put(x, h, z, to - h < depth ? soil : deep);
                for (int y = h + 1; y < to; y++) put(x, y, z, to - y < depth ? soil : deep);
                put(x, to, z, top);
            } else {
                if (tree(c1)) return;                     // a trunk needs its ground
                for (int y = h; y > to; y--) put(x, y, z, free);
                BlockState n = at(x, to, z);
                if (solid(n) && natural(n) && !keepOld) put(x, to, z, free.isLiquid() ? under(top) : top);
            }
            if (plant) {
                if (to < h) { put(x, h + 1, z, free); if (tall) put(x, h + 2, z, free); }
                if (!keepOld || to < h) {
                    if (open(at(x, to + 1, z))) {
                        put(x, to + 1, z, c1);
                        if (tall) { if (open(at(x, to + 2, z))) put(x, to + 2, z, c2); else put(x, to + 1, z, Changes.AIR); }
                    }
                }
            }
            height.put(Changes.key(x, 0, z), to);
        }

        // -------------------------------------------------------------- paint
        public static final int MASK_GROUND = 0, MASK_SAME = 1, MASK_ALL = 2;

        /** Paints every block the air reaches, inside a ball around the aimed one. {@code share}: how many of them (0 .. 1). */
        public Changes paint(int cx, int cy, int cz, double r, double soft, double share, int mask, Block same, Builds.Fill with) {
            out = new Changes();
            int n = (int) Math.ceil(r);
            for (int dx = -n; dx <= n; dx++) for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) {
                double f = fade(Math.sqrt(dx * dx + dy * dy + dz * dz), r + 0.3, soft) * share;
                if (f <= 0) continue;
                int x = cx + dx, y = cy + dy, z = cz + dz;
                long k = Changes.key(x, y, z);
                if (used.contains(k)) continue;
                BlockState st = at(x, y, z);
                if (st.isAir() || st.isLiquid() || cover(st)) continue;
                if (mask == MASK_GROUND && !natural(st) || mask == MASK_SAME && st.getBlock() != same || mask == MASK_GROUND && tree(st)) continue;
                if (!(open(at(x + 1, y, z)) || open(at(x - 1, y, z)) || open(at(x, y + 1, z)) || open(at(x, y - 1, z)) || open(at(x, y, z + 1)) || open(at(x, y, z - 1)))) continue;
                if (f < 1 && (Generators.hash(x, y, z, seed) + 1) / 2 >= f) continue;
                BlockState w = with.at(x, y, z);
                used.add(k);
                if (w != null && w.getBlock() != st.getBlock()) put(x, y, z, Builds.like(w, st));
            }
            return out;
        }

        // -------------------------------------------------------------- plants
        /** Plants on free ground; {@code set} null takes all plants away. */
        public Changes plants(int cx, int cz, double r, double soft, double share, PlantSet set, net.minecraft.world.WorldView check) {
            out = new Changes();
            int n = (int) Math.ceil(r);
            for (int dx = -n; dx <= n; dx++) for (int dz = -n; dz <= n; dz++) {
                double f = fade(Math.sqrt(dx * dx + dz * dz), r + 0.3, soft);
                if (f <= 0) continue;
                int x = cx + dx, z = cz + dz, h = top(x, z);
                if (h == NONE) continue;
                if (set == null) {
                    for (int y = h + 1; y <= h + 4 && plant(at(x, y, z)); y++) put(x, y, z, Changes.AIR);
                    continue;
                }
                long k = Changes.key(x, 0, z);
                if (used.contains(k) || (Generators.hash(x, 3, z, seed) + 1) / 2 >= f * share || !at(x, h + 1, z).isAir()) continue;
                used.add(k);
                BlockState st = set.pick((Generators.hash(x, 11, z, seed) + 1) / 2);
                if (st == null) continue;
                BlockPos p = new BlockPos(x, h + 1, z);
                try { if (check != null && !st.canPlaceAt(check, p)) continue; } catch (Exception e) { continue; }
                if (st.getBlock() instanceof TallPlantBlock) {
                    if (!at(x, h + 2, z).isAir()) continue;
                    put(x, h + 1, z, st.with(TallPlantBlock.HALF, DoubleBlockHalf.LOWER));
                    put(x, h + 2, z, st.with(TallPlantBlock.HALF, DoubleBlockHalf.UPPER));
                } else put(x, h + 1, z, st);
            }
            return out;
        }

        // -------------------------------------------------------------- scatter
        private final List<int[]> spots = new ArrayList<>();

        /** New places for builds inside the brush, none closer than {@code gap} to another one: {x, y of the ground, z}. */
        public List<int[]> places(int cx, int cz, double r, double gap, Random rnd) {
            List<int[]> l = new ArrayList<>();
            int tries = (int) Math.min(200, 6 + 6 * r * r / Math.max(1, gap * gap));
            for (int i = 0; i < tries; i++) {
                double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * r;
                int x = (int) Math.round(cx + Math.cos(a) * d), z = (int) Math.round(cz + Math.sin(a) * d);
                boolean near = false;
                for (int[] s : spots) if (Math.hypot(s[0] - x, s[2] - z) < gap) { near = true; break; }
                if (near) continue;
                int h = top(x, z);
                if (h == NONE || at(x, h + 1, z).isLiquid()) continue;
                int[] p = {x, h, z};
                spots.add(p);
                l.add(p);
            }
            return l;
        }
    }

    // ================================================================== plants to choose from
    public record PlantSet(String name, String[] ids, int[] weights) {
        BlockState pick(double u) {
            int sum = 0;
            for (int w : weights) sum += w;
            double t = u * sum;
            for (int i = 0; i < ids.length; i++) if ((t -= weights[i]) < 0) return dev.poxshapes.render.BlockStates.parse(ids[i].contains(":") ? ids[i] : "minecraft:" + ids[i]);
            return null;
        }

        static PlantSet of(String name, Object... a) {
            String[] s = new String[a.length / 2];
            int[] w = new int[s.length];
            for (int i = 0; i < s.length; i++) { s[i] = (String) a[2 * i]; w[i] = (Integer) a[2 * i + 1]; }
            return new PlantSet(name, s, w);
        }
    }

    public static final List<PlantSet> SETS = List.of(
            PlantSet.of("Meadow", "short_grass", 60, "tall_grass", 10, "dandelion", 5, "poppy", 4, "oxeye_daisy", 5, "azure_bluet", 5, "cornflower", 4),
            PlantSet.of("Grass", "short_grass", 80, "tall_grass", 20),
            PlantSet.of("Flowers", "dandelion", 10, "poppy", 10, "azure_bluet", 8, "allium", 6, "oxeye_daisy", 8, "cornflower", 8, "red_tulip", 4, "orange_tulip", 4, "white_tulip", 4, "pink_tulip", 4, "lily_of_the_valley", 5, "rose_bush", 2, "peony", 2, "lilac", 2),
            PlantSet.of("Forest floor", "fern", 40, "large_fern", 10, "short_grass", 25, "moss_carpet", 10, "brown_mushroom", 3, "red_mushroom", 2, "lily_of_the_valley", 4, "azalea", 3),
            PlantSet.of("Jungle", "fern", 30, "large_fern", 12, "short_grass", 25, "tall_grass", 10, "azalea", 6, "flowering_azalea", 4, "moss_carpet", 8),
            PlantSet.of("Dry land", "dead_bush", 30, "cactus", 5),
            PlantSet.of("Snow", "snow[layers=1]", 60, "snow[layers=2]", 25, "snow[layers=3]", 8));

    // ================================================================== things to scatter
    /** A boulder: an uneven ball, a third of it in the ground. Places relative to the ground block in its middle. */
    public static List<int[]> rock(double size, long seed) {
        Random r = new Random(seed);
        double rx = size * (0.8 + r.nextDouble() * 0.5), ry = size * (0.6 + r.nextDouble() * 0.4), rz = size * (0.8 + r.nextDouble() * 0.5);
        int n = (int) Math.ceil(Math.max(rx, Math.max(ry, rz)) * 1.3) + 1;
        double up = ry * 0.35;
        List<int[]> l = new ArrayList<>();
        for (int x = -n; x <= n; x++) for (int y = -n; y <= n; y++) for (int z = -n; z <= n; z++) {
            double d = Math.sqrt(x * x / (rx * rx) + (y - up) * (y - up) / (ry * ry) + z * z / (rz * rz));
            if (d < 1 + 0.35 * Generators.noise(x * 0.45, y * 0.45, z * 0.45, seed)) l.add(new int[]{x, y, z});
        }
        return l;
    }
}
