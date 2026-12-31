package dev.poxshapes;

import dev.poxshapes.render.BlockStates;
import dev.poxshapes.shape.Blueprint;
import net.minecraft.block.*;
import net.minecraft.block.enums.*;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.EmptyBlockView;

import java.util.*;

/**
 * Turns a blueprint by 45 degrees (clockwise, seen from above). Walls, floors and roofs are measured again on the slanted
 * grid: a place gets the block that covers most of it, and thin walls are closed at their corners. Single things (doors,
 * lanterns, chests, plants) go to the nearest place. Stairs, fences, panes, walls and rails are joined up again.
 */
public final class Slant {
    private Slant() {}

    private static final double C = Math.sqrt(0.5);
    private static final int N = 6;       // N x N samples per place

    /** What a block is to the turn. */
    private static final int AREA = 0, POINT = 1, HANGS = 2, LOST = 3;

    private static int kind(BlockState st) {
        Block b = st.getBlock();
        if (b instanceof BedBlock || b instanceof PistonHeadBlock) return b instanceof BedBlock ? POINT : LOST;
        if (b instanceof AbstractRailBlock || b instanceof CarpetBlock || b instanceof SnowBlock || b instanceof FluidBlock || b instanceof SlabBlock || b instanceof StairsBlock
                || b instanceof FenceBlock || b instanceof PaneBlock || b instanceof WallBlock || b instanceof PillarBlock && !(b instanceof ChainBlock) || b instanceof LeavesBlock) return AREA;
        if (b instanceof LadderBlock || b instanceof WallTorchBlock || b instanceof WallSignBlock || b instanceof WallBannerBlock || b instanceof WallSkullBlock || b instanceof TripwireHookBlock
                || b instanceof WallMountedBlock && st.get(Properties.BLOCK_FACE) == BlockFace.WALL) return HANGS;
        if (b instanceof BlockWithEntity || b instanceof HorizontalFacingBlock && !Block.isShapeFullCube(shape(st))) return POINT;
        return Block.isShapeFullCube(shape(st)) || b instanceof DirtPathBlock || b instanceof FarmlandBlock ? AREA : POINT;
    }

