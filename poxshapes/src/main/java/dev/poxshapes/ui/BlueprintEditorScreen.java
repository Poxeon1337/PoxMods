package dev.poxshapes.ui;

import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.render.BlockStates;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.BlueprintModel;
import dev.poxshapes.shape.ShapeType;
import dev.poxshapes.shape.Voxels;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.*;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Full screen 3D blueprint editor, modelled on voxel editors like MagicaVoxel and Axiom:
 * a tool (Attach / Erase / Paint / Select / Pick / Shape) combined with a brush (Voxel / Box / Line / Face),
 * mirror symmetry, a ghost preview of every action before it happens, right drag to orbit, middle drag to pan,
 * copy / paste, flip / turn, undo / redo and a block list with counts.
 */
public class BlueprintEditorScreen extends Screen {
    // tools
    static final int ATTACH = 0, ERASE = 1, PAINT = 2, SELECT = 3, PICK = 4, SHAPE = 5;
    static final String[] TOOLS = {"Attach", "Erase", "Paint", "Select", "Pick", "Shape"};
    static final String[] TOOL_KEYS = {"A", "E", "P", "V", "I", "S"};
    static final String[] TOOL_TIPS = {
            "Attach: put blocks on the face you click",
            "Erase: remove blocks",
            "Paint: give blocks the brush type",
            "Select: pick blocks to move, copy, turn or delete",
            "Pick: take a block's type as brush (also middle click)",
            "Shape: place a whole shape (sphere, tree, roof ...) made of the brush block"};
    // brushes
    static final int VOXEL = 0, BOX = 1, LINE = 2, FACE = 3;
    static final String[] BRUSHES = {"Voxel", "Box", "Line", "Face"};
    static final String[] BRUSH_TIPS = {
            "One block per click - hold and drag to draw",
            "Drag a rectangle on the face you start on",
            "Drag a straight line",
            "The whole flat surface you click on"};

    private static int tool = ATTACH, brushType = VOXEL;
    private static boolean mirrorX, mirrorZ;
    private static int shapeIndex = -1, shapeTurn;
    private static String shapeText = "HELLO";

    private final Screen parent;
    private final BlueprintModel model;
    private final BlueprintView bv;
    private final boolean truncated;
    private String saveName;
    private int brush = 0;
    private int prevTool = ATTACH;

    private final Panel left = new Panel(), right = new Panel();
    private final List<W> bar = new ArrayList<>();      // top bar + view overlay buttons
    private int top, vx, vy, vw, vh, listY, listH;
    private double listScroll;
    private String message;
    private long messageUntil;
    private int messageColor = GOOD;
    private long closeArmedUntil;

    // mouse
    private int pressButton = -1;
    private boolean moved, orbitDrag;
    private double downX, downY, lastX, lastY;
    // brush stroke
    private boolean stroking;
    private int[] strokeStart;           // start cell
    private int strokeAxis;              // plane normal axis for box / line
    private double strokePlane;
    private final LinkedHashSet<Long> strokeDone = new LinkedHashSet<>();
    private List<Long> previewCells = List.of();
    private String previewKey = "";
    // paste
    private LinkedHashMap<Long, Short> clip;
    private boolean pasting;
    // shape preview cache
    private Voxels shapeVox;
    private String shapeVoxKey;

    public BlueprintEditorScreen(Screen parent, Blueprint b) {
        super(Text.literal("Blueprint editor"));
        this.parent = parent;
        this.model = BlueprintModel.of(b);
        this.truncated = b.size() > BlueprintModel.MAX_BLOCKS;
        this.model.modified = false;
        this.bv = new BlueprintView(model);
        this.saveName = b.name;
        int[] used = model.usedTypes();
        brush = used.length > 0 ? used[0] : 0;
        ShapeCatalog.build();
        if (shapeIndex < 0) shapeIndex = ShapeCatalog.indexOf(ShapeType.byId("sphere"));
    }

    @Override public boolean shouldPause() { return false; }

    // ================================================================== layout
    static final int RH = 16;

    @Override
    protected void init() {
        top = 24;
        int lw = Math.max(152, Math.min(180, width / 5)), rw = Math.max(140, Math.min(180, width / 5));
        left.bounds(4, top + 4, lw, height - top - 24);
        right.bounds(width - rw - 4, top + 4, rw, height - top - 24);
        vx = left.x + lw + 4; vy = top + 4; vw = right.x - 4 - vx; vh = height - vy - 20;
        buildLeft();
        buildRight();
        buildBar();
    }

    private void buildBar() {
        bar.clear();
        // top right: undo / redo / save
        int bx = width - 4;
        Btn save = new Btn(() -> saveName.equalsIgnoreCase(model.name) ? "Save" : "Save as new", this::save);
        save.accent().enabled(() -> !truncated).tip("Write the changes to the blueprint file (Ctrl+S)");
        int sw = 70;
        bar.add(save.at(bx - sw, 4, sw, RH)); bx -= sw + 3;
        Btn redo = new Btn("Redo", this::redo);
        redo.enabled(model::canRedo).tip("Ctrl+Y");
        bar.add(redo.at(bx - 40, 4, 40, RH)); bx -= 43;
        Btn undo = new Btn("Undo", this::undo);
        undo.enabled(model::canUndo).tip("Ctrl+Z");
        bar.add(undo.at(bx - 40, 4, 40, RH));
        // view buttons, bottom left of the 3D view
        int x = vx + 4, y = vy + vh - RH - 4;
        String[] vn = {"Fit", "Top", "Front", "Side", "Grid"};
        Runnable[] va = {() -> { bv.view.yaw = Math.toRadians(35); bv.view.pitch = Math.toRadians(30); bv.fit(vw, vh); },
                () -> { bv.view.yaw = 0; bv.view.pitch = Math.toRadians(89); },
                () -> { bv.view.yaw = 0; bv.view.pitch = 0; },
                () -> { bv.view.yaw = Math.toRadians(-90); bv.view.pitch = 0; },
                () -> bv.grid = !bv.grid};
        String[] vt = {"Fit the blueprint into the view (Home)", "Look straight down (north is up)", "Look from the south", "Look from the east", "Floor grid on / off"};
        for (int k = 0; k < vn.length; k++) {
            int w = Ui.width(vn[k]) + 12;
            Btn b = new Btn(vn[k], va[k]);
            b.tip(vt[k]);
            if (k == 4) b.active(() -> bv.grid);
            bar.add(b.at(x, y, w, RH));
            x += w + 3;
        }
        // layers, top right of the 3D view
        int ly = vy + 4, lx = vx + vw - 4;
        Btn only = new Btn("Only", () -> { bv.onlyLayer = !bv.onlyLayer; if (bv.onlyLayer && bv.cutY == Integer.MAX_VALUE) bv.cutY = model.minY(); });
        only.active(() -> bv.onlyLayer).tip("Show just one layer");
        bar.add(only.at(lx - 34, ly, 34, RH)); lx -= 37;
        Btn plus = new Btn("+", () -> layer(1));
        plus.tip("One layer more ( ] )");
        bar.add(plus.at(lx - 16, ly, 16, RH)); lx -= 19;
        Btn lab = new Btn(() -> bv.cutY == Integer.MAX_VALUE ? "All layers" : "Y " + bv.cutY, () -> { bv.cutY = Integer.MAX_VALUE; bv.onlyLayer = false; });
        lab.active(() -> bv.cutY != Integer.MAX_VALUE).tip("Click to show all layers again");
        bar.add(lab.at(lx - 58, ly, 58, RH)); lx -= 61;
        Btn minus = new Btn("-", () -> layer(-1));
        minus.tip("One layer less ( [ )");
        bar.add(minus.at(lx - 16, ly, 16, RH));
    }

