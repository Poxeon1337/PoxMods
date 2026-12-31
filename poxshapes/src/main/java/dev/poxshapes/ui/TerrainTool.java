package dev.poxshapes.ui;

import dev.poxshapes.LiveEdit;
import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.creative.Builds;
import dev.poxshapes.creative.Changes;
import dev.poxshapes.creative.Terrain;
import dev.poxshapes.creative.WorldWriter;
import dev.poxshapes.render.LiveRender;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.BlueprintModel;
import dev.poxshapes.shape.ParamSpec;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import dev.poxshapes.shape.Voxels;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * The live editor's Terrain tool: a round brush that raises, lowers, smooths, flattens, roughens and paints the ground,
 * sows plants and scatters trees, rocks and blueprints. Real blocks in World, guide blocks in Plan.
 */
final class TerrainTool {
    private final LiveEditorScreen ed;

    TerrainTool(LiveEditorScreen ed) { this.ed = ed; }

    static int mode = Terrain.RAISE;
    private static double radius = 6, soft = 0.6, strength = 2, share = 0.5;
    private static boolean natural = true;
    private static int mask, set;
    // scatter
    // cliff, cave, river bed
    private static int high = 9, caveLook, deep = 3, fluid;
    private static boolean terraces, ownRock;
    private static double rough = 0.45;
    static final String[] FLUIDS = {"Water", "Nothing (dry)", "Lava"}, CAVES = {"Bare rock", "Dripstone", "Moss and glow berries"};
    static final String[] WHAT = {"Trees", "Rocks", "Blueprints"};
    private static int what;
    private static double gap = 11, sizeLo = 6, sizeHi = 11, rockLo = 1.5, rockHi = 3;
    private static int wood, sink;
    private static boolean turn = true;
    private static final List<String> builds = new ArrayList<>();

    // ================================================================== stroke
    private Terrain.Stroke stroke;
    private int button = -1, way;
    private WorldWriter.Edit edit;
    private List<Runnable> undo;
    private List<Shape> placed;
    private Changes all;
    private long next, shownAt;
    private int count;
    private static long seeds = System.nanoTime();
    /** Flatten: the height that was set by hand, or null (the block clicked first). */
    private static Integer level;

    boolean busy() { return stroke != null; }

    /** @return true when the click was used */
    boolean press(int b, LiveEditorScreen.Hit h) {
        boolean cr = Settings.liveCreative;
        if (b == 2 || b != 0 && b != 1 || !cr && b == 1) return false;
        if (h == null || h.air()) { ed.say("Aim at the ground", CONFLICT); return true; }
        boolean other = cr && b == 0;          // left button: the other way round
        way = mode;
        if (other) switch (mode) {
            case Terrain.RAISE -> way = Terrain.LOWER;
            case Terrain.LOWER -> way = Terrain.RAISE;
            case Terrain.FLATTEN -> { level = h.y(); ed.say("Flatten to height " + level); Sounds.click(); ed.buildPanel(); return true; }
            case Terrain.PLANTS -> way = -1;
            case Terrain.CLIFF, Terrain.CAVE, Terrain.RIVER -> way = Terrain.SMOOTH;
            default -> { ed.say("Right click uses the brush", TEXT_DIM); return true; }
        }
        if (stroke != null) end();
        stroke = new Terrain.Stroke(ed::blockAt, h.y(), ++seeds);
        stroke.naturalOnly = natural;
        stroke.keepOld = !ed.real();
        stroke.flat = level != null ? level : h.y();
        button = b;
        count = 0;
        undo = null; edit = null; placed = null;
        all = new Changes();
        if (ed.real()) edit = WorldWriter.begin(way < 0 ? "Plants away" : Terrain.MODES[way]);
        else { undo = new ArrayList<>(); LiveEdit.begin(); }
        next = 0;
        tick(h);
        next = System.currentTimeMillis() + 300;        // a short click is one step
        return true;
    }

