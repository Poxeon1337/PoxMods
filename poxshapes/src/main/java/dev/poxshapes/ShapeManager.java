package dev.poxshapes;

import dev.poxshapes.shape.*;
import dev.poxshapes.ui.Theme;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.World;
import net.minecraft.util.math.BlockPos;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import dev.poxshapes.ui.Ui;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;
import java.util.concurrent.Executors;

/** Holds all shapes of the current world, generates them in the background and checks placed blocks. */
public final class ShapeManager {
    private ShapeManager() {}

    /** What is planned. A {@link Space} puts its own list here while it runs. */
    public static List<Shape> shapes = new ArrayList<>();
    public static int selected = -1;
    public static String worldKey;

    private static long saveAt = -1;
    private static long tickCount;
    private static int followBase = Integer.MIN_VALUE;
    private static final BlockPos.Mutable POS = new BlockPos.Mutable();

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PoxShapes generator");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    // ------------------------------------------------------------------ selection & editing
    public static Shape selected() {
        return selected >= 0 && selected < shapes.size() ? shapes.get(selected) : null;
    }

    public static void select(int i) {
        selected = shapes.isEmpty() ? -1 : Math.max(0, Math.min(shapes.size() - 1, i));
        markDirty();
    }

    public static Shape add(ShapeType type) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int n = 1;
        for (Shape s : shapes) if (s.type == type) n++;
        Shape s = new Shape(type, type.name + " " + n);
        s.color = Theme.CATEGORY[(2 + shapes.size() * 5) % Theme.CATEGORY.length];
        s.dim = currentDim();
        ClientPlayerEntity p = mc.player;
        if (p != null) {
            s.x = floor(p.getX()); s.y = floor(p.getY()); s.z = floor(p.getZ());
        }
        shapes.add(s);
        selected = shapes.size() - 1;
        rebuild(s);
        markDirty();
        return s;
    }

    public static Shape duplicate(Shape src) {
        Shape c = src.copy();
        c.name = src.name + " copy";
        c.route = "";      // two lines cannot share one blueprint: the copy is a plain build
        shapes.add(c);
        selected = shapes.size() - 1;
        rebuild(c);
        markDirty();
        return c;
    }

    public static void delete(Shape s) {
        if (s.locked) { Stats.toast("Shape is locked"); return; }
        int i = shapes.indexOf(s);
        if (i < 0) return;
        s.rt.gen++;
        s.rt.closeMeshes();
        shapes.remove(i);
        if (selected >= shapes.size()) selected = shapes.size() - 1;
        if (s.mods.cut) uncut(s);
        dev.poxshapes.route.Routes.gone(s);
        markDirty();
    }

    /** A cut-out is gone: the shapes it cut are built whole again. */
    static void uncut(Shape s) {
        ShapeRuntime rt = s.rt;
        for (Shape o : shapes) {
            if (o == s || o.mods.cut || o.rt.total == 0 || !o.dim.equals(s.dim)) continue;
            ShapeRuntime or = o.rt;
            if (!(or.maxX < rt.minX || or.minX > rt.maxX || or.maxY < rt.minY || or.minY > rt.maxY || or.maxZ < rt.minZ || or.minZ > rt.maxZ)) rebuild(o);
        }
    }

    /** Call after any change. {@code geometry} = the blocks change (params, type, origin). */
    public static void changed(Shape s, boolean geometry) {
        if (s != null && geometry) rebuild(s);
        else if (s != null) markMeshesDirty(s);
        markDirty();
    }

    /** Map colour of a block state text (0 if unknown). */
    public static int colorOf(String state) {
        BlockState bs = dev.poxshapes.render.BlockStates.parse(state);
        try { return bs == null ? 0 : bs.getMapColor(null, null).color; } catch (Exception e) { return 0; }
    }

    /** A blueprint file was saved: every shape showing it is generated again. */
    public static void blueprintChanged(String name) {
        for (Shape s : shapes) if (s.type.id.equals("blueprint") && Blueprint.base(s.blueprint).equalsIgnoreCase(name)) rebuild(s);
    }

    /** Wrong-block check active for this shape: the global check, or automatically for blueprints. */
    public static boolean checkFor(Shape s) {
        // a plan that only changes blocks of a standing building: the blocks beside it stay
        if (s != null && s.alone) return false;
        // not for the live edits: those are single blocks next to real ones, not a closed build
        return Settings.checkWrong || (Settings.markMismatch && s != null && s.type.id.equals("blueprint") && !LiveEdit.isLive(s));
    }

    /** Which side is checked: the setting, or both sides for the automatic blueprint check. */
    public static int sideFor(Shape s) { return Settings.checkWrong ? Settings.checkSide : 0; }

    /** Exchanges the real shapes, marks and selection with those of a space ({@link Space#run}). */
    static void swap(Space s) {
        List<Shape> l = shapes; shapes = s.shapes; s.shapes = l;
        int i = selected; selected = s.selected; s.selected = i;
        String k = worldKey; worldKey = s.worldKey; s.worldKey = k;
        int[] a = markA; markA = s.markA; s.markA = a;
        a = markB; markB = s.markB; s.markB = a;
        i = markFace; markFace = s.markFace; s.markFace = i;
        boolean t = markThrough; markThrough = s.markThrough; s.markThrough = t;
    }

    public static void markDirty() {
        if (Space.now() != null) { Space.now().dirty(); return; }
        dirty();
    }

    private static void dirty() { saveAt = System.currentTimeMillis() + 800; History.touch(); }

    static void markDirtyNoHistory() { if (Space.now() != null) return; saveAt = System.currentTimeMillis() + 800; }
    /** Save soon, without an undo step and without pushing an already planned save further out. */
    static void markDirtyQuiet() { if (Space.now() != null) return; if (saveAt <= 0) saveAt = System.currentTimeMillis() + 10_000; }

    public static void markMeshesDirty(Shape s) {
        for (Section sec : s.rt.sections.values()) sec.dirty = true;
    }

    public static void markAllMeshesDirty() {
        for (Shape s : shapes) markMeshesDirty(s);
    }

    public static String currentDim() {
        if (Space.now() != null) return Space.DIM;
        ClientWorld w = MinecraftClient.getInstance().world;
        return w == null ? "minecraft:overworld" : w.getRegistryKey().getValue().toString();
    }

    public static boolean inThisDim(Shape s) { return s.dim.equals(currentDim()); }

    public static boolean shown(Shape s) { return (Settings.showAll || Space.now() != null) && s.visible && inThisDim(s); }

    static int floor(double d) { return (int) Math.floor(d); }

    // ------------------------------------------------------------------ generation
    public static void rebuild(Shape s) {
        ShapeRuntime rt = s.rt;
        final int id = ++rt.gen;
        rt.generating = true;
        // extras: cut-outs of other shapes, own palettes, foundation (depends on the place)
        final dev.poxshapes.shape.ShapeMods mods = new dev.poxshapes.shape.ShapeMods();
        mods.copyFrom(s.mods);
        final List<Mods.Cutter> cutters = new ArrayList<>();
        StringBuilder extra = new StringBuilder();
        if (!s.mods.cut) for (Shape o : shapes) {
            if (o == s || !o.mods.cut || !o.dim.equals(s.dim) || o.rt.vox == null || o.rt.generating) continue;
            cutters.add(new Mods.Cutter(o.rt.vox, o.rt.ox, o.rt.oy, o.rt.oz));
            extra.append("|cut").append(o.rt.voxKey == null ? 0 : o.rt.voxKey.hashCode()).append('@').append(o.rt.ox).append(',').append(o.rt.oy).append(',').append(o.rt.oz);
        }
        final Map<String, Palettes.Pal> mixPals = new HashMap<>();
        if (!s.mods.mixes.isEmpty()) {
            for (String n : s.mods.mixes.values()) { Palettes.Pal p = Palettes.get(n); if (p != null) mixPals.put(n, p.copy(p.name)); }
            extra.append("|pal").append(Palettes.keyOf(s.mods.mixes.values()));
        }
        if (s.mods.found > 0) extra.append("|at").append(s.x).append(',').append(s.y).append(',').append(s.z);
        final String key = s.geometryKey() + extra;
        final Voxels cached = key.equals(rt.voxKey) ? rt.vox : null;
        final Voxels cachedFilled = key.equals(rt.filledKey) ? rt.filled : null;
        final ShapeType type = s.type;
        final ShapeType.P params = s.snapshot();
        final int ox = s.x, oy = s.y, oz = s.z;
        final int turn = s.turn;
        final String text = s.text;
        final String foot = s.foot;
        final String bpName = s.blueprint;
        final boolean mx = s.mirrorX, mz = s.mirrorZ;
        // live edits: never mark the blocks around them (a guide on top of a wall made the wall red)
        final Space space = Space.now();
        final net.minecraft.world.World ground = Space.world();
        final boolean check = space == null && checkFor(s) && !LiveEdit.isLive(s);
        final int range = Settings.checkWrong ? Math.max(1, Math.min(3, Settings.checkRange)) : 1;
        final boolean auto = check && !Settings.checkWrong;   // automatic blueprint check
        final java.util.Set<Long> noted = s.removed.isEmpty() ? null : new java.util.HashSet<>(s.removed);
        final int notedAt = s.removedAt, facing = s.facing();
        final int[] wanted = s.part == null ? null : s.part.clone(), fullBefore = rt.full;
        final double pivX = rt.pivotX, pivZ = rt.pivotZ;
        final boolean demolish = s.demolish, level = s.type.id.equals("level");
        final int rep = Math.max(1, Math.min(64, s.rep)), rx = s.repX, ry = s.repY, rz = s.repZ;
        WORKER.submit(() -> {
            try {
                ShapeType.TEXT.set(text);
                ShapeType.setFoot(foot);
                ShapeType.BLUEPRINT.set(bpName);
                BooleanSupplier cancelled = () -> rt.gen != id;
                boolean turned = noted != null && notedAt != facing;       // the blocks taken out turn along
                Voxels plain = cached != null && !turned ? null : ShapeType.generate(type, params, cancelled);
                Voxels v = cached != null ? cached : plain.transformed(turn, mx, mz).repeated(rep, rx, ry, rz);
                if (rt.gen != id) return;
                final java.util.Set<Long> removed = turned ? plain.moved(noted, notedAt, facing, rep, rx, ry, rz) : noted;
                String[] extPal = cached != null ? rt.extPalette : null;
                int[] extGroups = cached != null ? rt.extGroups : null;
                if (cached == null && (mods.any() || !cutters.isEmpty())) {
                    String[] src = null;
                    if (type.palette != null) src = type.palette.apply(params);
                    else if (type.id.equals("blueprint")) { Blueprint bp = Blueprint.get(bpName); if (bp != null) src = bp.palette; }
                    Mods.Result res = Mods.apply(v, mods, src, ground, ox, oy, oz, cutters, mixPals, cancelled);
                    if (rt.gen != id) return;
                    if (res != null) { v = res.v(); extPal = res.palette(); extGroups = res.groups(); }
                }
                // only a part of it for now: the rest is neither shown nor counted nor checked
                final double px = plain == null ? pivX : plain.pivotX(), pz = plain == null ? pivZ : plain.pivotZ();
                final int[] full = cached != null || v.size == 0 ? fullBefore : new int[]{v.minX, v.minY, v.minZ, v.maxX, v.maxY, v.maxZ};
                final int fullCount = cached != null || v.size == 0 ? rt.fullCount : v.size;
                int[] limit = null;
                if (wanted != null && full != null) {
                    int[] b = Voxels.turned(wanted, px, pz, facing, false);
                    if (cached == null) v = v.within(b);
                    limit = new int[6];
                    for (int a = 0; a < 3; a++) {
                        limit[a] = b[a] <= full[a] ? Integer.MIN_VALUE : (a == 0 ? ox : a == 1 ? oy : oz) + b[a];
                        limit[a + 3] = b[a + 3] >= full[a + 3] ? Integer.MAX_VALUE : (a == 0 ? ox : a == 1 ? oy : oz) + b[a + 3];
                    }
                }
                final String[] fExtPal = extPal;
                final int[] fExtGroups = extGroups;
                final boolean cutShape = mods.cut;
                Map<Long, Section> map = new HashMap<>();
                // "keep empty" positions: removed guide blocks and air entries of a blueprint
                boolean[] airTag = null;
                Blueprint bpData = type.id.equals("blueprint") ? Blueprint.get(bpName) : null;
                if (bpData != null) {
                    airTag = new boolean[bpData.palette.length + 2];
                    for (int q = 0; q < bpData.palette.length; q++) {
                        String ps = bpData.palette[q];
                        airTag[q + 1] = ps.equals("minecraft:air") || ps.startsWith("minecraft:air[");
                    }
                }
                int members = 0;
                boolean forced = false;
                for (int i = 0; i < v.size; i++) {
                    if ((i & 0xFFFF) == 0 && rt.gen != id) return;
                    int wx = ox + v.x(i), wy = oy + v.y(i), wz = oz + v.z(i);
                    long k = Section.key(wx >> 4, wy >> 4, wz >> 4);
                    Section sec = map.get(k);
                    if (sec == null) { sec = new Section(wx >> 4, wy >> 4, wz >> 4); map.put(k, sec); }
                    int tg = v.tag(i);
                    boolean keepEmpty = (removed != null && removed.contains(BlueprintModel.pack(v.x(i), v.y(i), v.z(i))))
                            || (airTag != null && tg > 0 && tg < airTag.length && airTag[tg]);
                    if (keepEmpty) { sec.addCand(wx & 15, wy & 15, wz & 15, false); forced = true; continue; }
                    members++;
                    sec.addLocal(wx & 15, wy & 15, wz & 15);
                    if (demolish || cutShape || (level && v.y(i) > 0)) sec.setRem(wx & 15, wy & 15, wz & 15);
                    if (v.tags != null) sec.setPal(wx & 15, wy & 15, wz & 15, v.tag(i));
                }
                computeHanging(map, cancelled);
                if (rt.gen != id) return;
                Voxels filled = cachedFilled;
                if (check && v.error == null) {
                    if (filled == null) {
                        boolean hasHollow = type.param("hollow") != null && params.get("hollow") >= 0.5;
                        filled = hasHollow ? ShapeType.generate(type, k -> k.equals("hollow") ? 0 : params.get(k), cancelled).transformed(turn, mx, mz).repeated(rep, rx, ry, rz) : v;
                        if (rt.gen != id) return;
                    }
                    computeCheck(v, filled, map, ox, oy, oz, range, cancelled, auto, limit);
                    if (rt.gen != id) return;
                }
                final Voxels f = filled;
                final Voxels fv = v;
                final int total = members;
                final boolean anyCheck = check || forced;
                MinecraftClient.getInstance().execute(() -> Space.in(space, () -> {
                    if (rt.gen != id) return;
                    rt.extPalette = fExtPal;
                    rt.extGroups = fExtGroups;
                    if (turned && s.facing() == facing && s.removedAt == notedAt) {
                        java.util.Set<Long> since = new java.util.HashSet<>(s.removed);
                        since.removeAll(noted);
                        s.removed.clear();
                        s.removed.addAll(removed);
                        s.removed.addAll(since);
                        s.removedAt = facing;
                    }
                    rt.full = full;
                    rt.fullCount = fullCount;
                    rt.pivotX = px; rt.pivotZ = pz;
                    install(s, id, key, fv, f, map, ox, oy, oz, anyCheck, total);
                }));
            } catch (Throwable t) {
                PoxShapes.LOG.error("PoxShapes: generating {} failed", s.name, t);
                MinecraftClient.getInstance().execute(() -> {
                    if (rt.gen == id) { rt.generating = false; rt.error = "Generation failed"; }
                });
            }
        });
    }

    /** Rebuilds every shape, e.g. after the wrong-block check was switched on or its range changed. */
    public static void rebuildAll() {
        for (Shape s : shapes) rebuild(s);
    }

    private static boolean bit(Map<Long, long[]> m, int x, int y, int z) {
        long[] b = m.get(Section.key(x >> 4, y >> 4, z >> 4));
        if (b == null) return false;
        int i = Section.index(x & 15, y & 15, z & 15);
        return (b[i >> 6] & (1L << (i & 63))) != 0;
    }

    private static void setBit(Map<Long, long[]> m, int x, int y, int z) {
        long[] b = m.computeIfAbsent(Section.key(x >> 4, y >> 4, z >> 4), k -> new long[64]);
        int i = Section.index(x & 15, y & 15, z & 15);
        b[i >> 6] |= 1L << (i & 63);
    }

    /**
     * Finds every position within {@code range} blocks (cube distance) of the shape that is not part of it and lies
     * inside the shape's height range (so the ground under a dome is not checked). Those positions should stay empty.
     * Only surface blocks are expanded: any outside position near the shape is near a surface block too.
     */
    static void computeCheck(Voxels v, Voxels filled, Map<Long, Section> map, int ox, int oy, int oz, int range, BooleanSupplier cancelled) {
        computeCheck(v, filled, map, ox, oy, oz, range, cancelled, false, null);
    }

    /**
     * @param footprint only inside the shape's x/z area (plus one layer on top): used for the automatic blueprint
     *                  check, so the terrain around a build is never marked.
     * @param limit     world box of the part that is built now (null = everything): beside it stands the rest of the build
     */
    static void computeCheck(Voxels v, Voxels filled, Map<Long, Section> map, int ox, int oy, int oz, int range, BooleanSupplier cancelled, boolean footprint, int[] limit) {
        if (v.size == 0) return;
        Map<Long, long[]> shape = new HashMap<>();
        for (Map.Entry<Long, Section> e : map.entrySet()) shape.put(e.getKey(), e.getValue().member);
        Map<Long, long[]> fill = new HashMap<>();
        if (filled != v) for (int i = 0; i < filled.size; i++) setBit(fill, ox + filled.x(i), oy + filled.y(i), oz + filled.z(i));
        int minY = oy + v.minY, maxY = oy + v.maxY + (footprint ? 1 : 0);
        int fx0 = ox + v.minX, fx1 = ox + v.maxX, fz0 = oz + v.minZ, fz1 = oz + v.maxZ;
        for (int i = 0; i < v.size; i++) {
            if ((i & 0x3FFF) == 0 && cancelled.getAsBoolean()) return;
            int x = ox + v.x(i), y = oy + v.y(i), z = oz + v.z(i);
            boolean surface = false;
            for (int dx = -1; dx <= 1 && !surface; dx++)
                for (int dy = -1; dy <= 1 && !surface; dy++)
                    for (int dz = -1; dz <= 1 && !surface; dz++)
                        if (!bit(shape, x + dx, y + dy, z + dz)) surface = true;
            if (!surface) continue;
            for (int dy = -range; dy <= range; dy++) {
                int py = y + dy;
                if (py < minY || py > maxY || limit != null && (py < limit[1] || py > limit[4])) continue;
                for (int dx = -range; dx <= range; dx++) for (int dz = -range; dz <= range; dz++) {
                    int px = x + dx, pz = z + dz;
                    if (footprint && (px < fx0 || px > fx1 || pz < fz0 || pz > fz1)) continue;
                    if (limit != null && (px < limit[0] || px > limit[3] || pz < limit[2] || pz > limit[5])) continue;
                    if (bit(shape, px, py, pz)) continue;
                    long k = Section.key(px >> 4, py >> 4, pz >> 4);
                    Section sec = map.get(k);
                    if (sec == null) { sec = new Section(px >> 4, py >> 4, pz >> 4); map.put(k, sec); }
                    sec.addCand(px & 15, py & 15, pz & 15, filled != v && bit(fill, px, py, pz));
                }
            }
        }
    }

    private static void install(Shape s, int id, String key, Voxels v, Voxels filled, Map<Long, Section> map, int ox, int oy, int oz, boolean check, int total) {
        ShapeRuntime rt = s.rt;
        if (rt.gen != id || !shapes.contains(s)) return;
        int[] oldBox = rt.total > 0 ? new int[]{rt.minX, rt.minY, rt.minZ, rt.maxX, rt.maxY, rt.maxZ} : null;
        boolean cutNow = s.mods.cut, cutBefore = rt.wasCut;
        String oldKey = rt.voxKey;
        int oldOx = rt.ox, oldOy = rt.oy, oldOz = rt.oz;
        rt.closeMeshes();
        rt.sections = map;
        rt.total = total;
        rt.sizeX = v.sizeX(); rt.sizeY = v.sizeY(); rt.sizeZ = v.sizeZ();
        rt.minY = v.size == 0 ? 0 : oy + v.minY;
        rt.maxY = v.size == 0 ? 0 : oy + v.maxY;
        rt.minX = ox + v.minX; rt.maxX = ox + v.maxX; rt.minZ = oz + v.minZ; rt.maxZ = oz + v.maxZ;
        rt.voxKey = key; rt.vox = v;
        if (filled != null) { rt.filledKey = key; rt.filled = filled; }
        rt.checkReady = check;
        rt.reachDirty = true;
        resolvePalette(s);
        rt.ox = ox; rt.oy = oy; rt.oz = oz;
        // shapes that overlap the old or the new place must redraw their white "shared" blocks
        if (Settings.markOverlap) for (Shape o : shapes) {
            if (o == s || o.rt.total == 0) continue;
            ShapeRuntime or = o.rt;
            boolean hitNew = !(or.maxX < rt.minX || or.minX > rt.maxX || or.maxY < rt.minY || or.minY > rt.maxY || or.maxZ < rt.minZ || or.minZ > rt.maxZ);
            boolean hitOld = oldBox != null && !(or.maxX < oldBox[0] || or.minX > oldBox[3] || or.maxY < oldBox[1] || or.minY > oldBox[4] || or.maxZ < oldBox[2] || or.minZ > oldBox[5]);
            if (hitNew || hitOld) markMeshesDirty(o);
        }
        rt.error = v.error;
        rt.generating = false;
        rt.wasCut = cutNow;
        // a cut-out changed (or stopped being one): the shapes in its old and new area are built again
        if ((cutNow || cutBefore) && (!key.equals(oldKey) || oldOx != ox || oldOy != oy || oldOz != oz || cutNow != cutBefore)) {
            for (Shape o : shapes) {
                if (o == s || o.mods.cut || o.rt.total == 0 || !o.dim.equals(s.dim)) continue;
                ShapeRuntime or = o.rt;
                boolean hitNew = !(or.maxX < rt.minX || or.minX > rt.maxX || or.maxY < rt.minY || or.minY > rt.maxY || or.maxZ < rt.minZ || or.minZ > rt.maxZ);
                boolean hitOld = oldBox != null && !(or.maxX < oldBox[0] || or.minX > oldBox[3] || or.maxY < oldBox[1] || or.minY > oldBox[4] || or.maxZ < oldBox[2] || or.minZ > oldBox[5]);
                if (hitNew || hitOld) rebuild(o);
            }
        }
        // initial scan so already placed blocks don't flash
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w != null && Space.now() == null && inThisDim(s) && v.size <= 400_000) {
            for (Section sec : map.values()) scan(w, sec, s, false);
        }
        if (Space.now() == null) Stats.reset(s);
    }

    /** The placed block belongs to the same group as palette entry {@code e} (block mixes, worn variants). */
    static boolean sameGroup(ShapeRuntime rt, int e, Object block) {
        int[] g = rt.paletteGroups;
        if (g == null || e < 0 || e >= g.length || g[e] == 0 || rt.paletteBlocks == null) return false;
        for (int i = 0; i < g.length && i < rt.paletteBlocks.length; i++) if (g[i] == g[e] && rt.paletteBlocks[i] == block) return true;
        return false;
    }

    // ------------------------------------------------------------------ block detection
    /** @return number of blocks checked */
    static int scan(ClientWorld w, Section sec, Shape shape, boolean animate) {
        ShapeRuntime rt = shape.rt;
        if (!w.isChunkLoaded(sec.sx, sec.sz)) return 1;
        int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
        boolean changed = false, misChanged = false;
        for (int wi = 0; wi < 64; wi++) {
            long bits = sec.member[wi];
            while (bits != 0) {
                int b = Long.numberOfTrailingZeros(bits);
                bits &= bits - 1;
                int i = (wi << 6) | b;
                POS.set(bx + (i & 15), by + (i >> 8), bz + ((i >> 4) & 15));
                BlockState st = w.getBlockState(POS);
                int pv = sec.palAt(i);
                Object want = !rt.paletteAny && pv > 0 && rt.paletteBlocks != null && pv <= rt.paletteBlocks.length ? rt.paletteBlocks[pv - 1] : null;
                boolean empty = st.isAir() || (Settings.replaceableEmpty && isDecoration(st));
                if (sec.rem != null && sec.isRem(i)) {
                    // demolition / levelling: done when the spot is empty
                    if (sec.setPlaced(i, empty)) {
                        changed = true;
                        if (animate) { Stats.session(empty ? 1 : -1); Stats.progress(shape, empty ? 1 : -1); }
                    }
                    continue;
                }
                // with the exact check only the right block counts as placed
                boolean right = want != null && (st.getBlock() == want || sameGroup(rt, pv - 1, st.getBlock()));
                boolean filled = want != null && Settings.blueprintExact ? right : !empty;
                // something else stands where the blueprint wants another block: a wrong block type
                boolean mismatch = want != null && Settings.markMismatch && !empty && !right;
                // earth that only needs a shovel, a log that only needs an axe: not wrong, there is something to do
                boolean tool = mismatch && dev.poxshapes.route.Tools.how(want, st.getBlock()) != null;
                if (tool) mismatch = false;
                if (sec.setMis(i, mismatch)) {
                    changed = true;
                    misChanged = true;
                    if (animate && mismatch) Stats.mismatchPlaced(rt, pv - 1);
                }
                // right block, but turned the wrong way
                boolean wrongDir = false;
                if (Settings.markOrientation && (want != null || rt.paletteAny) && !empty && !mismatch && rt.paletteStates != null && pv > 0
                        && pv <= rt.paletteStates.length && rt.paletteStates[pv - 1] instanceof BlockState ws)
                    wrongDir = tool || PlaceHint.differs(ws, st);
                if (sec.setOri(i, wrongDir)) {
                    changed = true;
                    misChanged = true;
                    if (animate && wrongDir) Stats.orientationPlaced(rt, pv - 1, x0(sec, i), y0(sec, i), z0(sec, i));
                }
                if (sec.setPlaced(i, filled)) {
                    changed = true;
                    if (sec.hang != null || sec.diag != null || Settings.layerCatchUp) rt.reachDirty = true;
                    if (animate) {
                        Stats.session(filled ? 1 : -1);
                        Stats.progress(shape, filled ? 1 : -1);
                        int x = bx + (i & 15), y = by + (i >> 8), z = bz + ((i >> 4) & 15);
                        if (filled) dev.poxshapes.render.ShapeRenderer.popOut(shape, x, y, z);
                        else dev.poxshapes.render.ShapeRenderer.popIn(shape, sec, x, y, z);
                    }
                }
            }
        }
        if (sec.cand != null) {
            boolean wchanged = false;
            for (int wi = 0; wi < 64; wi++) {
                long bits = sec.cand[wi];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (wi << 6) | b;
                    POS.set(bx + (i & 15), by + (i >> 8), bz + ((i >> 4) & 15));
                    BlockState st = w.getBlockState(POS);
                    boolean filled = !(st.isAir() || (Settings.replaceableEmpty && isDecoration(st)));
                    if (sec.setWrong(i, filled)) wchanged = true;
                }
            }
            if (wchanged) {
                sec.dirty = true;
                // the merged red hull crosses section borders
                int[][] d = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
                for (int[] o : d) {
                    Section n = rt.sections.get(Section.key(sec.sx + o[0], sec.sy + o[1], sec.sz + o[2]));
                    if (n != null) n.dirty = true;
                }
            }
        }
        sec.lastScan = tickCount;
        if (misChanged) {
            // the red hull crosses section borders
            int[][] d = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
            for (int[] o : d) {
                Section n = rt.sections.get(Section.key(sec.sx + o[0], sec.sy + o[1], sec.sz + o[2]));
                if (n != null) n.dirty = true;
            }
        }
        if (changed) {
            sec.dirty = true;
            if (Settings.cubeSize >= 0.999f || Settings.layerCatchUp) {
                // faces between neighbouring sections may change
                int[][] d = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
                for (int[] o : d) {
                    Section n = rt.sections.get(Section.key(sec.sx + o[0], sec.sy + o[1], sec.sz + o[2]));
                    if (n != null) n.dirty = true;
                }
            }
        }
        return sec.count + (sec.cand != null ? sec.candCount : 0) + 1;
    }

    static int x0(Section s, int i) { return (s.sx << 4) + (i & 15); }
    static int y0(Section s, int i) { return (s.sy << 4) + (i >> 8); }
    static int z0(Section s, int i) { return (s.sz << 4) + ((i >> 4) & 15); }

    /** Plants, carpets, snow layers, vines and fluids: things that sit "in" a block space without filling it. */
    public static boolean isDecoration(BlockState st) {
        if (st.isReplaceable()) return true; // air-like: short grass, water, lava, snow layer 1, ...
        Block b = st.getBlock();
        return b instanceof PlantBlock          // flowers, saplings, grass, ferns, mushrooms, crops, lily pads
                || b instanceof CarpetBlock      // wool carpets, moss carpet
                || b instanceof SnowBlock        // all snow layer heights
                || b instanceof VineBlock
                || b instanceof AbstractPlantPartBlock // kelp, weeping / twisting vines, cave vines
                || b instanceof SugarCaneBlock;
    }

    private static final int[] scanFrom = new int[2];

    static void tickScan(MinecraftClient mc) {
        ClientWorld w = mc.world;
        ClientPlayerEntity p = mc.player;
        if (w == null || p == null) return;
        tickCount++;
        int budget = Settings.perfMode ? 30_000 : 90_000;
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        double near = 40 * 40;
        double far = (Settings.dist() + 48.0) * (Settings.dist() + 48.0);
        // when there is too much for one tick the next one goes on where this one stopped, so every part gets its turn
        // two thirds are for what is close by: that is where the player builds, however much there is further away
        int all = budget;
        budget = 0;
        for (int kind = 0; kind < 2; kind++) {          // 0: close by, 1: further away
            budget += kind == 0 ? all * 2 / 3 : all / 3;
            int from = scanFrom[kind];
            scanFrom[kind] = 0;
            scanning:
            for (int pass = 0; pass < 2; pass++) {      // 0: from there to the end, 1: the start up to there
                int at = 0;
                for (Shape s : shapes) {
                    if (!shown(s) || s.rt.sections.isEmpty()) continue;
                    for (Section sec : s.rt.sections.values()) {
                        boolean later = at++ >= from;
                        if (later != (pass == 0)) continue;
                        if (budget <= 0) { scanFrom[kind] = at - 1; break scanning; }
                        long age = tickCount - sec.lastScan;
                        if (age < 1) continue;
                        double dx = (sec.sx << 4) + 8 - px, dy = (sec.sy << 4) + 8 - py, dz = (sec.sz << 4) + 8 - pz;
                        double d2 = dx * dx + dy * dy + dz * dz;
                        if ((d2 <= near) != (kind == 0)) continue;
                        boolean due;
                        if (kind == 0) due = sec.count + sec.candCount <= 1024 || age >= 3;   // close by: (almost) every tick
                        else due = d2 <= far && age >= 20;                    // further away: once a second
                        if (due) budget -= scan(w, sec, s, kind == 0);
                    }
                }
            }
        }
        for (Shape s : shapes) if (s.rt.reachDirty && !s.rt.generating) { s.rt.reachDirty = false; computeReach(s.rt); }
    }

    /**
     * Scaffolding hints (layer mode, "placeable blocks only"): under a hanging block of the shown layers that can't be
     * built yet, a helper block is suggested. Helper blocks the player put there are remembered (so the block above
     * shows) and marked "remove" once the block above is placed.
     */
    public static void tickScaffold(Shape s, int lo, int hi) {
        ShapeRuntime rt = s.rt;
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return;
        boolean changed = false;
        // forget helper blocks that were taken away
        for (Iterator<Long> it = rt.scaffolds.iterator(); it.hasNext(); ) {
            long k = it.next();
            BlockState st = w.getBlockState(POS.set(wkx(k), wky(k), wkz(k)));
            if (st.isAir() || isDecoration(st)) { it.remove(); changed = true; }
        }
        Set<Long> hints = new HashSet<>();
        if (Settings.scaffoldHints && Settings.layerCatchUp) {
            for (Section sec : rt.sections.values()) {
                if (sec.hang == null) continue;
                int by = sec.sy << 4;
                if (by + 15 < lo || by > hi) continue;
                int bx = sec.sx << 4, bz = sec.sz << 4;
                for (int wi = 0; wi < 64; wi++) {
                    long bits = sec.hang[wi] & ~sec.placed[wi];
                    while (bits != 0) {
                        int b = Long.numberOfTrailingZeros(bits);
                        bits &= bits - 1;
                        int i = (wi << 6) | b;
                        int x = bx + (i & 15), y = by + (i >> 8), z = bz + ((i >> 4) & 15);
                        if (y < lo || y > hi || sec.isReach(i)) continue;
                        Section below = rt.at(x, y - 1, z);
                        if (below != null && below.has(Section.index(x & 15, (y - 1) & 15, z & 15))) continue;   // part of the build
                        long k = wk(x, y - 1, z);
                        BlockState st = w.getBlockState(POS.set(x, y - 1, z));
                        if (st.isAir() || isDecoration(st)) hints.add(k);
                        else if (rt.scaffolds.add(k)) changed = true;
                    }
                }
            }
        }
        rt.scaffoldHints = hints;
        if (changed) rt.reachDirty = true;
    }

    /**
     * "Placeable blocks only": works out which hanging blocks can be built right now. Starting at every hanging block
     * that has a placed block of the build on one of its six faces, it follows the hanging blocks face by face sideways
     * and downwards - once you placed one, you can put the next one against it - so the part hanging below shows at once.
     * Groups that touch the build only at an edge or corner start from a placed block in any direction (they could
     * never be reached otherwise).
     */
    static void computeReach(ShapeRuntime rt) {
        Map<Long, long[]> out = new HashMap<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        boolean any = false;
        for (Section sec : rt.sections.values()) {
            if (sec.hang == null) continue;
            any = true;
            int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
            for (int w = 0; w < 64; w++) {
                long bits = sec.hang[w];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (w << 6) | b;
                    int x = bx + (i & 15), y = by + (i >> 8), z = bz + ((i >> 4) & 15);
                    boolean seed = false;
                    for (int[] d : NB) if (placedAt(rt, x + d[0], y + d[1], z + d[2])) { seed = true; break; }
                    // a helper block (scaffolding) the player put next to it
                    if (!seed && !rt.scaffolds.isEmpty())
                        for (int[] d : NB) if (rt.scaffolds.contains(wk(x + d[0], y + d[1], z + d[2]))) { seed = true; break; }
                    if (!seed && sec.isDiag(i)) seed = placedNeighbour(rt, x, y, z);
                    if (seed && mark(out, sec, i)) q.add(new int[]{x, y, z});
                }
            }
        }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : NB) {
                // hanging parts grow sideways and downwards from where they hang - looking ahead upwards would show
                // whole curtains of leaves as soon as their lowest block touches the trunk
                if (d[1] > 0) continue;
                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                Section s = rt.at(x, y, z);
                if (s == null) continue;
                int i = Section.index(x & 15, y & 15, z & 15);
                if (s.isHang(i) && s.has(i) && mark(out, s, i)) q.add(new int[]{x, y, z});
            }
        }
        if (!any) return;
        for (Section sec : rt.sections.values()) {
            if (sec.hang == null) continue;
            long[] nw = out.get(Section.key(sec.sx, sec.sy, sec.sz));
            long[] old = sec.reach;
            boolean same = nw == null ? old == null || java.util.Arrays.equals(old, new long[64]) : old != null && java.util.Arrays.equals(old, nw);
            if (same) continue;
            sec.reach = nw;
            sec.dirty = true;
            for (int[] o : NB) {
                Section n = rt.sections.get(Section.key(sec.sx + o[0], sec.sy + o[1], sec.sz + o[2]));
                if (n != null) n.dirty = true;
            }
        }
    }

    private static boolean mark(Map<Long, long[]> out, Section sec, int i) {
        long[] a = out.computeIfAbsent(Section.key(sec.sx, sec.sy, sec.sz), k -> new long[64]);
        long bit = 1L << (i & 63);
        if ((a[i >> 6] & bit) != 0) return false;
        a[i >> 6] |= bit;
        return true;
    }

    private static boolean placedAt(ShapeRuntime rt, int x, int y, int z) {
        Section s = rt.at(x, y, z);
        if (s == null) return false;
        int i = Section.index(x & 15, y & 15, z & 15);
        return s.has(i) && s.isPlaced(i);
    }

    // ------------------------------------------------------------------ tools
    /** Moves the origin down onto the first solid block below it (or up out of the ground). */
    public static void dropToGround(Shape s) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null || s == null) return;
        BlockPos.Mutable p = new BlockPos.Mutable();
        int y = s.y;
        if (solid(w, p.set(s.x, y, s.z))) {
            int guard = 0;
            while (solid(w, p.set(s.x, y, s.z)) && guard++ < 384) y++;
        } else {
            int guard = 0;
            while (!solid(w, p.set(s.x, y - 1, s.z)) && guard++ < 384 && y > -2048) y--;
            if (guard >= 384) { Stats.toast("No ground below"); return; }
        }
        if (y == s.y) { Stats.toast("Already on the ground"); return; }
        s.y = y;
        changed(s, true);
        Stats.toast("Origin moved to Y " + y);
    }

    static boolean solid(ClientWorld w, BlockPos p) {
        BlockState st = w.getBlockState(p);
        return !(st.isAir() || isDecoration(st));
    }

    /**
     * Places the shape exactly between two marked blocks and sizes it to touch both (e.g. a circle that fits between
     * two existing walls). Uses even mode when the middle falls between two blocks.
     */
    public static void fitBetween(Shape s, int[] a, int[] b) {
        int minX = Math.min(a[0], b[0]), maxX = Math.max(a[0], b[0]);
        int minZ = Math.min(a[2], b[2]), maxZ = Math.max(a[2], b[2]);
        int wx = maxX - minX + 1, wz = maxZ - minZ + 1;
        boolean evenX = wx % 2 == 0, evenZ = wz % 2 == 0;
        s.y = Math.min(a[1], b[1]);
        s.dim = currentDim();
        String note = null;
        if (s.type.id.equals("line")) {
            s.x = a[0]; s.y = a[1]; s.z = a[2];
            s.set("dx", b[0] - a[0]); s.set("dy", b[1] - a[1]); s.set("dz", b[2] - a[2]);
            changed(s, true);
            Stats.toast("Line from A to B");
            return;
        }
        if (s.type.id.equals("cuboid")) {
            s.set("sx", wx); s.set("sz", wz); s.set("center", 0);
            s.x = minX; s.z = minZ;
        } else {
            boolean useEven = evenX && evenZ;
            if (evenX != evenZ) note = "Width is even on one axis only - centred as close as possible";
            if (s.type.param("even") != null) s.set("even", useEven ? 1 : 0);
            else if (useEven) note = "This shape has no even mode - centred as close as possible";
            boolean even = s.type.param("even") != null && useEven;
            // origin: centre block, or the block east/south of the centre line in even mode
            s.x = even ? minX + wx / 2 : minX + (wx - 1) / 2;
            s.z = even ? minZ + wz / 2 : minZ + (wz - 1) / 2;
            // radius so the outer blocks land on the marks (Exact rounding keeps the math simple)
            double rx = even ? wx / 2.0 : (wx - 1) / 2.0, rz = even ? wz / 2.0 : (wz - 1) / 2.0;
            if (s.type.param("round") != null) s.set("round", 1);
            if (s.type.param("rx") != null && s.type.param("rz") != null && !s.type.id.equals("pyramid")) {
                s.set("rx", rx); s.set("rz", rz);
            } else if (s.type.id.equals("pyramid")) {
                s.set("rx", rx); s.set("rz", rz);
            } else if (s.type.id.equals("torus")) {
                s.set("R", Math.max(0, Math.min(rx, rz) - s.get("r")));
            } else if (s.type.param("r") != null) {
                s.set("r", Math.min(rx, rz));
                if (Math.abs(rx - rz) > 0.01) note = "The marks are not square - using the smaller side";
            } else if (s.type.param("ro") != null) {
                s.set("ro", Math.min(rx, rz));
            } else if (s.type.param("w") != null) {
                s.set("w", Math.max(rx, rz));
            }
        }
        changed(s, true);
        Stats.toast(note != null ? note : "Fitted: " + wx + " \u00d7 " + wz);
    }

    // ------------------------------------------------------------------ blueprints
    /** Looks up the blocks and names of a blueprint shape's palette (client thread). */
    static void resolvePalette(Shape s) {
        ShapeRuntime rt = s.rt;
        String[] pal;
        int[] cols;
        rt.paletteGroups = null;
        if (rt.extPalette != null) {
            // palette made by the extras (facade details, block mixes, worn blocks)
            pal = rt.extPalette;
            cols = new int[pal.length];
            for (int i = 0; i < pal.length; i++) cols[i] = colorOf(pal[i]);
            rt.paletteGroups = rt.extGroups;
        } else if (s.type.palette != null && (pal = s.type.palette.apply(s.snapshot())) != null) {
            // built-in palette of the shape type (e.g. tree: log, wood, leaves; null = one colour, e.g. stairs without slabs)
            cols = new int[pal.length];
            for (int i = 0; i < pal.length; i++) {
                BlockState bs = dev.poxshapes.render.BlockStates.parse(pal[i]);
                try { cols[i] = bs == null ? 0 : bs.getMapColor(null, null).color; } catch (Exception e) { cols[i] = 0; }
            }
        } else if (s.type.id.equals("blueprint")) {
            Blueprint b = Blueprint.get(s.blueprint);
            if (b == null) { rt.palette = null; rt.paletteBlocks = null; return; }
            pal = b.palette;
            cols = b.colors;
        } else { rt.palette = null; rt.paletteBlocks = null; rt.paletteColors = null; rt.paletteNames = null; rt.paletteHalf = null; rt.paletteAny = false; return; }
        rt.paletteAny = rt.extPalette == null && s.type.anyBlock != null && s.type.anyBlock.test(s.snapshot());
        rt.paletteSource = pal;
        if (!s.swaps.isEmpty()) {
            // material swaps of this placed shape: same block states with another block
            pal = pal.clone();
            cols = cols.clone();
            for (int i = 0; i < pal.length; i++) {
                String t = pal[i];
                int br = t.indexOf('[');
                String id = br < 0 ? t : t.substring(0, br);
                String to = s.swaps.get(id);
                if (to == null) continue;
                pal[i] = to + (br < 0 ? "" : t.substring(br));
                BlockState bs = dev.poxshapes.render.BlockStates.parse(pal[i]);
                try { if (bs != null) cols[i] = bs.getMapColor(null, null).color; } catch (Exception ignored) {}
            }
        }
        Blueprint b = new Blueprint("", pal, cols, new int[0], new short[0], 0, 0, 0);
        rt.palette = b.palette;
        rt.paletteColors = b.colors;
        rt.paletteBlocks = new Object[b.palette.length];
        rt.paletteNames = new String[b.palette.length];
        rt.paletteStates = new Object[b.palette.length];
        rt.paletteHalf = new byte[b.palette.length];
        for (int i = 0; i < b.palette.length; i++) {
            String t = b.palette[i];
            if (t.contains("_slab[") && t.contains("type=bottom")) rt.paletteHalf[i] = 1;
            else if (t.contains("_slab[") && t.contains("type=top")) rt.paletteHalf[i] = 2;
        }
        for (int i = 0; i < b.palette.length; i++) {
            try {
                BlockState st = dev.poxshapes.render.BlockStates.parse(b.palette[i]);
                Block blk = st != null ? st.getBlock() : Registries.BLOCK.get(Identifier.of(b.palette[i]));
                rt.paletteBlocks[i] = blk;
                rt.paletteNames[i] = blk.getName().getString();
                rt.paletteStates[i] = dev.poxshapes.render.BlockStates.transform(st, s.turn, s.mirrorX, s.mirrorZ);
            } catch (Exception e) {
                rt.paletteNames[i] = b.palette[i];
            }
        }
    }

    /** Area capture, spread over several ticks so the game does not freeze. */
    static final class Capture {
        final String name;
        final int x0, y0, z0, x1, y1, z1;
        final boolean plants;
        final Blueprint.Builder builder = new Blueprint.Builder();
        long cursor, total;
        int details;
        Blueprint saved;
        boolean unloaded;
        /** Where it reads: the world of another mod's window, or null. */
        final Space space = Space.now();
        Capture(String name, int[] a, int[] b, boolean plants) {
            this.name = name; this.plants = plants;
            x0 = Math.min(a[0], b[0]); x1 = Math.max(a[0], b[0]);
            y0 = Math.min(a[1], b[1]); y1 = Math.max(a[1], b[1]);
            z0 = Math.min(a[2], b[2]); z1 = Math.max(a[2], b[2]);
            total = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        }
    }

    static Capture capture;
    public static final long MAX_CAPTURE = 16_000_000L;

    public static boolean capturing() { return capture != null; }
    public static int captureProgress() { return capture == null ? 0 : (int) (capture.cursor * 100 / Math.max(1, capture.total)); }

    public static void startCapture(String name, boolean plants) {
        if (capture != null) { Stats.toast("Already capturing..."); return; }
        if (markA == null || markB == null) { Stats.toast("Mark two corners first (Mark A / Mark B)"); return; }
        name = name == null ? "" : name.trim();
        if (name.isEmpty()) { Stats.toast("Give the blueprint a name"); return; }
        Capture c = new Capture(name, markA, markB, plants);
        if (c.total > MAX_CAPTURE) { Stats.toast("Area too big (max 16 million blocks)"); Sounds.danger(); return; }
        capture = c;
        Stats.toast("Capturing " + name + "...");
    }

    static void tickCapture(MinecraftClient mc) {
        Capture c = capture;
        if (c == null) return;
        if (mc.world == null) { capture = null; return; }
        Space.in(c.space, () -> capture(c));
        if (capture == null && c.space != null && c.saved != null) captured(c.saved);      // the plan in the real world shows it too
    }

    /** Shapes that show this blueprint are made again. */
    private static void captured(Blueprint b) {
        for (Shape s : shapes) if (s.type.id.equals("blueprint") && Blueprint.base(s.blueprint).equalsIgnoreCase(b.name)) rebuild(s);
    }

    private static void capture(Capture c) {
        World w = Space.world();
        int sx = c.x1 - c.x0 + 1, sz = c.z1 - c.z0 + 1;
        long layer = (long) sx * sz;
        long end = Math.min(c.total, c.cursor + 250_000);
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (; c.cursor < end; c.cursor++) {
            long k = c.cursor;
            int y = c.y0 + (int) (k / layer);
            long r = k % layer;
            int x = c.x0 + (int) (r % sx), z = c.z0 + (int) (r / sx);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) { c.unloaded = true; continue; }
            BlockState st = w.getBlockState(p.set(x, y, z));
            if (st.isAir()) continue;
            if (!c.plants && isDecoration(st)) continue;
            if (c.builder.count() >= 4_000_000) break;
            int color;
            try { color = st.getMapColor(w, p).color; } catch (Exception e) { color = 0; }
            if (color == 0) color = 0x9CA3AF;
            c.builder.add(x, y, z, dev.poxshapes.render.BlockStates.toText(st), color);
            if (Settings.captureDetails && st.hasBlockEntity() && Details.captureBlock(w, p, st, c.builder)) c.details++;
        }
        if (c.cursor < c.total && c.builder.count() < 4_000_000) {
            if (tickCount % 10 == 0) Stats.toast("Capturing " + c.name + "... " + captureProgress() + "%");
            return;
        }
        capture = null;
        if (Settings.captureDetails) c.details += Details.captureEntities(w, new int[]{c.x0, c.y0, c.z0, c.x1, c.y1, c.z1}, c.builder);
        if (c.builder.count() == 0) { Stats.toast("Nothing to capture in that area"); Sounds.danger(); return; }
        Blueprint b = c.builder.build(c.name, Math.floorDiv(c.x0 + c.x1, 2), Math.floorDiv(c.z0 + c.z1, 2));
        try {
            Blueprint.save(b);
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not save blueprint {}: {}", c.name, e.toString());
            Stats.toast("Could not save the blueprint");
            return;
        }
        c.saved = b;
        captured(b);
        Sounds.shapeDone();
        Stats.toast("Saved " + b.name + ": " + Ui.num(b.size()) + " blocks, " + b.palette.length + " types"
                + (c.details > 0 ? ", " + c.details + (c.details == 1 ? " detail" : " details") : "") + (c.unloaded ? " (some chunks not loaded!)" : ""));
    }

    /** Turns a placed blueprint by 45 degrees, or back. */
    public static void slant(Shape s) {
        if (!s.type.id.equals("blueprint") || !s.route.isEmpty() || LiveEdit.isLive(s)) { Stats.toast("Only blueprints can stand diagonally"); return; }
        if (s.locked) { Stats.toast("Shape is locked"); return; }
        s.blueprint = Blueprint.slant(s.blueprint, !Blueprint.slanted(s.blueprint));
        changed(s, true);
    }

    /** Adds a blueprint shape at the player's position. */
    public static Shape placeBlueprint(String name) {
        Blueprint b = Blueprint.get(name);
        if (b == null) { Stats.toast("Blueprint not found"); return null; }
        Shape s = new Shape(ShapeType.byId("blueprint"), b.name);
        s.blueprint = b.name;
        s.name = Blueprint.base(b.name);
        s.color = 0x9CA3AF;
        s.alpha = 0.55f;
        s.dim = currentDim();
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (p != null) { s.x = floor(p.getX()); s.y = floor(p.getY()); s.z = floor(p.getZ()); }
        shapes.add(s);
        selected = shapes.size() - 1;
        rebuild(s);
        markDirty();
        return s;
    }

    /** The same where the player looks, but always in front of him: nobody wants to stand inside his new house. */
    public static Shape placeBlueprintAhead(String name) {
        Shape s = placeBlueprint(name);
        Blueprint b = s == null ? null : Blueprint.get(name);
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (b == null || p == null) return s;
        double yaw = Math.toRadians(p.getYaw());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        int[] at = blockFarAhead();
        int px = floor(p.getX()), pz = floor(p.getZ());
        if (at != null) { s.x = at[0]; s.y = groundBelow(at[0], at[1] + 1, at[2]); s.z = at[2]; }
        else { s.x = px + (int) Math.round(fx * 3); s.z = pz + (int) Math.round(fz * 3); s.y = groundBelow(s.x, floor(p.getY()), s.z); }
        int[] d = b.bounds();
        // two blocks of room around the player
        if (px >= s.x + d[0] - 2 && px <= s.x + d[3] + 2 && pz >= s.z + d[2] - 2 && pz <= s.z + d[5] + 2) {
            if (Math.abs(fx) > Math.abs(fz)) s.x = fx > 0 ? px + 3 - d[0] : px - 3 - d[3];
            else s.z = fz > 0 ? pz + 3 - d[2] : pz - 3 - d[5];
        }
        changed(s, true);
        return s;
    }

    /** What to do with a shape that was just placed. */
    public static void sayPlaced(Shape s) {
        String k = PoxShapes.keyName(PoxShapes.ADJUST);
        Stats.hint(s.name + " placed. Hold " + k + (s.type.id.equals("blueprint") ? " and use the arrow keys to move it" : ": wheel = size, arrow keys = move"));
    }

    /** Adds a shape on the block the player looks at (at the player's place when looking at the sky). */
    public static Shape addWhereLooking(ShapeType type) {
        Shape s = add(type);
        int[] b = blockFarAhead();
        if (b != null) {
            s.x = b[0]; s.y = groundBelow(b[0], b[1] + 1, b[2]); s.z = b[2];
            changed(s, true);
        } else if (MinecraftClient.getInstance().player != null) {
            int y = groundBelow(s.x, s.y, s.z);
            if (y != s.y) { s.y = y; changed(s, true); }
        }
        return s;
    }

    /** The block the player looks at, also out of reach (standing back, flying over the place) but not at the horizon. */
    private static int[] blockFarAhead() {
        int[] b = crosshairBlock();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (b != null || mc.player == null) return b;
        return mc.player.raycast(48, 1f, false) instanceof net.minecraft.util.hit.BlockHitResult h && h.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
                ? new int[]{h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ()} : null;
    }

    /** Where something stands that is let down from y (for players in the air, through grass and flowers); y itself when there is no ground near. */
    private static int groundBelow(int x, int y, int z) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return y;
        for (int d = 0; d < 120 && y - d > w.getBottomY(); d++) {
            BlockState st = w.getBlockState(POS.set(x, y - d - 1, z));
            if (!st.isAir() && !isDecoration(st)) return y - d;
        }
        return y;
    }

    // ------------------------------------------------------------------ floor plans (roof for a floor plan)
    /**
     * Takes the floor plan from the real blocks: the block in the crosshair and every block connected to it in the
     * same layer (the top of the walls); the inside of a closed ring counts too. The roof goes on top of that layer.
     */
    public static boolean footFromCrosshair(Shape s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        int[] b = crosshairBlock();
        if (b == null || mc.world == null) { Stats.toast("Look at the top of a wall first"); return false; }
        java.util.Set<Long> cells = new java.util.HashSet<>();
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        q.add(new int[]{b[0], b[2]});
        cells.add(0L);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        while (!q.isEmpty() && cells.size() < 16384) {
            int[] c = q.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (Math.abs(x - b[0]) > 128 || Math.abs(z - b[2]) > 128) continue;
                long k = ((long) (x - b[0]) << 32) | ((z - b[2]) & 0xFFFFFFFFL);
                if (cells.contains(k)) continue;
                BlockState st = mc.world.getBlockState(pos.set(x, b[1], z));
                if (st.isAir() || st.isReplaceable()) continue;
                cells.add(k);
                q.add(new int[]{x, z});
            }
        }
        Footprint f = Footprint.of(cells);
        if (f == null || f.count() < 2) { Stats.toast("That is not a floor plan - look at the top of a wall"); return false; }
        if (s.locked) { Stats.toast("Shape is locked"); return false; }
        s.x = b[0]; s.y = b[1] + 1; s.z = b[2];
        s.foot = f.encode();
        changed(s, true);
        Stats.toast("Floor plan: " + f.w + " × " + f.d + " (" + f.count() + " blocks)");
        return true;
    }

    /** Takes the floor plan from another shape (all its columns); the roof goes on top of it. */
    public static boolean footFromShape(Shape s, Shape o) {
        if (o == null || o.rt.vox == null || o.rt.vox.size == 0) { Stats.toast("That shape has no blocks yet"); return false; }
        java.util.Set<Long> cells = new java.util.HashSet<>();
        Voxels v = o.rt.vox;
        for (int i = 0; i < v.size; i++) cells.add(((long) v.x(i) << 32) | (v.z(i) & 0xFFFFFFFFL));
        Footprint f = Footprint.of(cells);
        if (f == null) return false;
        s.x = o.rt.ox; s.y = o.rt.maxY + 1; s.z = o.rt.oz;
        s.dim = o.dim;
        s.foot = f.encode();
        changed(s, true);
        Stats.toast("Floor plan of " + o.name + ": " + f.w + " × " + f.d);
        return true;
    }

    // ------------------------------------------------------------------ copy / paste properties
    /** Remembered properties (a copy of a shape), or null. */
    public static Shape propsClip;

    public static void copyProps(Shape s) {
        propsClip = s.copy();
        Sounds.click();
        Stats.toast("Copied the properties of " + s.name);
    }

    /** Gives a shape the remembered properties: all of them for the same type, the shared ones for another type. */
    public static void pasteProps(Shape s) {
        if (propsClip == null) { Stats.toast("Copy the properties of a shape first"); return; }
        if (s.locked) { Stats.toast("Shape is locked"); return; }
        Shape c = propsClip;
        int n = 0;
        for (ParamSpec p : s.type.params) {
            if (c.type.param(p.key) == null) continue;
            s.set(p.key, c.get(p.key));
            n++;
        }
        boolean cut = s.mods.cut;
        s.mods.copyFrom(c.mods);
        s.mods.cut = cut;
        if (c.type == s.type) { s.swaps.clear(); s.swaps.putAll(c.swaps); s.turn = c.turn; s.mirrorX = c.mirrorX; s.mirrorZ = c.mirrorZ; }
        changed(s, true);
        Sounds.click();
        Stats.toast(n == 0 && c.type != s.type ? "Other type: only the extras were pasted" : "Pasted " + n + " properties onto " + s.name);
    }

    /** The shape whose guide block is under the crosshair (up to 96 blocks away), or null. */
    public static Shape shapeAtCrosshair() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return null;
        net.minecraft.util.math.Vec3d eye = mc.player.getEyePos(), dir = mc.player.getRotationVector();
        for (double t = 0; t < 96; t += 0.25) {
            int x = floor(eye.x + dir.x * t), y = floor(eye.y + dir.y * t), z = floor(eye.z + dir.z * t);
            for (Shape s : shapes) {
                if (!shown(s)) continue;
                Section sec = s.rt.at(x, y, z);
                if (sec != null && sec.has(Section.index(x & 15, y & 15, z & 15))) return s;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ measure
    /** Two marked blocks: used by "Fit between" and for measuring. */
    public static int[] markA, markB;
    /** The wall of the marked area that is under the cursor in the live editor (-1 none; see AreaBox.WALLS). */
    public static int markFace = -1;
    /** While the live editor's area tool is open the marked area shows through blocks. */
    public static boolean markThrough;

    public static int[] crosshairBlock() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bhr && mc.world != null
                && !mc.world.getBlockState(bhr.getBlockPos()).isAir()) {
            BlockPos b = bhr.getBlockPos();
            return new int[]{b.getX(), b.getY(), b.getZ()};
        }
        return null;
    }

    /** The marks (and the beam to a problem) belong to the dimension they were set in: they come back when you do. */
    private static final Map<String, int[][]> MARKS = new HashMap<>();
    private static String marksOf;

    private static void tickMarks() {
        String d = currentDim();
        if (d.equals(marksOf)) return;
        if (marksOf != null) {
            MARKS.put(marksOf, new int[][]{markA, markB});
            int[][] m = MARKS.get(d);
            markA = m == null ? null : m[0];
            markB = m == null ? null : m[1];
            Problems.pin = null;
        }
        marksOf = d;
    }

    public static void clearMarks() {
        markA = null;
        markB = null;
        Sounds.click();
        Stats.toast("Marks cleared");
    }

    /** "A  -4532, 64, -9747" or "Mark A". */
    public static String markLabel(boolean a) {
        int[] p = a ? markA : markB;
        String n = a ? "A" : "B";
        return p == null ? "Mark " + n : n + "  " + p[0] + ", " + p[1] + ", " + p[2];
    }

    public static void mark(boolean a) {
        int[] p = crosshairBlock();
        if (p == null) { Stats.toast("Look at a block first"); return; }
        if (a) markA = p; else markB = p;
        Sounds.click();
        String m = measure();
        Stats.toast(m != null ? m : (a ? "A" : "B") + " marked at " + p[0] + " / " + p[1] + " / " + p[2]);
    }

    /** "21 x 3 x 13 · 24.7 m" between A and B (inclusive block counts), or null. */
    public static String measure() {
        if (markA == null || markB == null) return null;
        int dx = Math.abs(markA[0] - markB[0]), dy = Math.abs(markA[1] - markB[1]), dz = Math.abs(markA[2] - markB[2]);
        double dist = Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz);
        return (dx + 1) + " x " + (dy + 1) + " x " + (dz + 1) + "  \u00b7  " + String.format(java.util.Locale.ROOT, "%.1f", dist) + " m";
    }

    public static void copyCoords(Shape s) {
        if (s == null) return;
        MinecraftClient.getInstance().keyboard.setClipboard(s.x + " " + s.y + " " + s.z);
        Stats.toast("Copied " + s.x + " " + s.y + " " + s.z);
    }

    // ------------------------------------------------------------------ groups
    public static List<String> groups() {
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Shape s : shapes) if (!s.group.isEmpty()) set.add(s.group);
        return new ArrayList<>(set);
    }

    public static void setGroupVisible(String group, boolean v) {
        for (Shape s : shapes) if (s.group.equalsIgnoreCase(group)) s.visible = v;
        markDirty();
    }

    // ------------------------------------------------------------------ presets
    public static final List<Shape> presets = new ArrayList<>();
    private static boolean presetsLoaded;

    public static List<Shape> presets() {
        if (!presetsLoaded) { presets.clear(); presets.addAll(Storage.loadPresets()); presetsLoaded = true; }
        return presets;
    }

    public static void saveAsPreset(Shape s) {
        Shape p = s.copy();
        p.locked = false;
        presets().removeIf(o -> o.name.equalsIgnoreCase(p.name));
        presets().add(p);
        Storage.savePresets(presets());
        Stats.toast("Saved preset \"" + p.name + "\"");
    }

    public static void deletePreset(int i) {
        if (i < 0 || i >= presets().size()) return;
        Shape p = presets().remove(i);
        Storage.savePresets(presets());
        Stats.toast("Deleted preset \"" + p.name + "\"");
    }

    /** Adds a copy of a preset at the player's position. */
    public static Shape addPreset(int i) {
        if (i < 0 || i >= presets().size()) return null;
        Shape s = presets().get(i).copy();
        s.dim = currentDim();
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (p != null) { s.x = floor(p.getX()); s.y = floor(p.getY()); s.z = floor(p.getZ()); }
        shapes.add(s);
        selected = shapes.size() - 1;
        rebuild(s);
        markDirty();
        return s;
    }

    // ------------------------------------------------------------------ share codes
    public static void copyToClipboard(boolean all) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Shape sel = selected();
        List<Shape> list = all ? shapes : (sel == null ? List.of() : List.of(sel));
        if (list.isEmpty()) { Stats.toast("No shape to copy"); return; }
        mc.keyboard.setClipboard(Storage.toCode(list));
        Stats.toast(list.size() == 1 ? "Code copied - paste it in chat for a friend" : list.size() + " shapes copied as code");
    }

    /** Adds the shapes from a code in the clipboard (same coordinates, so friends on the same server see the same spot). */
    public static void pasteFromClipboard() {
        MinecraftClient mc = MinecraftClient.getInstance();
        String clip = mc.keyboard.getClipboard();
        List<Shape> list = Storage.fromCode(clip);
        if (list == null) {
            Plan.Zone z = Plan.fromZoneCode(clip);
            if (z != null) { Plan.importZone(z); Stats.toast("Zone \"" + z.name + "\" added"); return; }
            Stats.toast("No PoxShapes code in the clipboard"); Sounds.danger(); return;
        }
        addShapes(list);
    }

    /** A shape that was taken away comes back (undo). */
    public static void putBack(Shape s) {
        if (shapes.contains(s)) return;
        shapes.add(s);
        selected = shapes.size() - 1;
        rebuild(s);
        markDirty();
    }

    /** Adds shapes from a code (same coordinates, so friends see the same spot). */
    public static void addShapes(List<Shape> list) {
        for (Shape s : list) { shapes.add(s); rebuild(s); }
        selected = shapes.size() - list.size();
        markDirty();
        Stats.toast(list.size() == 1 ? "Pasted " + list.get(0).name : "Pasted " + list.size() + " shapes");
    }

    // ------------------------------------------------------------------ layer mode
    private static boolean memberAt(Map<Long, Section> map, int x, int y, int z) {
        Section s = map.get(Section.key(x >> 4, y >> 4, z >> 4));
        return s != null && s.has(Section.index(x & 15, y & 15, z & 15));
    }

    /**
     * Marks the blocks that the build itself does not carry from below: a block is carried when it is in the bottom
     * layer, stands on another block of the build, or is joined sideways (in its layer) to such a block.
     * The rest only hang from blocks above them and wait in layer mode until a neighbour is placed.
     */
    static void computeHanging(Map<Long, Section> map, BooleanSupplier cancelled) {
        // all blocks grouped by layer, bottom first
        TreeMap<Integer, List<int[]>> layers = new TreeMap<>();
        for (Section s : map.values()) {
            if (s.count == 0) continue;
            int bx = s.sx << 4, by = s.sy << 4, bz = s.sz << 4;
            for (int w = 0; w < 64; w++) {
                long bits = s.member[w];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (w << 6) | b;
                    int y = by + (i >> 8);
                    layers.computeIfAbsent(y, k -> new ArrayList<>()).add(new int[]{bx + (i & 15), y, bz + ((i >> 4) & 15)});
                }
            }
        }
        if (layers.isEmpty()) return;
        int minY = layers.firstKey();
        HashSet<Long> carried = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int n = 0;
        for (Map.Entry<Integer, List<int[]>> e : layers.entrySet()) {
            if (cancelled.getAsBoolean()) return;
            int y = e.getKey();
            // seeds: bottom layer, or standing straight on a carried block below (not diagonally: you can't place
            // a block against an edge)
            for (int[] c : e.getValue()) {
                boolean on = y == minY || carried.contains(hk(c[0], y - 1, c[2]));
                if (on) {
                    if (carried.add(hk(c[0], y, c[2]))) q.add(c);
                }
            }
            // joined sideways in the same layer (you can place against the side of a block)
            while (!q.isEmpty()) {
                if ((++n & 0xFFFF) == 0 && cancelled.getAsBoolean()) return;
                int[] c = q.poll();
                for (int[] d : side) {
                    int x = c[0] + d[0], z = c[2] + d[1];
                    if (memberAt(map, x, y, z) && carried.add(hk(x, y, z))) q.add(new int[]{x, y, z});
                }
            }
        }
        // the rest: groups of blocks that are not carried from below. A group that touches the carried part hangs from
        // it (e.g. leaves under a branch) and shows bit by bit as its neighbours get placed. A group that touches
        // nothing (floating in the design) can never be carried, so it shows in its own layers as usual.
        HashSet<Long> done = new HashSet<>();
        for (List<int[]> l : layers.values()) {
            for (int[] c0 : l) {
                long k0 = hk(c0[0], c0[1], c0[2]);
                if (carried.contains(k0) || !done.add(k0)) continue;
                List<int[]> comp = new ArrayList<>();
                ArrayDeque<int[]> cq = new ArrayDeque<>();
                cq.add(c0);
                boolean touches = false;
                while (!cq.isEmpty()) {
                    if ((++n & 0xFFFF) == 0 && cancelled.getAsBoolean()) return;
                    int[] c = cq.poll();
                    comp.add(c);
                    for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                        if ((dx | dy | dz) == 0) continue;
                        int x = c[0] + dx, y = c[1] + dy, z = c[2] + dz;
                        if (!memberAt(map, x, y, z)) continue;
                        long k = hk(x, y, z);
                        if (carried.contains(k)) { touches = true; continue; }
                        if (done.add(k)) cq.add(new int[]{x, y, z});
                    }
                }
                if (!touches) continue;
                for (int[] c : comp) {
                    Section s = map.get(Section.key(c[0] >> 4, c[1] >> 4, c[2] >> 4));
                    s.setHang(Section.index(c[0] & 15, c[1] & 15, c[2] & 15));
                }
                // parts of the group that are joined face to face; a part with no face against the carried build
                // only touches it at edges / corners
                HashSet<Long> inComp = new HashSet<>();
                for (int[] c : comp) inComp.add(hk(c[0], c[1], c[2]));
                HashSet<Long> seen = new HashSet<>();
                for (int[] s0 : comp) {
                    if (!seen.add(hk(s0[0], s0[1], s0[2]))) continue;
                    List<int[]> part = new ArrayList<>();
                    ArrayDeque<int[]> pq = new ArrayDeque<>();
                    pq.add(s0);
                    boolean face = false;
                    while (!pq.isEmpty()) {
                        int[] c = pq.poll();
                        part.add(c);
                        for (int[] d : NB) {
                            int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                            long k = hk(x, y, z);
                            if (carried.contains(k)) face = true;
                            else if (inComp.contains(k) && seen.add(k)) pq.add(new int[]{x, y, z});
                        }
                    }
                    if (face) continue;
                    for (int[] c : part) {
                        Section s = map.get(Section.key(c[0] >> 4, c[1] >> 4, c[2] >> 4));
                        s.setDiag(Section.index(c[0] & 15, c[1] & 15, c[2] & 15));
                    }
                }
            }
        }
    }

    private static long hk(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    /** World position key (x, z 26 bits, y 12 bits). */
    public static long wk(int x, int y, int z) { return hk(x, y, z); }
    public static int wkx(long k) { return (int) (k >> 38); }
    public static int wkz(long k) { return (int) (k << 26 >> 38); }
    public static int wky(long k) { return (int) (k << 52 >> 52); }

    private static final BlockPos.Mutable SUP = new BlockPos.Mutable();
    private static final int[][] NB = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** A real block touches this spot, so a block can be placed against it. */
    public static boolean supported(int x, int y, int z) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return false;
        for (int[] d : NB) {
            BlockState st = w.getBlockState(SUP.set(x + d[0], y + d[1], z + d[2]));
            if (st != null && !st.isAir() && !isDecoration(st)) return true;
        }
        return false;
    }

    /** Another block of the same shape next to this spot (one that can carry it once it is built). */
    public static boolean buildNeighbour(ShapeRuntime rt, int x, int y, int z) {
        for (int[] d : NB) {
            Section s = rt.at(x + d[0], y + d[1], z + d[2]);
            if (s != null && s.has(Section.index((x + d[0]) & 15, (y + d[1]) & 15, (z + d[2]) & 15))) return true;
        }
        return false;
    }

    /**
     * "Placeable blocks only": can this missing block be placed now? True when a real block touches it, or when
     * nothing of the build will ever touch it (it then shows in its own layer).
     */
    public static boolean placeable(ShapeRuntime rt, int x, int y, int z) {
        Section s = rt.at(x, y, z);
        if (s == null || !s.isHang(Section.index(x & 15, y & 15, z & 15))) return true;   // the build carries it
        return s.isReach(Section.index(x & 15, y & 15, z & 15));   // hanging: shows once it can be built
    }

    /** A neighbouring block of the same shape is already placed (so this one can be put against it). */
    public static boolean placedNeighbour(ShapeRuntime rt, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            if ((dx | dy | dz) == 0) continue;
            int nx = x + dx, ny = y + dy, nz = z + dz;
            Section s = rt.at(nx, ny, nz);
            if (s == null) continue;
            int i = Section.index(nx & 15, ny & 15, nz & 15);
            if (s.has(i) && s.isPlaced(i)) return true;
        }
        return false;
    }

    /** A block that was waiting (hanging) and can be placed now. */
    public static boolean caughtUp(ShapeRuntime rt, int x, int y, int z) {
        Section s = rt.at(x, y, z);
        if (s == null) return false;
        int i = Section.index(x & 15, y & 15, z & 15);
        return s.isHang(i) && s.isReach(i);
    }

    /**
     * Missing blocks that count for a layer range: with "placeable blocks only", the placeable ones in the range
     * plus the ones below it that became placeable. Returns {counted, total in range}.
     */
    public static int[] layerLeft(ShapeRuntime rt, int lo, int hi) { return layerLeft(rt, lo, hi, true); }

    public static int[] layerLeft(ShapeRuntime rt, int lo, int hi, boolean below) {
        int left = 0, total = 0;
        boolean pl = Settings.layerCatchUp;
        for (Section sec : rt.sections.values()) {
            int base = sec.sy << 4, bx = sec.sx << 4, bz = sec.sz << 4;
            if (base + 15 < lo && !(pl && below)) continue;
            if (base > hi) continue;
            for (int ly = 0; ly < 16; ly++) {
                int y = base + ly;
                if (y > hi) break;
                boolean in = y >= lo;
                if (!in && !below) continue;
                if (in) total += sec.countInLayer(ly);
                if (!pl) { if (in) left += sec.remainingInLayer(ly); continue; }
                if (!in && sec.remainingInLayer(ly) == 0) continue;
                for (int w = ly * 4; w < ly * 4 + 4; w++) {
                    long bits = sec.member[w] & ~sec.placed[w];
                    while (bits != 0) {
                        int b = Long.numberOfTrailingZeros(bits);
                        bits &= bits - 1;
                        int i = (w << 6) | b;
                        int x = bx + (i & 15), z = bz + ((i >> 4) & 15);
                        if (in ? placeable(rt, x, y, z) : caughtUp(rt, x, y, z)) left++;
                    }
                }
            }
        }
        return new int[]{left, total};
    }

    /** Switches to "Fixed layer" on the lowest layer of the picked shape that still has missing blocks. */
    public static void jumpToUnfinishedLayer() {
        Shape s = Stats.shape != null ? Stats.shape : selected();
        if (s == null || s.rt.generating) { Stats.toast("No shape"); return; }
        if (Settings.layerCatchUp) {
            // lowest layer with a block that can be placed right now (others wait for their neighbour)
            int y0 = s.rt.minY, y1 = s.rt.maxY, any = Integer.MAX_VALUE;
            for (int y = y0; y <= y1; y++) {
                int[] r = layerLeft(s.rt, y, y, false);
                if (r[0] > 0) { setLayer(y, r[0]); return; }
                if (any == Integer.MAX_VALUE) for (Section sec : s.rt.sections.values())
                    if ((sec.sy << 4) <= y && y < (sec.sy << 4) + 16 && sec.remainingInLayer(y & 15) > 0) { any = y; break; }
            }
            if (any == Integer.MAX_VALUE) { Stats.toast(s.name + " is complete"); return; }
            setLayer(any, 0);
            return;
        }
        int best = Integer.MAX_VALUE, left = 0;
        for (Section sec : s.rt.sections.values()) {
            if (sec.count == sec.placedCount) continue;
            int base = sec.sy << 4;
            for (int ly = sec.minLy; ly <= sec.maxLy; ly++) {
                if (base + ly >= best) break;
                int n = sec.remainingInLayer(ly);
                if (n > 0) { best = base + ly; break; }
            }
        }
        if (best == Integer.MAX_VALUE) { Stats.toast(s.name + " is complete"); return; }
        for (Section sec : s.rt.sections.values()) if ((sec.sy << 4) <= best && best < (sec.sy << 4) + 16) left += sec.remainingInLayer(best & 15);
        setLayer(best, left);
    }

    private static void setLayer(int best, int left) {
        Settings.layerMode = 2;
        Settings.fixedLayer = best;
        Settings.layersBelow = 0;
        Settings.layersAbove = 0;
        markDirty();
        Sounds.step(true);
        Stats.toast("Layer Y " + best + ": " + left + " blocks missing");
    }

    /** @return {lowest, highest} visible layer, or null when layer mode is off. */
    public static int[] layerRange() {
        if (Settings.layerMode == 0 || Space.now() != null) return null;
        int base;
        if (Settings.layerMode == 1) {
            ClientPlayerEntity p = MinecraftClient.getInstance().player;
            if (p == null) base = Settings.fixedLayer;
            else {
                int y = floor(p.getY() + 0.01);
                // ignore jumps: only follow when standing, flying, falling or after a big change
                if (followBase == Integer.MIN_VALUE || p.isOnGround() || p.getAbilities().flying || y < followBase || y - followBase >= 2)
                    followBase = y;
                base = followBase;
            }
        } else base = Settings.fixedLayer;
        return new int[]{base - Settings.layersBelow, base + Settings.layersAbove};
    }

    // ------------------------------------------------------------------ lifecycle
    public static void tick(MinecraftClient mc) {
        if (mc.world == null) return;
        if (!LINES.isEmpty() && mc.player != null && mc.inGameHud != null) {
            for (String l : LINES) mc.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal(l));
            LINES.clear();
        }
        tickMarks();
        tickScan(mc);
        tickCapture(mc);
        Details.tick(mc);
        Stats.tick();
        History.tick();
        if (saveAt > 0 && System.currentTimeMillis() >= saveAt) save();
    }

    public static void save() {
        saveAt = -1;
        Storage.saveShapes(worldKey, shapes, selected);
        Storage.saveSettings();
    }

    public static void onJoin(MinecraftClient mc) {
        for (Shape s : shapes) { s.rt.gen++; s.rt.closeMeshes(); }
        worldKey = Storage.currentWorldKey(mc);
        boolean shared = Storage.takeOver(mc, worldKey);
        selected = Storage.loadShapes(worldKey, shapes);
        if (Storage.damaged != null) { tell("PoxShapes: " + Storage.damaged); Storage.damaged = null; }
        if (shared) ownCopies();
        if (selected >= shapes.size()) selected = shapes.size() - 1;
        if (selected < 0 && !shapes.isEmpty()) selected = 0;
        for (Shape s : shapes) rebuild(s);
        History.reset();
        Stats.resetSession();
        PoxShapes.LOG.info("PoxShapes: loaded {} shapes for {}", shapes.size(), worldKey);
    }

    /** Lines for the chat, shown as soon as there is one. */
    private static final List<String> LINES = new ArrayList<>();

    /** Something the player has to read (only on this screen, nothing is sent). */
    static void tell(String line) { LINES.add(line); }

    /** Another world has the same live blocks and lines: this one gets its own, else a change here would change that one too. */
    private static void ownCopies() {
        int n = 0;
        for (Shape s : shapes) {
            if (!LiveEdit.isLive(s) && s.route.isEmpty()) continue;
            Blueprint b = Blueprint.get(s.blueprint);
            if (b == null) continue;
            String name = LiveEdit.isLive(s) ? LiveEdit.PREFIX + worldKey + "-" + Long.toString(System.currentTimeMillis(), 36) + n++ : Blueprint.free(s.blueprint);
            try {
                Blueprint.save(b.renamed(name));
                if (!s.route.isEmpty()) dev.poxshapes.route.Routes.copyGround(s.blueprint, name);
                s.blueprint = name;
            } catch (Exception e) {
                PoxShapes.LOG.warn("PoxShapes: no own copy of {}: {}", s.blueprint, e.toString());
            }
        }
        markDirty();
    }

    public static void onDisconnect() {
        BuildWatch.leave();
        CopyBuild.leave();
        if (worldKey != null) save();
        markA = markB = null;
        marksOf = null;
        MARKS.clear();
        Problems.pin = null;
        capture = null;
        Plan.save();
        List<Shape> old = new ArrayList<>(shapes);
        for (Shape s : old) s.rt.gen++;
        Runnable close = () -> { for (Shape s : old) s.rt.closeMeshes(); };
        if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) close.run();
        else MinecraftClient.getInstance().execute(close);
        shapes.clear();
        selected = -1;
        worldKey = null;
        dev.poxshapes.creative.WorldWriter.forget();
    }
}