    private void buildLeft() {
        double keep = left.scroll;
        left.clear();
        left.header("Tool");
        W[] row1 = new W[3], row2 = new W[3];
        for (int i = 0; i < 6; i++) {
            final int t = i;
            Btn b = new Btn(TOOLS[t], () -> setTool(t));
            b.active(() -> tool == t).tip(TOOL_TIPS[t] + "  (" + TOOL_KEYS[t] + ")");
            if (i < 3) row1[i] = b; else row2[i - 3] = b;
        }
        left.row(RH, row1);
        left.row(RH, row2);
        if (tool != PICK && tool != SHAPE) {
            left.header("Brush");
            W[] br = new W[4];
            for (int i = 0; i < 4; i++) {
                final int t = i;
                Btn b = new Btn(BRUSHES[t], () -> { brushType = t; Sounds.click(); });
                b.active(() -> brushType == t).tip(BRUSH_TIPS[t] + "  (" + (t + 1) + ")");
                br[i] = b;
            }
            left.row(RH, br);
        }
        if (tool == ATTACH || tool == ERASE || tool == PAINT || tool == SHAPE) {
            Btn mx = new Btn("Mirror X", () -> mirrorX = !mirrorX);
            mx.active(() -> mirrorX).tip("Also edit the mirror image across the origin (east-west)");
            Btn mz = new Btn("Mirror Z", () -> mirrorZ = !mirrorZ);
            mz.active(() -> mirrorZ).tip("Also edit the mirror image across the origin (north-south)");
            left.row(RH, mx, mz);
        }
        if (tool == SHAPE) buildShapePanel();
        else buildSelectionPanel();
        left.scroll = keep;
    }

    private void buildSelectionPanel() {
        left.header("Selection");
        left.label(() -> model.sel.isEmpty() ? "Nothing selected - actions use all" : Ui.num(model.sel.size()) + " blocks selected",
                () -> model.sel.isEmpty() ? TEXT_MUTED : ACCENT_LIGHT);
        left.row(RH, btn("All", "Select every block (Ctrl+A)", () -> { model.selectAll(); say(Ui.num(model.sel.size()) + " selected"); }),
                btn("None", "Clear the selection (Esc)", model::selectNone),
                btn("Invert", "Select everything else", model::invertSelection));
        left.row(RH, btn("Same type", "All blocks of the brush type (Shift = add)", () -> { model.selectType(brush, Screen.hasShiftDown()); say(Ui.num(model.sel.size()) + " selected"); }),
                btn("Layer", "The shown layer, or the layer of the hovered block", () -> {
                    int ly = bv.cutY != Integer.MAX_VALUE ? bv.cutY : bv.hover != null ? bv.hover.y : model.minY();
                    model.selectLayer(ly, Screen.hasShiftDown());
                    say("Layer " + ly + ": " + Ui.num(model.sel.size()) + " selected");
                }));
        left.header("Edit");
        Btn del = btn("Delete", "Remove the selected blocks (Del)", this::deleteSel);
        del.danger().enabled(() -> !model.sel.isEmpty());
        left.row(RH, del, btn("Replace", "Selected blocks get the brush type", () -> {
            int n = model.paintSelection(brush); say(n + " blocks → " + bv.name(brush)); }));
        left.row(RH, btn("Copy", "Ctrl+C", this::copy), btn("Cut", "Ctrl+X", this::cut),
                btn("Paste", "Ctrl+V - the copy follows the mouse, click to place", this::startPaste));
        left.row(RH, btn("Turn", "Turn 90° clockwise (R)", this::turn), btn("Flip X", "Mirror east-west (F)", () -> flip(0)),
                btn("Flip Z", "Mirror north-south (Shift+F)", () -> flip(2)));
        left.row(RH, btn("Stack up", "Copy the selection on top of itself (Ctrl+D)", this::duplicate));
        left.header("Move");
        left.label(() -> model.sel.isEmpty() ? "everything" : "the selection", () -> TEXT_MUTED);
        left.row(RH, btn("Up", "Page Up (Shift = 5)", () -> move(0, 1, 0)), btn("Away", "↑ (Shift = 5)", () -> moveView(0, 1)),
                btn("Down", "Page Down (Shift = 5)", () -> move(0, -1, 0)));
        left.row(RH, btn("Left", "← (Shift = 5)", () -> moveView(-1, 0)), btn("Closer", "↓ (Shift = 5)", () -> moveView(0, -1)),
                btn("Right", "→ (Shift = 5)", () -> moveView(1, 0)));
    }