    /** While the button is held. */
    void tick(LiveEditorScreen.Hit h) {
        long now = System.currentTimeMillis();
        if (stroke == null || h == null || h.air() || now < next) return;
        boolean first = next == 0;
        next = now + 90;
        double by = first ? strength : strength * 0.22;
        Changes c;
        switch (way) {
            case Terrain.RAISE, Terrain.LOWER, Terrain.ROUGHEN, Terrain.FLATTEN -> c = stroke.shape(way, h.x(), h.z(), radius, by, soft);
            case Terrain.SMOOTH -> c = stroke.shape(way, h.x(), h.z(), radius, Math.min(1, first ? 0.35 + strength * 0.08 : 0.15 + strength * 0.03), soft);
            case Terrain.PAINT -> {
                Builds.Fill f = ed.filling(new int[]{h.x() - 8, h.y() - 8, h.z() - 8, h.x() + 8, h.y() + 8, h.z() + 8});
                if (f == null) { end(); return; }
                if (first) paintOn = ed.blockAt(h.x(), h.y(), h.z()).getBlock();
                c = stroke.paint(h.x(), h.y(), h.z(), radius, soft, share >= 0.99 ? 1 : share, mask, paintOn, f);
            }
            case Terrain.SCATTER -> c = scatter(h);
            case Terrain.CLIFF, Terrain.RIVER -> {
                Builds.Fill f = null;
                if (ownRock && (f = ed.filling(new int[]{h.x() - 8, h.y() - 8, h.z() - 8, h.x() + 8, h.y() + 8, h.z() + 8})) == null) { end(); return; }
                c = way == Terrain.CLIFF ? stroke.cliff(h.x(), h.z(), radius, high, terraces, soft, f)
                        : stroke.river(h.x(), h.z(), Math.max(1, radius), deep, soft, fluid == 0 ? net.minecraft.block.Blocks.WATER.getDefaultState() : fluid == 2 ? net.minecraft.block.Blocks.LAVA.getDefaultState() : null, f);
            }
            case Terrain.CAVE -> c = stroke.cave(h.x(), h.y(), h.z(), Math.max(1, radius), rough, caveLook);
            default -> c = stroke.plants(h.x(), h.z(), radius, soft, share, way < 0 ? null : plants(), ed.real() ? MinecraftClient.getInstance().world : null);
        }
        if (c == null || c.isEmpty()) return;
        count += c.size();
        if (edit != null) edit.add(c, 0, 0);
        else {
            for (var e : c.blocks.long2ObjectEntrySet()) all.set(e.getLongKey(), e.getValue());
            ed.plan(c, undo);
            if (count > 65_536) { ed.say("Enough for one stroke in the plan (65,536 blocks)", CONFLICT); end(); return; }
            if (now - shownAt > 400) { shownAt = now; LiveEdit.show(); }
        }
        if (first) Sounds.click(); else Sounds.hover();
    }

    private net.minecraft.block.Block paintOn;

    boolean release(int b) {
        if (stroke == null || b != button) return false;
        end();
        return true;
    }

    void end() {
        if (stroke == null) return;
        stroke = null;
        button = -1;
        if (edit != null) { if (count > 0) ed.pushEdit(edit); }
        else {
            LiveEdit.end();
            List<Runnable> u = undo;
            List<Shape> sh = placed == null ? List.of() : placed;
            Changes c = all;
            if (count > 0 || !sh.isEmpty()) LiveEditorScreen.pushUndo(() -> {
                back(u);
                for (Shape s : sh) ShapeManager.delete(s);
            }, () -> {
                Runnable r = LiveEdit.batch(l -> ed.plan(c, l));
                for (Shape s : sh) ShapeManager.putBack(s);
                return () -> { r.run(); for (Shape s : sh) ShapeManager.delete(s); };
            });
        }
        if (count > 0) ed.say(Ui.num(count) + (count == 1 ? " block" : " blocks") + " changed  (Ctrl+Z undoes it)", TEXT_DIM);
        else if (placed != null && !placed.isEmpty()) ed.say(placed.size() + (placed.size() == 1 ? " build" : " builds") + " placed  (Ctrl+Z undoes it)", TEXT_DIM);
        else ed.say(natural && way != Terrain.SCATTER ? "Nothing to change here (\"Leave builds alone\" is on)" : "Nothing to change here", TEXT_DIM);
    }

