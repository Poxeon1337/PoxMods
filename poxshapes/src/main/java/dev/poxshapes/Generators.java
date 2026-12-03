package dev.poxshapes;

import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import dev.poxshapes.shape.Voxels;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.ToIntBiFunction;
import java.util.function.ToIntFunction;

/**
 * Generators that turn something into a blueprint: pixel art / map art from a picture, a block mix or gradient
 * over a shape, a path through clicked points, and a shape laid over the terrain. The results are normal
 * blueprints, placed where they belong, so all guide features work on them.
 */
public final class Generators {
    private Generators() {}

    /** World height of the lowest block of the blueprint made last (its origin y). */
    public static int lastY;

    // ================================================================== colour blocks
    /** id, texture colour (for standing pixel art), map colour (for map art). */
    record CB(String id, int tex, int map) {}

    static final String[] DYES = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    static final int[] WOOL = {0xE9ECEC, 0xF07613, 0xBD44B3, 0x3AAFD9, 0xF8C627, 0x70B919, 0xED8DAC, 0x3E4447, 0x8E8E86, 0x158991, 0x792AAC, 0x35399D, 0x724728, 0x546D1B, 0xA12722, 0x141519};
    static final int[] CONCRETE = {0xCFD5D6, 0xE06100, 0xA9309F, 0x2389C6, 0xF0AF15, 0x5EA818, 0xD5658E, 0x36393D, 0x7D7D73, 0x157788, 0x64209C, 0x2C2E8F, 0x603B1F, 0x495B24, 0x8E2020, 0x080A0F};
    static final int[] TERRA = {0xD1B2A1, 0xA15325, 0x95586C, 0x716C89, 0xBA8523, 0x677534, 0xA14E4E, 0x392A23, 0x876A61, 0x565B5B, 0x764656, 0x4A3B5B, 0x4D3323, 0x4C532A, 0x8F3D2E, 0x251610};
    static final int[] DYE_MAP = {0xFFFFFF, 0xD87F33, 0xB24CD8, 0x6699D8, 0xE5E533, 0x7FCC19, 0xF27FA5, 0x4C4C4C, 0x999999, 0x4C7F99, 0x7F3FB2, 0x334CB2, 0x664C33, 0x667F33, 0x993333, 0x191919};
    static final int[] TERRA_MAP = {0xD1B1A1, 0x9F5224, 0x95576C, 0x706C8A, 0xBA8524, 0x677535, 0xA04D4E, 0x392923, 0x876B62, 0x575C5C, 0x7A4958, 0x4C3E5C, 0x4C3223, 0x4C522A, 0x8E3C2E, 0x251610};
    /** Other blocks with useful map colours. */
    static final CB[] EXTRA = {
            new CB("minecraft:grass_block", 0x7D9F52, 0x7FB238), new CB("minecraft:sand", 0xDBCFA3, 0xF7E9A3),
            new CB("minecraft:cobweb", 0xE4E8EA, 0xC7C7C7), new CB("minecraft:redstone_block", 0xAF1905, 0xFF0000),
            new CB("minecraft:ice", 0x91B7FD, 0xA0A0FF), new CB("minecraft:iron_block", 0xDCDCDC, 0xA7A7A7),
            new CB("minecraft:oak_leaves", 0x4C7A2E, 0x007C00), new CB("minecraft:clay", 0xA0A6B3, 0xA4A8B8),
            new CB("minecraft:dirt", 0x866043, 0x976D4D), new CB("minecraft:stone", 0x7E7E7E, 0x707070),
            new CB("minecraft:oak_planks", 0xA2834F, 0x8F7748), new CB("minecraft:quartz_block", 0xECE6DF, 0xFFFCF5),
            new CB("minecraft:gold_block", 0xF6D03D, 0xFAEE4D), new CB("minecraft:diamond_block", 0x62EDE4, 0x5CDBD5),
            new CB("minecraft:lapis_block", 0x1F4387, 0x4A80FF), new CB("minecraft:emerald_block", 0x2ACB57, 0x00D93A),
            new CB("minecraft:spruce_planks", 0x725430, 0x815631), new CB("minecraft:netherrack", 0x6F3535, 0x700200),
            new CB("minecraft:warped_planks", 0x2B6863, 0x3A8E8C), new CB("minecraft:crimson_planks", 0x653044, 0x943F61),
            new CB("minecraft:deepslate", 0x505053, 0x646464), new CB("minecraft:raw_iron_block", 0xA6876B, 0xD8AF93),
            new CB("minecraft:glow_lichen", 0x70837A, 0x7FA796), new CB("minecraft:birch_planks", 0xC0AF79, 0xF7E9A3),
    };

