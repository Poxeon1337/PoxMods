package dev.poxshapes;

import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeRuntime;

import java.util.Map;
import java.util.WeakHashMap;

/** Block counts for the HUD, updated every client tick. Also plays completion sounds. */
public final class Stats {
    private Stats() {}

    public static Shape shape;
    public static int total, placed;
    public static boolean layerActive;
    public static int layerLo, layerHi, layerTotal, layerLeft;
    public static int shownCount, otherLeft;

    /** Wrong-block check for the picked shape. */
    public static boolean checkActive;
    public static int wrong = -1;
    private static int lastWrong = -1;
    private static long settleUntil;
    private static long ticks;

    private static final Map<Shape, Integer> lastLeft = new WeakHashMap<>();
    private static int lastLayerLeft = -1, lastLayerLo = Integer.MIN_VALUE;
    private static Shape lastLayerShape;

    /** Nearest missing block of the picked shape (in the visible layers), or null. */
    public static int[] guide;
    private static long advanceAt;

    /** Blocks placed (net) since joining, and a rolling rate for "time left". */
    public static int sessionPlaced;
    private static final java.util.ArrayDeque<long[]> rate = new java.util.ArrayDeque<>(); // {time ms, +1/-1}
    private static long sessionStart = System.currentTimeMillis();

    public static void resetSession() { sessionPlaced = 0; rate.clear(); sessionStart = System.currentTimeMillis(); }

    static void session(int d) {
        sessionPlaced = Math.max(0, sessionPlaced + d);
        rate.addLast(new long[]{System.currentTimeMillis(), d});
        while (rate.size() > 5000) rate.removeFirst();
    }

    /** Per-shape progress: blocks placed by you per day, and building time. */
    static void progress(Shape s, int d) {
        s.placedMine = Math.max(0, s.placedMine + d);
        if (d > 0) {
            int day = (int) java.time.LocalDate.now().toEpochDay();
            s.days.merge(day, d, Integer::sum);
            while (s.days.size() > 60) s.days.pollFirstEntry();
            s.lastPlaceMs = System.currentTimeMillis();
            ShapeManager.markDirtyQuiet();
        }
    }

    /** Time counts as building time while you placed a block of the shape in the last minute. */
    private static void tickBuildTime() {
        long now = System.currentTimeMillis();
        for (Shape s : ShapeManager.shapes) if (s.lastPlaceMs > 0 && now - s.lastPlaceMs < 60_000) s.buildMs += 50;
    }

    /** Blocks per minute over the last 10 minutes (0 if too few data). */
    public static double blocksPerMinute() {
        long now = System.currentTimeMillis(), from = now - 10 * 60_000L;
        while (!rate.isEmpty() && rate.peekFirst()[0] < from) rate.removeFirst();
        if (rate.size() < 5) return 0;
        long net = 0;
        for (long[] r : rate) net += r[1];
        double minutes = Math.max(1.0, (now - Math.max(from, Math.max(sessionStart, rate.peekFirst()[0]))) / 60_000.0);
        return Math.max(0, net / minutes);
    }

    public static String eta(int left) {
        double bpm = blocksPerMinute();
        if (left <= 0) return "done";
        if (bpm < 0.5) return "-";
        long min = Math.round(left / bpm);
        if (min < 60) return "~" + min + "m";
        if (min < 60 * 48) return "~" + (min / 60) + "h " + (min % 60) + "m";
        return "~" + (min / 1440) + "d";
    }

    public static String toast;
    public static long toastUntil;

    public static void toast(String msg) {
        if (Space.now() != null) { Space.now().host.say(msg, dev.poxshapes.ui.Theme.TEXT); return; }
        toast = msg;
        toastUntil = System.currentTimeMillis() + Math.max(1800, msg.length() * 60L);     // long ones need time to read
    }

    /** Something worth reading: stays a while. */
    public static void hint(String msg) {
        toast(msg);
        toastUntil = System.currentTimeMillis() + 9000;
    }

    /** Wrong block types on blueprint positions (exact check) of the picked shape. */
    public static int mismatch;
    /** The block that belongs where the player looks, when a wrong type stands there. */
    public static String misHere;