    private static void back(List<Runnable> u) {
        LiveEdit.begin();
        try { for (int i = u.size() - 1; i >= 0; i--) u.get(i).run(); } finally { LiveEdit.end(); }
    }

    private Terrain.PlantSet plants() {
        if (set < Terrain.SETS.size()) return Terrain.SETS.get(set);
        String b = LiveEditorScreen.brush();
        if (b == null) { ed.say("Empty slot - pick a plant first (middle click or E)", CONFLICT); return new Terrain.PlantSet("", new String[0], new int[0]); }
        return new Terrain.PlantSet("", new String[]{b}, new int[]{1});
    }

    // ------------------------------------------------------------------ trees, rocks, blueprints
    private final Random rnd = new Random();

    private Changes scatter(LiveEditorScreen.Hit h) {
        Builds.Fill rockOf = null;
        if (what == 1 && (rockOf = ed.filling(new int[]{h.x() - 8, h.y() - 8, h.z() - 8, h.x() + 8, h.y() + 8, h.z() + 8})) == null) { end(); return null; }
        if (what == 2 && builds.isEmpty()) { ed.say("Choose at least one blueprint", CONFLICT); end(); return null; }
        Changes c = new Changes();
        for (int[] p : stroke.places(h.x(), h.z(), radius, gap, rnd)) {
            int t = turn ? rnd.nextInt(4) : 0;
            if (what == 2) {
                Blueprint b = Blueprint.get(builds.get(rnd.nextInt(builds.size())));
                if (b == null) continue;
                int y = p[1] + 1 - sink;
                if (ed.real()) merge(c, Builds.blueprint(b, p[0], y, p[2], t), false);
                else guide(ShapeType.byId("blueprint"), b.name, b.name, null, p[0], y, p[2], t);
            } else if (what == 1) {
                double size = rockLo + rnd.nextDouble() * Math.max(0, rockHi - rockLo);
                Changes r = new Changes();
                for (int[] q : Terrain.rock(size, rnd.nextLong())) {
                    BlockState st = rockOf.at(p[0] + q[0], p[1] + q[1], p[2] + q[2]);
                    if (st != null) r.set(p[0] + q[0], p[1] - sink + q[1], p[2] + q[2], st);
                }
                merge(c, r, true);
            } else {
                ShapeType tree = ShapeType.byId("tree");
                Map<String, Double> v = treeOf(sizeLo + rnd.nextDouble() * Math.max(0, sizeHi - sizeLo));
                if (ed.real()) {
                    ShapeType.P par = k -> { Double d = v.get(k); ParamSpec s = tree.param(k); return d != null ? s == null ? d : s.clamp(d) : s == null ? 0 : s.def; };
                    Voxels vox = ShapeType.generate(tree, par, () -> false).transformed(t, false, false);
                    merge(c, Builds.of(vox, tree.palette.apply(par), null, p[0], p[1] + 1 - sink, p[2], t), true);
                } else guide(tree, "Tree", null, v, p[0], p[1] + 1 - sink, p[2], t);
            }
        }
        return c;
    }