    public static final String[] ART_SETS = {"Wool", "Concrete", "Terracotta", "Wool + concrete + terracotta", "All colourful blocks"};
    public static final String[] ART_MODES = {"Standing wall (facing south)", "Lying flat", "Map art (flat)", "Map art (staircase, 3 shades)"};

    static List<CB> palette(int set, boolean map) {
        List<CB> l = new ArrayList<>();
        boolean wool = set == 0 || set >= 3, conc = set == 1 || set >= 3, terra = set == 2 || set >= 3;
        for (int i = 0; i < 16; i++) {
            // wool and concrete share map colours: on a map, concrete alone is enough
            if (wool && !(map && conc)) l.add(new CB("minecraft:" + DYES[i] + "_wool", WOOL[i], DYE_MAP[i]));
            if (conc) l.add(new CB("minecraft:" + DYES[i] + "_concrete", CONCRETE[i], DYE_MAP[i]));
            if (terra) l.add(new CB("minecraft:" + DYES[i] + "_terracotta", TERRA[i], TERRA_MAP[i]));
        }
        if (terra) l.add(new CB("minecraft:terracotta", 0x985E43, 0xD87F33));
        if (set == 4) l.addAll(Arrays.asList(EXTRA));
        return l;
    }

    /** Blocks of a set that suit a build in 3D: full blocks that stay as they are (nothing that falls, melts or changes). */
    private static List<CB> solid(int set) {
        List<CB> l = palette(Math.min(set, 4), false);
        if (set >= 5) l.addAll(Arrays.asList(MODEL_EXTRA));
        l.removeIf(c -> c.id().equals("minecraft:sand") || c.id().equals("minecraft:cobweb") || c.id().equals("minecraft:glow_lichen")
                || c.id().equals("minecraft:ice") || c.id().equals("minecraft:grass_block"));
        return l;
    }

    /** Block sets for 3D models: the pixel-art sets and one with many more full blocks, for the best colours. */
    public static final String[] MODEL_SETS = {"Wool", "Concrete", "Terracotta", "Wool + concrete + terracotta", "All colourful blocks", "Many blocks (best colours)"};