    /** Called by the scan when a block of the wrong type was just placed on a blueprint position. */
    static void mismatchPlaced(ShapeRuntime rt, int pal) {
        if (!Settings.markMismatch || ticks < settleUntil) return;
        String want = rt.paletteNames != null && pal >= 0 && pal < rt.paletteNames.length ? rt.paletteNames[pal] : null;
        if (Settings.wrongSound) Sounds.wrong();
        toast(want == null ? "Wrong block type!" : "Wrong block - needs " + want);
    }

    /** Right blocks turned the wrong way (picked shape). */
    public static int orientation;
    /** The guide block under the crosshair, and how to place it. */
    public static PickBlock.Target aim;
    public static String aimName, placeHint;
    public static boolean placeOk;
    /** Hint when looking at a block that is turned the wrong way. */
    public static String turnHere;
    /** {@link #turnHere} says which tool to use (the block is not turned wrong). */
    public static boolean turnTool;

    static void orientationPlaced(ShapeRuntime rt, int pal, int x, int y, int z) {
        if (!Settings.markOrientation || ticks < settleUntil) return;
        var w = net.minecraft.client.MinecraftClient.getInstance().world;
        if (w != null && rt.paletteBlocks != null && pal >= 0 && pal < rt.paletteBlocks.length) {
            String how = dev.poxshapes.route.Tools.how(rt.paletteBlocks[pal], w.getBlockState(new net.minecraft.util.math.BlockPos(x, y, z)).getBlock());
            if (how != null) { toast(how); return; }
        }
        if (Settings.wrongSound) Sounds.wrong();
        Object st = rt.paletteStates != null && pal >= 0 && pal < rt.paletteStates.length ? rt.paletteStates[pal] : null;
        PlaceHint.Plan p = PlaceHint.plan(st instanceof net.minecraft.block.BlockState bs ? bs : null);
        toast(p.text.isEmpty() ? "Turned the wrong way" : "Turned wrong - " + p.text.get(0));
    }

    /** Remembered chests that hold blocks still missing (for the outlines in the world). */
    public static java.util.List<Chests.Box> chestTargets = java.util.List.of();