    /** Never the same tree twice: height, crown, branches, lean by chance. */
    private Map<String, Double> treeOf(double h) {
        Map<String, Double> v = new HashMap<>();
        v.put("h", (double) Math.round(h));
        v.put("cr", Math.round(2 * (1.2 + h * (0.3 + rnd.nextDouble() * 0.12))) / 2.0);
        v.put("tw", h < 11 ? 1.0 : h < 19 ? 2.0 : h < 32 ? 3.0 : 5.0);
        v.put("style", wood == 3 ? 2.0 : (double) rnd.nextInt(3));     // spruce stays tall
        v.put("branches", (double) Math.round(2 + h / 5 + rnd.nextInt(2)));
        v.put("lean", Math.round(rnd.nextDouble() * h * 0.16 * 2) / 2.0);
        v.put("roots", h < 8 ? 0.0 : (double) (2 + rnd.nextInt(3)));
        v.put("flare", h < 11 ? 0.0 : 1.0);
        v.put("seed", (double) (1 + rnd.nextInt(9999)));
        v.put("wood", (double) (wood == 0 ? new int[]{0, 0, 1, 5}[rnd.nextInt(4)] : wood - 1));
        return v;
    }

    /** {@code keep}: what is not air stays, except for the thing's own places in the ground. */
    private void merge(Changes c, Changes add, boolean keep) {
        for (var e : add.blocks.long2ObjectEntrySet()) {
            long k = e.getLongKey();
            if (c.has(k)) continue;
            BlockState w = ed.blockAt(Changes.x(k), Changes.y(k), Changes.z(k));
            if (keep && !w.isAir() && !w.isReplaceable() && !Terrain.natural(w)) continue;
            if (keep && Terrain.natural(w) && e.getValue().isIn(net.minecraft.registry.tag.BlockTags.LEAVES)) continue;
            c.set(k, e.getValue());
        }
    }

    private void guide(ShapeType t, String name, String blueprint, Map<String, Double> v, int x, int y, int z, int turn) {
        Shape s = new Shape(t, name);
        s.dim = ShapeManager.currentDim();
        if (blueprint != null) { s.blueprint = blueprint; s.color = 0x9CA3AF; s.alpha = 0.55f; }
        if (v != null) v.forEach(s::set);
        s.x = x; s.y = y; s.z = z;
        s.turn = turn;
        s.group = "Scattered";
        ShapeManager.putBack(s);
        if (placed == null) placed = new ArrayList<>();
        placed.add(s);
    }

    // ================================================================== brush under the cursor
    private String shown;
    private long shownTime;

    void stale() { shown = null; }

    void preview(LiveEditorScreen.Hit h) {
        long now = System.currentTimeMillis();
        String key = h == null || h.air() ? "terrain-" : "terrain" + (mode == Terrain.CAVE ? "c" : "") + h.x() + "," + h.y() + "," + h.z() + "/" + radius + "/" + mode;
        if (key.equals(shown) && now - shownTime < 350) return;
        boolean same = key.equals(shown) && stroke == null && now - shownTime < 1500;
        if (same) return;
        shown = key;
        shownTime = now;
        List<Long> l = new ArrayList<>();
        int[] at = {0, 0, 0};
        if (h != null && !h.air() && mode == Terrain.CAVE) {
            // the hollow: a ring at the height of the aim and one upright
            at = new int[]{h.x(), h.y(), h.z()};
            java.util.HashSet<Long> ring = new java.util.HashSet<>();
            for (int i = 0; i < 160; i++) {
                double a = Math.PI * 2 * i / 160, c = Math.cos(a) * radius, q = Math.sin(a) * radius;
                ring.add(BlueprintModel.pack((int) Math.round(c), 0, (int) Math.round(q)));
                if (q > -radius * 0.45) { ring.add(BlueprintModel.pack((int) Math.round(c), (int) Math.round(q * 0.86), 0)); ring.add(BlueprintModel.pack(0, (int) Math.round(q * 0.86), (int) Math.round(c))); }
            }
            l.addAll(ring);
        } else if (h != null && !h.air()) {
            at = new int[]{h.x(), h.y(), h.z()};
            Terrain.Stroke s = new Terrain.Stroke(ed::blockAt, h.y(), 0);
            s.naturalOnly = natural && mode != Terrain.PAINT;
            int n = (int) Math.ceil(radius);
            for (int dx = -n; dx <= n; dx++) for (int dz = -n; dz <= n; dz++) {
                if (Math.sqrt(dx * dx + dz * dz) > radius + 0.3) continue;
                int t = s.top(h.x() + dx, h.z() + dz);
                if (t > Integer.MIN_VALUE + 1 && Math.abs(t - h.y()) <= 40) l.add(BlueprintModel.pack(dx, t - h.y(), dz));
            }
        }
        LiveRender.preview = Settings.livePreview ? l : List.of();
        LiveRender.previewTint = null;
        LiveRender.previewFlat = true;
        LiveRender.anchor = at;
        LiveRender.previewColor = mode == Terrain.LOWER || mode == Terrain.CAVE ? CONFLICT : ACCENT_LIGHT;
        LiveRender.previewVersion++;
    }