    /** More full blocks with clear colours, for 3D models (copper is waxed, so it keeps its colour). The third number is not used. */
    static final CB[] MODEL_EXTRA = {
            new CB("minecraft:waxed_oxidized_copper", 0x52A284, 0), new CB("minecraft:waxed_weathered_copper", 0x6C996E, 0),
            new CB("minecraft:waxed_exposed_copper", 0xA17E68, 0), new CB("minecraft:waxed_copper_block", 0xC06B4F, 0),
            new CB("minecraft:prismarine_bricks", 0x63AB9E, 0), new CB("minecraft:dark_prismarine", 0x335B4B, 0),
            new CB("minecraft:stripped_warped_hyphae", 0x39988F, 0), new CB("minecraft:warped_wart_block", 0x167779, 0),
            new CB("minecraft:moss_block", 0x596D2D, 0), new CB("minecraft:sponge", 0xC3C04B, 0),
            new CB("minecraft:honeycomb_block", 0xE5941E, 0), new CB("minecraft:raw_gold_block", 0xDDA92E, 0),
            new CB("minecraft:bamboo_planks", 0xC1AD50, 0), new CB("minecraft:shroomlight", 0xF09246, 0),
            new CB("minecraft:acacia_planks", 0xA85A32, 0), new CB("minecraft:jungle_planks", 0xA07351, 0),
            new CB("minecraft:dark_oak_planks", 0x422B14, 0), new CB("minecraft:mangrove_planks", 0x763631, 0),
            new CB("minecraft:cherry_planks", 0xE2B3AD, 0), new CB("minecraft:stripped_crimson_hyphae", 0x89395A, 0),
            new CB("minecraft:stripped_cherry_wood", 0xD79195, 0), new CB("minecraft:smooth_stone", 0x9E9E9E, 0),
            new CB("minecraft:polished_andesite", 0x848786, 0), new CB("minecraft:polished_diorite", 0xC1C1C3, 0),
            new CB("minecraft:polished_granite", 0x9A6B59, 0), new CB("minecraft:calcite", 0xDFE0DD, 0),
            new CB("minecraft:tuff", 0x6C6D67, 0), new CB("minecraft:smooth_basalt", 0x48484E, 0),
            new CB("minecraft:polished_blackstone", 0x353139, 0), new CB("minecraft:polished_deepslate", 0x484849, 0),
            new CB("minecraft:obsidian", 0x0F0B19, 0), new CB("minecraft:end_stone_bricks", 0xDAE0A2, 0),
            new CB("minecraft:purpur_block", 0xAA7EAA, 0), new CB("minecraft:smooth_sandstone", 0xDFD6AA, 0),
            new CB("minecraft:smooth_red_sandstone", 0xB5621F, 0), new CB("minecraft:bricks", 0x976253, 0),
            new CB("minecraft:nether_bricks", 0x2C161A, 0), new CB("minecraft:red_nether_bricks", 0x460709, 0),
            new CB("minecraft:mud_bricks", 0x89684F, 0), new CB("minecraft:packed_mud", 0x8E6B50, 0),
            new CB("minecraft:terracotta", 0x985E44, 0), new CB("minecraft:snow_block", 0xF9FEFE, 0),
            new CB("minecraft:coal_block", 0x101010, 0), new CB("minecraft:netherite_block", 0x433D40, 0),
            new CB("minecraft:amethyst_block", 0x8662BF, 0), new CB("minecraft:nether_wart_block", 0x730302, 0),
            new CB("minecraft:sea_lantern", 0xACC8BE, 0), new CB("minecraft:glowstone", 0xAB8354, 0),
            new CB("minecraft:sculk", 0x0D1E24, 0), new CB("minecraft:raw_copper_block", 0x9A6A4F, 0),
            new CB("minecraft:blue_ice", 0x74A8FD, 0), new CB("minecraft:packed_ice", 0x8DB4FA, 0),
    };

    /** Block ids for a 3D model (sets as in {@link #MODEL_SETS}). */
    public static String[] modelBlocks(int set) { return solid(set).stream().map(CB::id).toArray(String[]::new); }

    /** Their colours, same order. */
    public static int[] modelColors(int set) { return solid(set).stream().mapToInt(CB::tex).toArray(); }

    static int shade(int rgb, int f) {
        return (((rgb >> 16) & 255) * f / 255 << 16) | (((rgb >> 8) & 255) * f / 255 << 8) | ((rgb & 255) * f / 255);
    }

    /** Perceptual-ish distance (weighted RGB, "redmean"). */
    static double dist(int a, int b) {
        int r1 = (a >> 16) & 255, g1 = (a >> 8) & 255, b1 = a & 255, r2 = (b >> 16) & 255, g2 = (b >> 8) & 255, b2 = b & 255;
        double rm = (r1 + r2) / 2.0, dr = r1 - r2, dg = g1 - g2, db = b1 - b2;
        return (2 + rm / 256) * dr * dr + 4 * dg * dg + (2 + (255 - rm) / 256) * db * db;
    }