    private void buildShapePanel() {
        left.header("Shape");
        ShapeType t = shapeType();
        left.add(new Dropdown("", () -> ShapeCatalog.names, () -> shapeIndex, i -> {
            if (ShapeCatalog.map[i] != null) { shapeIndex = i; shapeVoxKey = null; buildLeft(); }
        }).tip("Which shape to place"), 18);
        left.label(() -> t.description, () -> TEXT_MUTED);
        left.label(() -> {
            Voxels v = shapeVoxels();
            return v == null ? "" : v.error != null ? v.error : Ui.num(v.size) + " blocks  " + v.sizeX() + "×" + v.sizeY() + "×" + v.sizeZ();
        }, () -> TEXT_DIM);
        left.label(() -> t.palette != null ? "Uses its own blocks (wood, leaves ...)" : "Made of the brush block: " + bv.name(brush), () -> ACCENT_LIGHT);
        left.row(RH, btn("Turn", "Turn the shape before placing (R)", () -> { shapeTurn = (shapeTurn + 1) & 3; shapeVoxKey = null; }),
                btn("Reset", "Default values", () -> { ShapeCatalog.reset(t); shapeVoxKey = null; buildLeft(); }));
        if (t.id.equals("text")) {
            left.add(new TextInput(() -> shapeText, v -> { shapeText = v.isEmpty() ? " " : v; shapeVoxKey = null; }, 64).labeled("Text", "type text"), 18);
        }
        left.header("Settings");
        ShapeCatalog.paramWidgets(left, t, () -> shapeVoxKey = null);
        left.gap(4);
        left.label(() -> "Click in the view to place it", () -> TEXT_MUTED);
    }

    private Btn btn(String label, String tip, Runnable r) {
        Btn b = new Btn(label, r);
        b.tip(tip);
        return b;
    }

    private void buildRight() {
        right.clear();
        right.header("Blueprint");
        right.add(new TextInput(() -> saveName, v -> saveName = v.isEmpty() ? saveName : v, 32).tip("Name to save under (a new name keeps the original)"), RH + 2);
        right.header("Blocks");
        listY = right.y + 6 + right.contentH - 8 + 3;
        int addH = RH * 2 + 3 + 6;
        listH = right.y + right.h - addH - 6 - listY;
        right.gap(listH + 6);
        right.add(new Btn("+ All blocks...", () -> client.setScreen(new BlockPickerScreen(this, this::useState))).accent()
                .tip("Choose any block of the game (mods too), with search"), RH);
        right.add(new Btn("From hand", this::fromHand).tip("Use the block in your main hand"), RH);
    }

    private ShapeType shapeType() {
        ShapeType t = shapeIndex >= 0 && shapeIndex < ShapeCatalog.map.length ? ShapeCatalog.map[shapeIndex] : null;
        return t != null ? t : ShapeType.byId("sphere");
    }

    private Voxels shapeVoxels() {
        ShapeType t = shapeType();
        String k = ShapeCatalog.key(t, shapeTurn, shapeText);
        if (!k.equals(shapeVoxKey)) {
            shapeVoxKey = k;
            try { shapeVox = ShapeCatalog.generate(t, shapeTurn, shapeText); } catch (Exception e) { shapeVox = null; }
        }
        return shapeVox;
    }

    // ================================================================== actions
    private void say(String m) { say(m, GOOD); }
    private void say(String m, int color) { message = m; messageColor = color; messageUntil = System.currentTimeMillis() + 2600; }

    private void setTool(int t) {
        if (t == PICK && tool != PICK) prevTool = tool;
        tool = t;
        pasting = false;
        cancelStroke();
        Sounds.click();
        buildLeft();
    }

    private void undo() { if (model.undo()) { Sounds.click(); say("Undo"); } }
    private void redo() { if (model.redo()) { Sounds.click(); say("Redo"); } }

    private void deleteSel() {
        int n = model.deleteSelection();
        if (n > 0) { Sounds.danger(); say(n == 1 ? "1 block removed" : Ui.num(n) + " blocks removed"); }
    }

    private void duplicate() {
        if (model.sel.isEmpty()) { say("Select something first", CONFLICT); return; }
        int y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
        for (long k : model.sel) { y0 = Math.min(y0, BlueprintModel.y(k)); y1 = Math.max(y1, BlueprintModel.y(k)); }
        int n = model.duplicate(0, y1 - y0 + 1, 0);
        say(Ui.num(n) + " blocks stacked on top");
    }

    private int turnState(int p) {
        BlockState st = bv.state(p);
        if (st == null) return p;
        int i = model.paletteIndex(BlockStates.toText(BlockStates.transform(st, 1, false, false)), model.colors.get(p));
        return i < 0 ? p : i;
    }

    private int flipState(int p, int axis) {
        BlockState st = bv.state(p);
        if (st == null) return p;
        int i = model.paletteIndex(BlockStates.toText(BlockStates.transform(st, 0, axis == 0, axis == 2)), model.colors.get(p));
        return i < 0 ? p : i;
    }

    private void turn() {
        if (pasting && clip != null) { clip = BlueprintModel.turnClip(clip, this::turnState); previewKey = ""; Sounds.click(); return; }
        if (tool == SHAPE) { shapeTurn = (shapeTurn + 1) & 3; shapeVoxKey = null; previewKey = ""; Sounds.click(); return; }
        int n = model.rotateSelection(this::turnState);
        if (n > 0) say("Turned " + Ui.num(n) + " blocks");
    }

    private void flip(int axis) {
        int n = model.flipSelection(axis, p -> flipState(p, axis));
        if (n > 0) say("Flipped " + Ui.num(n) + " blocks");
    }

    private void copy() {
        if (model.sel.isEmpty()) { say("Select something first", CONFLICT); return; }
        clip = model.copySelection();
        say("Copied " + Ui.num(clip.size()) + " blocks - Ctrl+V to paste");
    }

    private void cut() {
        if (model.sel.isEmpty()) { say("Select something first", CONFLICT); return; }
        clip = model.copySelection();
        model.deleteSelection();
        say("Cut " + Ui.num(clip.size()) + " blocks - Ctrl+V to paste");
    }

