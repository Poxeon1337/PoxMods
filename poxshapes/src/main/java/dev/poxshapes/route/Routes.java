package dev.poxshapes.route;

import dev.poxshapes.Generators;
import dev.poxshapes.PoxShapes;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Space;
import dev.poxshapes.Stats;
import dev.poxshapes.render.BlockStates;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.EmptyBlockView;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The routes (paths, walls, rivers ...) of this world: each one is a blueprint shape that also carries its route as
 * text ({@link Shape#route}), so guides, layers, materials and the block check work as for every other build, and the
 * line can be changed again later. This class keeps the one that is being edited, reads the ground and makes the blocks.
 */
public final class Routes {
    private Routes() {}

    /** The route being edited and its shape (null while it has fewer than two points). */
    private static Route route = new Route();
    private static Shape shape;
    private static RouteMaker.Result result;
    /** Handles are drawn: the path tool is open, or a point was just set with the key. */
    public static boolean toolOpen;
    private static long keyUntil;
    /** The handle under the cursor (-1 none) and the place on the line where a new point would go (or null). */
    public static int hot = -1;
    public static double[] hotLine;
    /** The line the next point goes to: 0 = the drawn one, 1 ... = a branch. */
    public static int line;
    /** A new way starts here with the next click: the line it splits off from, where on it, the place. */
    public record Split(int on, double at, double[] place) {}
    public static Split split;
    private static void lines() { line = 0; split = null; }
    /** Blueprint name -> route text its blocks were made from. */
    private static final Map<String, String> made = new HashMap<>();
    private static long saveAt;
    private static String worldOf;
    /** How long the last making took: long lines are made less often while a point is pulled. */
    private static long lastMs, lastAt;
    private static boolean pending;

    /** The line of a {@link Space} while the real world is at work, and the other way round. */
    public static final class Held {
        private Route r = new Route();
        private Shape s;
        private RouteMaker.Result res;
        private boolean open, pend;
        private long key, save, ms, at;
        private int h = -1, l;
        private double[] hl;
        private Split sp;
        private String w;

        public void swap() {
            Route r0 = route; route = r; r = r0;
            Shape s0 = shape; shape = s; s = s0;
            RouteMaker.Result e0 = result; result = res; res = e0;
            boolean b = toolOpen; toolOpen = open; open = b;
            b = pending; pending = pend; pend = b;
            long t = keyUntil; keyUntil = key; key = t;
            t = saveAt; saveAt = save; save = t;
            t = lastMs; lastMs = ms; ms = t;
            t = lastAt; lastAt = at; at = t;
            int i = hot; hot = h; h = i;
            i = line; line = l; l = i;
            double[] d = hotLine; hotLine = hl; hl = d;
            Split p = split; split = sp; sp = p;
            String o = worldOf; worldOf = w; w = o;
        }
    }

    // ================================================================== which one
    /** The route that is edited. Follows the selected shape. */
    public static Route current() {
        String w = ShapeManager.worldKey + "|" + ShapeManager.currentDim();
        if (!w.equals(worldOf)) { worldOf = w; lines(); shape = null; result = null; Route n = new Route(); look(route, n); route = n; }
        if (shape != null && !ShapeManager.shapes.contains(shape)) {     // undo in the menu makes new shape objects
            Shape again = null;
            for (Shape s : ShapeManager.shapes) if (!s.route.isEmpty() && s.blueprint.equals(shape.blueprint)) again = s;
            if (again == null) { shape = null; result = null; Route n = new Route(); look(route, n); route = n; } else open(again);
        }
        return route;
    }

    public static Shape shape() { current(); return shape; }
    public static RouteMaker.Result result() { return result; }

    /** The blocks a part of the line is made of: also for parts that follow from others (null: this line has no such part). */
    public static String mix(String role) {
        Route r = current();
        if (!RouteStyles.groupOf(r.kind(), role).equals(RouteStyles.BRIDGES) && !(r.kind() == RouteStyles.Kind.BRIDGE && r.i("bridge") != 1)) return r.mix(role);
        return Bridges.mixOf(r, World::variants, role);
    }

    /** All routes of this dimension. */
    public static List<Shape> here() {
        List<Shape> l = new ArrayList<>();
        for (Shape s : ShapeManager.shapes) if (!s.route.isEmpty() && ShapeManager.inThisDim(s)) l.add(s);
        return l;
    }

    /** Takes a shape's route for editing. */
    public static boolean open(Shape s) {
        Route r = s == null ? null : Route.read(s.route);
        if (r == null) return false;
        flush();
        if (shape != s) lines();
        shape = s;
        route = r;
        if (s.x != r.ox || s.y != r.oy || s.z != r.oz) {     // the shape was moved: the line goes along, the ground is another one
            r.move(s.x - r.ox, s.y - r.oy, s.z - r.oz);
            grounds.remove(s.blueprint);
            memos.remove(s.blueprint);
        }
        result = null;
        ShapeManager.select(ShapeManager.shapes.indexOf(s));
        // the line for the handles; the blocks stay as they are
        if (Space.world() != null && r.points.size() >= 2) result = RouteMaker.make(r, new World(Space.world(), ground(s.blueprint), planned(s), memo(s.blueprint)));
        return true;
    }

    /** Starts a new route with the look of the last one. */
    public static void begin() {
        current();
        flush();
        Route n = new Route();
        look(route, n);
        route = n;
        shape = null;
        result = null;
        lines();
    }

    private static void look(Route from, Route to) {
        to.style = from.style;
        to.values.putAll(from.values);
        to.blocks.putAll(from.blocks);
        to.build = from.build;
        to.seed = System.nanoTime() & 0xFFFFFF;
    }

    public static void style(String id) { edit(r -> r.setStyle(id)); }

    // ================================================================== editing
    /** Changes the route and makes its blocks. */
    public static void edit(Consumer<Route> change) {
        change.accept(current());
        apply();
    }

    /** While a point is pulled: makes the blocks as often as the computer can follow. */
    public static void drag(Consumer<Route> change) {
        change.accept(current());
        long now = System.currentTimeMillis();
        if (now - lastAt < Math.max(40, lastMs * 4)) { pending = true; return; }
        apply();
    }

    /** What undo puts back. */
    public record State(String blueprint, String text) {}

    public static State state() { current(); return new State(shape == null ? null : shape.blueprint, route.write()); }

    public static void restore(State st) {
        current();
        Route r = Route.read(st.text());
        if (r == null) return;
        Shape s = null;
        if (st.blueprint() == null && shape != null) { Shape old = shape; shape = null; saveAt = 0; ShapeManager.delete(old); }     // there was none yet
        if (st.blueprint() != null) for (Shape o : ShapeManager.shapes) if (!o.route.isEmpty() && o.blueprint.equals(st.blueprint()) && ShapeManager.inThisDim(o)) s = o;
        shape = s;
        route = r;
        split = null;
        if (line > r.branches.size()) line = 0;
        if (s == null && st.blueprint() != null) wantName = st.blueprint();
        apply();
        wantName = null;
    }

    private static String wantName;

    /** Makes the blocks of the current route and shows them. */
    public static void apply() {
        pending = false;
        if (Space.world() == null) return;
        if (shape != null && shape.locked) { Stats.toast("This one is locked"); Route r = Route.read(shape.route); if (r != null) route = r; return; }
        if (route.points.size() < 2) {
            result = null;
            if (shape != null) { Shape s = shape; shape = null; ShapeManager.delete(s); }
            return;
        }
        long t0 = System.nanoTime();
        String name = shape != null ? shape.blueprint : wantName != null ? wantName : Generators.freeName(route.kind().label);
        RouteMaker.Result res;
        try {
            res = RouteMaker.make(route, new World(Space.world(), ground(name), shape == null ? Map.of() : planned(shape), memo(name)));
        } catch (Exception e) {
            PoxShapes.LOG.error("PoxShapes: making the route {} failed", name, e);
            Stats.toast("This line cannot be made");
            return;
        }
        if (res == null) return;
        result = res;
        if (res.note != null) Stats.toast(res.note);
        int ox = (int) Math.round(route.points.get(0).x), oz = (int) Math.round(route.points.get(0).z), oy = res.blocks.count() == 0 ? (int) Math.round(route.points.get(0).y) : res.blocks.minY();
        Blueprint bp = res.blocks.build(name, ox, oz);
        Blueprint.put(bp);
        route.ox = ox; route.oy = oy; route.oz = oz;
        boolean fresh = shape == null;
        if (fresh) {
            shape = new Shape(ShapeType.byId("blueprint"), name);
            shape.blueprint = name;
            shape.color = 0x9CA3AF;
            shape.alpha = 0.55f;
            shape.dim = ShapeManager.currentDim();
            ShapeManager.shapes.add(shape);
        }
        shape.alone = true;
        shape.turn = 0; shape.mirrorX = shape.mirrorZ = false; shape.rep = 1;
        shape.removed.clear();
        shape.x = ox; shape.y = oy; shape.z = oz;
        shape.route = route.write();
        made.put(name, route.key());
        ShapeManager.changed(shape, true);
        ShapeManager.select(ShapeManager.shapes.indexOf(shape));
        saveAt = System.currentTimeMillis() + 1500;
        lastAt = System.currentTimeMillis();
        lastMs = (System.nanoTime() - t0) / 1_000_000;
    }

    /** The key "Add a path point": sets points while walking. */
    public static void keyPoint(int[] b) {
        Route r = current();
        keyUntil = System.currentTimeMillis() + 25_000;
        int[] g = onGround(b);
        if (line > r.branches.size()) line = 0;
        edit(x -> x.insert(line, x.line(line).size(), new Route.P(g[0], g[1], g[2])));
        r = current();
        Stats.toast(r.kind().label + ": point " + r.line(line).size() + (result != null ? "  \u00b7  " + Math.round(result.length) + " blocks long" : " - now the next one"));
    }

    public static boolean handles() { return toolOpen || System.currentTimeMillis() < keyUntil; }

    /** A clicked block: from plants, leaves and trunks down to the ground below. */
    public static int[] onGround(int[] b) {
        if (Space.world() == null) return b;
        BlockPos.Mutable p = new BlockPos.Mutable(b[0], b[1], b[2]);
        if (World.isGround(Space.world().getBlockState(p))) return b;
        for (int y = b[1] - 1; y > b[1] - 48; y--) if (World.isGround(Space.world().getBlockState(p.set(b[0], y, b[2])))) return new int[]{b[0], y, b[2]};
        return b;
    }

    /** Reads the ground again (after building or digging by hand). */
    public static void measureAgain() {
        route.ways.clear();
        if (shape != null) { grounds.remove(shape.blueprint); memos.remove(shape.blueprint); try { dev.poxshapes.core.PoxFiles.delete(file(shape.blueprint)); } catch (Exception ignored) {} }
        apply();
    }

    public static void tick() {
        if (pending && System.currentTimeMillis() - lastAt > Math.max(40, lastMs * 4)) apply();
        if (saveAt > 0 && System.currentTimeMillis() > saveAt) flush();
        if (++ticks % 10 != 0) return;
        // undo / redo in the menu brought another line back: its blocks have to follow
        for (Shape s : ShapeManager.shapes) {
            if (s.route.isEmpty() || !ShapeManager.inThisDim(s)) continue;
            Route r = null;
            String was = made.get(s.blueprint);
            boolean lost = Blueprint.get(s.blueprint) == null;        // taken away and brought back
            if (was == null && !lost) { r = Route.read(s.route); if (r != null) made.put(s.blueprint, r.key()); continue; }
            if (!lost && s.route.equals(checked.get(s.blueprint))) continue;
            checked.put(s.blueprint, s.route);
            r = Route.read(s.route);
            if (r == null || !lost && r.key().equals(was) || s == shape && toolOpen) continue;
            Shape keep = shape;
            Route keepRoute = route;
            shape = s; route = r;
            apply();
            if (keep != s && keep != null) { shape = keep; route = keepRoute; }
            return;
        }
    }

    private static int ticks;
    private static final Map<String, String> checked = new HashMap<>();

    /** Writes the blueprint and the ground of the edited route. */
    public static void flush() {
        if (pending) apply();
        if (saveAt == 0) return;
        saveAt = 0;
        if (shape == null) return;
        Blueprint b = Blueprint.get(shape.blueprint);
        try {
            if (b != null) Blueprint.save(b);
            saveGround(shape.blueprint);
        } catch (Exception e) {
            PoxShapes.LOG.warn("PoxShapes: could not save the route {}: {}", shape.blueprint, e.toString());
        }
        ShapeManager.markDirty();
    }

    public static void delete() {
        Shape s = shape;
        lines();
        if (s == null) { route.points.clear(); route.branches.clear(); result = null; return; }
        if (s.locked) { Stats.toast("This one is locked"); return; }
        saveAt = 0;
        shape = null;
        Route n = new Route();
        look(route, n);
        route = n;
        result = null;
        ShapeManager.delete(s);
    }

    /** A line was taken away: its blueprint goes with it, unless another shape shows the same one. */
    public static void gone(Shape s) {
        if (s.route.isEmpty()) return;
        for (Shape o : ShapeManager.shapes) if (o != s && o.blueprint.equals(s.blueprint)) return;
        Blueprint.delete(s.blueprint);
        made.remove(s.blueprint);
        checked.remove(s.blueprint);
    }

    // ================================================================== the ground, as it was when the line was drawn
    // Built blocks must not count as ground when the line is changed later, so every column is remembered with the route.
    private static final Map<String, Map<Long, int[]>> grounds = new HashMap<>();

    /** Ways found up a slope, by line: the same points give the same way without a new search. */
    private static final Map<String, Map<Object, Object>> memos = new HashMap<>();

    private static Map<Object, Object> memo(String name) {
        if (memos.size() > 12) memos.keySet().removeIf(k -> !k.equals(name));
        return memos.computeIfAbsent(name, k -> new java.util.LinkedHashMap<>(32, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Object, Object> e) { return size() > 60; }
        });
    }

    private static Path file(String name) {
        return Blueprint.dir.resolveSibling("paths").resolve(Blueprint.fileName(name) + ".ground");
    }

    /** The line has a copy under another name. */
    public static void copyGround(String from, String to) throws java.io.IOException {
        if (Blueprint.dir != null && Files.exists(file(from))) Files.copy(file(from), file(to), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static Map<Long, int[]> ground(String name) {
        return grounds.computeIfAbsent(name, n -> {
            Map<Long, int[]> m = new HashMap<>();
            Path f = Blueprint.dir == null ? null : file(n);
            if (f == null || !Files.exists(f)) return m;
            boolean known = false;
            for (Shape s : ShapeManager.shapes) if (!s.route.isEmpty() && s.blueprint.equals(n)) known = true;
            if (!known) return m;          // left over from a deleted one with the same name
            try (DataInputStream in = new DataInputStream(new InflaterInputStream(new BufferedInputStream(Files.newInputStream(f))))) {
                int c = in.readInt();
                for (int i = 0; i < c; i++) m.put(in.readLong(), new int[]{in.readShort(), in.readShort(), in.readByte()});
            } catch (Exception e) {
                PoxShapes.LOG.warn("PoxShapes: could not read {}: {}", f, e.toString());
            }
            return m;
        });
    }

    private static void saveGround(String name) throws java.io.IOException {
        Map<Long, int[]> m = grounds.get(name);
        if (m == null || Blueprint.dir == null) return;
        Path f = file(name);
        Files.createDirectories(f.getParent());
        try (DataOutputStream o = new DataOutputStream(new DeflaterOutputStream(new BufferedOutputStream(Files.newOutputStream(f))))) {
            o.writeInt(m.size());
            for (Map.Entry<Long, int[]> e : m.entrySet()) {
                o.writeLong(e.getKey());
                o.writeShort(e.getValue()[0]);
                o.writeShort(e.getValue()[1]);
                o.writeByte(e.getValue()[2]);
            }
        }
    }

    /** What the plan already wants, by place: blocks that were built for it are not "in the way", and what it dug away still counts as dug. */
    private static Map<Long, String> planned(Shape s) {
        Blueprint b = Blueprint.get(s.blueprint);
        if (b == null) return Map.of();
        Map<Long, String> m = new HashMap<>(b.size() * 2);
        for (int i = 0; i < b.size(); i++) {
            String st = b.palette[b.pal[i]];
            m.put(BlockPos.asLong(b.xyz[3 * i] + s.x, b.xyz[3 * i + 1] + s.y, b.xyz[3 * i + 2] + s.z), st);
        }
        return m;
    }

    /** The game world as the generator sees it. */
    private static final class World implements RouteMaker.Env {
        private static final int NO = Short.MIN_VALUE, REACH = 96;
        private final net.minecraft.world.World w;
        private final Map<Long, int[]> known;
        private final Map<Long, String> plan;
        private final BlockPos.Mutable p = new BlockPos.Mutable();

        private final Map<Object, Object> memo;

        World(net.minecraft.world.World w, Map<Long, int[]> known, Map<Long, String> plan, Map<Object, Object> memo) { this.w = w; this.known = known; this.plan = plan; this.memo = memo; }

        @Override public Map<Object, Object> memo() { return memo; }

        static boolean isGround(BlockState s) {
            if (s.isAir() || !s.getFluidState().isEmpty() && s.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty()) return false;
            if (ShapeManager.isDecoration(s) || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.LOGS)) return false;
            Block b = s.getBlock();
            if (b == Blocks.BROWN_MUSHROOM_BLOCK || b == Blocks.RED_MUSHROOM_BLOCK || b == Blocks.MUSHROOM_STEM) return false;
            // something one stands on over the whole block: no fences, lanterns, chests, bamboo
            VoxelShape v = s.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
            return !v.isEmpty() && v.getMin(Direction.Axis.X) < 0.02 && v.getMax(Direction.Axis.X) > 0.98 && v.getMin(Direction.Axis.Z) < 0.02
                    && v.getMax(Direction.Axis.Z) > 0.98 && v.getMax(Direction.Axis.Y) > 0.3;
        }

        private boolean stands(int x, int y, int z) {
            BlockState s = w.getBlockState(p.set(x, y, z));
            return isGround(s) && !own(x, y, z, s);
        }

        /** This block was built for the plan (and is not the surface that replaced the ground). */
        private boolean own(int x, int y, int z, BlockState s) {
            String st = plan.get(BlockPos.asLong(x, y, z));
            if (st == null) return false;
            BlockState b = parse(st);
            return b != null && b.getBlock() == s.getBlock();
        }

        private int[] column(int x, int z, int hint) {
            long k = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
            int[] c = known.get(k);
            if (c != null && Math.abs(c[0] - hint) <= 40) return c;
            if (!w.isChunkLoaded(x >> 4, z >> 4)) return c;
            int lo = w.getBottomY(), hi = w.getTopY() - 1, y = Math.max(lo, Math.min(hi, hint));
            if (stands(x, y, z)) { int top = Math.min(hi, y + REACH); while (y < top && stands(x, y + 1, z)) y++; }
            else { int bottom = Math.max(lo, y - REACH); while (y > bottom && !stands(x, y, z)) y--; if (!stands(x, y, z)) return c; }
            int water = NO;
            for (int q = y + 1; q <= Math.min(hi, y + REACH) && !w.getBlockState(p.set(x, q, z)).getFluidState().isEmpty(); q++) water = q;
            int trunk = w.getBlockState(p.set(x, y + 1, z)).isIn(BlockTags.LOGS) ? 1 : 0;
            c = new int[]{y, water, trunk};
            known.put(k, c);
            return c;
        }

        @Override public int ground(int x, int z, int hint) { int[] c = column(x, z, hint); return c == null ? RouteMaker.NONE : c[0]; }
        @Override public int water(int x, int z, int ground) { int[] c = column(x, z, ground); return c == null || c[1] == NO || c[0] != ground ? RouteMaker.NONE : c[1]; }
        @Override public boolean trunk(int x, int z, int ground) { int[] c = column(x, z, ground); return c != null && c[2] == 1; }

        @Override public boolean blocked(int x, int y, int z) {
            if (RouteMaker.AIR.equals(plan.get(BlockPos.asLong(x, y, z)))) return true;      // was in the way when the plan was made
            BlockState s = w.getBlockState(p.set(x, y, z));
            if (s.getBlock() instanceof net.minecraft.block.FluidBlock && !s.getFluidState().isStill()) return false;      // flows down from the river itself
            return !s.isAir() && !ShapeManager.isDecoration(s) && !own(x, y, z, s);
        }

        @Override public int soil(int x, int y, int z) {
            BlockState s = w.getBlockState(p.set(x, y, z));
            return s.isIn(BlockTags.DIRT) || s.isOf(Blocks.FARMLAND) ? 1 : s.isIn(BlockTags.SAND) ? 2 : 0;
        }

        @Override public int color(String state) { return ShapeManager.colorOf(state); }

        private static final Map<String, String> VARIANTS = new HashMap<>();

        @Override public String variant(String id, String kind) { return variants(id, kind); }

        static String variants(String id, String kind) {
            String v = VARIANTS.computeIfAbsent(id + "|" + kind, k -> {
                String n = RouteStyles.variant(id, kind, q -> Registries.BLOCK.containsId(Identifier.of(q)));
                return n == null ? "" : n;
            });
            return v.isEmpty() ? null : v;
        }

        private static final Map<String, Boolean> FULL = new HashMap<>();

        @Override public boolean full(String id) {
            return FULL.computeIfAbsent(id, k -> {
                BlockState s = parse(k);
                return s != null && !s.isIn(BlockTags.LEAVES) && Block.isFaceFullSquare(s.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN), Direction.NORTH);
            });
        }

        private static final Map<String, BlockState> STATES = new HashMap<>();
        private static BlockState parse(String s) { return STATES.computeIfAbsent(s, BlockStates::parse); }

        @Override public Blueprint build(String name) { return Blueprint.get(name); }

        @Override public String turn(String state, int turn) {
            BlockState s = parse(state);
            return s == null ? state : BlockStates.toText(BlockStates.transform(s, turn, false, false));
        }
    }
}