    boolean wheel(double v) {
        radius = Math.max(0, Math.min(Terrain.MAX_RADIUS, radius + (v > 0 ? 1 : -1) * (radius >= 16 ? 2 : 1)));
        ed.say("Brush " + (int) (radius * 2 + 1) + " wide", TEXT_DIM);
        return true;
    }

    /** + / -: how strong. */
    boolean stronger(boolean more) {
        if (mode <= Terrain.ROUGHEN) { strength = Math.max(0.5, Math.min(16, strength + (more ? 0.5 : -0.5))); ed.say("Strength " + num(strength), TEXT_DIM); }
        else if (mode == Terrain.CLIFF) { high = Math.max(2, Math.min(48, high + (more ? 1 : -1))); ed.say((terraces ? "Steps of " : "Height ") + high, TEXT_DIM); }
        else if (mode == Terrain.RIVER) { deep = Math.max(1, Math.min(16, deep + (more ? 1 : -1))); ed.say("Depth " + deep, TEXT_DIM); }
        else if (mode == Terrain.CAVE) { rough = Math.max(0, Math.min(1, rough + (more ? 0.05 : -0.05))); ed.say("Uneven " + Math.round(rough * 100) + " %", TEXT_DIM); }
        else if (mode == Terrain.SCATTER) { gap = Math.max(1, Math.min(48, gap + (more ? 1 : -1))); ed.say("Distance " + num(gap), TEXT_DIM); }
        else { share = Math.max(0.05, Math.min(1, share + (more ? 0.05 : -0.05))); ed.say("Share " + Math.round(share * 100) + " %", TEXT_DIM); }
        return true;
    }

    private static String num(double d) { return d == Math.floor(d) ? Integer.toString((int) d) : String.format(java.util.Locale.ROOT, "%.1f", d); }