    private void startPaste() {
        if (clip == null || clip.isEmpty()) { say("Copy something first (Ctrl+C)", CONFLICT); return; }
        pasting = true;
        previewKey = "";
        say("Click to place the copy - R turns it, Esc cancels", ACCENT_LIGHT);
    }

    private void move(int dx, int dy, int dz) {
        if (model.move(dx, dy, dz) > 0) Sounds.click();
    }

    private void moveView(int r, int f) {
        int[] gr = bv.view.groundRight(), gf = bv.view.groundForward();
        move(gr[0] * r + gf[0] * f, 0, gr[1] * r + gf[1] * f);
    }

    private void layer(int d) {
        int lo = model.minY(), hi = model.maxY();
        if (bv.cutY == Integer.MAX_VALUE) bv.cutY = d < 0 ? hi - 1 : hi;
        else bv.cutY += d;
        if (bv.cutY >= hi && !bv.onlyLayer) bv.cutY = Integer.MAX_VALUE;
        else bv.cutY = Math.max(lo, Math.min(hi, bv.cutY));
    }

    private void fromHand() {
        var p = client == null ? null : client.player;
        if (p == null) return;
        ItemStack s = p.getMainHandStack();
        if (s == null || s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) { say("Hold a block in your main hand", CONFLICT); return; }
        useState(bi.getBlock().getDefaultState());
    }

    private void useState(BlockState st) {
        int i = model.paletteIndex(BlockStates.toText(st), PoxScreen.mapColor(BlockStates.toText(st)));
        if (i < 0) { say("Too many block types", DANGER); return; }
        brush = i;
        if (tool == ERASE || tool == SELECT || tool == PICK) { tool = ATTACH; buildLeft(); }
        say("Brush: " + bv.name(i));
    }

    /** The file of the blueprint that is open here was replaced outside the game. */
    public void fileChanged(java.util.List<String> names) {
        if (names.stream().noneMatch(n -> n.equalsIgnoreCase(model.name))) return;
        Blueprint b = Blueprint.get(model.name);
        if (model.modified || b == null) say("The file has changed. Saving puts yours over it (the other one stays under Older versions)", CONFLICT);
        else client.setScreen(new BlueprintEditorScreen(parent, b));
    }

    private void save() {
        if (truncated) { say("Too big to save from the editor", DANGER); return; }
        String n = saveName.trim();
        if (n.isEmpty()) { say("Give it a name", CONFLICT); return; }
        try {
            Blueprint b = model.toBlueprint(n);
            Blueprint.save(b);
            ShapeManager.blueprintChanged(n);
            model.name = n;
            model.modified = false;
            Sounds.layerDone();
            say("Saved \"" + n + "\" (" + Ui.num(b.size()) + " blocks)");
        } catch (Exception e) {
            say("Could not save: " + e.getMessage(), DANGER);
        }
    }

    @Override
    public void close() {
        if (model.modified && System.currentTimeMillis() > closeArmedUntil) {
            closeArmedUntil = System.currentTimeMillis() + 3000;
            Sounds.danger();
            say("Unsaved changes - press Esc again to discard (Ctrl+S saves)", CONFLICT);
            return;
        }
        client.setScreen(parent);
    }

    @Override
    public void removed() { bv.close(); }

    // ================================================================== picking & brushes
    private BlueprintModel.Hit hitAt(double mx, double my) {
        int floor = bv.onlyLayer && bv.cutY != Integer.MAX_VALUE ? bv.cutY : (model.isEmpty() ? 0 : model.minY());
        return model.pick(bv.view.ray(mx, my), bv.cutY, bv.onlyLayer, floor);
    }

    /** The cell a tool works on: the free cell in front of the face for Attach / Shape / Paste, else the block itself. */
    private int[] target(BlueprintModel.Hit h) {
        if (h == null) return null;
        boolean outside = tool == ATTACH || tool == SHAPE || pasting;
        if (outside) return new int[]{h.ax(), h.ay(), h.az()};
        if (h.ground) return null;
        return new int[]{h.x, h.y, h.z};
    }

    private static int axisOf(BlueprintModel.Hit h) { return h.nx != 0 ? 0 : h.ny != 0 ? 1 : 2; }