    private static net.minecraft.util.shape.VoxelShape shape(BlockState st) {
        try { return st.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN); } catch (Exception e) { return net.minecraft.util.shape.VoxelShapes.fullCube(); }
    }

    private static long key(int x, int z) { return ((long) x << 32) | (z & 0xFFFFFFFFL); }

    public static Blueprint turn(Blueprint b, String name) {
        int[] bd = b.bounds();
        double px = Math.abs(bd[0] + bd[3]) <= 1 ? (bd[0] + bd[3]) / 2.0 : 0, pz = Math.abs(bd[2] + bd[5]) <= 1 ? (bd[2] + bd[5]) / 2.0 : 0;
        BlockState[] states = new BlockState[b.palette.length];
        int[] kinds = new int[states.length];
        for (int i = 0; i < states.length; i++) { states[i] = BlockStates.parse(b.palette[i]); kinds[i] = states[i] == null || states[i].isAir() ? LOST : kind(states[i]); }
        int sx = bd[3] - bd[0] + 1, sz = bd[5] - bd[2] + 1;
        // the blocks layer by layer
        TreeMap<Integer, List<Integer>> layers = new TreeMap<>();
        for (int i = 0; i < b.size(); i++) layers.computeIfAbsent(b.xyz[3 * i + 1], q -> new ArrayList<>()).add(i);
        Map<Integer, Map<Long, BlockState>> out = new TreeMap<>();
        Map<Integer, List<Object[]>> hanging = new TreeMap<>();
        // the box the turned layer lies in
        double cx = (bd[0] + bd[3]) / 2.0 - px, cz = (bd[2] + bd[5]) / 2.0 - pz, half = (sx + sz) / 2.0 * C + 1;
        int x0 = (int) Math.floor((cx - cz) * C + px - half), x1 = (int) Math.ceil((cx - cz) * C + px + half);
        int z0 = (int) Math.floor((cx + cz) * C + pz - half), z1 = (int) Math.ceil((cx + cz) * C + pz + half);
        int w = x1 - x0 + 1, d = z1 - z0 + 1;
        int[] src = new int[sx * sz], got = new int[w * d], cover = new int[w * d];
        int[] tally = new int[states.length], seen = new int[N * N];
        for (var layer : layers.entrySet()) {
            int y = layer.getKey();
            Arrays.fill(src, -1);
            boolean any = false;
            for (int i : layer.getValue()) {
                int p = b.pal[i] & 0xFFFF;
                if (kinds[p] != AREA) continue;
                src[(b.xyz[3 * i] - bd[0]) * sz + b.xyz[3 * i + 2] - bd[2]] = p;
                any = true;
            }
            Map<Long, BlockState> cells = new LinkedHashMap<>();
            out.put(y, cells);
            if (any) {
                Arrays.fill(got, -1);
                Arrays.fill(cover, 0);
                for (int ix = 0; ix < w; ix++) for (int iz = 0; iz < d; iz++) {
                    // far from every block: skip (the middle of the place, turned back)
                    double mx = x0 + ix - px, mz = z0 + iz - pz, bx = (mx + mz) * C + px, bz = (mz - mx) * C + pz;
                    if (bx < bd[0] - 1.5 || bx > bd[3] + 1.5 || bz < bd[2] - 1.5 || bz > bd[5] + 1.5) continue;
                    int n = 0, full = 0, one = -2;
                    // nine places first: mostly they all say the same (inside a wall, or nothing there)
                    look:
                    for (int a = 0; a < N; a += a == 0 ? 3 : 2) for (int c = 0; c < N; c += c == 0 ? 3 : 2) {
                        double ux = mx + (a + 0.5) / N - 0.5, uz = mz + (c + 0.5) / N - 0.5;
                        int ox = (int) Math.floor((ux + uz) * C + px + 0.5) - bd[0], oz = (int) Math.floor((uz - ux) * C + pz + 0.5) - bd[2];
                        int p = ox < 0 || oz < 0 || ox >= sx || oz >= sz ? -1 : src[ox * sz + oz];
                        if (one == -2) one = p; else if (one != p) { one = -3; break look; }
                    }
                    if (one == -1) continue;
                    if (one >= 0) { cover[ix * d + iz] = N * N; got[ix * d + iz] = one; continue; }
                    for (int a = 0; a < N; a++) for (int c = 0; c < N; c++) {
                        double ux = mx + (a + 0.5) / N - 0.5, uz = mz + (c + 0.5) / N - 0.5;
                        int ox = (int) Math.floor((ux + uz) * C + px + 0.5) - bd[0], oz = (int) Math.floor((uz - ux) * C + pz + 0.5) - bd[2];
                        int p = ox < 0 || oz < 0 || ox >= sx || oz >= sz ? -1 : src[ox * sz + oz];
                        if (p < 0) continue;
                        if (tally[p]++ == 0) seen[n++] = p;
                        full++;
                    }
                    int best = -1, most = 0;
                    for (int k = 0; k < n; k++) { if (tally[seen[k]] > most) { most = tally[seen[k]]; best = seen[k]; } tally[seen[k]] = 0; }
                    cover[ix * d + iz] = full;
                    if (full * 2 >= N * N) got[ix * d + iz] = best;
                    else if (full > 0) got[ix * d + iz] = -2 - best;        // only when a corner has to be closed
                }
                // thin walls run over corner: close one of the two gaps
                for (int ix = 0; ix + 1 < w; ix++) for (int iz = 0; iz + 1 < d; iz++) {
                    int a = ix * d + iz, bb = a + d, cc = a + 1, dd = a + d + 1;
                    boolean A = got[a] >= 0, B = got[bb] >= 0, E = got[cc] >= 0, D = got[dd] >= 0;
                    if (A && D && !B && !E) close(got, cover, bb, cc);
                    else if (B && E && !A && !D) close(got, cover, a, dd);
                }
                for (int ix = 0; ix < w; ix++) for (int iz = 0; iz < d; iz++) if (got[ix * d + iz] >= 0) cells.put(key(x0 + ix, z0 + iz), states[got[ix * d + iz]]);
            }
            // single things: the nearest place; of two that meet the first one stays (the same in every layer)
            List<Integer> single = new ArrayList<>();
            for (int i : layer.getValue()) if (kinds[b.pal[i] & 0xFFFF] == POINT || kinds[b.pal[i] & 0xFFFF] == HANGS) single.add(i);
            single.sort(Comparator.<Integer>comparingInt(i -> b.xyz[3 * i]).thenComparingInt(i -> b.xyz[3 * i + 2]));
            Set<Long> taken = new HashSet<>();
            for (int i : single) {
                BlockState st = states[b.pal[i] & 0xFFFF];
                int[] t = place(b.xyz[3 * i], b.xyz[3 * i + 2], px, pz);
                if (kinds[b.pal[i] & 0xFFFF] == HANGS) { hanging.computeIfAbsent(y, q -> new ArrayList<>()).add(new Object[]{t[0], t[1], st}); continue; }
                if (st.getBlock() instanceof BedBlock) {
                    if (st.get(BedBlock.PART) != BedPart.FOOT) continue;
                    Direction f = st.get(HorizontalFacingBlock.FACING);
                    long foot = key(t[0], t[1]), head = key(t[0] + f.getOffsetX(), t[1] + f.getOffsetZ());
                    if (cells.containsKey(foot) || cells.containsKey(head) || !taken.add(foot) || !taken.add(head)) continue;
                    cells.put(foot, st);
                    cells.put(head, st.with(BedBlock.PART, BedPart.HEAD));
                    continue;
                }
                if (!taken.add(key(t[0], t[1]))) continue;
                if (st.contains(Properties.ROTATION)) st = st.with(Properties.ROTATION, (st.get(Properties.ROTATION) + 2) & 15);
                if (st.contains(Properties.CHEST_TYPE)) st = st.with(Properties.CHEST_TYPE, ChestType.SINGLE);
                cells.put(key(t[0], t[1]), st);
            }
        }
        // what hangs on a wall looks for one
        for (var e : hanging.entrySet()) {
            Map<Long, BlockState> cells = out.get(e.getKey());
            for (Object[] h : e.getValue()) hang(cells, (int) h[0], (int) h[1], (BlockState) h[2]);
        }
        join(out);
        return write(b, name, out, px, pz);
    }

    private static void close(int[] got, int[] cover, int a, int b) {
        int c = cover[a] + 2 >= cover[b] ? a : b;        // the same side all along the wall
        if (cover[c] >= 3 && got[c] <= -2) got[c] = -2 - got[c];
    }

    /** Where the middle of a block goes to. */
    static int[] place(double x, double z, double px, double pz) {
        double ux = x - px, uz = z - pz;
        return new int[]{(int) Math.floor((ux - uz) * C + px + 0.5), (int) Math.floor((ux + uz) * C + pz + 0.5)};
    }

    private static Direction facing(BlockState st) {
        return st.contains(Properties.HORIZONTAL_FACING) ? st.get(Properties.HORIZONTAL_FACING) : null;
    }

    private static void hang(Map<Long, BlockState> cells, int x, int z, BlockState st) {
        Direction f = facing(st);
        if (f == null) return;
        Direction r = f.rotateYClockwise();
        int[][] at = {{x, z}, {x + f.getOffsetX(), z + f.getOffsetZ()}, {x + r.getOffsetX(), z + r.getOffsetZ()}, {x + f.getOffsetX() + r.getOffsetX(), z + f.getOffsetZ() + r.getOffsetZ()}};
        for (int[] p : at) {
            if (cells.containsKey(key(p[0], p[1]))) continue;
            for (Direction q : new Direction[]{f, r}) {
                BlockState wall = cells.get(key(p[0] - q.getOffsetX(), p[1] - q.getOffsetZ()));
                if (wall == null || !wall.isSideSolidFullSquare(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, q)) continue;
                cells.put(key(p[0], p[1]), st.with(Properties.HORIZONTAL_FACING, q));
                return;
            }
        }
    }

    // ================================================================== joining up again
    private static BlockState at(Map<Integer, Map<Long, BlockState>> all, int x, int y, int z) {
        Map<Long, BlockState> l = all.get(y);
        BlockState st = l == null ? null : l.get(key(x, z));
        return st == null ? Blocks.AIR.getDefaultState() : st;
    }

    private static void join(Map<Integer, Map<Long, BlockState>> all) {
        // stairs: a slanted row is a zigzag; its outer places look one way and its inner ones the other, so the corners join.
        // The corner of a hip roof becomes a straight one: it already looked slanted.
        Map<Integer, Map<Long, BlockState>> turned = new HashMap<>();
        for (var l : all.entrySet()) for (var c : l.getValue().entrySet()) {
            BlockState st = c.getValue();
            if (!(st.getBlock() instanceof StairsBlock)) continue;
            int x = (int) (c.getKey() >> 32), z = (int) (long) c.getKey(), y = l.getKey();
            Direction f = st.get(StairsBlock.FACING), r = f.rotateYClockwise();
            StairShape sh = st.get(StairsBlock.SHAPE);
            Direction to;
            if (sh == StairShape.OUTER_LEFT || sh == StairShape.INNER_LEFT) to = f;
            else if (sh == StairShape.OUTER_RIGHT || sh == StairShape.INNER_RIGHT) to = r;
            else {
                boolean outer = row(all, st, x, y, z, f) || row(all, st, x, y, z, r), inner = row(all, st, x, y, z, f.getOpposite()) || row(all, st, x, y, z, r.getOpposite());
                to = inner && !outer ? r : f;
            }
            turned.computeIfAbsent(y, q -> new HashMap<>()).put(c.getKey(), st.with(StairsBlock.FACING, to).with(StairsBlock.SHAPE, StairShape.STRAIGHT));
        }
        turned.forEach((y, m) -> all.get(y).putAll(m));
        for (var l : all.entrySet()) for (var c : l.getValue().entrySet()) {
            BlockState st = c.getValue();
            Block b = st.getBlock();
            int x = (int) (c.getKey() >> 32), z = (int) (long) c.getKey(), y = l.getKey();
            if (b instanceof StairsBlock) c.setValue(st.with(StairsBlock.SHAPE, stair(all, st, x, y, z)));
            else if (b instanceof HorizontalConnectingBlock || b instanceof WallBlock) c.setValue(connect(all, st, x, y, z));
            else if (b instanceof AbstractRailBlock) c.setValue(rail(all, st, x, y, z));
        }
    }

    /** Before the stairs are turned one by one: is the neighbour one of the same row? */
    private static boolean row(Map<Integer, Map<Long, BlockState>> all, BlockState st, int x, int y, int z, Direction d) {
        BlockState o = at(all, x + d.getOffsetX(), y, z + d.getOffsetZ());
        return same(st, o) && o.get(StairsBlock.FACING) == st.get(StairsBlock.FACING) && o.get(StairsBlock.SHAPE) == StairShape.STRAIGHT;
    }

    /** Stairs of the same half. */
    private static boolean same(BlockState a, BlockState o) { return o.getBlock() instanceof StairsBlock && o.get(StairsBlock.HALF) == a.get(StairsBlock.HALF); }

    /** The game's own rule for the corners of stairs. */
    private static StairShape stair(Map<Integer, Map<Long, BlockState>> all, BlockState st, int x, int y, int z) {
        Direction f = st.get(StairsBlock.FACING);
        BlockState front = at(all, x + f.getOffsetX(), y, z + f.getOffsetZ());
        if (same(st, front)) {
            Direction o = front.get(StairsBlock.FACING);
            if (o.getAxis() != f.getAxis() && other(all, st, x, y, z, o.getOpposite())) return o == f.rotateYCounterclockwise() ? StairShape.OUTER_LEFT : StairShape.OUTER_RIGHT;
        }
        BlockState back = at(all, x - f.getOffsetX(), y, z - f.getOffsetZ());
        if (same(st, back)) {
            Direction o = back.get(StairsBlock.FACING);
            if (o.getAxis() != f.getAxis() && other(all, st, x, y, z, o)) return o == f.rotateYCounterclockwise() ? StairShape.INNER_LEFT : StairShape.INNER_RIGHT;
        }
        return StairShape.STRAIGHT;
    }

    private static boolean other(Map<Integer, Map<Long, BlockState>> all, BlockState st, int x, int y, int z, Direction d) {
        BlockState o = at(all, x + d.getOffsetX(), y, z + d.getOffsetZ());
        return !same(st, o) || o.get(StairsBlock.FACING) != st.get(StairsBlock.FACING);
    }

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BlockState connect(Map<Integer, Map<Long, BlockState>> all, BlockState st, int x, int y, int z) {
        Block b = st.getBlock();
        boolean[] on = new boolean[4];
        for (int i = 0; i < 4; i++) {
            Direction d = SIDES[i];
            BlockState o = at(all, x + d.getOffsetX(), y, z + d.getOffsetZ());
            boolean full = false;
            try { full = o.isSideSolidFullSquare(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, d.getOpposite()); } catch (Exception ignored) {}
            try {
                if (b instanceof FenceBlock f) on[i] = f.canConnect(o, full, d.getOpposite());
                else if (b instanceof PaneBlock p) on[i] = p.connectsTo(o, full);
                else on[i] = !o.isAir() && (o.isIn(BlockTags.WALLS) || o.getBlock() instanceof PaneBlock || full && !Block.cannotConnect(o));
            } catch (Exception e) { on[i] = full; }
        }
        if (b instanceof WallBlock) {
            BlockState up = at(all, x, y + 1, z);
            boolean high = !up.isAir() && (up.getBlock() instanceof WallBlock || Block.isShapeFullCube(shape(up)));
            Property[] p = {WallBlock.NORTH_SHAPE, WallBlock.EAST_SHAPE, WallBlock.SOUTH_SHAPE, WallBlock.WEST_SHAPE};
            for (int i = 0; i < 4; i++) st = (BlockState) st.with(p[i], (Comparable) (on[i] ? high ? WallShape.TALL : WallShape.LOW : WallShape.NONE));
            boolean straight = on[0] && on[2] && !on[1] && !on[3] || on[1] && on[3] && !on[0] && !on[2];
            return st.with(WallBlock.UP, !straight || high && !(up.getBlock() instanceof WallBlock && Block.isShapeFullCube(shape(up))));
        }
        return st.with(HorizontalConnectingBlock.NORTH, on[0]).with(HorizontalConnectingBlock.EAST, on[1]).with(HorizontalConnectingBlock.SOUTH, on[2]).with(HorizontalConnectingBlock.WEST, on[3]);
    }

    private static BlockState rail(Map<Integer, Map<Long, BlockState>> all, BlockState st, int x, int y, int z) {
        boolean n = railAt(all, x, y, z - 1), e = railAt(all, x + 1, y, z), s = railAt(all, x, y, z + 1), w = railAt(all, x - 1, y, z);
        RailShape r = n && s ? RailShape.NORTH_SOUTH : e && w ? RailShape.EAST_WEST : s && e ? RailShape.SOUTH_EAST : s && w ? RailShape.SOUTH_WEST : n && w ? RailShape.NORTH_WEST : n && e ? RailShape.NORTH_EAST
                : e || w ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        boolean curve = r.ordinal() >= RailShape.SOUTH_EAST.ordinal();
        if (curve && !st.contains(Properties.RAIL_SHAPE)) st = Blocks.RAIL.getDefaultState();      // the others cannot go round a corner
        return st.contains(Properties.RAIL_SHAPE) ? st.with(Properties.RAIL_SHAPE, r) : st.contains(Properties.STRAIGHT_RAIL_SHAPE) ? st.with(Properties.STRAIGHT_RAIL_SHAPE, r) : st;
    }

    private static boolean railAt(Map<Integer, Map<Long, BlockState>> all, int x, int y, int z) {
        for (int k = -1; k <= 1; k++) if (at(all, x, y + k, z).getBlock() instanceof AbstractRailBlock) return true;
        return false;
    }

    // ================================================================== the result
    private static Blueprint write(Blueprint b, String name, Map<Integer, Map<Long, BlockState>> out, double px, double pz) {
        Map<String, Integer> index = new LinkedHashMap<>();
        Map<BlockState, Integer> of = new IdentityHashMap<>();
        List<Integer> colors = new ArrayList<>();
        int n = 0;
        for (var l : out.values()) n += l.size();
        int[] xyz = new int[3 * n];
        short[] pal = new short[n];
        int i = 0;
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        Map<String, Integer> old = new HashMap<>();
        for (int k = 0; k < b.palette.length; k++) old.putIfAbsent(id(b.palette[k]), b.colors[k]);
        for (var l : out.entrySet()) for (var c : l.getValue().entrySet()) {
            Integer p = of.get(c.getValue());
            if (p == null) {
                String t = BlockStates.toText(c.getValue());
                p = index.computeIfAbsent(t, q -> { colors.add(old.getOrDefault(id(t), 0x9CA3AF)); return index.size(); });
                of.put(c.getValue(), p);
            }
            int[] v = {(int) (c.getKey() >> 32), l.getKey(), (int) (long) c.getKey()};
            for (int a = 0; a < 3; a++) { xyz[3 * i + a] = v[a]; lo[a] = Math.min(lo[a], v[a]); hi[a] = Math.max(hi[a], v[a]); }
            pal[i++] = (short) (int) p;
        }
        Blueprint r = new Blueprint(name, index.keySet().toArray(new String[0]), colors.stream().mapToInt(Integer::intValue).toArray(), xyz, pal,
                n == 0 ? 0 : hi[0] - lo[0] + 1, n == 0 ? 0 : hi[1] - lo[1] + 1, n == 0 ? 0 : hi[2] - lo[2] + 1);
        for (Blueprint.Extra e : b.extras) {
            Blueprint.Extra t = Details.slanted(e, px, pz, out);
            if (t != null) r.extras.add(t);
        }
        return r;
    }

    private static String id(String state) { int k = state.indexOf('['); return k < 0 ? state : state.substring(0, k); }
}