    // ================================================================== the box
    void section(Panel p) {
        p.add(new Dropdown("", () -> Terrain.MODES, () -> mode, i -> { mode = i; shown = null; ed.buildPanel(); }).tip("What the brush does"), 18);
        p.add(new Slider("Radius", () -> radius, v -> { radius = v; shown = null; }, 0, Terrain.MAX_RADIUS, 1, d -> Integer.toString(d.intValue())).tip("Size of the brush  [wheel]"), 16);
        if (mode <= Terrain.ROUGHEN) p.add(new Slider("Strength", () -> strength, v -> strength = v, 0.5, 16, 0.5, TerrainTool::num)
                .tip(mode == Terrain.SMOOTH ? "How much one step evens out  [+ / -]" : "Blocks one click changes in the middle; hold the button to go on  [+ / -]"), 16);
        if (mode == Terrain.PAINT || mode == Terrain.PLANTS) p.add(new Slider(mode == Terrain.PAINT ? "Cover" : "How dense", () -> share, v -> share = v, 0.05, 1, 0.05, d -> Math.round(d * 100) + " %")
                .tip(mode == Terrain.PAINT ? "How many of the blocks get painted, the others stay as they are  [+ / -]" : "How many places get a plant  [+ / -]"), 16);
        if (mode != Terrain.SCATTER && mode != Terrain.CAVE && (mode != Terrain.CLIFF || terraces)) p.add(new Slider(mode == Terrain.RIVER ? "Wide banks" : "Soft edge", () -> soft, v -> soft = v, 0, 1, 0.05, d -> Math.round(d * 100) + " %").tip("How much the brush fades out towards its rim"), 16);
        switch (mode) {
            case Terrain.FLATTEN -> {
                p.add(new Num("To height", () -> level == null ? 0 : level, v -> level = (int) Math.round(v), 1, true).tip("Y of the ground. Left click takes the height of a block (creative controls)"), 18);
                p.row(16, new Btn("Of the first block", () -> { level = null; ed.buildPanel(); }).active(() -> level == null).tip("Flat at the height of the block you click first"));
            }
            case Terrain.PAINT -> {
                ed.fillRow(p);
                p.add(new Dropdown("Only", () -> new String[]{"Natural ground", "The clicked block", "Everything"}, () -> mask, i -> mask = i).tip("Which blocks may be painted"), 16);
            }
            case Terrain.PLANTS -> {
                String[] n = new String[Terrain.SETS.size() + 1];
                for (int i = 0; i < n.length - 1; i++) n[i] = Terrain.SETS.get(i).name();
                n[n.length - 1] = "Hotbar";
                p.add(new Dropdown("Sow", () -> n, () -> set, i -> set = i).tip("Only where they can grow. Left click takes plants away (creative controls)"), 16);
            }
            case Terrain.SCATTER -> scatterRows(p);
            case Terrain.CLIFF -> {
                p.row(16, new Btn("Plateau", () -> { terraces = false; ed.buildPanel(); }).active(() -> !terraces).tip("The ground under the brush rises to one height with steep, ragged sides"),
                        new Btn("Steps", () -> { terraces = true; ed.buildPanel(); }).active(() -> terraces).tip("A slope that is there becomes steps of rock"));
                p.add(new Slider(terraces ? "Step height" : "Height", () -> high, v -> high = (int) Math.round(v), 2, 48, 1, d -> Integer.toString(d.intValue()))
                        .tip(terraces ? "How high one step is  [+ / -]" : "Blocks above the ground you click first  [+ / -]"), 16);
                rockRows(p, "Own rock", "Off: the rock face is made of what the ground is made of (stone, sandstone ...)");
            }
            case Terrain.CAVE -> {
                p.add(new Slider("Uneven", () -> rough, v -> rough = v, 0, 1, 0.05, d -> Math.round(d * 100) + " %").tip("How ragged the walls are  [+ / -]"), 16);
                p.add(new Dropdown("Inside", () -> CAVES, () -> caveLook, i -> caveLook = i).tip("What grows on the floor and the ceiling"), 16);
            }
            case Terrain.RIVER -> {
                p.add(new Slider("Depth", () -> deep, v -> deep = (int) Math.round(v), 1, 16, 1, d -> Integer.toString(d.intValue())).tip("Blocks under the surface in the middle  [+ / -]"), 16);
                p.add(new Dropdown("Filled with", () -> FLUIDS, () -> fluid, i -> fluid = i).tip("Up to the height of the ground you click first"), 16);
                rockRows(p, "Own ground", "Off: gravel, sand and clay on the ground of the river");
            }
            default -> { }
        }
        if (mode != Terrain.PAINT) p.add(new Toggle("Leave builds alone", () -> natural, v -> { natural = v; shown = null; }).tip("Only changes natural ground: grass, dirt, sand, stone ... Trees always stay"), 16);
        p.label(() -> ed.real() ? "Real blocks" : "As a plan: add and dig marks", () -> TEXT_MUTED);
    }

    private void rockRows(Panel p, String name, String tip) {
        p.add(new Toggle(name, () -> ownRock, v -> { ownRock = v; ed.buildPanel(); }).tip(tip), 16);
        if (ownRock) ed.fillRow(p);
    }

