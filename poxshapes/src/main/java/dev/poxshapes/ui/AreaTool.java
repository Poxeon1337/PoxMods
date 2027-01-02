package dev.poxshapes.ui;

import dev.poxshapes.AreaBox;
import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.creative.Builds;
import dev.poxshapes.creative.Changes;
import dev.poxshapes.creative.Terrain;
import dev.poxshapes.render.BlockStates;
import dev.poxshapes.render.LiveRender;
import dev.poxshapes.shape.BlueprintModel;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * What the live editor's Area tool can do with the marked blocks: move, clone, stack, smear, turn, mirror, fill, replace,
 * hollow out, delete, copy and paste. The marked blocks are a box, or everything that hangs together at the clicked block.
 * Works on the real blocks (World) or on the plan (Plan), see {@link LiveEditorScreen#apply}.
 */
final class AreaTool {
    private final LiveEditorScreen ed;

    AreaTool(LiveEditorScreen ed) { this.ed = ed; }

    // ================================================================== what is marked
    static final int BOX = 0, SAME = 1, BUILD = 2, JOINED = 3;
    static final String[] SELECT = {"Box: two corners", "Same block, joined", "Build without the ground", "Everything joined"};
    static int select;
    /** Marked one by one (null: the whole box). Goes away when the box is changed. */
    private static LongOpenHashSet cells;
    private static int[] cellsA, cellsB;
    private static int version;
    static final int MAX_MARK = 250_000, MAX_READ = 1_000_000, MAX_SHOWN = 60_000;

    static int[][] box() {
        if (ShapeManager.markA == null || ShapeManager.markB == null) return null;
        return AreaBox.sorted(ShapeManager.markA, ShapeManager.markB);
    }

    private static LongOpenHashSet marked() {
        if (cells != null && (!Arrays.equals(cellsA, ShapeManager.markA) || !Arrays.equals(cellsB, ShapeManager.markB))) { cells = null; version++; }
        return cells;
    }

    /** Blocks marked one by one, -1 when the whole box is meant. */
    static int count() { LongOpenHashSet s = marked(); return s == null ? -1 : s.size(); }

    static void mark(int[] a, int[] b, LongOpenHashSet set) {
        ShapeManager.markA = a; ShapeManager.markB = b;
        cells = set; cellsA = a; cellsB = b;
        version++;
    }

    record Marks(int[] a, int[] b, LongOpenHashSet set) {
        static Marks now() { return new Marks(ShapeManager.markA, ShapeManager.markB, marked()); }
        void back() { mark(a, b, set); }
    }

    /** A click with one of the "joined" ways: marks what hangs together. {@code more}: on top of what is marked. */
    void flood(int x, int y, int z, boolean more) {
        BlockState start = ed.blockAt(x, y, z);
        if (start.isAir()) { ed.say("Aim at a block", CONFLICT); return; }
        Marks was = Marks.now();
        LongOpenHashSet set = more && marked() != null ? new LongOpenHashSet(marked()) : new LongOpenHashSet(), seen = new LongOpenHashSet();
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        boolean groundToo = Terrain.natural(start);
        q.enqueue(Changes.key(x, y, z));
        seen.add(Changes.key(x, y, z));
        int n = 0;
        while (!q.isEmpty() && n < MAX_MARK) {
            long k = q.dequeueLong();
            set.add(k);
            n++;
            int cx = Changes.x(k), cy = Changes.y(k), cz = Changes.z(k);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                long o = Changes.key(cx + dx, cy + dy, cz + dz);
                if (!seen.add(o)) continue;
                BlockState st = ed.blockAt(cx + dx, cy + dy, cz + dz);
                if (st.isAir() || st.isLiquid()) continue;
                boolean in = switch (select) {
                    case SAME -> st.getBlock() == start.getBlock();
                    case BUILD -> !Terrain.natural(st) && !st.isReplaceable() || groundToo && st.getBlock() == start.getBlock();
                    default -> true;
                };
                if (in) q.enqueue(o);
            }
        }
        if (select == BUILD) inside(set);
        int[] a = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, b = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long k : set.toLongArray()) {
            int[] p = {Changes.x(k), Changes.y(k), Changes.z(k)};
            for (int i = 0; i < 3; i++) { a[i] = Math.min(a[i], p[i]); b[i] = Math.max(b[i], p[i]); }
        }
        mark(a, b, set);
        LiveEditorScreen.pushUndo(() -> { was.back(); ed.buildPanel(); }, null);
        Sounds.click();
        ed.say(Ui.num(set.size()) + " blocks marked" + (n >= MAX_MARK ? " - there are more, stopped here" : ""), n >= MAX_MARK ? CONFLICT : GOOD);
        ed.buildPanel();
    }

    /** What stands free inside (a chest in the middle of a room): everything built between the lowest and the highest marked block of a column. */
    private void inside(LongOpenHashSet set) {
        Map<Long, int[]> cols = new java.util.HashMap<>();
        for (long k : set.toLongArray()) {
            int y = Changes.y(k);
            int[] c = cols.computeIfAbsent(Changes.key(Changes.x(k), 0, Changes.z(k)), q -> new int[]{y, y});
            c[0] = Math.min(c[0], y); c[1] = Math.max(c[1], y);
        }
        // the floor of a room without its own floor is the ground: look as far down as the build goes
        int low = Integer.MAX_VALUE;
        for (int[] c : cols.values()) low = Math.min(low, c[0]);
        for (var e : cols.entrySet()) for (int y = low; y < e.getValue()[1]; y++) {
            long k = Changes.key(Changes.x(e.getKey()), y, Changes.z(e.getKey()));
            if (set.contains(k)) continue;
            BlockState st = ed.blockAt(Changes.x(k), y, Changes.z(k));
            if (!st.isAir() && !st.isLiquid() && !Terrain.natural(st) && !st.isReplaceable()) set.add(k);
        }
    }

    /** The marked places with their blocks; null (and a message) when there is nothing or too much. */
    private Long2ObjectLinkedOpenHashMap<BlockState> read(boolean air) {
        int[][] b = box();
        if (b == null) { ed.say("Mark an area first", CONFLICT); return null; }
        Long2ObjectLinkedOpenHashMap<BlockState> out = new Long2ObjectLinkedOpenHashMap<>();
        LongOpenHashSet set = marked();
        if (set == null && AreaBox.volume(b[0], b[1]) > MAX_READ) { ed.say("Area too big (" + Ui.num(AreaBox.volume(b[0], b[1])) + " blocks, max " + Ui.num(MAX_READ) + ")", CONFLICT); return null; }
        for (int y = b[0][1]; y <= b[1][1]; y++) for (int z = b[0][2]; z <= b[1][2]; z++) for (int x = b[0][0]; x <= b[1][0]; x++) {
            long k = Changes.key(x, y, z);
            if (set != null && !set.contains(k)) continue;
            BlockState st = ed.blockAt(x, y, z);
            if (air || !st.isAir()) out.put(k, st);
        }
        return out;
    }

    /** Block types in the area, most first (for Replace). */
    private static int typesOf = -1;
    private static long typesAt;
    private static List<Map.Entry<Block, Integer>> types = List.of();

    private List<Map.Entry<Block, Integer>> types() {
        int[][] b = box();
        if (b == null || marked() == null && AreaBox.volume(b[0], b[1]) > 200_000) return List.of();
        int key = Arrays.hashCode(new int[]{Arrays.hashCode(b[0]), Arrays.hashCode(b[1]), version, ed.real() ? 1 : 0});
        if (key == typesOf && System.currentTimeMillis() - typesAt < 3000) return types;
        typesOf = key;
        typesAt = System.currentTimeMillis();
        Map<Block, Integer> n = new LinkedHashMap<>();
        var l = read(false);
        if (l != null) for (BlockState st : l.values()) n.merge(st.getBlock(), 1, Integer::sum);
        List<Map.Entry<Block, Integer>> e = new ArrayList<>(n.entrySet());
        e.sort((x, y) -> y.getValue() - x.getValue());
        return types = e;
    }

    // ================================================================== in place
    static final String[] PARTS = {"Everything", "Walls", "All sides", "Floor", "Ceiling", "Edges"};
    private static int part;
    /** Replace: which block (null: every block). */
    private static Block replace;

    private static boolean inPart(int x, int y, int z, int[] a, int[] b) {
        boolean ex = x == a[0] || x == b[0], ey = y == a[1] || y == b[1], ez = z == a[2] || z == b[2];
        return switch (part) {
            case 1 -> ex || ez;
            case 2 -> ex || ey || ez;
            case 3 -> y == a[1];
            case 4 -> y == b[1];
            case 5 -> (ex ? 1 : 0) + (ey ? 1 : 0) + (ez ? 1 : 0) >= 2;
            default -> true;
        };
    }

    private void fill() {
        int[][] b = box();
        if (b == null) { ed.say("Mark an area first", CONFLICT); return; }
        Builds.Fill f = ed.filling(new int[]{b[0][0], b[0][1], b[0][2], b[1][0], b[1][1], b[1][2]});
        if (f == null) return;
        LongOpenHashSet set = marked();
        if (AreaBox.volume(b[0], b[1]) > 4_000_000L) { ed.say("Area too big (max 4 million blocks)", CONFLICT); return; }
        Changes c = new Changes();
        for (int y = b[0][1]; y <= b[1][1]; y++) for (int z = b[0][2]; z <= b[1][2]; z++) for (int x = b[0][0]; x <= b[1][0]; x++) {
            if (!inPart(x, y, z, b[0], b[1]) || set != null && !set.contains(Changes.key(x, y, z))) continue;
            BlockState st = f.at(x, y, z);
            if (st != null) c.set(x, y, z, st);
        }
        ed.apply(PARTS[part].equals("Everything") ? "Fill" : "Fill: " + PARTS[part].toLowerCase(java.util.Locale.ROOT), c, 2, null, null);
    }

    private void replace() {
        var src = read(false);
        if (src == null) return;
        int[][] b = box();
        Builds.Fill f = ed.filling(new int[]{b[0][0], b[0][1], b[0][2], b[1][0], b[1][1], b[1][2]});
        if (f == null) return;
        Changes c = new Changes();
        for (var e : src.long2ObjectEntrySet()) {
            long k = e.getLongKey();
            if (replace != null && e.getValue().getBlock() != replace) continue;
            BlockState st = f.at(Changes.x(k), Changes.y(k), Changes.z(k));
            if (st != null && st.getBlock() != e.getValue().getBlock()) c.set(k, st.isAir() ? st : Builds.like(st, e.getValue()));
        }
        ed.apply("Replace", c, 2, null, null);
    }

    private void delete() {
        var src = read(false);
        if (src == null) return;
        Changes c = new Changes();
        for (long k : src.keySet().toLongArray()) c.set(k, Changes.AIR);
        ed.apply("Delete", c, 1, null, null);
    }

    /** Takes out everything that has marked blocks on all six sides. */
    private void hollow() {
        var src = read(false);
        if (src == null) return;
        Changes c = new Changes();
        for (long k : src.keySet().toLongArray()) {
            int x = Changes.x(k), y = Changes.y(k), z = Changes.z(k);
            if (src.containsKey(Changes.key(x + 1, y, z)) && src.containsKey(Changes.key(x - 1, y, z)) && src.containsKey(Changes.key(x, y + 1, z))
                    && src.containsKey(Changes.key(x, y - 1, z)) && src.containsKey(Changes.key(x, y, z + 1)) && src.containsKey(Changes.key(x, y, z - 1))) c.set(k, Changes.AIR);
        }
        ed.apply("Hollow out", c, 0, null, null);
    }

    /** Turn (a quarter clockwise) or mirror where it stands. {@code way}: 0 turn, 1 mirror east-west, 2 north-south, 3 upside down */
    private void turn(int way) {
        var src = read(false);
        if (src == null) return;
        if (src.isEmpty()) { ed.say("Nothing marked", CONFLICT); return; }
        int[][] b = box();
        int sx = b[1][0] - b[0][0] + 1, sy = b[1][1] - b[0][1] + 1, sz = b[1][2] - b[0][2] + 1;
        // the turned box keeps its middle (as near as whole blocks allow)
        int nx = way == 0 ? b[0][0] + Math.floorDiv(sx - sz, 2) : b[0][0], nz = way == 0 ? b[0][2] + Math.floorDiv(sz - sx, 2) : b[0][2];
        Changes c = new Changes();
        LongOpenHashSet set = marked() == null ? null : new LongOpenHashSet();
        for (long k : src.keySet().toLongArray()) c.set(k, Changes.AIR);
        for (var e : src.long2ObjectEntrySet()) {
            int x = Changes.x(e.getLongKey()) - b[0][0], y = Changes.y(e.getLongKey()) - b[0][1], z = Changes.z(e.getLongKey()) - b[0][2];
            int tx = way == 0 ? sz - 1 - z : way == 1 ? sx - 1 - x : x, ty = way == 3 ? sy - 1 - y : y, tz = way == 0 ? x : way == 2 ? sz - 1 - z : z;
            BlockState st = way == 3 ? Builds.flip(e.getValue()) : BlockStates.transform(e.getValue(), way == 0 ? 1 : 0, way == 1, way == 2);
            long to = Changes.key(nx + tx, b[0][1] + ty, nz + tz);
            c.copy(to, st, e.getLongKey());
            if (set != null) set.add(to);
        }
        Marks was = Marks.now();
        int[] na = {nx, b[0][1], nz}, nb = way == 0 ? new int[]{nx + sz - 1, b[1][1], nz + sx - 1} : b[1].clone();
        Marks now = new Marks(na, nb, set);
        if (ed.apply(way == 0 ? "Turn" : "Mirror", c, 1, was::back, now::back)) now.back();
    }

    // ================================================================== clipboard
    /** Copied blocks, places relative to the corner {low x, low y, low z}; contents only from worlds of your own. */
    private static final class Clip {
        final Long2ObjectLinkedOpenHashMap<BlockState> blocks = new Long2ObjectLinkedOpenHashMap<>();
        final Map<Long, NbtCompound> data = new java.util.concurrent.ConcurrentHashMap<>();
        int sx, sy, sz;
    }

    private static Clip clip;
    private static int clipTurn;

    static boolean hasClip() { return clip != null; }

    private boolean copy() {
        var src = read(false);
        if (src == null) return false;
        if (src.isEmpty()) { ed.say("Nothing marked", CONFLICT); return false; }
        int[][] b = box();
        Clip c = new Clip();
        c.sx = b[1][0] - b[0][0] + 1; c.sy = b[1][1] - b[0][1] + 1; c.sz = b[1][2] - b[0][2] + 1;
        List<long[]> full = new ArrayList<>();
        for (var e : src.long2ObjectEntrySet()) {
            long k = e.getLongKey(), r = Changes.key(Changes.x(k) - b[0][0], Changes.y(k) - b[0][1], Changes.z(k) - b[0][2]);
            c.blocks.put(r, e.getValue());
            if (e.getValue().hasBlockEntity()) full.add(new long[]{k, r});
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (dev.poxshapes.Space.now() != null) {
            for (long[] f : full) { var be = dev.poxshapes.Space.world().getBlockEntity(BlockPos.fromLong(f[0])); if (be != null) c.data.put(f[1], be.createNbtWithId(dev.poxshapes.Space.world().getRegistryManager())); }
        } else if (ed.real() && mc.getServer() != null && !full.isEmpty()) {
            var dim = mc.world.getRegistryKey();
            var srv = mc.getServer();
            srv.execute(() -> {
                var w = srv.getWorld(dim);
                if (w != null) for (long[] f : full) {
                    var be = w.getBlockEntity(BlockPos.fromLong(f[0]));
                    if (be != null) c.data.put(f[1], be.createNbtWithId(srv.getRegistryManager()));
                }
            });
        }
        clip = c;
        clipTurn = 0;
        Sounds.click();
        ed.say(Ui.num(c.blocks.size()) + " blocks copied  \u00b7  Ctrl+V: paste");
        return true;
    }

    private Changes paste(int x, int y, int z) {
        Changes c = new Changes();
        for (var e : clip.blocks.long2ObjectEntrySet()) {
            int[] p = turned(Changes.x(e.getLongKey()), Changes.z(e.getLongKey()));
            long k = Changes.key(x + p[0], y + Changes.y(e.getLongKey()), z + p[1]);
            c.set(k, BlockStates.transform(e.getValue(), clipTurn, false, false));
            c.contents(k, clip.data.get(e.getLongKey()));
        }
        return c;
    }

    /** Place in the clipboard after its turns, the middle of the bottom at 0, 0. */
    private static int[] turned(int x, int z) {
        int sx = clip.sx, sz = clip.sz;
        for (int t = 0; t < clipTurn; t++) { int nx = sz - 1 - z; z = x; x = nx; int s = sx; sx = sz; sz = s; }
        return new int[]{x - sx / 2, z - sz / 2};
    }

    // ================================================================== with a preview: move, clone, stack, smear, paste
    enum Op {
        MOVE("Move", "where the box is"), CLONE("Clone", "a second one there"),
        STACK("Stack", "repeated in a row"), SMEAR("Smear", "drawn out"), PASTE("Paste", "as often as you like");
        final String label, tip;
        Op(String l, String t) { label = l; tip = t; }
    }

    Op op;
    private int dx, dy, dz, copies = 1;
    private static boolean airToo, freeOnly;
    private Long2ObjectLinkedOpenHashMap<BlockState> src;
    private int srcVersion;

    void begin(Op o) {
        if (o == Op.PASTE) {
            if (clip == null) { ed.say("Nothing copied yet", CONFLICT); return; }
            op = o;
            shown = null;
            ed.buildPanel();
            return;
        }
        src = read(airToo);
        if (src == null) return;
        if (src.isEmpty()) { ed.say("There is no block in the area", CONFLICT); src = null; return; }
        op = o;
        int[][] b = box();
        int[] l = ed.lookAxis();
        int size = b[1][l[0]] - b[0][l[0]] + 1;
        int[] d = new int[3];
        d[l[0]] = l[1] * (o == Op.MOVE || o == Op.SMEAR ? 1 : size);
        dx = d[0]; dy = d[1]; dz = d[2];
        copies = 1;
        shown = null;
        Sounds.click();
        ed.buildPanel();
    }

    void cancel() {
        op = null;
        src = null;
        drag = -1;
        shown = null;
        ed.buildPanel();
    }

    /** Steps from the marked blocks to every copy. */
    private List<int[]> steps() {
        List<int[]> l = new ArrayList<>();
        if (op == Op.STACK) for (int k = 1; k <= copies; k++) l.add(new int[]{dx * k, dy * k, dz * k});
        else if (op == Op.SMEAR) {
            int n = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
            for (int k = 1; k <= n; k++) l.add(new int[]{Math.round(dx * k / (float) n), Math.round(dy * k / (float) n), Math.round(dz * k / (float) n)});
        } else l.add(new int[]{dx, dy, dz});
        return l;
    }

    private void go() {
        if (op == null || src == null) return;
        if (dx == 0 && dy == 0 && dz == 0) { ed.say("Move it first: arrows, wheel or numbers", CONFLICT); return; }
        List<int[]> st = steps();
        if ((long) src.size() * st.size() > 4_000_000L) { ed.say("Too many blocks (max 4 million)", CONFLICT); return; }
        Changes c = new Changes();
        boolean move = op == Op.MOVE;
        if (move) for (var e : src.long2ObjectEntrySet()) if (!e.getValue().isAir()) c.set(e.getLongKey(), Changes.AIR);
        for (int[] s : st) for (var e : src.long2ObjectEntrySet()) {
            long k = e.getLongKey(), to = Changes.key(Changes.x(k) + s[0], Changes.y(k) + s[1], Changes.z(k) + s[2]);
            if (!move && src.containsKey(to) && !src.get(to).isAir()) continue;             // the original stays whole
            if (freeOnly && !(move && src.containsKey(to))) {
                BlockState w = ed.blockAt(Changes.x(to), Changes.y(to), Changes.z(to));
                if (!w.isAir() && !w.isReplaceable()) continue;
            }
            c.copy(to, e.getValue(), k);
        }
        Marks was = Marks.now();
        Marks now = was;
        if (move) {
            LongOpenHashSet set = null;
            if (marked() != null) { set = new LongOpenHashSet(); for (long k : marked().toLongArray()) set.add(Changes.key(Changes.x(k) + dx, Changes.y(k) + dy, Changes.z(k) + dz)); }
            int[][] b = box();
            now = new Marks(new int[]{b[0][0] + dx, b[0][1] + dy, b[0][2] + dz}, new int[]{b[1][0] + dx, b[1][1] + dy, b[1][2] + dz}, set);
        }
        if (!ed.apply(op.label, c, 1, move ? was::back : null, move ? now::back : null)) return;
        now.back();
        cancel();
    }

    // ------------------------------------------------------------------ arrows
    private int drag = -1, dragButton;
    private double[] dragFrom;
    private int[] dragWas;
    private double[] ground;

    boolean dragging() { return drag >= 0; }

    private double[] centre() {
        int[][] b = box();
        if (b == null || op == null || op == Op.PASTE) return null;
        return new double[]{(b[0][0] + b[1][0] + 1) / 2.0 + dx, (b[0][1] + b[1][1] + 1) / 2.0 + dy, (b[0][2] + b[1][2] + 1) / 2.0 + dz};
    }

    /** @return true when the click was used */
    boolean press(int button, double mx, double my, LiveEditorScreen.Hit h) {
        if (op == null) return false;
        boolean cr = Settings.liveCreative;
        if (op != Op.PASTE) {
            double[] c = centre();
            int a = ed.gizmoAt(mx, my, c);
            if (a >= 0) {
                drag = a; dragButton = button;
                dragWas = new int[]{dx, dy, dz};
                dragFrom = c;
                double[] r = ed.mouseRay(mx, my);
                ground = a == 3 ? ed.onGround(mx, my, c[1]) : null;
                grabbed = a == 3 ? 0 : AreaBox.pull(c, a, r);
                Sounds.click();
                return true;
            }
        }
        if (button == (cr ? 1 : 0)) {
            if (op == Op.PASTE) {
                if (h == null) { ed.say("Aim at a block", CONFLICT); return true; }
                Changes c = paste(h.ax(), h.ay(), h.az());
                if (freeOnly) c = Builds.mode(c, 2);
                ed.apply("Paste", c, 1, null, null);
            } else go();
            return true;
        }
        if (cr && button == 0) { cancel(); ed.say("Stopped", TEXT_DIM); return true; }
        return button == 0;
    }

    private double grabbed;

    void pull(double mx, double my) {
        if (drag < 0) return;
        int[] n = dragWas.clone();
        if (drag == 3) {
            double[] g = ed.onGround(mx, my, dragFrom[1]);
            if (g == null || ground == null) return;
            n[0] += (int) Math.round(g[0] - ground[0]);
            n[2] += (int) Math.round(g[1] - ground[1]);
        } else {
            double to = AreaBox.pull(dragFrom, drag, ed.mouseRay(mx, my));
            if (Double.isNaN(to) || Double.isNaN(grabbed)) return;
            n[drag] += (int) Math.round(to - grabbed);
        }
        if (n[0] != dx || n[1] != dy || n[2] != dz) { dx = n[0]; dy = n[1]; dz = n[2]; Sounds.hover(); }
    }

    boolean release(int button) {
        if (drag < 0 || button != dragButton) return false;
        drag = -1;
        return true;
    }

    boolean wheel(double v) {
        if (op == null) return false;
        int s = v > 0 ? 1 : -1;
        if (op == Op.PASTE) { clipTurn = clipTurn + s & 3; shown = null; return true; }
        if (op == Op.STACK && !Screen.hasShiftDown()) { copies = Math.max(1, Math.min(256, copies + s)); ed.say(copies + (copies == 1 ? " copy" : " copies"), TEXT_DIM); return true; }
        int[] l = ed.lookAxis();
        int d = s * l[1];
        if (l[0] == 0) dx += d; else if (l[0] == 1) dy += d; else dz += d;
        ed.say(op.label + "  " + dx + " / " + dy + " / " + dz, TEXT_DIM);
        return true;
    }

    /** Keys while the Area tool is chosen. @return true when used */
    boolean key(int key, boolean ctrl, char c) {
        if (ctrl) {
            if (c == 'c') { copy(); ed.buildPanel(); return true; }
            if (c == 'x') { if (copy()) delete(); ed.buildPanel(); return true; }
            if (c == 'v') { begin(Op.PASTE); return true; }
            return false;
        }
        if (op != null) {
            if (key == 256) { cancel(); return true; }
            if ((key == 257 || key == 335) && op != Op.PASTE) { go(); return true; }
            if (c == 'r' && op == Op.PASTE) { clipTurn = clipTurn + 1 & 3; shown = null; return true; }
            if (op != Op.PASTE) {
                int[] f = ed.forward();
                int[] m = switch (key) {
                    case 265 -> new int[]{f[0], 0, f[1]};
                    case 264 -> new int[]{-f[0], 0, -f[1]};
                    case 262 -> new int[]{-f[1], 0, f[0]};
                    case 263 -> new int[]{f[1], 0, -f[0]};
                    case 266 -> new int[]{0, 1, 0};
                    case 267 -> new int[]{0, -1, 0};
                    default -> null;
                };
                if (m != null) { dx += m[0]; dy += m[1]; dz += m[2]; return true; }
            }
            return false;
        }
        if (key == 261) { delete(); return true; }
        if (c == 'r' && box() != null) { turn(0); ed.buildPanel(); return true; }
        return false;
    }

    // ------------------------------------------------------------------ preview
    private String shown;

    /** Fills the preview of the world renderer. @return false when this tool shows nothing itself */
    boolean preview(LiveEditorScreen.Hit h) {
        if (op == null) {
            LongOpenHashSet set = marked();
            String key = set == null ? "no" : "sel" + version;
            if (key.equals(shown)) return true;
            shown = key;
            if (set == null || set.size() > MAX_SHOWN) { show(List.of(), null, new int[3], ACCENT_LIGHT); return true; }
            int[][] b = box();
            List<Long> l = new ArrayList<>();
            for (long k : set.toLongArray()) l.add(BlueprintModel.pack(Changes.x(k) - b[0][0], Changes.y(k) - b[0][1], Changes.z(k) - b[0][2]));
            show(l, null, b[0], ACCENT_LIGHT);
            return true;
        }
        if (op == Op.PASTE) {
            String key = h == null ? "paste-" : "paste" + h.ax() + "," + h.ay() + "," + h.az() + "/" + clipTurn + "/" + clip.hashCode();
            LiveRender.selBox = h == null ? null : clipBox(h.ax(), h.ay(), h.az());
            if (key.equals(shown)) return true;
            shown = key;
            if (h == null) { show(List.of(), null, new int[3], 0); return true; }
            List<Long> l = new ArrayList<>();
            List<BlockState> st = new ArrayList<>();
            for (var e : clip.blocks.long2ObjectEntrySet()) {
                if (l.size() >= MAX_SHOWN) break;
                if (inside(clip.blocks, e.getLongKey())) continue;
                int[] p = turned(Changes.x(e.getLongKey()), Changes.z(e.getLongKey()));
                l.add(BlueprintModel.pack(p[0], Changes.y(e.getLongKey()), p[1]));
                st.add(e.getValue());
            }
            show(l, st, new int[]{h.ax(), h.ay(), h.az()}, GOOD);
            return true;
        }
        double[] c = centre();
        LiveRender.gizmo = c;
        if (c != null) { LiveRender.gizmoLen = ed.gizmoLength(c); LiveRender.gizmoHot = drag >= 0 ? drag : hot; }
        int[][] b = box();
        if (b == null || src == null) { cancel(); return true; }
        int k = op == Op.STACK ? copies : 1;
        LiveRender.selBox = new int[]{b[0][0] + dx * k, b[0][1] + dy * k, b[0][2] + dz * k, b[1][0] + dx * k, b[1][1] + dy * k, b[1][2] + dz * k};
        String key = op + "/" + dx + "/" + dy + "/" + dz + "/" + copies + "/" + version + "/" + src.size();
        if (key.equals(shown)) return true;
        shown = key;
        List<Long> l = new ArrayList<>();
        List<BlockState> st = new ArrayList<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        outer:
        for (int[] s : steps()) for (var e : src.long2ObjectEntrySet()) {
            if (e.getValue().isAir() || op != Op.SMEAR && inside(src, e.getLongKey())) continue;
            long p = BlueprintModel.pack(Changes.x(e.getLongKey()) - b[0][0] + s[0], Changes.y(e.getLongKey()) - b[0][1] + s[1], Changes.z(e.getLongKey()) - b[0][2] + s[2]);
            if (!seen.add(p)) continue;
            l.add(p);
            st.add(e.getValue());
            if (l.size() >= MAX_SHOWN) break outer;
        }
        show(l, st, b[0], op == Op.MOVE ? CONFLICT : GOOD);
        return true;
    }

    int hot = -1;

    void hover(double mx, double my, boolean off) { hot = op == null || op == Op.PASTE || off ? -1 : ed.gizmoAt(mx, my, centre()); }

    /** The preview has to be built again (another tool used it). */
    void stale() { shown = null; }

    private static int[] clipBox(int x, int y, int z) {
        int sx = (clipTurn & 1) == 0 ? clip.sx : clip.sz, sz = (clipTurn & 1) == 0 ? clip.sz : clip.sx;
        return new int[]{x - sx / 2, y, z - sz / 2, x - sx / 2 + sx - 1, y + clip.sy - 1, z - sz / 2 + sz - 1};
    }

    private static boolean inside(Long2ObjectLinkedOpenHashMap<BlockState> m, long k) {
        int x = Changes.x(k), y = Changes.y(k), z = Changes.z(k);
        return full(m, x + 1, y, z) && full(m, x - 1, y, z) && full(m, x, y + 1, z) && full(m, x, y - 1, z) && full(m, x, y, z + 1) && full(m, x, y, z - 1);
    }

    private static boolean full(Long2ObjectLinkedOpenHashMap<BlockState> m, int x, int y, int z) {
        BlockState st = m.get(Changes.key(x, y, z));
        return st != null && st.isOpaque();
    }

    private static final Long2ObjectOpenHashMap<Integer> COLORS = new Long2ObjectOpenHashMap<>();

    /** Map colour of a block, for previews. */
    static int color(BlockState st) {
        long k = Block.getRawIdFromState(st);
        Integer c = COLORS.get(k);
        if (c == null) {
            int v = 0;
            try { v = st.getMapColor(null, null).color; } catch (Exception ignored) { }
            COLORS.put(k, c = v == 0 ? 0x9CA3AF : v);
        }
        return c;
    }

    private static void show(List<Long> cells, List<BlockState> states, int[] anchor, int color) {
        int[] tint = null;
        if (states != null) { tint = new int[states.size()]; for (int i = 0; i < tint.length; i++) tint[i] = color(states.get(i)); }
        LiveRender.preview = Settings.livePreview ? cells : List.of();
        LiveRender.previewTint = tint;
        LiveRender.previewFlat = false;
        LiveRender.anchor = anchor.clone();
        LiveRender.previewColor = color;
        LiveRender.previewVersion++;
    }

    // ================================================================== the box
    /** Rows of the running action, or how to mark (above the rest of the Area box). @return false: nothing else to show */
    boolean top(Panel p) {
        if (op != null) {
                        p.label(() -> op == null ? "" : op.label + " - " + op.tip, () -> TEXT);
            if (op == Op.PASTE) {
                p.label(() -> clip == null ? "" : Ui.num(clip.blocks.size()) + " blocks  " + clip.sx + "\u00d7" + clip.sy + "\u00d7" + clip.sz, () -> TEXT);
                p.row(16, new Btn("Turn", () -> { clipTurn = clipTurn + 1 & 3; shown = null; }).tip("A quarter to the right  [R or wheel]"),
                        new Btn("Finish", this::cancel).accent().tip("Back to the area  [Esc]"));
            } else {
                p.add(new Num("X (east)", () -> dx, v -> dx = (int) Math.round(v), 1, true).tip("Blocks to the east, minus = west  [arrow keys]"), 18);
                p.add(new Num("Y (up)", () -> dy, v -> dy = (int) Math.round(v), 1, true).tip("Blocks up, minus = down  [Page Up / Down]"), 18);
                p.add(new Num("Z (south)", () -> dz, v -> dz = (int) Math.round(v), 1, true).tip("Blocks to the south, minus = north  [arrow keys]"), 18);
                if (op == Op.STACK) p.add(new Slider("Copies", () -> copies, v -> copies = (int) Math.round(v), 1, 64, 1, d -> Integer.toString(d.intValue())).tip("How often it is repeated  [wheel]"), 16);
                p.row(16, new Btn("Do it", this::go).accent().tip(Settings.liveCreative ? "Right click or Enter does the same" : "A click or Enter does the same"),
                        new Btn("Stop", this::cancel).tip("Nothing changes  [Esc]"));
                p.add(new Toggle("Empty places too", () -> airToo, v -> { airToo = v; src = read(v); shown = null; }).tip("Also takes the air along: what stands at the new place inside the box goes away"), 16);
            }
            p.add(new Toggle("Only where it is free", () -> freeOnly, v -> freeOnly = v).tip("Blocks that stand there already stay"), 16);
            return false;
        }
        p.add(new Dropdown("", () -> SELECT, () -> select, i -> { select = i; ed.buildPanel(); })
                .tip("What a click marks: a box between two corners, or every block that hangs together (Shift+click: more on top)"), 16);
        return true;
    }

    /** What can be done with the marked blocks. */
    void actions(Panel p) {
        java.util.function.BooleanSupplier on = () -> ShapeManager.markA != null && ShapeManager.markB != null;
        p.header(ed.real() ? "Change the blocks" : "Change the plan");
        p.row(16, new Btn("Move", () -> begin(Op.MOVE)).enabled(on).tip("Moves the marked blocks: pull the arrows, wheel along your view, Enter"),
                new Btn("Clone", () -> begin(Op.CLONE)).enabled(on).tip("Puts a second one somewhere else"));
        p.row(16, new Btn("Stack", () -> begin(Op.STACK)).enabled(on).tip("Repeats it in a row: wheel = how often"),
                new Btn("Smear", () -> begin(Op.SMEAR)).enabled(on).tip("Draws it out: every block on the way is filled"));
        p.row(16, new Btn("Turn", () -> { turn(0); ed.buildPanel(); }).enabled(on).tip("A quarter to the right, where it stands  [R]"),
                new Btn("Mirror", () -> { int[] l = ed.lookAxis(); turn(l[0] == 1 ? 3 : l[0] == 0 ? 1 : 2); ed.buildPanel(); }).enabled(on)
                        .tip("Mirrors it along your view; look straight up or down to put it upside down"));
        p.row(16, new Btn("Copy", () -> { copy(); ed.buildPanel(); }).enabled(on).tip("[Ctrl+C]"), new Btn("Cut", () -> { if (copy()) delete(); ed.buildPanel(); }).enabled(on).tip("[Ctrl+X]"),
                new Btn("Paste", () -> begin(Op.PASTE)).enabled(AreaTool::hasClip).tip("The copied blocks follow the crosshair  [Ctrl+V]"));
        p.row(16, new Btn("Hollow out", this::hollow).enabled(on).tip("Takes out every block that has marked blocks on all six sides"),
                new Btn("Delete", this::delete).enabled(on).tip("Takes the marked blocks away  [Del]"));
        p.header("Fill and replace");
        ed.fillRow(p);
        p.add(new Dropdown("Fill", () -> PARTS, () -> part, i -> part = i).tip("Which part of the box gets filled"), 16);
        p.add(new Dropdown("Replace", this::typeNames, () -> {
            List<Map.Entry<Block, Integer>> t = types();
            for (int i = 0; i < t.size(); i++) if (t.get(i).getKey() == replace) return i + 1;
            return 0;
        }, i -> { List<Map.Entry<Block, Integer>> t = types(); replace = i <= 0 || i > t.size() ? null : t.get(i - 1).getKey(); }).tip("Which blocks of the area are replaced (stairs keep their direction)"), 16);
        p.row(16, new Btn("Fill", this::fill).enabled(on).tip("Fills the chosen part of the area"), new Btn("Replace", this::replace).enabled(on).tip("Only changes blocks that are there"));
    }

    private String[] typeNames() {
        List<Map.Entry<Block, Integer>> t = types();
        String[] n = new String[Math.min(40, t.size()) + 1];
        n[0] = "Every block";
        for (int i = 1; i < n.length; i++) n[i] = t.get(i - 1).getKey().getName().getString() + "  " + Ui.num(t.get(i - 1).getValue());
        return n;
    }

    String hint(boolean look) {
        boolean cr = Settings.liveCreative;
        String use = cr ? "Right click" : "Click";
        if (op == Op.PASTE) return use + ": put it there  \u00b7  Wheel or R: turn  \u00b7  Esc: finish";
        if (op == Op.STACK) return "Wheel: how often  \u00b7  Shift + wheel: distance  \u00b7  Pull the arrows  \u00b7  " + use + " or Enter: do it  \u00b7  Esc: stop";
        if (op != null) return "Wheel: along your view  \u00b7  Pull the arrows  \u00b7  " + use + " or Enter: do it  \u00b7  Esc: stop";
        if (select != BOX) return "Click a block: marks what hangs together  \u00b7  Shift+click: more  \u00b7  Ctrl+C / X / V  \u00b7  Del: take away  \u00b7  " + (look ? "Alt: cursor" : "Esc: done");
        return null;
    }
}
