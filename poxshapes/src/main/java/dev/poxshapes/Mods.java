package dev.poxshapes;

import dev.poxshapes.shape.ShapeMods;
import dev.poxshapes.shape.Voxels;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Applies the extras of a shape ({@link ShapeMods}) to its generated blocks, on the worker thread:
 * facade details, foundation to the ground, cut-outs of other shapes, block mixes (own palettes) and weathering.
 * <p>
 * Blocks can get real block states here. The result carries its own palette ({@link Result#palette}, used instead of
 * the shape type's or blueprint's palette) and groups: blocks of one group count for each other in the check
 * (any block of a mix, a worn variant for the plain block).
 */
public final class Mods {
    private Mods() {}

    /** A cut-out shape: its blocks in world coordinates. */
    public record Cutter(Voxels v, int ox, int oy, int oz) {}

    public record Result(Voxels v, String[] palette, int[] groups) {}

    /** Worn variants of a block (weathering): id -> variants. */
    private static final Map<String, String[]> WORN = new HashMap<>();
    static {
        worn("stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks");
        worn("stone_brick_slab", "mossy_stone_brick_slab");
        worn("stone_brick_stairs", "mossy_stone_brick_stairs");
        worn("stone_brick_wall", "mossy_stone_brick_wall");
        worn("cobblestone", "mossy_cobblestone");
        worn("cobblestone_slab", "mossy_cobblestone_slab");
        worn("cobblestone_stairs", "mossy_cobblestone_stairs");
        worn("cobblestone_wall", "mossy_cobblestone_wall");
        worn("stone", "cobblestone", "andesite");
        worn("deepslate_bricks", "cracked_deepslate_bricks");
        worn("deepslate_tiles", "cracked_deepslate_tiles");
        worn("polished_blackstone_bricks", "cracked_polished_blackstone_bricks");
        worn("nether_bricks", "cracked_nether_bricks");
        worn("bricks", "mud_bricks");
        worn("sandstone", "smooth_sandstone", "sand");
        worn("oak_planks", "stripped_oak_wood");
        worn("spruce_planks", "stripped_spruce_wood");
        worn("copper_block", "exposed_copper", "weathered_copper");
        worn("cut_copper", "exposed_cut_copper", "weathered_cut_copper");
        worn("quartz_block", "quartz_bricks");
    }

    private static void worn(String id, String... v) {
        String[] a = new String[v.length];
        for (int i = 0; i < v.length; i++) a[i] = "minecraft:" + v[i];
        WORN.put("minecraft:" + id, a);
    }

    static long pk(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (y & 0xFFF) << 26) | (z & 0x3FFFFFF);
    }

    /** Builds the palette while the extras add blocks. */
    private static final class Pal {
        final List<String> states = new ArrayList<>();
        final List<Integer> groups = new ArrayList<>();
        int nextGroup = 1;
        Pal(String[] src) {
            if (src != null) for (String s : src) { states.add(s); groups.add(0); }
        }
        int tag(String state) {
            int i = states.indexOf(state);
            if (i >= 0) return i + 1;
            states.add(state);
            groups.add(0);
            return states.size();
        }
        void group(int a, int b) {
            if (a <= 0 || b <= 0 || a == b) return;
            int ga = groups.get(a - 1), gb = groups.get(b - 1);
            if (ga == 0 && gb == 0) { groups.set(a - 1, nextGroup); groups.set(b - 1, nextGroup); nextGroup++; }
            else if (ga == 0) groups.set(a - 1, gb);
            else if (gb == 0) groups.set(b - 1, ga);
            else if (ga != gb) for (int i = 0; i < groups.size(); i++) if (groups.get(i) == gb) groups.set(i, ga);
        }
        String state(int tag) { return tag > 0 && tag <= states.size() ? states.get(tag - 1) : null; }
    }

    /** Mutable block list with tags, in shape coordinates. */
    private static final class Cells {
        final HashMap<Long, Integer> tag = new HashMap<>();   // position -> tag (0 = any block)
        final List<long[]> order = new ArrayList<>();          // keeps a stable order: {x, y, z}
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean has(int x, int y, int z) { return tag.containsKey(pk(x, y, z)); }
        int get(int x, int y, int z) { Integer t = tag.get(pk(x, y, z)); return t == null ? -1 : t; }
        void put(int x, int y, int z, int t) {
            if (tag.put(pk(x, y, z), t) == null) {
                order.add(new long[]{x, y, z});
                minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
            }
        }
        void remove(int x, int y, int z) { tag.remove(pk(x, y, z)); }
    }

    /**
     * @param src  palette of the shape before the extras (type palette, blueprint palette) or null for a one-colour shape
     * @param mixes own palettes by name (snapshot from the client thread)
     */
    public static Result apply(Voxels v, ShapeMods m, String[] src, int ox, int oy, int oz, List<Cutter> cutters,
                               Map<String, Palettes.Pal> mixes, BooleanSupplier cancelled) {
        boolean cutting = !m.cut && cutters != null && !cutters.isEmpty();
        if (!m.any() && !cutting) return null;
        if (m.cut) return null;                      // a cut-out itself stays as it is (shown as blocks to clear)
        Cells c = new Cells();
        for (int i = 0; i < v.size; i++) c.put(v.x(i), v.y(i), v.z(i), v.tag(i));
        Pal pal = new Pal(src);
        if (m.facade()) facade(c, m, pal);
        if (cancelled.getAsBoolean()) return null;
        if (m.found > 0) foundation(c, m, ox, oy, oz);
        if (cancelled.getAsBoolean()) return null;
        if (cutting) for (Cutter k : cutters) {
            for (int i = 0; i < k.v().size; i++) {
                int x = k.ox() + k.v().x(i) - ox, y = k.oy() + k.v().y(i) - oy, z = k.oz() + k.v().z(i) - oz;
                if (x < c.minX || x > c.maxX || y < c.minY || y > c.maxY || z < c.minZ || z > c.maxZ) continue;
                c.remove(x, y, z);
            }
        }
        if (!m.mixes.isEmpty()) mix(c, m, pal, mixes);
        if (cancelled.getAsBoolean()) return null;
        if (m.weather > 0) weather(c, m, pal);
        // back to a block list
        Voxels o = new Voxels();
        o.error = v.error;
        boolean tagged = !pal.states.isEmpty();
        for (long[] p : c.order) {
            Integer t = c.tag.get(pk((int) p[0], (int) p[1], (int) p[2]));
            if (t == null) continue;
            if (tagged) o.addTagged((int) p[0], (int) p[1], (int) p[2], t); else o.add((int) p[0], (int) p[1], (int) p[2]);
        }
        if (!tagged) return new Result(o, null, null);
        int[] g = new int[pal.groups.size()];
        for (int i = 0; i < g.length; i++) g[i] = pal.groups.get(i);
        return new Result(o, pal.states.toArray(new String[0]), g);
    }

    // ------------------------------------------------------------------ facade details
    private static void facade(Cells c, ShapeMods m, Pal pal) {
        int glass = pal.tag(m.glass), pillar = pal.tag(m.pillar), band = pal.tag(m.band);
        List<long[]> cells = new ArrayList<>(c.order);
        HashMap<Long, Integer> set = new HashMap<>();
        List<long[]> merlons = new ArrayList<>();
        for (long[] p : cells) {
            int x = (int) p[0], y = (int) p[1], z = (int) p[2];
            boolean ex = !c.has(x + 1, y, z) || !c.has(x - 1, y, z);
            boolean ez = !c.has(x, y, z + 1) || !c.has(x, y, z - 1);
            if (!ex && !ez) continue;                               // not a wall surface
            int base = c.get(x, y, z);
            boolean corner = ex && ez && run(c, x, y, z, 1, 0) >= 3 && run(c, x, y, z, 0, 1) >= 3;
            // along the wall: x for walls facing north / south, z for walls facing east / west
            int u = ez && !ex ? x - c.minX : z - c.minZ;
            int rel = y - c.minY;
            // pillars: corners of straight walls, optionally between the windows too
            boolean pil = m.pillars > 0 && corner;
            if (m.pillars == 2 && m.winStep > 0 && !(ex && ez) && Math.floorMod(u, m.winStep) == 0) pil = true;
            if (pil) { set.put(pk(x, y, z), pillar); }
            else {
                // windows: from the sill to the lintel the wall must go on, so roofs and edges get none
                if (m.winStep > 0 && !(ex && ez)) {
                    int off = Math.floorMod(u - m.winStep / 2, m.winStep);
                    int storeyRow = Math.floorMod(rel, m.floorH);
                    if (off < m.winW && storeyRow >= 1 && storeyRow <= m.winH) {
                        int sill = y - storeyRow;
                        boolean wall = true;
                        for (int yy = sill; yy <= sill + m.winH + 1 && wall; yy++) wall = c.has(x, yy, z);
                        if (wall) set.put(pk(x, y, z), glass);
                    }
                }
                if (m.bands && rel > 0 && rel % m.floorH == 0 && c.has(x, y - 1, z) && !set.containsKey(pk(x, y, z)))
                    set.put(pk(x, y, z), band);
            }
            // battlements: every other block on top of a wall (at least two blocks high, nothing above)
            if (m.battlements && !c.has(x, y + 1, z) && c.has(x, y - 1, z) && (corner || Math.floorMod(u, 2) == 0))
                merlons.add(new long[]{x, y + 1, z, base});
        }
        for (Map.Entry<Long, Integer> e : set.entrySet()) {
            long k = e.getKey();
            c.tag.put(k, e.getValue());
        }
        for (long[] p : merlons) c.put((int) p[0], (int) p[1], (int) p[2], (int) p[3]);
    }

    /** Length of the straight wall through (x, y, z) along (dx, dz). */
    private static int run(Cells c, int x, int y, int z, int dx, int dz) {
        int n = 1;
        for (int k = 1; k < 6 && c.has(x + k * dx, y, z + k * dz); k++) n++;
        for (int k = 1; k < 6 && c.has(x - k * dx, y, z - k * dz); k++) n++;
        return n;
    }

    // ------------------------------------------------------------------ foundation
    private static void foundation(Cells c, ShapeMods m, int ox, int oy, int oz) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return;
        // lowest block of every column
        HashMap<Long, Integer> low = new HashMap<>();
        for (long[] p : c.order) {
            long k = ((p[0] & 0xFFFFFFFFL) << 32) | (p[2] & 0xFFFFFFFFL);
            Integer cur = low.get(k);
            if (cur == null || p[1] < cur) low.put(k, (int) p[1]);
        }
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int step = Math.max(1, m.foundStep);
        for (Map.Entry<Long, Integer> e : low.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            if (m.found == 2) {
                // pillars: on a grid, plus the corners of the outline
                boolean grid = Math.floorMod(x - c.minX, step) == 0 && Math.floorMod(z - c.minZ, step) == 0;
                boolean edge = (x == c.minX || x == c.maxX) && (z == c.minZ || z == c.maxZ);
                if (!grid && !edge) continue;
            }
            int y0 = e.getValue();
            try {
                if (!w.isChunkLoaded((ox + x) >> 4, (oz + z) >> 4)) continue;
                List<Integer> fill = new ArrayList<>();
                boolean ground = false;
                for (int y = y0 - 1; y >= y0 - 96 && oy + y >= w.getBottomY(); y--) {
                    BlockState st = w.getBlockState(pos.set(ox + x, oy + y, oz + z));
                    if (!(st.isAir() || st.isReplaceable())) { ground = true; break; }
                    fill.add(y);
                }
                if (!ground) continue;                    // over the void: no foundation
                for (int y : fill) if (!c.has(x, y, z)) c.put(x, y, z, 0);
            } catch (Exception ignored) {
                // chunk changed while reading: leave this column
            }
        }
    }

    // ------------------------------------------------------------------ block mixes
    private static void mix(Cells c, ShapeMods m, Pal pal, Map<String, Palettes.Pal> pals) {
        int[] box = {c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ};
        HashMap<Integer, int[]> done = new HashMap<>();   // old tag -> tags of the members
        for (Map.Entry<Long, Integer> e : c.tag.entrySet()) {
            int t = e.getValue();
            String slot;
            String props = "";
            if (t == 0) slot = "*";
            else {
                String st = pal.state(t);
                if (st == null) continue;
                int br = st.indexOf('[');
                slot = br < 0 ? st : st.substring(0, br);
                props = br < 0 ? "" : st.substring(br);
            }
            String pn = m.mixes.get(slot);
            if (pn == null) continue;
            Palettes.Pal p = pals.get(pn);
            if (p == null || p.blocks.isEmpty()) continue;
            int[] tags = done.get(t);
            if (tags == null) {
                tags = new int[p.blocks.size()];
                for (int i = 0; i < tags.length; i++) tags[i] = pal.tag(p.blocks.get(i) + props);
                for (int i = 1; i < tags.length; i++) pal.group(tags[0], tags[i]);
                done.put(t, tags);
            }
            long k = e.getKey();
            int x = (int) (k >> 38), y = (int) ((k >> 26) & 0xFFF), z = (int) (k & 0x3FFFFFF);
            x = (x << 6) >> 6; y = (y << 20) >> 20; z = (z << 6) >> 6;   // sign
            e.setValue(tags[Palettes.pick(p, x, y, z, box, 17L + pn.hashCode())]);
        }
    }

    // ------------------------------------------------------------------ weathering
    private static void weather(Cells c, ShapeMods m, Pal pal) {
        double p = m.weather / 100.0;
        long seed = m.weatherSeed * 7919L;
        int h = Math.max(1, c.maxY - c.minY);
        List<Long> drop = new ArrayList<>();
        HashMap<Integer, int[]> variants = new HashMap<>();
        for (Map.Entry<Long, Integer> e : c.tag.entrySet()) {
            long k = e.getKey();
            int x = (int) (k >> 38), y = (int) ((k >> 26) & 0xFFF), z = (int) (k & 0x3FFFFFF);
            x = (x << 6) >> 6; y = (y << 20) >> 20; z = (z << 6) >> 6;
            if (y == c.minY) continue;                              // the bottom stays: ruins still stand
            double top = (y - c.minY) / (double) h;                 // more missing near the top
            double chance = p * (0.25 + 1.5 * top * top);
            double r = 0.55 * (Generators.hash(x, y, z, seed) + 1) / 2 + 0.45 * (Generators.noise(x * 0.35, y * 0.35, z * 0.35, seed + 3) + 1) / 2;
            if (r < chance * 0.9) { drop.add(k); continue; }
            if (!m.weatherWorn) continue;
            int t = e.getValue();
            if (t <= 0) continue;
            String st = pal.state(t);
            int br = st.indexOf('[');
            String id = br < 0 ? st : st.substring(0, br);
            String[] vs = WORN.get(id);
            if (vs == null) continue;
            double rw = (Generators.hash(x + 31, y, z - 17, seed + 9) + 1) / 2;
            if (rw > p * 0.9 + 0.05) continue;
            int[] tags = variants.get(t);
            if (tags == null) {
                tags = new int[vs.length];
                String props = br < 0 ? "" : st.substring(br);
                for (int i = 0; i < vs.length; i++) {
                    // only keep the states for blocks of the same kind (stairs to stairs ...)
                    tags[i] = pal.tag(vs[i] + props);
                    pal.group(t, tags[i]);
                }
                variants.put(t, tags);
            }
            e.setValue(tags[Math.floorMod((int) (rw * 997), tags.length)]);
        }
        for (long k : drop) c.tag.remove(k);
        // loose blocks that only hang on air would fall in a real ruin: take them out too
        HashSet<Long> lonely = new HashSet<>();
        for (Long k : c.tag.keySet()) {
            int x = (int) (k >> 38), y = (int) ((k >> 26) & 0xFFF), z = (int) (k & 0x3FFFFFF);
            x = (x << 6) >> 6; y = (y << 20) >> 20; z = (z << 6) >> 6;
            if (y == c.minY) continue;
            if (!c.has(x, y - 1, z) && !c.has(x + 1, y, z) && !c.has(x - 1, y, z) && !c.has(x, y, z + 1) && !c.has(x, y, z - 1) && !c.has(x, y + 1, z))
                lonely.add(k);
        }
        for (long k : lonely) c.tag.remove(k);
    }
}