    /** Cell under the mouse on the stroke's plane. */
    private int[] onPlane(double mx, double my) {
        double[] p = BlueprintModel.planeHit(bv.view.ray(mx, my), strokeAxis, strokePlane);
        if (p == null) return null;
        int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1]), (int) Math.floor(p[2])};
        c[strokeAxis] = strokeStart[strokeAxis];
        return c;
    }

    /** Adds the mirrored copies (Mirror X / Z) of a cell list. */
    private List<Long> mirrored(Collection<Long> cells) {
        if (!mirrorX && !mirrorZ) return new ArrayList<>(cells);
        LinkedHashSet<Long> s = new LinkedHashSet<>(cells);
        for (long k : cells) {
            int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
            if (mirrorX) s.add(BlueprintModel.pack(-x, y, z));
            if (mirrorZ) s.add(BlueprintModel.pack(x, y, -z));
            if (mirrorX && mirrorZ) s.add(BlueprintModel.pack(-x, y, -z));
        }
        return new ArrayList<>(s);
    }

    /** Cells the current brush would affect for the mouse position (during a drag: from the stroke start). */
    private List<Long> brushCells(double mx, double my) {
        if (stroking && strokeStart != null && (brushType == BOX || brushType == LINE)) {
            int[] e = onPlane(mx, my);
            if (e == null) e = strokeStart;
            int[] s = strokeStart;
            List<Long> cells = brushType == BOX ? BlueprintModel.box(s[0], s[1], s[2], e[0], e[1], e[2], 200_000)
                    : BlueprintModel.line(s[0], s[1], s[2], e[0], e[1], e[2]);
            return mirrored(cells);
        }
        BlueprintModel.Hit h = hitAt(mx, my);
        int[] t = target(h);
        if (t == null) return List.of();
        if (brushType == FACE && h != null && !h.ground) {
            List<Long> face = model.faceRegion(h, bv.cutY, bv.onlyLayer, 100_000);
            if (tool == ATTACH) {   // a new layer on top of the face
                List<Long> out = new ArrayList<>();
                for (long k : face) out.add(BlueprintModel.pack(BlueprintModel.x(k) + h.nx, BlueprintModel.y(k) + h.ny, BlueprintModel.z(k) + h.nz));
                return mirrored(out);
            }
            return mirrored(face);
        }
        return mirrored(List.of(BlueprintModel.pack(t[0], t[1], t[2])));
    }

    private void apply(List<Long> cells) {
        if (cells.isEmpty()) return;
        switch (tool) {
            case ATTACH -> { int n = model.setMany(cells, brush, "Attach"); if (n > 1) say("Added " + Ui.num(n) + " blocks"); Sounds.click(); }
            case ERASE -> {
                List<Long> ex = new ArrayList<>();
                for (long k : cells) if (model.get(k) >= 0) ex.add(k);
                model.sel.removeAll(ex);
                int n = model.setMany(ex, -1, "Erase");
                if (n > 1) say("Removed " + Ui.num(n) + " blocks");
                if (n > 0) Sounds.danger();
            }
            case PAINT -> { int n = model.paintMany(cells, brush, "Paint"); if (n > 1) say("Painted " + Ui.num(n) + " blocks"); Sounds.click(); }
            case SELECT -> {
                boolean add = Screen.hasShiftDown() || Screen.hasControlDown();
                if (!add) model.sel.clear();
                for (long k : cells) {
                    if (model.get(k) < 0) continue;
                    if (Screen.hasControlDown() && cells.size() == 1 && model.sel.contains(k)) model.sel.remove(k);
                    else model.sel.add(k);
                }
                model.selVersion++;
                Sounds.click();
            }
            default -> { }
        }
    }

    private void placeShape(int[] at) {
        Voxels v = shapeVoxels();
        if (v == null || v.size == 0) { say("This shape has no blocks", CONFLICT); return; }
        if (v.error != null) { say(v.error, DANGER); return; }
        ShapeType t = shapeType();
        int[] tagMap = null;
        String[] pal = t.palette != null ? t.palette.apply(ShapeCatalog.params(t)) : null;
        if (pal != null) {
            tagMap = new int[pal.length + 1];
            for (int i = 0; i < pal.length; i++) tagMap[i + 1] = model.paletteIndex(pal[i], PoxScreen.mapColor(pal[i]));
        }
        List<Long> cells = new ArrayList<>(v.size);
        model.begin();
        for (int i = 0; i < v.size; i++) {
            long k = BlueprintModel.pack(at[0] + v.x(i), at[1] + v.y(i), at[2] + v.z(i));
            int p = brush;
            if (tagMap != null) { int tg = v.tag(i); p = tg > 0 && tg < tagMap.length && tagMap[tg] >= 0 ? tagMap[tg] : brush; }
            model.set(k, p);
            cells.add(k);
        }
        for (long k : mirrored(cells)) if (model.get(k) < 0) {
            // mirror copies use the block of their original
            int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
            long src = model.get(BlueprintModel.pack(-x, y, z)) >= 0 ? BlueprintModel.pack(-x, y, z)
                    : model.get(BlueprintModel.pack(x, y, -z)) >= 0 ? BlueprintModel.pack(x, y, -z) : BlueprintModel.pack(-x, y, -z);
            model.set(k, model.get(src) >= 0 ? model.get(src) : brush);
        }
        model.commit("Add " + t.name);
        Sounds.layerDone();
        say(t.name + " placed (" + Ui.num(v.size) + " blocks) - Ctrl+Z to undo");
    }

    private void cancelStroke() {
        stroking = false;
        strokeStart = null;
        strokeDone.clear();
        bv.marquee = null;
    }

    /** Hover highlight, ghost block and the preview of what a click would do. */
    private void updatePreview(int mx, int my) {
        bv.hover = null; bv.ghost = false; bv.box = null;
        List<Long> cells = List.of();
        int color = ACCENT;
        if (inView(mx, my) && !orbitDrag && !(pressButton == 1 || pressButton == 2)) {
            BlueprintModel.Hit h = hitAt(mx, my);
            if (h != null && !h.ground) bv.hover = h;
            int[] t = target(h);
            if (pasting && clip != null && t != null) {
                cells = new ArrayList<>(clip.size());
                for (long k : clip.keySet()) cells.add(BlueprintModel.pack(t[0] + BlueprintModel.x(k), t[1] + BlueprintModel.y(k), t[2] + BlueprintModel.z(k)));
                color = ACCENT_LIGHT;
            } else if (tool == SHAPE && t != null) {
                Voxels v = shapeVoxels();
                if (v != null) {
                    List<Long> l = new ArrayList<>(v.size);
                    for (int i = 0; i < v.size && i < 120_000; i++) l.add(BlueprintModel.pack(t[0] + v.x(i), t[1] + v.y(i), t[2] + v.z(i)));
                    cells = mirrored(l);
                }
                color = GOOD;
            } else if (tool == ATTACH || tool == ERASE || tool == PAINT || (tool == SELECT && brushType != BOX)) {
                if (!(tool == SELECT && stroking)) cells = brushCells(mx, my);
                color = tool == ERASE ? DANGER : tool == PAINT ? CONFLICT : tool == SELECT ? ACCENT : GOOD;
                // single block attach: show the real block see-through
                if (tool == ATTACH && cells.size() == 1 && !stroking) {
                    long k = cells.get(0);
                    bv.ghost = true;
                    bv.ghostX = BlueprintModel.x(k); bv.ghostY = BlueprintModel.y(k); bv.ghostZ = BlueprintModel.z(k);
                    bv.ghostColor = GOOD;
                    bv.ghostState = bv.state(brush);
                    cells = List.of();
                }
            }
        }
        String key = cells.size() + ":" + (cells.isEmpty() ? "" : cells.get(0) + ":" + cells.get(cells.size() - 1)) + ":" + color + ":" + model.version;
        if (!key.equals(previewKey)) {
            previewKey = key;
            previewCells = cells;
            bv.previewCells = cells;
            bv.previewColor = color;
            bv.previewVersion++;
        }
    }

    private boolean inView(double mx, double my) { return mx >= vx && mx < vx + vw && my >= vy && my < vy + vh; }

    // ================================================================== rendering
    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, a(BG, 0xEC));
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        boolean overlay = left.overlayOpen() || right.overlayOpen();
        // top bar
        c.fill(0, 0, width, top, a(PANEL));
        c.fill(0, top - 1, width, top, a(PANEL_BORDER));
        c.fill(0, 0, width, 1, a(ACCENT));
        Ui.text(c, "BLUEPRINT EDITOR", 8, 8, WHITE);
        int tx = 8 + Ui.width("BLUEPRINT EDITOR") + 8;
        String nm = Ui.fit(model.name + (model.modified ? " *" : ""), 140);
        Ui.text(c, nm, tx, 8, model.modified ? CONFLICT : TEXT_DIM);
        String stats = Ui.num(model.size()) + " blocks · " + model.usedTypes().length + " types · "
                + model.sizeX() + "×" + model.sizeY() + "×" + model.sizeZ();
        int sx = Math.max(tx + Ui.width(nm) + 14, vx + vw / 2 - Ui.width(stats) / 2);
        Ui.text(c, stats, sx, 8, TEXT);

        // 3D view
        c.fill(vx, vy, vx + vw, vy + vh, a(0x0B0C0F));
        c.draw();
        updatePreview(overlay ? -1 : mx, overlay ? -1 : my);
        bv.render(c, vx, vy, vw, vh);
        c.drawBorder(vx - 1, vy - 1, vw + 2, vh + 2, a(PANEL_BORDER));
        if (bv.marquee != null) {
            int[] m = bv.marquee;
            int x0 = Math.min(m[0], m[2]), x1 = Math.max(m[0], m[2]), y0 = Math.min(m[1], m[3]), y1 = Math.max(m[1], m[3]);
            c.fill(x0, y0, x1, y1, a(ACCENT, 0x30));
            c.drawBorder(x0, y0, x1 - x0, y1 - y0, a(ACCENT_LIGHT));
        }
        if (model.isEmpty()) Ui.textCentered(c, "Empty - use Attach or Shape to build on the grid", vx + vw / 2, vy + vh / 2 - 4, TEXT_MUTED);
        drawBrush(c, vx + 6, vy + 6);
        String mode = (pasting ? "Paste" : TOOLS[tool]) + (tool <= SELECT && !pasting ? " · " + BRUSHES[brushType] : "")
                + (mirrorX ? " · Mirror X" : "") + (mirrorZ ? " · Mirror Z" : "");
        Ui.text(c, mode, vx + 6, vy + 32, ACCENT_LIGHT);
        if (previewCells.size() > 1 && (stroking || tool == SHAPE || pasting || brushType == FACE))
            Ui.text(c, Ui.num(previewCells.size()) + " blocks", vx + 6, vy + 42, TEXT_DIM);
        BlueprintModel.Hit h = bv.hover;
        if (h != null && !h.ground) {
            int p = model.get(h.x, h.y, h.z);
            String info = (p >= 0 ? bv.name(p) : "") + "   " + h.x + ", " + h.y + ", " + h.z;
            Ui.textRight(c, info, vx + vw - 6, vy + 24, TEXT_DIM);
        }
        if (truncated) Ui.textCentered(c, "Very big blueprint: only the first " + Ui.num(BlueprintModel.MAX_BLOCKS) + " blocks are shown, saving is off",
                vx + vw / 2, vy + 24, CONFLICT);

        // panels and buttons
        W hov = null;
        for (W w : bar) { boolean hv = !overlay && w.over(mx, my); if (hv) hov = w; w.render(c, mx, my, hv); }
        W hl = left.render(c, mx, my, !right.overlayOpen());
        W hr = right.render(c, mx, my, !left.overlayOpen());
        if (hl != null) hov = hl;
        if (hr != null) hov = hr;
        renderList(c, mx, my);
        left.renderOverlay(c, mx, my, height);
        right.renderOverlay(c, mx, my, height);

        // status bar
        int fy = height - 14;
        String hint;
        int col;
        if (message != null && System.currentTimeMillis() < messageUntil) { hint = message; col = messageColor; }
        else if (hov != null && hov.tip != null) { hint = hov.tip; col = ACCENT_LIGHT; }
        else if (inView(mx, my)) { hint = viewHint(); col = TEXT_MUTED; }
        else { hint = "Right drag: orbit · Middle drag: pan · Wheel: zoom · A E P V I S: tools · 1-4: brush · Ctrl+Z / Ctrl+Y"; col = TEXT_MUTED; }
        Ui.text(c, Ui.fit(hint, width - 16), 8, fy, col);
    }

    private String viewHint() {
        if (pasting) return "Click: place the copy · R: turn · Esc: cancel";
        return switch (tool) {
            case ATTACH -> brushType == VOXEL ? "Click / drag: add blocks on faces · right drag: orbit" : brushType == FACE ? "Click: add a layer on the whole face" : "Drag on a face: " + BRUSHES[brushType].toLowerCase(Locale.ROOT) + " of blocks";
            case ERASE -> brushType == FACE ? "Click: remove the whole face" : "Click / drag: remove blocks";
            case PAINT -> "Click / drag: repaint with the brush block";
            case SELECT -> brushType == BOX ? "Drag a rectangle: select (Shift adds)" : "Click: select (Shift adds, Ctrl toggles)";
            case PICK -> "Click a block: use its type";
            default -> "Click: place the shape · R: turn it";
        };
    }

    private void drawBrush(DrawContext c, int x, int y) {
        String n = brush >= 0 && brush < model.palette.size() ? bv.name(brush) : "-";
        int w = Math.min(vw - 12, Ui.width(n) + 34);
        Ui.box(c, x, y, w, 22, a(PANEL, 0xE0), a(PANEL_BORDER));
        drawIcon(c, brush, x + 3, y + 3);
        Ui.text(c, "Brush", x + 22, y + 3, TEXT_MUTED);
        Ui.text(c, Ui.fit(n, w - 26), x + 22, y + 12, TEXT);
    }

    private void drawIcon(DrawContext c, int p, int x, int y) {
        BlockState st = bv.state(p);
        boolean drawn = false;
        if (st != null && !st.isAir()) {
            try {
                ItemStack s = new ItemStack(st.getBlock());
                if (!s.isEmpty()) { c.drawItem(s, x, y); drawn = true; }
            } catch (Exception ignored) {}
        }
        if (!drawn) {
            int col = st != null && st.isAir() ? DANGER : p >= 0 && p < model.colors.size() ? model.colors.get(p) : 0x9CA3AF;
            Ui.box(c, x + 2, y + 2, 12, 12, a(col == 0 ? 0x9CA3AF : col), a(PANEL_BORDER));
        }
    }

    private int[] listTypes() {
        int[] types = model.usedTypes();
        for (int t : types) if (t == brush) return types;
        if (brush < 0 || brush >= model.palette.size()) return types;
        int[] n = new int[types.length + 1];
        n[0] = brush;
        System.arraycopy(types, 0, n, 1, types.length);
        return n;
    }

    private void renderList(DrawContext c, int mx, int my) {
        int x = right.x + 4, w = right.w - 8;
        int[] types = listTypes();
        int rowH = 20;
        double max = Math.max(0, types.length * rowH - listH);
        listScroll = Math.max(0, Math.min(max, listScroll));
        int[] counts = model.counts();
        c.enableScissor(x, listY, x + w, listY + listH);
        for (int i = 0; i < types.length; i++) {
            int ry = listY + i * rowH - (int) listScroll;
            if (ry + rowH < listY || ry > listY + listH) continue;
            int p = types[i];
            boolean hv = mx >= x && mx < x + w && my >= Math.max(ry, listY) && my < Math.min(ry + rowH, listY + listH);
            boolean sel = p == brush;
            if (sel || hv) Ui.box(c, x, ry, w, rowH - 1, a(sel ? SELECTED : ROW_HOVER), a(sel ? ACCENT : ROW_HOVER));
            drawIcon(c, p, x + 2, ry + 1);
            int cnt = p < counts.length ? counts[p] : 0;
            String cs = Ui.num(cnt);
            Ui.textRight(c, cs, x + w - 4, ry + 6, sel ? WHITE : TEXT_DIM);
            Ui.text(c, Ui.fit(bv.name(p), w - 26 - Ui.width(cs) - 6), x + 21, ry + 6, sel ? WHITE : TEXT);
        }
        c.disableScissor();
        if (types.length == 0) Ui.text(c, "No blocks yet", x + 4, listY + 4, TEXT_MUTED);
        if (max > 0) {
            int th = Math.max(10, (int) (listH * (listH / (double) (types.length * rowH))));
            int ty = listY + (int) ((listH - th) * (listScroll / max));
            c.fill(right.x + right.w - 3, ty, right.x + right.w - 1, ty + th, a(LINE_A));
        }
    }

    private int listRowAt(double mx, double my) {
        int x = right.x + 4, w = right.w - 8;
        if (mx < x || mx >= x + w || my < listY || my >= listY + listH) return -1;
        int[] types = listTypes();
        int i = (int) ((my - listY + listScroll) / 20);
        return i >= 0 && i < types.length ? types[i] : -1;
    }

    // ================================================================== input
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (left.overlayOpen()) { left.click(mx, my, button); return true; }
        if (right.overlayOpen()) { right.click(mx, my, button); return true; }
        for (W w : new ArrayList<>(bar)) if (w.over(mx, my) && w.click(mx, my, button)) return true;
        int p = listRowAt(mx, my);
        if (p >= 0) {
            if (Screen.hasShiftDown() || button == 1) { model.selectType(p, Screen.hasControlDown()); say("Selected all " + bv.name(p) + " (" + Ui.num(model.sel.size()) + ")"); }
            else { brush = p; say("Brush: " + bv.name(p)); if (tool == SHAPE) buildLeft(); }
            Sounds.click();
            return true;
        }
        if (left.click(mx, my, button)) return true;
        if (right.click(mx, my, button)) return true;
        if (!inView(mx, my)) return false;
        pressButton = button;
        moved = false;
        orbitDrag = false;
        downX = lastX = mx; downY = lastY = my;
        if (button == 0) startStroke(mx, my);
        return true;
    }

    private void startStroke(double mx, double my) {
        cancelStroke();
        if (pasting || tool == SHAPE || tool == PICK) return;
        BlueprintModel.Hit h = hitAt(mx, my);
        if (tool == SELECT && brushType == BOX) {
            stroking = true;
            bv.marquee = new int[]{(int) mx, (int) my, (int) mx, (int) my};
            return;
        }
        int[] t = target(h);
        if (t == null) { orbitDrag = true; return; }          // empty space: left drag orbits
        stroking = true;
        strokeStart = t;
        strokeAxis = axisOf(h);
        strokePlane = t[strokeAxis] + 0.5;
        if (brushType == VOXEL && tool != SELECT) {
            List<Long> cells = brushCells(mx, my);
            model.begin();
            applyInStroke(cells);
        }
    }

    /** Voxel brush while dragging: every new cell joins the same undo step. */
    private void applyInStroke(List<Long> cells) {
        for (long k : cells) {
            if (!strokeDone.add(k)) continue;
            switch (tool) {
                case ATTACH -> model.set(k, brush);
                case ERASE -> { if (model.get(k) >= 0) { model.sel.remove(k); model.set(k, -1); } }
                case PAINT -> { if (model.get(k) >= 0) model.set(k, brush); }
                default -> { }
            }
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        left.drag(mx, my);
        right.drag(mx, my);
        if (pressButton < 0) return true;
        if (!moved && Math.abs(mx - downX) + Math.abs(my - downY) > 3) moved = true;
        boolean pan = pressButton == 2 || (pressButton == 1 && Screen.hasShiftDown());
        boolean orbit = (pressButton == 1 && !pan) || (pressButton == 0 && orbitDrag);
        if (moved && pan) { bv.view.panX += mx - lastX; bv.view.panY += my - lastY; }
        else if (moved && orbit) bv.rotate(mx - lastX, my - lastY);
        else if (pressButton == 0 && stroking) {
            if (bv.marquee != null) { bv.marquee[2] = (int) mx; bv.marquee[3] = (int) my; }
            else if (brushType == VOXEL && tool != SELECT) {
                // draw: the hit must not be a block of this stroke (else Attach would grow towards the camera)
                BlueprintModel.Hit h = hitAt(mx, my);
                if (h != null && (tool != ATTACH || !strokeDone.contains(h.key()))) {
                    int[] t = target(h);
                    if (t != null) applyInStroke(mirrored(List.of(BlueprintModel.pack(t[0], t[1], t[2]))));
                }
            }
        }
        lastX = mx; lastY = my;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        left.release();
        right.release();
        if (button != pressButton) return true;
        int b = pressButton;
        pressButton = -1;
        if (b == 0) {
            if (stroking) {
                if (bv.marquee != null) {
                    int[] m = bv.marquee;
                    if (Math.abs(m[2] - m[0]) + Math.abs(m[3] - m[1]) < 4) apply(brushCellsSelectClick(mx, my));
                    else {
                        model.selectScreenRect(bv.view, m[0], m[1], m[2], m[3], bv.cutY, bv.onlyLayer, Screen.hasShiftDown());
                        say(Ui.num(model.sel.size()) + " selected");
                    }
                } else if (brushType == VOXEL && tool != SELECT) {
                    int n = strokeDone.size();
                    model.commit(TOOLS[tool]);
                    if (n > 0) { if (tool == ERASE) Sounds.danger(); else Sounds.click(); }
                } else {
                    apply(brushCells(mx, my));
                }
                cancelStroke();
            } else if (!moved && inView(mx, my)) {
                BlueprintModel.Hit h = hitAt(mx, my);
                int[] t = target(h);
                if (pasting && t != null) {
                    model.paste(clip, t[0], t[1], t[2]);
                    say("Pasted " + Ui.num(clip.size()) + " blocks - click again for another copy, Esc to stop");
                    Sounds.click();
                } else if (tool == SHAPE && t != null) placeShape(t);
                else if (tool == PICK && h != null && !h.ground) pickAt(h);
            }
            orbitDrag = false;
        } else if (b == 2 && !moved) {
            BlueprintModel.Hit h = hitAt(mx, my);
            if (h != null && !h.ground) pickAt(h);
        }
        return true;
    }

    private List<Long> brushCellsSelectClick(double mx, double my) {
        BlueprintModel.Hit h = hitAt(mx, my);
        if (h == null || h.ground) { if (!Screen.hasShiftDown()) model.selectNone(); return List.of(); }
        return List.of(h.key());
    }

    private void pickAt(BlueprintModel.Hit h) {
        int p = model.get(h.x, h.y, h.z);
        if (p < 0) return;
        brush = p;
        say("Brush: " + bv.name(p));
        Sounds.click();
        if (tool == PICK) { tool = prevTool == PICK ? ATTACH : prevTool; buildLeft(); }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (left.overlayOpen() || left.inside(mx, my)) return left.scroll(mx, my, v);
        if (right.overlayOpen()) return right.scroll(mx, my, v);
        if (mx >= right.x && mx < right.x + right.w && my >= listY && my < listY + listH) { listScroll -= v * 20; return true; }
        if (right.inside(mx, my)) return right.scroll(mx, my, v);
        if (inView(mx, my)) {
            double before = bv.view.scale;
            bv.zoom(v);
            double k = bv.view.scale / before;
            double cxp = bv.view.sx + bv.view.panX, cyp = bv.view.sy + bv.view.panY;
            bv.view.panX = mx - (mx - cxp) * k - bv.view.sx;
            bv.view.panY = my - (my - cyp) * k - bv.view.sy;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (left.key(key, mods) || right.key(key, mods)) return true;
        if (left.typing() || right.typing()) return true;
        boolean ctrl = Screen.hasControlDown(), shift = Screen.hasShiftDown();
        int step = shift ? 5 : 1;
        if (ctrl) {
            switch (key) {
                case 90 -> { if (shift) redo(); else undo(); return true; }      // Z
                case 89 -> { redo(); return true; }                              // Y
                case 65 -> { model.selectAll(); say(Ui.num(model.sel.size()) + " selected"); return true; }
                case 67 -> { copy(); return true; }                              // C
                case 88 -> { cut(); return true; }                               // X
                case 86 -> { startPaste(); return true; }                        // V
                case 68 -> { duplicate(); return true; }                         // D
                case 83 -> { save(); return true; }                              // S
                default -> { }
            }
            return super.keyPressed(key, scan, mods);
        }
        switch (key) {
            case 256 -> {                                                         // Esc
                if (pasting) { pasting = false; previewKey = ""; say("Paste cancelled", TEXT_MUTED); return true; }
                if (stroking) { if (brushType == VOXEL && tool != SELECT) model.commit(TOOLS[tool]); cancelStroke(); return true; }
                if (!model.sel.isEmpty()) { model.selectNone(); return true; }
                close();
                return true;
            }
            case 261, 259 -> { deleteSel(); return true; }
            case 263 -> { moveView(-step, 0); return true; }
            case 262 -> { moveView(step, 0); return true; }
            case 265 -> { moveView(0, step); return true; }
            case 264 -> { moveView(0, -step); return true; }
            case 266 -> { move(0, step, 0); return true; }
            case 267 -> { move(0, -step, 0); return true; }
            case 268 -> { bv.fit(vw, vh); return true; }
            case 82 -> { turn(); return true; }                                   // R
            case 70 -> { flip(shift ? 2 : 0); return true; }                      // F
            case 91 -> { layer(-1); return true; }                                // [
            case 93 -> { layer(1); return true; }                                 // ]
            case 65 -> { setTool(ATTACH); return true; }                          // A
            case 69 -> { setTool(ERASE); return true; }                           // E
            case 80 -> { setTool(PAINT); return true; }                           // P
            case 86 -> { setTool(SELECT); return true; }                          // V
            case 73 -> { setTool(PICK); return true; }                            // I
            case 83 -> { setTool(SHAPE); return true; }                           // S
            case 49, 50, 51, 52 -> { brushType = key - 49; Sounds.click(); buildLeft(); return true; }  // 1-4
            default -> { }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        return left.chr(ch) || right.chr(ch);
    }
}