    /**
     * Pixel art / map art from a picture. {@code width} = blocks across (the height follows the picture).
     * Transparent pixels stay empty. Map art: 128 = one map.
     */
    public static Blueprint imageArt(BufferedImage img, String name, int width, int mode, int set, boolean dither) {
        int w = Math.max(1, Math.min(1024, width));
        int h = Math.max(1, Math.min(1024, Math.round(img.getHeight() * (float) w / img.getWidth())));
        boolean map = mode >= 2, stair = mode == 3;
        List<CB> pal = palette(set, map);
        // candidate colours: for the staircase each block in 3 shades (180 low, 220 flat, 255 high)
        int[] shades = stair ? new int[]{180, 220, 255} : new int[]{map ? 220 : 255};
        int nc = pal.size() * shades.length;
        int[] ccol = new int[nc];
        for (int i = 0; i < pal.size(); i++) for (int k = 0; k < shades.length; k++)
            ccol[i * shades.length + k] = shade(map ? pal.get(i).map() : pal.get(i).tex(), shades[k]);
        // average the picture down to w x h (box filter), keep alpha
        float[][] rgb = new float[h * w][];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int x0 = x * img.getWidth() / w, x1 = Math.max(x0 + 1, (x + 1) * img.getWidth() / w);
            int y0 = y * img.getHeight() / h, y1 = Math.max(y0 + 1, (y + 1) * img.getHeight() / h);
            double r = 0, g = 0, b = 0, a = 0;
            int n = 0;
            for (int yy = y0; yy < y1; yy++) for (int xx = x0; xx < x1; xx++) {
                int p = img.getRGB(xx, yy);
                double al = ((p >>> 24) & 255) / 255.0;
                r += ((p >> 16) & 255) * al; g += ((p >> 8) & 255) * al; b += (p & 255) * al; a += al;
                n++;
            }
            if (a / n < 0.5) continue;
            rgb[y * w + x] = new float[]{(float) (r / a), (float) (g / a), (float) (b / a)};
        }
        int[] pick = new int[w * h];
        Arrays.fill(pick, -1);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float[] c = rgb[y * w + x];
            if (c == null) continue;
            int want = (clamp(c[0]) << 16) | (clamp(c[1]) << 8) | clamp(c[2]);
            int best = 0;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < nc; i++) { double d = dist(want, ccol[i]); if (d < bd) { bd = d; best = i; } }
            pick[y * w + x] = best;
            if (dither) {   // Floyd-Steinberg
                int got = ccol[best];
                float er = c[0] - ((got >> 16) & 255), eg = c[1] - ((got >> 8) & 255), eb = c[2] - (got & 255);
                spread(rgb, w, h, x + 1, y, er, eg, eb, 7 / 16f);
                spread(rgb, w, h, x - 1, y + 1, er, eg, eb, 3 / 16f);
                spread(rgb, w, h, x, y + 1, er, eg, eb, 5 / 16f);
                spread(rgb, w, h, x + 1, y + 1, er, eg, eb, 1 / 16f);
            }
        }
        Blueprint.Builder b = new Blueprint.Builder();
        if (mode == 0) {
            // standing: picture row 0 at the top, x to the east, facing south (z = 0)
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int p = pick[y * w + x];
                if (p >= 0) b.add(x, h - 1 - y, 0, pal.get(p).id(), ccol[p]);
            }
        } else if (!stair) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int p = pick[y * w + x];
                if (p >= 0) b.add(x, 0, y, pal.get(p).id(), ccol[p]);
            }
        } else {
            // staircase: a block is drawn light when it is higher than the block north of it, dark when lower.
            // Row -1 is a line of helper blocks that sets the first shade.
            for (int x = 0; x < w; x++) {
                int[] ys = new int[h + 1];
                int cur = 0, lo = 0;
                for (int y = 0; y < h; y++) {
                    int p = pick[y * w + x];
                    int k = p < 0 ? 1 : p % 3;            // 0 low, 1 flat, 2 high
                    cur += k == 0 ? -1 : k == 2 ? 1 : 0;
                    ys[y + 1] = cur;
                    lo = Math.min(lo, cur);
                }
                b.add(x, -lo, -1, "minecraft:cobblestone", 0x707070);
                for (int y = 0; y < h; y++) {
                    int p = pick[y * w + x];
                    if (p >= 0) b.add(x, ys[y + 1] - lo, y, pal.get(p / 3).id(), ccol[p]);
                }
            }
        }
        return b.build(name, w / 2, mode == 0 ? 0 : h / 2);
    }

    static int clamp(float v) { return Math.max(0, Math.min(255, Math.round(v))); }

    private static void spread(float[][] rgb, int w, int h, int x, int y, float er, float eg, float eb, float f) {
        if (x < 0 || x >= w || y >= h) return;
        float[] c = rgb[y * w + x];
        if (c == null) return;
        c[0] += er * f; c[1] += eg * f; c[2] += eb * f;
    }

    // ================================================================== block mix / gradient
    public static final String[] MIX_PATTERNS = {"Random mix", "Patches", "Gradient bottom → top", "Gradient west → east",
            "Gradient north → south", "Gradient centre → outside"};

    public record Ramp(String name, String[] blocks) {}

    public static final List<Ramp> RAMPS = List.of(
            new Ramp("Stone", new String[]{"minecraft:cobbled_deepslate", "minecraft:cobblestone", "minecraft:stone", "minecraft:andesite", "minecraft:diorite", "minecraft:calcite"}),
            new Ramp("Old walls", new String[]{"minecraft:stone_bricks", "minecraft:mossy_stone_bricks", "minecraft:cracked_stone_bricks", "minecraft:mossy_cobblestone"}),
            new Ramp("Wood", new String[]{"minecraft:dark_oak_planks", "minecraft:spruce_planks", "minecraft:oak_planks", "minecraft:birch_planks"}),
            new Ramp("Desert", new String[]{"minecraft:smooth_red_sandstone", "minecraft:red_sandstone", "minecraft:sandstone", "minecraft:smooth_sandstone"}),
            new Ramp("Nether", new String[]{"minecraft:blackstone", "minecraft:polished_blackstone_bricks", "minecraft:nether_bricks", "minecraft:red_nether_bricks"}),
            new Ramp("Copper", new String[]{"minecraft:oxidized_copper", "minecraft:weathered_copper", "minecraft:exposed_copper", "minecraft:copper_block"}),
            new Ramp("Ice", new String[]{"minecraft:blue_ice", "minecraft:packed_ice", "minecraft:ice", "minecraft:snow_block"}),
            new Ramp("Ground", new String[]{"minecraft:grass_block", "minecraft:moss_block", "minecraft:coarse_dirt", "minecraft:podzol"}),
            new Ramp("Deepslate", new String[]{"minecraft:deepslate_tiles", "minecraft:deepslate_bricks", "minecraft:polished_deepslate", "minecraft:cobbled_deepslate"}),
            new Ramp("Sunset", new String[]{"minecraft:yellow_concrete", "minecraft:orange_concrete", "minecraft:red_concrete", "minecraft:magenta_concrete", "minecraft:purple_concrete"}));

    /**
     * New blueprint with the blocks of a shape, each block chosen from {@code blocks} by the pattern.
     * {@code weights} only count for random mix and patches; {@code blend} (0..1) softens gradient borders.
     */
    public static Blueprint mix(Voxels v, int ox, int oy, int oz, String name, List<String> blocks, int[] weights, int pattern,
                                double blend, long seed, ToIntFunction<String> color) {
        Blueprint.Builder b = new Blueprint.Builder();
        int n = blocks.size();
        int[] cols = new int[n];
        for (int i = 0; i < n; i++) cols[i] = color.applyAsInt(blocks.get(i));
        int sum = 0;
        for (int i = 0; i < n; i++) sum += Math.max(0, weights[i]);
        if (sum <= 0) { weights = new int[n]; Arrays.fill(weights, 1); sum = n; }
        Random r = new Random(seed);
        double cx = (v.minX + v.maxX) / 2.0, cz = (v.minZ + v.maxZ) / 2.0;
        double maxR = 0.5 + Math.hypot(v.maxX - cx, v.maxZ - cz);
        for (int i = 0; i < v.size; i++) {
            int x = v.x(i), y = v.y(i), z = v.z(i);
            int k;
            if (pattern <= 1) {
                double u = pattern == 0 ? r.nextDouble() : Math.min(0.999, Math.max(0, 0.5 + 0.5 * noise(x * 0.22, y * 0.22, z * 0.22, seed) * 1.6));
                double acc = 0;
                k = n - 1;
                for (int j = 0; j < n; j++) { acc += Math.max(0, weights[j]) / (double) sum; if (u < acc) { k = j; break; } }
            } else {
                double t = switch (pattern) {
                    case 2 -> v.sizeY() <= 1 ? 0 : (y - v.minY) / (double) (v.sizeY() - 1);
                    case 3 -> v.sizeX() <= 1 ? 0 : (x - v.minX) / (double) (v.sizeX() - 1);
                    case 4 -> v.sizeZ() <= 1 ? 0 : (z - v.minZ) / (double) (v.sizeZ() - 1);
                    default -> Math.min(1, Math.hypot(x - cx, z - cz) / maxR);
                };
                double f = t * n + (r.nextDouble() - 0.5) * 2 * blend;
                k = Math.max(0, Math.min(n - 1, (int) Math.floor(f)));
            }
            b.add(ox + x, oy + y, oz + z, blocks.get(k), cols[k]);
        }
        lastY = b.minY();
        return b.build(name, ox, oz);
    }

    /** Smooth value noise in -1..1. */
    static double noise(double x, double y, double z, long seed) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double fx = x - x0, fy = y - y0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy); fz = fz * fz * (3 - 2 * fz);
        double v = 0;
        for (int dx = 0; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = 0; dz <= 1; dz++) {
            double wgt = (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
            v += wgt * hash(x0 + dx, y0 + dy, z0 + dz, seed);
        }
        return v;
    }

    static double hash(int x, int y, int z, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return ((h >>> 11) / (double) (1L << 53)) * 2 - 1;
    }

    // ================================================================== path through points
    /** Points marked for the path tool (world coordinates, this dimension). */
    public static final List<int[]> pathPoints = new ArrayList<>();

    public static void addPathPoint(int[] b) {
        if (pathPoints.size() >= 200) { Stats.toast("That are enough points"); return; }
        pathPoints.add(b.clone());
        Stats.toast("Path point " + pathPoints.size() + " at " + b[0] + " " + b[1] + " " + b[2]);
    }

    public static double pathLength() {
        double l = 0;
        for (int i = 1; i < pathPoints.size(); i++) {
            int[] a = pathPoints.get(i - 1), b = pathPoints.get(i);
            l += Math.sqrt((double) (a[0] - b[0]) * (a[0] - b[0]) + (double) (a[1] - b[1]) * (a[1] - b[1]) + (double) (a[2] - b[2]) * (a[2] - b[2]));
        }
        return l;
    }

    public static final String[] PATH_STYLES = {"Path on the ground", "Road with edges", "Wall", "Bridge", "Tunnel"};

    /**
     * Smooth path through the points (Catmull-Rom). {@code ground} gives the height of the ground surface block at
     * x, z (or Integer.MIN_VALUE when unknown); with {@code follow} the path sits on the terrain.
     */
    public static Blueprint path(List<int[]> pts, String name, int width, int style, int height, String block, String edge,
                                 boolean follow, ToIntBiFunction<Integer, Integer> ground, ToIntFunction<String> color) {
        Blueprint.Builder b = new Blueprint.Builder();
        if (pts.size() < 2) return null;
        int col = color.applyAsInt(block), ecol = color.applyAsInt(edge);
        Set<Long> done = new HashSet<>();
        double half = (width - 1) / 2.0;
        List<double[]> samples = new ArrayList<>();
        for (int i = 0; i < pts.size() - 1; i++) {
            int[] p0 = pts.get(Math.max(0, i - 1)), p1 = pts.get(i), p2 = pts.get(i + 1), p3 = pts.get(Math.min(pts.size() - 1, i + 2));
            double len = Math.hypot(p2[0] - p1[0], p2[2] - p1[2]) + Math.abs(p2[1] - p1[1]);
            int steps = Math.max(2, (int) Math.ceil(len * 4));
            for (int s = 0; s < steps; s++) {
                double t = s / (double) steps;
                samples.add(new double[]{cr(p0[0], p1[0], p2[0], p3[0], t), cr(p0[1], p1[1], p2[1], p3[1], t), cr(p0[2], p1[2], p2[2], p3[2], t)});
            }
        }
        int[] last = pts.get(pts.size() - 1);
        samples.add(new double[]{last[0], last[1], last[2]});
        for (int i = 0; i < samples.size(); i++) {
            double[] p = samples.get(i), q = samples.get(Math.min(samples.size() - 1, i + 1)), o = samples.get(Math.max(0, i - 1));
            double tx = q[0] - o[0], tz = q[2] - o[2], tl = Math.hypot(tx, tz);
            if (tl < 1e-6) continue;
            double nx = -tz / tl, nz = tx / tl;
            int baseY = (int) Math.round(p[1]);
            if (style == 4) {   // tunnel: ring of blocks around the line, hollow inside
                double rad = Math.max(1.5, width / 2.0 + 0.5);
                for (double a = 0; a < Math.PI * 2; a += 0.12) {
                    double ox = Math.cos(a) * rad, oy = Math.sin(a) * rad;
                    put(b, done, (int) Math.round(p[0] + nx * ox), baseY + (int) Math.round(oy + rad - 1), (int) Math.round(p[2] + nz * ox), block, col);
                }
                continue;
            }
            for (double w = -half - (style == 1 || style == 3 ? 1 : 0); w <= half + (style == 1 || style == 3 ? 1 : 0) + 1e-9; w += 0.5) {
                int x = (int) Math.round(p[0] + nx * w), z = (int) Math.round(p[2] + nz * w);
                int y = baseY;
                if (follow) { int g = ground.applyAsInt(x, z); if (g != Integer.MIN_VALUE) y = g; }
                boolean isEdge = Math.abs(w) > half + 1e-9;
                switch (style) {
                    case 0 -> put(b, done, x, y, z, block, col);
                    case 1 -> put(b, done, x, y + (isEdge ? 1 : 0), z, isEdge ? edge : block, isEdge ? ecol : col);
                    case 2 -> { for (int k = 0; k < Math.max(1, height); k++) put(b, done, x, y + k, z, block, col); }
                    case 3 -> {
                        put(b, done, x, y, z, block, col);
                        if (isEdge) put(b, done, x, y + 1, z, edge, ecol);
                    }
                    default -> {}
                }
            }
        }
        int[] f = pts.get(0);
        lastY = b.minY();
        return b.build(name, f[0], f[2]);
    }

    private static void put(Blueprint.Builder b, Set<Long> done, int x, int y, int z, String id, int col) {
        if (done.add(ShapeManager.wk(x, y, z))) b.add(x, y, z, id, col);
    }

    static double cr(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    // ================================================================== follow terrain
    /** The shape's blocks moved up or down per column so its bottom lies on the ground. */
    public static Blueprint drape(Voxels v, int ox, int oy, int oz, String name, String[] states, int[] colors, String fallback,
                                  int fallbackColor, ToIntBiFunction<Integer, Integer> ground) {
        Blueprint.Builder b = new Blueprint.Builder();
        // lowest block per column
        Map<Long, Integer> low = new HashMap<>();
        for (int i = 0; i < v.size; i++) low.merge(((long) v.x(i) << 32) ^ (v.z(i) & 0xFFFFFFFFL), v.y(i), Math::min);
        Map<Long, Integer> shift = new HashMap<>();
        for (Map.Entry<Long, Integer> e : low.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey().intValue();
            int g = ground.applyAsInt(ox + x, oz + z);
            shift.put(e.getKey(), g == Integer.MIN_VALUE ? 0 : g - (oy + e.getValue()));
        }
        for (int i = 0; i < v.size; i++) {
            long k = ((long) v.x(i) << 32) ^ (v.z(i) & 0xFFFFFFFFL);
            int t = v.tag(i);
            String id = t > 0 && states != null && t - 1 < states.length ? states[t - 1] : fallback;
            int c = t > 0 && colors != null && t - 1 < colors.length ? colors[t - 1] : fallbackColor;
            b.add(ox + v.x(i), oy + v.y(i) + shift.get(k), oz + v.z(i), id, c);
        }
        lastY = b.minY();
        return b.build(name, ox, oz);
    }

    // ================================================================== placing
    /** Saves the blueprint and adds it as a shape whose origin is (x, minY, z), so the blocks land where they were made. */
    public static Shape place(Blueprint bp, int x, int y, int z) {
        try { Blueprint.save(bp); } catch (Exception e) { Stats.toast("Could not save the blueprint"); return null; }
        Shape s = new Shape(ShapeType.byId("blueprint"), bp.name);
        s.blueprint = bp.name;
        s.color = 0x9CA3AF;
        s.alpha = 0.55f;
        s.dim = ShapeManager.currentDim();
        s.x = x; s.y = y; s.z = z;
        ShapeManager.addShapes(List.of(s));
        ShapeManager.select(ShapeManager.shapes.indexOf(s));
        return s;
    }

    /** A free blueprint name based on {@code base}. */
    public static String freeName(String base) {
        List<String> have = Blueprint.names();
        String n = base;
        for (int i = 2; containsIgnoreCase(have, n); i++) n = base + " " + i;
        return n;
    }

    static boolean containsIgnoreCase(List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return true;
        return false;
    }
}