    private void scatterRows(Panel p) {
        p.add(new Slider("Distance", () -> gap, v -> gap = v, 1, 48, 1, d -> Integer.toString(d.intValue())).tip("At least so many blocks between two of them"), 16);
        p.add(new Dropdown("What", () -> WHAT, () -> what, i -> { what = i; ed.buildPanel(); }).tip("What is spread over the ground"), 16);
        if (what == 0) {
            p.add(new Dropdown("Wood", () -> new String[]{"Mixed", "Oak", "Birch", "Spruce", "Jungle", "Acacia", "Dark oak", "Mangrove", "Cherry"}, () -> wood, i -> wood = i).tip("Every tree looks different"), 16);
            p.add(new Slider("Smallest", () -> sizeLo, v -> { sizeLo = v; sizeHi = Math.max(sizeHi, v); }, 4, 40, 1, d -> Integer.toString(d.intValue())).tip("Trunk height of the smallest trees"), 16);
            p.add(new Slider("Biggest", () -> sizeHi, v -> { sizeHi = v; sizeLo = Math.min(sizeLo, v); }, 4, 40, 1, d -> Integer.toString(d.intValue())).tip("Trunk height of the biggest trees"), 16);
        } else if (what == 1) {
            ed.fillRow(p);
            p.add(new Slider("Smallest", () -> rockLo, v -> { rockLo = v; rockHi = Math.max(rockHi, v); }, 1, 12, 0.5, TerrainTool::num).tip("Radius of the smallest rocks"), 16);
            p.add(new Slider("Biggest", () -> rockHi, v -> { rockHi = v; rockLo = Math.min(rockLo, v); }, 1, 12, 0.5, TerrainTool::num).tip("Radius of the biggest rocks"), 16);
        } else {
            String[] have = PoxScreen.bpNames();
            builds.removeIf(b -> !Arrays.asList(have).contains(b));
            if (have.length == 0) p.label(() -> "No blueprints saved yet", () -> TEXT_MUTED);
            else {
                String[] o = new String[have.length + 1];
                o[0] = "+ Add a blueprint";
                System.arraycopy(have, 0, o, 1, have.length);
                p.add(new Dropdown("", () -> o, () -> 0, i -> { if (i > 0 && !builds.contains(have[i - 1])) builds.add(have[i - 1]); ed.buildPanel(); }).tip("One of the chosen ones is taken by chance each time"), 16);
                for (String b : new ArrayList<>(builds)) p.add(new Btn(b, () -> { builds.remove(b); ed.buildPanel(); }).icon(Icon.CLOSE).tip("Click takes it off the list"), 14);
            }
        }
        p.add(new Slider("Into the ground", () -> sink, v -> sink = (int) Math.round(v), 0, 6, 1, d -> d.intValue() == 0 ? "no" : Integer.toString(d.intValue())).tip("Sets them so many blocks deeper"), 16);
        if (what != 1) p.add(new Toggle("Turn by chance", () -> turn, v -> turn = v).tip("Each one looks another way"), 16);
    }

    String hint(boolean look) {
        boolean cr = Settings.liveCreative;
        String use = cr ? "Right click" : "Left click", other = !cr ? "" : switch (mode) {
            case Terrain.RAISE -> "  \u00b7  Left click: lower";
            case Terrain.LOWER -> "  \u00b7  Left click: raise";
            case Terrain.FLATTEN -> "  \u00b7  Left click: take this height";
            case Terrain.PLANTS -> "  \u00b7  Left click: plants away";
            case Terrain.CLIFF, Terrain.CAVE, Terrain.RIVER -> "  \u00b7  Left click: smooth";
            default -> "";
        };
        return use + ": " + Terrain.MODES[mode].toLowerCase(java.util.Locale.ROOT) + " (hold to go on)" + other + "  \u00b7  Wheel: size  \u00b7  + / -: " + (mode <= Terrain.ROUGHEN ? "strength" : mode == Terrain.SCATTER ? "distance" : mode == Terrain.CLIFF ? "height" : mode == Terrain.RIVER ? "depth" : mode == Terrain.CAVE ? "uneven" : "how much")
                + "  \u00b7  " + (look ? "Alt: cursor" : "Esc: done");
    }
}