    private static void tickChests(Shape pick) {
        if (!Settings.chestHighlight || Chests.size() == 0) { chestTargets = java.util.List.of(); return; }
        if (ticks % 20 != 0) return;
        java.util.Set<String> want = new java.util.HashSet<>();
        if (Focus.current != null) {
            for (String id : Focus.ids) {
                try {
                    var b = net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(id));
                    want.add(net.minecraft.registry.Registries.ITEM.getId(dev.poxshapes.route.Tools.item(b)).toString());
                } catch (Exception ignored) {}
            }
        } else if (pick != null) {
            for (Materials.Row r : Materials.rows(pick, Settings.hudMaterialsLayer)) if (r.itemId != null && r.toGet() > 0) want.add(r.itemId);
        }
        chestTargets = Chests.holding(want);
    }

    /** Note in the world the player looks at. */
    public static String noteHere;

    private static Plan.Zone lastZone;

    private static void tickZone() {
        var p = net.minecraft.client.MinecraftClient.getInstance().player;
        Plan.Zone z = p == null || !Settings.zoneHud ? null : Plan.zoneAt(p.getX(), p.getY(), p.getZ());
        if (z != lastZone && z != null) toast("Entering " + z.name + (z.owner.isEmpty() ? "" : " (" + z.owner + ")"));
        lastZone = z;
    }

    private static void tickNotes() {
        noteHere = null;
        var p = net.minecraft.client.MinecraftClient.getInstance().player;
        if (p == null || Plan.notes.isEmpty() || !Settings.showNotes) return;
        var eye = p.getEyePos();
        var look = p.getRotationVector();
        String dim = ShapeManager.currentDim();
        double best = 1.2;
        for (Plan.Note n : Plan.notes) {
            if (!n.dim.equals(dim)) continue;
            double dx = n.x + 0.5 - eye.x, dy = n.y + 1.4 - eye.y, dz = n.z + 0.5 - eye.z;
            double along = dx * look.x + dy * look.y + dz * look.z;
            if (along < 0.3 || along > 48) continue;
            double perp = Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - along * along));
            if (perp < best) { best = perp; noteHere = n.text; }
        }
    }

    /** The entity / sign text the player looks at (blueprints with extras). */
    public static String extraHere;

    private static void tickExtras(Shape pick) {
        extraHere = null;
        if (!pick.type.id.equals("blueprint")) return;
        var b = dev.poxshapes.shape.Blueprint.get(pick.blueprint);
        var p = net.minecraft.client.MinecraftClient.getInstance().player;
        if (b == null || b.extras.isEmpty() || p == null) return;
        var eye = p.getEyePos();
        var look = p.getRotationVector();
        double best = 0.9;
        for (var e : b.extras) {
            double[] q = b.place(e, pick.turn, pick.mirrorX, pick.mirrorZ);
            if (pick.part != null && !Part.holds(pick, pick.x + q[0], pick.y + q[1], pick.z + q[2])) continue;
            double dx = pick.x + q[0] - eye.x, dy = pick.y + q[1] + 0.5 - eye.y, dz = pick.z + q[2] - eye.z;
            double along = dx * look.x + dy * look.y + dz * look.z;
            if (along < 0.3 || along > 10) continue;
            double perp = Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - along * along));
            if (perp < best) { best = perp; extraHere = dev.poxshapes.shape.Blueprint.describe(e); }
        }
    }

    private static void tickHints(Shape pick) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        Focus.tick(mc);
        int o = 0;
        if (Settings.markOrientation) for (Section sec : pick.rt.sections.values()) o += sec.oriCount;
        orientation = o;
        aim = null; aimName = null; placeHint = null; placeOk = false; turnHere = null;
        if (mc.player == null) return;
        if (Settings.placeHints) {
            aim = PickBlock.aim(mc, true);
            if (aim != null) {
                var b = aim.block();
                aimName = b == null ? null : b.getName().getString();
                PlaceHint.Plan p = PlaceHint.plan(aim.state());
                if (!p.text.isEmpty()) {
                    placeHint = String.join(" \u00b7 ", p.text);
                    placeOk = p.look < 0 || PlaceHint.lookDir(mc.player.getYaw(), mc.player.getPitch(), p.look < 2) == p.look;
                }
            }
        }
        if (o > 0 && mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bh) {
            var bp = bh.getBlockPos();
            Section sec = pick.rt.at(bp.getX(), bp.getY(), bp.getZ());
            int i = Section.index(bp.getX() & 15, bp.getY() & 15, bp.getZ() & 15);
            if (sec != null && sec.isOri(i)) {
                int pv = sec.palAt(i) - 1;
                Object st = pick.rt.paletteStates != null && pv >= 0 && pv < pick.rt.paletteStates.length ? pick.rt.paletteStates[pv] : null;
                PlaceHint.Plan p = PlaceHint.plan(st instanceof net.minecraft.block.BlockState bs ? bs : null);
                String how = mc.world == null || pick.rt.paletteBlocks == null || pv < 0 || pv >= pick.rt.paletteBlocks.length ? null
                        : dev.poxshapes.route.Tools.how(pick.rt.paletteBlocks[pv], mc.world.getBlockState(bp).getBlock());
                turnHere = how != null ? how : p.text.isEmpty() ? "turned the wrong way" : String.join(" \u00b7 ", p.text);
                turnTool = how != null;
            }
        }
    }

    /** Counts wrong blocks, finds the nearest one and plays a warning / "all fixed" sound. */
    private static void tickWrong(Shape pick) {
        boolean misActive = Settings.markMismatch && pick.rt.paletteBlocks != null && !pick.rt.generating;
        int m = 0;
        if (misActive) for (Section sec : pick.rt.sections.values()) m += sec.misCount;
        mismatch = misActive ? m : 0;
        boolean check = pick.rt.checkReady && !pick.rt.generating;
        int side = ShapeManager.sideFor(pick);
        checkActive = check || misActive;
        if (!checkActive) { wrong = -1; lastWrong = -1; return; }
        int n = 0;
        if (check) for (Section sec : pick.rt.sections.values()) {
            if (sec.wrong == null || sec.wrongCount == 0) continue;
            for (int w = 0; w < 64; w++) {
                long bits = sec.wrong[w];
                if (bits == 0) continue;
                if (side == 1) bits &= ~sec.candIn[w];
                else if (side == 2) bits &= sec.candIn[w];
                n += Long.bitCount(bits);
            }
        }
        wrong = n + mismatch;

        if (ticks >= settleUntil && lastWrong >= 0) {
            if (n > lastWrong - lastMis && n - (lastWrong - lastMis) <= 4) {
                if (Settings.wrongSound) Sounds.wrong();
                toast("Wrong block placed!");
            } else if (wrong == 0 && lastWrong > 0) {
                Sounds.layerDone();
                toast("No wrong blocks left");
            }
        }
        if (ticks >= settleUntil) { lastWrong = wrong; lastMis = mismatch; }
    }
    private static int lastMis;

    /**
     * The missing block closest to where the player looks: smallest distance to the view ray (plus a little for
     * distance, so nearer blocks win). Falls back to the nearest block when nothing is in front.
     */
    private static int[] lookedAtMissing(Shape pick) {
        var p = net.minecraft.client.MinecraftClient.getInstance().player;
        if (p == null || pick.rt.generating) return null;
        var eye = p.getEyePos();
        var look = p.getRotationVector();
        int[] layer = ShapeManager.layerRange();
        double best = Double.MAX_VALUE;
        int[] res = null;
        double maxD = 96;
        for (Section sec : pick.rt.sections.values()) {
            if (sec.count == sec.placedCount) continue;
            int ox = sec.sx << 4, oy = sec.sy << 4, oz = sec.sz << 4;
            if (layer != null && (oy + 15 < layer[0] || oy > layer[1])) continue;
            double cdx = ox + 8 - eye.x, cdy = oy + 8 - eye.y, cdz = oz + 8 - eye.z;
            if (Math.sqrt(cdx * cdx + cdy * cdy + cdz * cdz) - 14 > maxD) continue;
            for (int w = 0; w < 64; w++) {
                long bits = sec.member[w] & ~sec.placed[w];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (w << 6) | b;
                    int x = ox + (i & 15), y = oy + (i >> 8), z = oz + ((i >> 4) & 15);
                    if (layer != null && (y < layer[0] || y > layer[1])) continue;
                    if (Focus.current != null && Focus.out(pick.rt, sec, i)) continue;
                    double dx = x + 0.5 - eye.x, dy = y + 0.5 - eye.y, dz = z + 0.5 - eye.z;
                    double along = dx * look.x + dy * look.y + dz * look.z;
                    if (along <= 0.3) continue;                       // behind the player
                    double d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 > maxD * maxD) continue;
                    double perp = Math.sqrt(Math.max(0, d2 - along * along));
                    if (perp > along * 0.6 + 1.5) continue;           // outside a ~30 degree cone
                    double score = perp + along * 0.08;
                    if (score < best) { best = score; res = new int[]{x, y, z}; }
                }
            }
        }
        return res != null ? res : nearestMissing(pick);
    }

    private static int[] nearestMissing(Shape pick) {
        var p = net.minecraft.client.MinecraftClient.getInstance().player;
        if (p == null || pick.rt.generating) return null;
        int[] layer = ShapeManager.layerRange();
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        double best = Double.MAX_VALUE;
        int[] res = null;
        for (Section sec : pick.rt.sections.values()) {
            if (sec.count == sec.placedCount) continue;
            int ox = sec.sx << 4, oy = sec.sy << 4, oz = sec.sz << 4;
            if (layer != null && (oy + 15 < layer[0] || oy > layer[1])) continue;
            double cdx = ox + 8 - px, cdy = oy + 8 - py, cdz = oz + 8 - pz;
            double cd = Math.sqrt(cdx * cdx + cdy * cdy + cdz * cdz) - 14;
            if (cd > 0 && cd * cd > best) continue; // whole section is further than the best so far
            for (int w = 0; w < 64; w++) {
                long bits = sec.member[w] & ~sec.placed[w];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (w << 6) | b;
                    int x = ox + (i & 15), y = oy + (i >> 8), z = oz + ((i >> 4) & 15);
                    if (layer != null && (y < layer[0] || y > layer[1])) continue;
                    if (Focus.current != null && Focus.out(pick.rt, sec, i)) continue;
                    double dx = x + 0.5 - px, dy = y + 0.5 - py, dz = z + 0.5 - pz;
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d < best) { best = d; res = new int[]{x, y, z}; }
                }
            }
        }
        return res;
    }

    /** Blueprint materials: rows {palette index, total, left}, most missing first. */
    public static int[][] materials(Shape s) { return materials(s, Integer.MIN_VALUE, Integer.MAX_VALUE); }

    /** Rows for the HUD material list (refreshed twice a second), or null. */
    public static int[][] hudMats;

    static void tickMaterials(Shape pick) {
        if (!Settings.hudMaterials || pick == null || pick.rt.palette == null || pick.rt.generating) { hudMats = null; return; }
        if (ticks % 10 != 0 && hudMats != null) return;
        int[] r = Settings.hudMaterialsLayer ? ShapeManager.layerRange() : null;
        hudMats = r == null ? materials(pick) : materials(pick, r[0], r[1]);
    }

    /** Material rows {palette index, total, left} for the layers lo..hi (merged by block name). */
    public static int[][] materials(Shape s, int lo, int hi) {
        ShapeRuntime rt = s.rt;
        if (rt.palette == null) return new int[0][];
        int n = rt.palette.length;
        int[] tot = new int[n], left = new int[n];
        for (Section sec : rt.sections.values()) {
            if (sec.pal == null) continue;
            for (int w = 0; w < 64; w++) {
                long bits = sec.member[w];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (w << 6) | b;
                    int pv = sec.pal[i] - 1;
                    if (pv < 0 || pv >= n) continue;
                    int wy = (sec.sy << 4) + (i >> 8);
                    if (wy < lo || wy > hi) continue;
                    tot[pv]++;
                    if ((sec.placed[w] & (1L << b)) == 0) left[pv]++;
                }
            }
        }
        // merge palette entries of the same block (e.g. stairs facing different ways)
        java.util.Map<String, int[]> byName = new java.util.LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            if (tot[i] == 0) continue;
            String key = rt.paletteNames != null && i < rt.paletteNames.length && rt.paletteNames[i] != null ? rt.paletteNames[i] : String.valueOf(i);
            int[] r = byName.computeIfAbsent(key, k -> new int[]{-1, 0, 0});
            if (r[0] < 0) r[0] = i;
            r[1] += tot[i]; r[2] += left[i];
        }
        java.util.List<int[]> rows = new java.util.ArrayList<>(byName.values());
        rows.sort((a, b) -> b[2] != a[2] ? Integer.compare(b[2], a[2]) : Integer.compare(b[1], a[1]));
        return rows.toArray(new int[0][]);
    }

    /** Name of the block that belongs at a world position of a blueprint shape, or null. */
    public static String blockAt(Shape s, int[] pos) {
        if (s == null || pos == null || s.rt.paletteNames == null) return null;
        Section sec = s.rt.at(pos[0], pos[1], pos[2]);
        if (sec == null) return null;
        int pv = sec.palAt(Section.index(pos[0] & 15, pos[1] & 15, pos[2] & 15));
        return pv > 0 && pv <= s.rt.paletteNames.length ? s.rt.paletteNames[pv - 1] : null;
    }

    /** Rows {y, total, left} for every layer of the shape, bottom to top. */
    public static int[][] layers(Shape s) {
        java.util.TreeMap<Integer, int[]> m = new java.util.TreeMap<>();
        for (Section sec : s.rt.sections.values()) {
            if (sec.count == 0) continue;
            int base = sec.sy << 4;
            for (int ly = 0; ly < 16; ly++) {
                int t = sec.countInLayer(ly);
                if (t == 0) continue;
                int[] r = m.computeIfAbsent(base + ly, k -> new int[]{k, 0, 0});
                r[1] += t;
                r[2] += sec.remainingInLayer(ly);
            }
        }
        return m.values().toArray(new int[0][]);
    }

    static void reset(Shape s) { lastLeft.remove(s); lastLayerLeft = -1; lastWrong = -1; settleUntil = ticks + 40; }

    static void tick() {
        ticks++;
        Problems.tick();
        tickBuildTime();
        if (ticks % 4 == 0) tickNotes();
        if (ticks % 10 == 5) tickZone();
        Shape sel = ShapeManager.selected();
        Shape pick = sel != null && ShapeManager.shown(sel) ? sel : null;
        shownCount = 0;
        otherLeft = 0;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            shownCount++;
            if (pick == null) pick = s;
            int left = s.rt.total - s.rt.placed();
            if (s != pick) otherLeft += left;
            if (!s.rt.generating && s.rt.total > 0) {
                Integer prev = lastLeft.put(s, left);
                if (prev != null && prev > 0 && left == 0) {
                    Sounds.shapeDone();
                    if (Part.on(s)) hint(s.name + ", " + Part.label(s) + ": complete! The next part: Edit shape > Build a part");
                    else toast(s.name + " complete!");
                    if (!BuildGuide.on(s.rt)) Celebrate.shapeDone(Part.on(s) ? s.name + " \u00b7 " + Part.label(s) : s.name);
                }
            }
        }
        if (pick != shape) { lastWrong = -1; settleUntil = ticks + 40; }
        shape = pick;
        if (pick == null) { total = placed = 0; layerActive = false; checkActive = false; aim = null; Focus.tick(net.minecraft.client.MinecraftClient.getInstance()); return; }
        total = pick.rt.total;
        placed = pick.rt.placed();
        tickWrong(pick);
        tickMaterials(pick);
        tickHints(pick);
        tickChests(pick);
        tickExtras(pick);
        misHere = null;
        if (mismatch > 0 && net.minecraft.client.MinecraftClient.getInstance().crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bh) {
            net.minecraft.util.math.BlockPos bp = bh.getBlockPos();
            int[] p = {bp.getX(), bp.getY(), bp.getZ()};
            Section sec = pick.rt.at(p[0], p[1], p[2]);
            if (sec != null && sec.isMis(Section.index(p[0] & 15, p[1] & 15, p[2] & 15))) misHere = blockAt(pick, p);
        }
        if (Settings.guideBeam && (ticks % 2 == 0 || guide == null))
            guide = Settings.guideMode == 0 ? lookedAtMissing(pick) : nearestMissing(pick);
        else if (!Settings.guideBeam) guide = null;

        int[] range = ShapeManager.layerRange();
        layerActive = range != null;
        if (range != null) {
            layerLo = range[0]; layerHi = range[1];
            // with "placeable blocks only" the waiting blocks don't count yet (checked a few times a second)
            if (!Settings.layerCatchUp || ticks % 5 == 0 || layerLo != lastLayerLo || pick != lastLayerShape) {
                int[] lr = ShapeManager.layerLeft(pick.rt, layerLo, layerHi);
                layerLeft = lr[0];
                layerTotal = lr[1];
            }
            if (pick == lastLayerShape && layerLo == lastLayerLo && lastLayerLeft > 0 && layerLeft == 0 && layerTotal > 0
                    && placed < total) {
                Sounds.layerDone();
                toast("Layer done!");
                if (!BuildGuide.active()) Celebrate.layerDone(layerLo, total - placed);
                if (Settings.autoNextLayer && Settings.layerMode == 2) advanceAt = ticks + Math.max(1, Math.round(Settings.autoLayerDelay * 20));
            }
            if (advanceAt > 0 && ticks >= advanceAt) {
                advanceAt = 0;
                if (Settings.layerMode == 2 && layerLeft == 0) ShapeManager.jumpToUnfinishedLayer();
            }
            lastLayerShape = pick; lastLayerLo = layerLo; lastLayerLeft = layerLeft;
            if (ticks % 10 == 0) ShapeManager.tickScaffold(pick, range[0], range[1]);
        }
    }
}
