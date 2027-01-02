package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.creative.Builds;
import dev.poxshapes.creative.Changes;
import dev.poxshapes.creative.Placing;
import dev.poxshapes.creative.WorldWriter;
import dev.poxshapes.render.BlockStates;
import dev.poxshapes.render.LiveRender;
import dev.poxshapes.shape.*;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.*;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Live 3D editor: a free camera flies through the world while this menu is open. Place shapes and blueprints,
 * add single guide blocks or take blocks out (those spots must then stay empty and show red when a block is there).
 *
 * Creative controls (default): the mouse turns the view like in the game, you aim with the crosshair, right click
 * places, left click removes, holding a button and turning paints a whole wall or floor. Alt shows the mouse cursor
 * for the panel (hold it, or tap it to keep the cursor). A hotbar with 9 blocks works like the creative hotbar.
 */
public class LiveEditorScreen extends Screen {
    static final int ADD = 0, REMOVE = 1, PICK = 2, SHAPE = 3, BLUEPRINT = 4, MOVE = 5, AREA = 6, PATH = 7, TERRAIN = 8;
    static final String[] TOOLS = {"Place", "Remove", "Pick", "Shape", "Blueprint", "Edit", "Area", "Path", "Terrain"};
    static final String[] TIPS = {
            "Right click places the hotbar block (left click always removes); hold and turn to paint, Shift+click two corners to fill a box",
            "Take guide blocks out; that spot must stay empty - a block there shows red. Hold to paint, Shift = box",
            "Click a block or guide cube: its type goes into the hotbar slot (middle click works with every tool)",
            "Place a shape there",
            "Place a saved blueprint there",
            "Click a shape: change its size, turn it, or pull its arrows to move it",
            "Mark an area (hold a wall to push or pull it), then move, clone, stack, smear, turn, fill, replace, copy it or save it as a blueprint",
            "Paths, roads, walls, fences, rivers, bridges, railways, tunnels: left click sets points and pulls them, right click on a point or a bridge changes it",
            "Round brush for the ground: raise, lower, smooth, flatten, roughen, cliffs, caves, river beds, paint, plants, scatter trees, rocks and blueprints"};
    static final int[] TOOL_KEYS = {70, 88, 81, 71, 66, 86, 67, 80, 84};   // F X Q G B V C P T
    static final String[] TOOL_KEY_NAMES = {"F", "X", "Q", "G", "B", "V", "C", "P", "T"};

    private static int tool = ADD;
    // ------------------------------------------------------------------ hotbar (9 blocks, like the creative hotbar)
    static final int SLOTS = 9;
    private static String[] bar;

    static String[] bar() {
        if (bar == null) {
            bar = new String[SLOTS];
            String[] p = Settings.liveHotbar.split(";", -1);
            for (int i = 0; i < SLOTS; i++) bar[i] = i < p.length ? p[i].trim() : "";
        }
        return bar;
    }

    /** Block of the selected hotbar slot, or null when the slot is empty. */
    static String brush() {
        if (Space.now() != null) return Space.now().host.block();
        String b = bar()[Math.max(0, Math.min(SLOTS - 1, Settings.liveSlot))];
        return b == null || b.isEmpty() ? null : b;
    }

    static void saveBar() {
        Settings.liveHotbar = String.join(";", bar());
        ShapeManager.markDirty();
    }

    private void setBrush(String st) {
        bar()[Settings.liveSlot] = st == null ? "" : st;
        saveBar();
        showSlotName();
    }

    private void selectSlot(int i) {
        Settings.liveSlot = Math.floorMod(i, SLOTS);
        ShapeManager.markDirty();
        showSlotName();
        if (tool == PICK || tool == REMOVE) { tool = ADD; buildPanel(); }
    }

    private String slotName;
    private long slotNameAt;

    private void showSlotName() {
        String b = brush();
        BlockState st = b == null ? null : BlockStates.parse(b);
        slotName = b == null ? "Empty slot - middle click a block" : st == null ? b : st.getBlock().getName().getString();
        slotNameAt = System.currentTimeMillis();
    }
    private static int shapeIndex = -1, shapeTurn, bpIndex, bpTurn;
    /** The blueprint to place stands diagonally. */
    private static boolean bpSlant;

    private final Screen parent;
    private final Panel panel = new Panel();
    private FlyCam cam;

    /** Not in the real world but in the window of another mod ({@link SpaceTools}), else null. */
    Space space;
    /** There: the camera {x, y, z, yaw, pitch, angle of view}. */
    double[] spaceEye;

    /** {x, y, z, yaw, pitch, angle of view} the screen shows. */
    private double[] eye() {
        if (spaceEye != null) return spaceEye;
        var c = client.gameRenderer.getCamera();
        Vec3d o = c.getPos();
        return new double[]{o.x, o.y, o.z, c.getYaw(), c.getPitch(), client.options.getFov().getValue()};
    }

    private static net.minecraft.world.World world() { return Space.world(); }

    /** Called every client tick: the game may switch the camera back to the player, so set ours again. */
    public static void keepCamera(MinecraftClient mc) { FlyCam.keep(mc); }
    private long lastFrame;
    private float yaw, pitch;
    private double cx, cy, cz;
    private boolean looking;
    private double lastX, lastY, downX, downY;
    private int pressButton = -1;
    private boolean moved;
    private String message;
    private long messageUntil;
    private int messageColor = GOOD;
    /** One undoable step; {@code redo} does it again and returns the new undo (null = cannot be redone). */
    record Step(Runnable undo, java.util.function.Supplier<Runnable> redo) {}
    /** Kept while the game runs (also after leaving the editor), cleared when the world changes. */
    private static final ArrayDeque<Step> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private static String undoWorld;
    private static final int MAX_UNDO = 300;

    /** For the tools that live in classes of their own ({@link PathTool}). */
    static void pushUndo(Runnable u, java.util.function.Supplier<Runnable> again) { push(u, again); }

    private static void push(Runnable u) { push(u, null); }

    private static void push(Runnable u, java.util.function.Supplier<Runnable> again) {
        if (Space.now() != null) { Space.now().step(u, again); return; }
        checkWorld();
        undo.push(new Step(u, again));
        while (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
    }

    /** The menu took steps back: the ones noted here belong to shapes that may not be there any more. */
    public static void forgetUndo() { undo.clear(); redo.clear(); }

    private static void checkWorld() {
        String w = ShapeManager.worldKey + "|" + ShapeManager.currentDim();
        if (!w.equals(undoWorld)) { undo.clear(); redo.clear(); undoWorld = w; }
    }
    private Hit hit;
    private Voxels shapeVox;
    private String shapeVoxKey;
    private String previewKey = "";

    public LiveEditorScreen(Screen parent) {
        super(Text.literal("Live editor"));
        this.parent = parent;
        ShapeCatalog.build();
        if (shapeIndex < 0) shapeIndex = ShapeCatalog.indexOf(ShapeType.byId("sphere"));
    }

    /** Opens the editor with the area tool ready (PoxShapesApi); closing it goes back to {@code parent}. */
    public static void openAreaTool(Screen parent) {
        tool = AREA;
        MinecraftClient.getInstance().setScreen(new LiveEditorScreen(parent));
    }

    /** Opens the editor with the path tool: a line to change (null: a new one) in a style (null: as last time). */
    public static void openPathTool(Screen parent, Shape line, String style) {
        tool = PATH;
        box = BOX_TOOL;
        boxOpen = true;
        if (line != null) {
            dev.poxshapes.route.Routes.open(line);
            lookAt = line;
        } else {
            dev.poxshapes.route.Routes.begin();
            if (style != null) dev.poxshapes.route.Routes.current().setStyle(style);
        }
        MinecraftClient.getInstance().setScreen(new LiveEditorScreen(parent));
    }

    /** The camera starts above this shape (when it is in sight). */
    private static Shape lookAt;
    private final PathTool path = new PathTool(this);
    private final AreaTool area = new AreaTool(this);
    private final TerrainTool terrain = new TerrainTool(this);

    @Override public boolean shouldPause() { return false; }

    // ================================================================== camera
    @Override
    protected void init() {
        MinecraftClient mc = client;
        if (cam == null && mc.player != null && mc.world != null) {
            cam = FlyCam.open(mc, Settings.liveHideHud);
            yaw = cam.yaw; pitch = cam.pitch;
            cx = cam.x; cy = cam.y; cz = cam.z;
            if (lookAt != null) flyTo(mc, lookAt);
            lookAt = null;
            place();
            LiveRender.active = true;
        }
        Placing.teller = this::say;
        lastFrame = System.nanoTime();
        if (!Settings.liveSeen && Settings.liveCreative && tool != PATH && tool != AREA) { box = BOX_INTRO; boxOpen = true; stickyCursor = true; }
        else if (box == BOX_INTRO) box = BOX_TOOL;
        buildPanel();
    }

    private void flyTo(MinecraftClient mc, Shape s) {
        var rt = s.rt;
        if (rt.total <= 0) return;
        double mx = (rt.minX + rt.maxX) / 2.0, mz = (rt.minZ + rt.maxZ) / 2.0, far = mc.options.getClampedViewDistance() * 16;
        if (Math.hypot(mx - cx, mz - cz) > far - 16) { say("Too far away to see it from here", CONFLICT); return; }
        double d = Math.min(Math.max(rt.maxX - rt.minX, rt.maxZ - rt.minZ) * 0.6 + 14, 90);
        double a = Math.toRadians(yaw);
        cx = mx + Math.sin(a) * d; cz = mz - Math.cos(a) * d; cy = rt.maxY + d * 0.75;
        pitch = 40;
    }

    // creative controls
    private boolean lookMode;          // cursor hidden, the mouse turns the view, aim with the crosshair
    private boolean stickyCursor;      // Alt was tapped: keep the cursor until Alt is tapped again
    private boolean altWas;
    private long altDownAt;
    private boolean altUsed;
    private double lastRawX = Double.NaN, lastRawY;
    // painting: hold a button and turn / drag; blocks go into one plane (the layer of the first block)
    private int paintButton = -1, paintTool, paintAxis, paintCoord;
    private final Set<Long> painted = new HashSet<>();
    private List<Runnable> paintUndo;
    /** First corner of a box fill (Shift+click), or null. */
    private int[] corner;
    private int cornerTool;

    private void place() { if (cam != null) cam.put(cx, cy, cz, yaw, pitch); }

    private boolean openingPicker;

    private void restoreCamera() {
        endPaint();
        setLook(false);
        if (cam == null) return;
        MinecraftClient mc = client != null ? client : MinecraftClient.getInstance();
        cam.close(mc);
        cam = null;
        LiveRender.active = false;
        LiveRender.hover = null; LiveRender.target = null; LiveRender.selBox = null;
        LiveRender.preview = List.of(); LiveRender.previewVersion++;
        LiveRender.gizmo = null;
        LiveRender.joint = null;
        LiveRender.axes = false;
        ShapeManager.markFace = -1; ShapeManager.markThrough = false;
        path.close();
        terrain.end();
        Placing.teller = null;
    }

    @Override
    public void close() {
        restoreCamera();
        ShapeManager.save();
        client.setScreen(parent);
    }

    @Override
    public void removed() {
        // opening the block picker keeps the camera; anything else ends the live editor
        endPaint();
        terrain.end();
        setLook(false);
        if (!openingPicker) restoreCamera();
        openingPicker = false;
    }

    private void fly(float dt) {
        if (cam == null || panel.typing()) return;
        long win = client.getWindow().getHandle();
        double f = 0, s = 0, u = 0;
        if (InputUtil.isKeyPressed(win, 87)) f += 1;      // W
        if (InputUtil.isKeyPressed(win, 83)) f -= 1;      // S
        if (InputUtil.isKeyPressed(win, 65)) s -= 1;      // A
        if (InputUtil.isKeyPressed(win, 68)) s += 1;      // D
        if (InputUtil.isKeyPressed(win, 32)) u += 1;      // Space
        if (InputUtil.isKeyPressed(win, 340) || InputUtil.isKeyPressed(win, 344)) u -= 1;   // Shift
        double mul = InputUtil.isKeyPressed(win, 341) ? Settings.liveFast : 1;                                // Ctrl = fast
        if (f != 0 || s != 0 || u != 0) {
            double ry = Math.toRadians(yaw);
            double fx = -Math.sin(ry), fz = Math.cos(ry);      // forward on the ground
            double rx = -Math.cos(ry), rz = -Math.sin(ry);     // right
            double len = Math.sqrt(f * f + s * s);
            if (len > 0) { f /= len; s /= len; }
            double v = Settings.liveSpeed * mul * dt;
            cx += (fx * f + rx * s) * v;
            cz += (fz * f + rz * s) * v;
            cy += u * v;
        }
        place();
    }

    // ================================================================== picking
    /** What is under the mouse: a real block or a guide cube (whichever is nearer). */
    record Hit(int x, int y, int z, int nx, int ny, int nz, Shape shape, boolean real) {
        int ax() { return x + nx; }
        int ay() { return y + ny; }
        int az() { return z + nz; }
        /** Nothing is there: a place in the air. */
        boolean air() { return nx == 0 && ny == 0 && nz == 0 && !real && shape == null; }
    }

    // ------------------------------------------------------------------ move gizmo (arrows at the shape centre)
    private int dragAxis = -1;
    private int[] dragStartOrigin;
    private double[] dragStartPlane;
    private Shape dragShape;

    /** Centre of the selected shape (middle of its blocks), or null. */
    private double[] gizmoCentre(Shape s) {
        if (s == null || s.rt.total <= 0 || !ShapeManager.inThisDim(s)) return null;
        return new double[]{(s.rt.minX + s.rt.maxX + 1) / 2.0, (s.rt.minY + s.rt.maxY + 1) / 2.0, (s.rt.minZ + s.rt.maxZ + 1) / 2.0};
    }

    /** Arrow length: about the same size on screen at any distance. */
    double gizmoLength(double[] c) {
        double[] o = eye();
        double d = Math.sqrt(sq(c[0] - o[0]) + sq(c[1] - o[1]) + sq(c[2] - o[2]));
        return Math.max(1.5, d * 0.16);
    }

    /** World point to screen pixels, or null when behind the camera. */
    double[] toScreen(double x, double y, double z) {
        double[] o = eye();
        double ry = Math.toRadians(o[3]), rp = Math.toRadians(o[4]);
        double fx = -Math.sin(ry) * Math.cos(rp), fy = -Math.sin(rp), fz = Math.cos(ry) * Math.cos(rp);
        double rx = -Math.cos(ry), rz = -Math.sin(ry);      // from the yaw: also right when looking straight down
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double dx = x - o[0], dy = y - o[1], dz = z - o[2];
        double cz = dx * fx + dy * fy + dz * fz;
        if (cz < 0.05) return null;
        double cx = dx * rx + dz * rz, cy = dx * ux + dy * uy + dz * uz;
        double t = Math.tan(Math.toRadians(o[5]) / 2), aspect = (double) width / height;
        return new double[]{(cx / (cz * t * aspect) + 1) / 2 * width, (1 - cy / (cz * t)) / 2 * height};
    }

    /** Which gizmo part is under the mouse: 0 X, 1 Y, 2 Z, 3 centre, -1 none. */
    int gizmoAt(double mx, double my, double[] c) {
        if (c == null) return -1;
        double[] p0 = toScreen(c[0], c[1], c[2]);
        if (p0 == null) return -1;
        if (Math.hypot(mx - p0[0], my - p0[1]) < 9) return 3;
        double L = gizmoLength(c), best = 8;
        int hit = -1;
        for (int a = 0; a < 3; a++) {
            double[] e = c.clone();
            e[a] += L * 1.1;
            double[] p1 = toScreen(e[0], e[1], e[2]);
            if (p1 == null) continue;
            double d = segDist(mx, my, p0[0], p0[1], p1[0], p1[1]);
            if (d < best) { best = d; hit = a; }
        }
        return hit;
    }

    static double segDist(double px, double py, double ax, double ay, double bx, double by) {
        double vx = bx - ax, vy = by - ay, l2 = vx * vx + vy * vy;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * vx + (py - ay) * vy) / l2));
        return Math.hypot(px - (ax + vx * t), py - (ay + vy * t));
    }

    /** Point where the mouse ray meets the horizontal plane at height y. */
    double[] onGround(double mx, double my, double y) {
        double[] r = mouseRay(mx, my);
        if (Math.abs(r[4]) < 1e-6) return null;
        double t = (y - r[1]) / r[4];
        if (t < 0) return null;
        return new double[]{r[0] + r[3] * t, r[2] + r[5] * t};
    }

    private void dragGizmo(double mx, double my) {
        Shape s = dragShape;
        if (s == null || dragStartOrigin == null) return;
        int nx = dragStartOrigin[0], ny = dragStartOrigin[1], nz = dragStartOrigin[2];
        if (dragAxis == 3) {
            double[] g = onGround(mx, my, dragStartPlane[2]);
            if (g == null) return;
            nx += (int) Math.round(g[0] - dragStartPlane[0]);
            nz += (int) Math.round(g[1] - dragStartPlane[1]);
        } else {
            double[] c = dragStartPlane;   // centre at the start of the drag (x, y, z) + mouse start (3, 4)
            double[] p0 = toScreen(c[0], c[1], c[2]);
            double[] e = {c[0], c[1], c[2]};
            e[dragAxis] += 1;
            double[] p1 = toScreen(e[0], e[1], e[2]);
            if (p0 == null || p1 == null) return;
            double ax = p1[0] - p0[0], ay = p1[1] - p0[1], l2 = ax * ax + ay * ay;
            if (l2 < 1e-6) return;
            double blocks = ((mx - c[3]) * ax + (my - c[4]) * ay) / l2;
            int d = (int) Math.round(blocks);
            if (dragAxis == 0) nx += d; else if (dragAxis == 1) ny += d; else nz += d;
        }
        LiveRender.joint = null;
        if (Settings.liveSnap && s.type.id.equals("blueprint")) {
            // close to the end of another part: it joins there (an arrow only moves along its own axis)
            Snap.Fit f = Snap.pulled(s, nx, ny, nz, dragAxis == 3 ? 3 : 2);
            if (f != null && (dragAxis == 3 || (dragAxis == 0 || f.dx() == nx) && (dragAxis == 1 || f.dy() == ny) && (dragAxis == 2 || f.dz() == nz))) {
                nx = f.dx(); ny = f.dy(); nz = f.dz();
                LiveRender.joint = f.to().frame(f.side());
            }
        }
        if (nx != s.x || ny != s.y || nz != s.z) {
            s.x = nx; s.y = ny; s.z = nz;
            ShapeManager.changed(s, true);
        }
    }

    double[] mouseRay(double mx, double my) {
        double[] o = eye();
        double ry = Math.toRadians(o[3]), rp = Math.toRadians(o[4]);
        double fx = -Math.sin(ry) * Math.cos(rp), fy = -Math.sin(rp), fz = Math.cos(ry) * Math.cos(rp);
        // right = forward x up, up = right x forward
        double rx = -Math.cos(ry), rz = -Math.sin(ry);      // from the yaw: also right when looking straight down
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double fov = Math.toRadians(o[5]);
        double t = Math.tan(fov / 2), aspect = (double) width / height;
        double nx = (mx / width) * 2 - 1, ny = 1 - (my / height) * 2;
        double dx = fx + rx * nx * t * aspect + ux * ny * t, dy = fy + uy * ny * t, dz = fz + rz * nx * t * aspect + uz * ny * t;
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new double[]{o[0], o[1], o[2], dx / l, dy / l, dz / l};
    }

    /** What the tool aims at: a block or guide cube, or a place in the air when that is switched on and nothing is nearer. */
    private Hit pick(double mx, double my) {
        Hit h = pickBlock(mx, my);
        if (!Settings.liveAir || tool != ADD && tool != SHAPE && tool != BLUEPRINT && !(tool == AREA && area.op == AreaTool.Op.PASTE)) return h;
        double[] r = mouseRay(mx, my);
        double d = Settings.liveAirDist;
        if (h != null && Math.sqrt(sq(h.x + 0.5 - r[0]) + sq(h.y + 0.5 - r[1]) + sq(h.z + 0.5 - r[2])) <= d + 1) return h;
        return new Hit((int) Math.floor(r[0] + r[3] * d), (int) Math.floor(r[1] + r[4] * d), (int) Math.floor(r[2] + r[5] * d), 0, 0, 0, null, false);
    }

    private static double sq(double v) { return v * v; }

    private Hit pickBlock(double mx, double my) {
        if (world() == null) return null;
        double[] r = mouseRay(mx, my);
        double reach = space != null ? Math.max(96, Settings.liveReach) : Settings.liveReach;
        Vec3d from = new Vec3d(r[0], r[1], r[2]), to = new Vec3d(r[0] + r[3] * reach, r[1] + r[4] * reach, r[2] + r[5] * reach);
        double realDist = reach;
        Hit real = null;
        try {
            BlockHitResult bh = space != null ? space.host.aim(from, new Vec3d(r[3], r[4], r[5]), reach, false)
                    : client.world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.values()[1], RaycastContext.FluidHandling.values()[0], client.player));
            if (bh != null && bh.getType().ordinal() == 1) {
                BlockPos p = bh.getBlockPos();
                int side = bh.getSide().ordinal();
                int[] n = OFF[side];
                real = new Hit(p.getX(), p.getY(), p.getZ(), n[0], n[1], n[2], null, true);
                realDist = bh.getPos().distanceTo(from);
            }
        } catch (Exception ignored) {}
        // guide cubes along the ray, in front of the real block
        int x = (int) Math.floor(r[0]), y = (int) Math.floor(r[1]), z = (int) Math.floor(r[2]);
        int sx = r[3] > 0 ? 1 : -1, sy = r[4] > 0 ? 1 : -1, sz = r[5] > 0 ? 1 : -1;
        double tdx = r[3] == 0 ? 1e30 : Math.abs(1 / r[3]), tdy = r[4] == 0 ? 1e30 : Math.abs(1 / r[4]), tdz = r[5] == 0 ? 1e30 : Math.abs(1 / r[5]);
        double tx = r[3] == 0 ? 1e30 : (r[3] > 0 ? x + 1 - r[0] : r[0] - x) * tdx;
        double ty = r[4] == 0 ? 1e30 : (r[4] > 0 ? y + 1 - r[1] : r[1] - y) * tdy;
        double tz = r[5] == 0 ? 1e30 : (r[5] > 0 ? z + 1 - r[2] : r[2] - z) * tdz;
        double t = 0;
        int nx = 0, ny = 0, nz = 0;
        for (int i = 0; i < 400 && t < realDist - 1e-4; i++) {
            Shape s = guideAt(x, y, z);
            if (s != null && i > 0) return new Hit(x, y, z, nx, ny, nz, s, false);
            if (tx < ty && tx < tz) { t = tx; x += sx; tx += tdx; nx = -sx; ny = 0; nz = 0; }
            else if (ty < tz) { t = ty; y += sy; ty += tdy; nx = 0; ny = -sy; nz = 0; }
            else { t = tz; z += sz; tz += tdz; nx = 0; ny = 0; nz = -sz; }
        }
        if (real != null) {
            Shape s = memberAt(real.x, real.y, real.z);
            return new Hit(real.x, real.y, real.z, real.nx, real.ny, real.nz, s, true);
        }
        return null;
    }

    /** The ground block under the cursor, through plants, leaves and guide cubes; in the open air a place at height {@code y}. */
    int[] groundAt(double mx, double my, double y) {
        if (world() == null) return null;
        double[] r = mouseRay(mx, my);
        double reach = Math.max(96, Settings.liveReach);
        Vec3d from = new Vec3d(r[0], r[1], r[2]), to = new Vec3d(r[0] + r[3] * reach, r[1] + r[4] * reach, r[2] + r[5] * reach);
        try {
            BlockHitResult bh = space != null ? space.host.aim(from, new Vec3d(r[3], r[4], r[5]), reach, true)
                    : client.world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.values()[0], RaycastContext.FluidHandling.values()[2], client.player));
            if (bh != null && bh.getType().ordinal() == 1) {
                BlockPos p = bh.getBlockPos();
                return dev.poxshapes.route.Routes.onGround(new int[]{p.getX(), p.getY(), p.getZ()});
            }
        } catch (Exception ignored) {}
        if (Double.isNaN(y)) return null;
        double[] g = onGround(mx, my, y + 1);
        if (g == null || Math.hypot(g[0] - r[0], g[1] - r[2]) > reach) return null;
        return new int[]{(int) Math.floor(g[0]), (int) Math.round(y), (int) Math.floor(g[1])};
    }

    static String idOf(BlockState st) { return net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString(); }

    /** All blocks to choose from; the editor stays as it is behind it. */
    void pickBlock(java.util.function.Consumer<BlockState> then) {
        if (space != null) {
            Space sp = space;
            client.setScreen(new BlockPickerScreen(client.currentScreen, st -> sp.run(() -> { then.accept(st); buildPanel(); })));
            return;
        }
        openingPicker = true;
        client.setScreen(new BlockPickerScreen(this, then));
    }

    private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    /** A shown shape with a missing guide block at this spot (what you see as a cube). */
    private Shape guideAt(int x, int y, int z) {
        int[] layers = ShapeManager.layerRange();
        if (layers != null && (y < layers[0] - 1 || y > layers[1] + 1)) return null;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            Section sec = s.rt.at(x, y, z);
            if (sec == null) continue;
            int i = Section.index(x & 15, y & 15, z & 15);
            if (sec.has(i) && !(Settings.hidePlaced && sec.isPlaced(i))) return s;
        }
        return null;
    }

    /** Any shape whose guide includes this spot (also when the block is already placed). */
    private Shape memberAt(int x, int y, int z) {
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            Section sec = s.rt.at(x, y, z);
            if (sec != null && sec.has(Section.index(x & 15, y & 15, z & 15))) return s;
        }
        return null;
    }

    private String stateAt(Hit h) {
        if (h.shape != null && h.shape.rt.palette != null) {
            Section sec = h.shape.rt.at(h.x, h.y, h.z);
            if (sec != null) {
                int pv = sec.palAt(Section.index(h.x & 15, h.y & 15, h.z & 15)) - 1;
                if (pv >= 0 && h.shape.rt.paletteStates != null && pv < h.shape.rt.paletteStates.length
                        && h.shape.rt.paletteStates[pv] instanceof BlockState st && !h.real) return BlockStates.toText(st);
            }
        }
        if (h.real && world() != null) {
            BlockState st = world().getBlockState(new BlockPos(h.x, h.y, h.z));
            if (!st.isAir()) return BlockStates.toText(st);
        }
        return null;
    }

    // ================================================================== plan or real blocks
    /** World: every tool changes the real blocks (Creative). Off whenever the game starts. */
    private static boolean world;

    /** Do the tools change real blocks right now? */
    boolean real() { return space != null || world && WorldWriter.allowed(); }

    private void setWorld(boolean on) {
        if (on) {
            String no = WorldWriter.why();
            if (no != null) { say(no, CONFLICT); Sounds.danger(); return; }
        }
        endPaint();
        terrain.end();
        world = on;
        area.cancel();
        previewKey = "";
        Sounds.toggle(on);
        say(on ? "World: the tools change real blocks now  (Ctrl+Z undoes it)" : "Plan: the tools only change guide blocks", on ? CONFLICT : GOOD);
        buildPanel();
    }

    /** The block a spot has: in World mode the real one, in Plan mode what the plan makes of it. */
    BlockState blockAt(int x, int y, int z) {
        if (!real()) {
            BlockState g = guideState(x, y, z);
            if (g != null) return g;
        }
        return world() == null ? Changes.AIR : world().getBlockState(POS.set(x, y, z));
    }

    private static final BlockPos.Mutable POS = new BlockPos.Mutable();
    private static final Map<String, BlockState> PARSED = new HashMap<>();

    static BlockState parsed(String st) { return st == null ? null : PARSED.computeIfAbsent(st, BlockStates::parse); }

    /** What the plan wants at a spot, or null when it says nothing about it. */
    private BlockState guideState(int x, int y, int z) {
        Shape live = LiveEdit.liveShape();
        if (live != null) {
            String t = LiveEdit.stateAt(x, y, z);
            if (t != null) return parsed(t);
        }
        for (Shape s : ShapeManager.shapes) {
            if (s == live || !ShapeManager.shown(s)) continue;
            Section sec = s.rt.at(x, y, z);
            if (sec == null) continue;
            int i = Section.index(x & 15, y & 15, z & 15);
            if (!sec.has(i)) continue;
            if (sec.isRem(i)) return Changes.AIR;
            int pv = sec.palAt(i) - 1;
            if (pv >= 0 && s.rt.paletteStates != null && pv < s.rt.paletteStates.length && s.rt.paletteStates[pv] instanceof BlockState st) return st;
            if (sec.isPlaced(i)) return null;
            BlockState b = parsed(brush());
            return b != null ? b : net.minecraft.block.Blocks.STONE.getDefaultState();     // a shape in one colour
        }
        return null;
    }

    /**
     * Does what a tool worked out, in the world or in the plan, as one step to undo.
     * @param join see {@link WorldWriter.Edit#add}
     */
    boolean apply(String name, Changes c, int join, Runnable alsoUndo, Runnable alsoRedo) {
        if (c.isEmpty()) { say("Nothing to change here", TEXT_DIM); return false; }
        int n = c.size();
        if (real()) {
            WorldWriter.Edit e = WorldWriter.begin(name);
            e.alsoUndo = alsoUndo;
            e.alsoRedo = alsoRedo;
            e.onDone = () -> { if (e.refused() > 0 || e.kept() > 0 || n > 20_000) Placing.report(e); };
            e.add(c, join, 0);
            pushEdit(e);
        } else {
            if (n > 65_536) { say("Too many blocks for the plan (" + Ui.num(n) + ", max 65,536)", CONFLICT); return false; }
            java.util.function.Supplier<Runnable> run = () -> {
                Runnable u = LiveEdit.batch(l -> plan(c, l));
                return () -> { u.run(); if (alsoUndo != null) alsoUndo.run(); };
            };
            push(run.get(), () -> { Runnable u = run.get(); if (alsoRedo != null) alsoRedo.run(); return u; });
        }
        Sounds.layerDone();
        say(name + ": " + Ui.num(n) + (n == 1 ? " block" : " blocks") + "  (Ctrl+Z undoes it)");
        return true;
    }

    /** Changes as guide blocks: what is to be built, and what has to go (kept empty). */
    void plan(Changes c, List<Runnable> u) {
        for (var e : c.blocks.long2ObjectEntrySet()) {
            int x = Changes.x(e.getLongKey()), y = Changes.y(e.getLongKey()), z = Changes.z(e.getLongKey());
            BlockState w = world().getBlockState(POS.set(x, y, z)), st = e.getValue(), g = guideState(x, y, z);
            if (st.isAir()) {
                if (g != null && !g.isAir()) {
                    boolean shape = inShape(x, y, z);
                    u.add(LiveEdit.erase(x, y, z));
                    if (shape) continue;                  // taken out of a shape: kept empty already
                }
                if (!w.isAir() && (g == null || !g.isAir())) u.add(LiveEdit.add(x, y, z, LiveEdit.AIR));
            } else if (g != null && w == st) u.add(LiveEdit.erase(x, y, z));
            else if (w != st) u.add(LiveEdit.add(x, y, z, BlockStates.toText(st)));
        }
    }

    private static boolean inShape(int x, int y, int z) {
        for (Shape s : ShapeManager.shapes) {
            if (LiveEdit.isLive(s) || s.locked || !ShapeManager.inThisDim(s)) continue;
            Section sec = s.rt.at(x, y, z);
            if (sec != null && sec.has(Section.index(x & 15, y & 15, z & 15))) return true;
        }
        return false;
    }

    void pushEdit(WorldWriter.Edit e) {
        if (space != null) return;      // the window keeps the step itself
        push(e::undo, () -> { e.redo(); return e::undo; }); }

    /** What Fill, Replace, Paint and rocks are made of: "" = the hotbar slot, else the name of a mix. */
    private static String mix = "";

    void fillRow(Panel p) {
        String[] pals = Palettes.names(), o = new String[pals.length + 1];
        o[0] = "Hotbar";
        System.arraycopy(pals, 0, o, 1, pals.length);
        p.add(new Dropdown("With", () -> o, () -> {
            for (int i = 0; i < pals.length; i++) if (pals[i].equalsIgnoreCase(mix)) return i + 1;
            return 0;
        }, i -> mix = i <= 0 ? "" : pals[i - 1]).tip("The block in the hotbar, or one of your block mixes"), 16);
    }

    /** The chosen filling, or null (and a message) when the slot is empty. {@code box}: for mixes that run from one side to the other */
    Builds.Fill filling(int[] box) {
        Palettes.Pal p = mix.isEmpty() ? null : Palettes.get(mix);
        Builds.Fill f = p != null ? Builds.fill(p, box, 7) : Builds.fill(parsed(brush()));
        if (f == null) say("Empty slot - pick a block first (middle click or E)", CONFLICT);
        return f;
    }

    /** {axis (0 X, 1 Y, 2 Z), +1 or -1}: the way the camera looks. */
    int[] lookAxis() {
        if (Math.abs(pitch) > 55) return new int[]{1, pitch > 0 ? -1 : 1};
        int[] f = forward();
        return f[0] != 0 ? new int[]{0, f[0]} : new int[]{2, f[1]};
    }

    /** {x, z}: the direction on the ground the camera looks. */
    int[] forward() {
        double ry = Math.toRadians(yaw), fx = -Math.sin(ry), fz = Math.cos(ry);
        return Math.abs(fx) > Math.abs(fz) ? new int[]{fx > 0 ? 1 : -1, 0} : new int[]{0, fz > 0 ? 1 : -1};
    }

    // ================================================================== panel
    // The editor shows a slim rail of icons (tools, undo, view, help) and ONE box: what the active tool needs.
    private static final int BOX_TOOL = 0, BOX_VIEW = 1, BOX_HELP = 2, BOX_INTRO = 3;
    private static final int R_UNDO = 9, R_REDO = 10, R_VIEW = 11, R_HELP = 12, R_MORE = 13;
    /** The tools most people need; the others are behind "More" (their keys always work). */
    private static final int[] FIRST_TOOLS = {ADD, SHAPE, BLUEPRINT, MOVE};
    private static final Icon[] RAIL_ICONS = {Icon.PLUS, Icon.ERASER, Icon.PICKER, Icon.CUBE, Icon.FOLDER, Icon.MOVE, Icon.SELECT, Icon.ROUTE, Icon.HILL,
            Icon.UNDO, Icon.REDO, Icon.SLIDERS, Icon.HELP, Icon.LIST};
    private static final String[] SHORT = {
            "Right click places the block of the hotbar slot.",
            "Takes guide blocks out. The spot must stay empty - a block there shows red.",
            "%s a block or guide cube: it goes into the hotbar slot.",
            "%s: puts a whole shape there.",
            "%s: puts a saved blueprint there. Wheel: the next one.",
            "%s a shape, then change or move it.",
            "Click two blocks: the corners. Then hold a wall and move the mouse to push or pull it (wheel: one block).",
            "Left click: points on the ground, pull a point or the line to bend it. Right click the line: split off another one, change a point or a bridge.",
            "Hold the button and move over the ground."};
    /** The button the tools work with: left always removes when the buttons are like in the game. */
    static String useButton() { return Settings.liveCreative ? "Right click" : "Click"; }
    /** Which box is open next to the rail, and whether it is open at all (click the active icon to fold it away). */
    private static int box = BOX_TOOL;
    private static boolean boxOpen = true;

    /** What stands in the bar, from the top. */
    private int[] railIds() {
        List<Integer> l = new ArrayList<>();
        if (Settings.liveAllTools) for (int i = 0; i < TOOLS.length; i++) l.add(i);
        else {
            for (int i : FIRST_TOOLS) l.add(i);
            if (!l.contains(tool)) l.add(tool);          // came with its key or from the menu
        }
        for (int i : new int[]{R_MORE, R_UNDO, R_REDO, R_VIEW, R_HELP}) l.add(i);
        return l.stream().mapToInt(Integer::intValue).toArray();
    }

    private int railSize() {
        int n = Settings.liveAllTools ? TOOLS.length + 5 : FIRST_TOOLS.length + 6;
        for (int b : new int[]{20, 16, 14}) if (n * (b + 2) + 16 <= height - 24) return b;
        return 12;
    }

    private boolean railNames() { return Settings.liveNames && width >= 420; }

    /** Width of a button: with its name when there is room. */
    private int railW() {
        if (!railNames()) return railSize();
        int w = 0;
        for (int i : railIds()) w = Math.max(w, Ui.width(railLabel(i)));
        return railSize() + w + 6;
    }

    private static String railLabel(int i) {
        return i < TOOLS.length ? TOOLS[i] : switch (i) { case R_UNDO -> "Undo"; case R_REDO -> "Redo"; case R_VIEW -> "View"; case R_HELP -> "Help"; default -> Settings.liveAllTools ? "Less" : "More"; };
    }

    /** {x, y, w, h} of a button of the bar (the tools, more, then undo, redo, view, help). */
    private int[] railRect(int id) {
        int b = railSize(), p = 0;
        int[] ids = railIds();
        while (p < ids.length - 1 && ids[p] != id) p++;
        boolean later = id >= R_UNDO && id != R_MORE;
        return new int[]{6, 6 + p * (b + 2) + (later ? 5 : 0) + (later && id >= R_VIEW ? 5 : 0), railW(), b};
    }

    private int railAt(double mx, double my) {
        for (int i : railIds()) {
            int[] q = railRect(i);
            if (mx >= q[0] && mx < q[0] + q[2] && my >= q[1] && my < q[1] + q[3]) return i;
        }
        return -1;
    }

    private boolean overRail(double mx, double my) {
        int[] last = railRect(R_HELP);
        return mx >= 4 && mx < 8 + railW() && my >= 4 && my < last[1] + last[3] + 2;
    }

    private String railName(int i) {
        return i < TOOLS.length ? TOOLS[i] + "  [" + TOOL_KEY_NAMES[i] + "]" : i == R_UNDO ? "Undo  [Ctrl+Z]" : i == R_REDO ? "Redo  [Ctrl+Y]"
                : i == R_VIEW ? "View and flight" : i == R_MORE ? Settings.liveAllTools ? "Fewer tools" : "All tools" : "Keys and help";
    }

    private String railTip(int i) {
        return i < TOOLS.length ? TIPS[i] : i == R_UNDO ? "Undo the last step  [Ctrl+Z, Backspace or mouse back button]"
                : i == R_REDO ? "Do it again  [Ctrl+Y or mouse forward button]"
                : i == R_VIEW ? "Flight speed, how the cubes look, controls, clear all edits"
                : i == R_MORE ? Settings.liveAllTools ? "Only Place, Shape, Blueprint and Edit" : "Remove, Pick, Area, Path and Terrain too" : "All keys of the live editor";
    }

    private void railClick(int i) {
        Sounds.click();
        if (i < TOOLS.length) {
            if (tool == i && box == BOX_TOOL) boxOpen = !boxOpen; else boxOpen = true;
            leaveTool(i);
            tool = i; corner = null; box = BOX_TOOL;
            Settings.liveSeen = true;
        } else if (i == R_MORE) { Settings.liveAllTools = !Settings.liveAllTools; ShapeManager.markDirty(); }
        else if (i == R_UNDO) { undoLast(); return; }
        else if (i == R_REDO) { redoLast(); return; }
        else {
            int want = i == R_VIEW ? BOX_VIEW : BOX_HELP;
            if (box == want) { box = BOX_TOOL; boxOpen = true; } else { box = want; boxOpen = true; }
        }
        panel.scroll = 0;
        buildPanel();
    }

    /** Status chip at the top: what the tools change (plan or world), what is running or done, Done. {x, y, w, h, doneX, doneW, planX, planW, worldX, worldW} */
    private int[] chipRect() {
        String t = chipText();
        int dw = 36, pw = Ui.width("Plan") + 12, ww = Ui.width("World") + 12, w = 14 + pw + ww + 6 + (t.isEmpty() ? 0 : Ui.width(t) + 14) + dw + 2;
        int x = Math.max((width - w) / 2, right() + 4);
        return new int[]{x, 4, w, 18, x + w - dw - 2, dw, x + 14, pw, x + 14 + pw, ww};
    }

    /** Right edge of the rail and the open box: what lies in the middle of the screen starts behind it. */
    private int right() { return boxOpen && panel.h > 0 ? panel.x + panel.w : 8 + railW(); }

    private int hotbarX() { return Math.max(width / 2 - SLOTS * 10, right() + 8); }

    private String chipText() {
        if (WorldWriter.busy()) return WorldWriter.running() + "  " + WorldWriter.progress() + " %";
        if (width < 480) return "";
        if (real()) return "real blocks";
        int[] cnt = LiveEdit.counts();
        return cnt[0] + " added" + (cnt[1] > 0 ? "  \u00b7  " + cnt[1] + " kept empty" : "");
    }

    private void drawRail(DrawContext c, int mx, int my) {
        int b = railSize();
        int[] last = railRect(R_HELP);
        boolean names = railNames();
        Ui.box(c, 4, 4, last[2] + 4, last[1] + last[3] - 2, a(PANEL, 0xF2), a(PANEL_BORDER));
        int hov = lookMode ? -1 : railAt(mx, my);
        for (int i : railIds()) {
            int[] q = railRect(i);
            boolean act = i < TOOLS.length ? tool == i : i == R_VIEW ? box == BOX_VIEW && boxOpen : i == R_HELP && box == BOX_HELP && boxOpen;
            boolean off = (i == R_UNDO && undo.isEmpty()) || (i == R_REDO && redo.isEmpty());
            Ui.box(c, q[0], q[1], q[2], q[3], a(act ? SELECTED : hov == i && !off ? ROW_HOVER : PANEL_LIGHT), a(act ? ACCENT : PANEL_BORDER));
            int col = off ? TEXT_MUTED : act ? WHITE : TEXT;
            Ui.icon(c, RAIL_ICONS[i], q[0] + 3, q[1] + (q[3] - (b - 6)) / 2, b - 6, col, act ? ACCENT_LIGHT : off ? TEXT_MUTED : ACCENT);
            if (names) Ui.text(c, railLabel(i), q[0] + b, q[1] + (q[3] - 8) / 2 + (q[3] > 12 ? 1 : 0), col);
        }
        // name of the hovered icon, right next to it
        if (hov >= 0 && !names) {
            int[] q = railRect(hov);
            String n = railName(hov);
            int w = Ui.width(n) + 10, x = q[0] + q[2] + 6, y = q[1] + (q[3] - 14) / 2;
            c.getMatrices().push();
            c.getMatrices().translate(0f, 0f, 350f);
            Ui.box(c, x, y, w, 14, a(BG), a(ACCENT));
            Ui.text(c, n, x + 5, y + 3, WHITE);
            c.getMatrices().pop();
        }
        // chip
        int[] ch = chipRect();
        boolean rl = real();
        Ui.box(c, ch[0], ch[1], ch[2], ch[3], a(PANEL, 0xF2), a(rl ? CONFLICT : PANEL_BORDER));
        c.fill(ch[0] + 5, ch[1] + 7, ch[0] + 9, ch[1] + 11, a(rl ? CONFLICT : GOOD));
        for (int i = 0; i < 2; i++) {
            int bx = ch[6 + 2 * i], bw = ch[7 + 2 * i];
            boolean on = rl == (i == 1), can = i == 0 || WorldWriter.allowed(), over = !lookMode && mx >= bx && mx < bx + bw && my >= ch[1] + 2 && my < ch[1] + 16;
            Ui.box(c, bx, ch[1] + 2, bw, 14, a(on ? SELECTED : over && can ? ROW_HOVER : PANEL_LIGHT), a(on ? ACCENT : PANEL_BORDER));
            Ui.textCentered(c, i == 0 ? "Plan" : "World", bx + bw / 2, ch[1] + 5, on ? WHITE : can ? TEXT : TEXT_MUTED);
        }
        Ui.text(c, chipText(), ch[8] + ch[9] + 10, ch[1] + 5, WorldWriter.busy() ? ACCENT_LIGHT : TEXT);
        boolean hd = !lookMode && mx >= ch[4] && mx < ch[4] + ch[5] && my >= ch[1] + 2 && my < ch[1] + 16;
        Ui.box(c, ch[4], ch[1] + 2, ch[5], 14, a(hd ? ACCENT_LIGHT : ACCENT), a(ACCENT));
        Ui.textCentered(c, "Done", ch[4] + ch[5] / 2, ch[1] + 5, WHITE);
    }

    private boolean overChip(double mx, double my) {
        int[] ch = chipRect();
        return mx >= ch[0] && mx < ch[0] + ch[2] && my >= ch[1] && my < ch[1] + ch[3];
    }

    private void wrapLabel(String text, int color) {
        for (String l : Ui.wrap(text, panel.iw())) panel.label(() -> l, () -> color);
    }

    /** Opens the active tool's box when it is folded away. */
    void showBox() { box = BOX_TOOL; boxOpen = true; buildPanel(); }

    void buildPanel() {
        double keep = panel.scroll;
        panel.clear();
        int pw = Math.max(150, Math.min(180, width / 4));
        int bx = 4 + railW() + 4 + 4;
        panel.bounds(bx, 4, pw, height - 30);
        if (space != null) panel.bounds(spaceX, spaceY, Math.max(140, Math.min(170, width / 3)), spaceBottom - spaceY);
        if (!boxOpen) { panel.h = 0; panel.contentH = 0; return; }
        if (box == BOX_VIEW) viewSection();
        else if (box == BOX_HELP) helpSection();
        else if (box == BOX_INTRO) introSection();
        else {
            panel.header(TOOLS[tool] + "   " + (spaceKey != null ? spaceKey : TOOL_KEY_NAMES[tool]));
            if (tool != AREA || area.op == null) wrapLabel(tool == AREA && AreaTool.select != AreaTool.BOX ? "Click a block: everything that hangs together gets marked." : space != null && tool == MOVE ? "Pull an arrow to move the piece. Enter sets it." : SHORT[tool].replace("%s", useButton()), TEXT_MUTED);
            switch (tool) {
                case ADD -> brushSection(true);
                case REMOVE -> brushSizeRows();
                case PICK -> slotRow();
                case SHAPE -> shapeSection();
                case BLUEPRINT -> blueprintSection();
                case AREA -> areaSection();
                case TERRAIN -> terrain.section(panel);
                case PATH -> path.section(panel);
                default -> selectSection();
            }
        }
        panel.h = Math.min(space != null ? spaceBottom - spaceY : height - 30, panel.contentH);
        panel.scroll = keep;
    }

    /** Box "View and flight": everything that is not a tool. */
    private void viewSection() {
        panel.header("View and flight");
        panel.add(new Slider("Speed", () -> Settings.liveSpeed, v -> { Settings.liveSpeed = (float) v; ShapeManager.markDirty(); }, 2, 60, 1, d -> Math.round(d) + " b/s").tip("Ctrl + mouse wheel changes it too"), 16);
        panel.add(new Dropdown("", () -> Settings.CUBE_STYLES, () -> Settings.cubeStyle, i -> { Settings.cubeStyle = i; ShapeManager.markAllMeshesDirty(); ShapeManager.markDirty(); })
                .tip("How guide cubes look: Solid + edges covers what is behind like real blocks; See-through shows everything at once"), 16);
        panel.add(new Slider("Cube size", () -> Settings.cubeSize, v -> { Settings.cubeSize = (float) v; ShapeManager.markAllMeshesDirty(); ShapeManager.markDirty(); }, 0.2, 1, 0.05,
                d -> Math.round(d * 100) + "%").tip("1.0 = full blocks"), 16);
        panel.add(new Toggle("Creative controls", () -> Settings.liveCreative, v -> { Settings.liveCreative = v; stickyCursor = false; ShapeManager.markDirty(); })
                .tip("Mouse turns the view, aim with the crosshair, right click places, left click removes; Alt shows the cursor"), 16);
        panel.add(new Toggle("Names in the bar", () -> Settings.liveNames, v -> { Settings.liveNames = v; ShapeManager.markDirty(); buildPanel(); })
                .tip("The names of the tools next to their icons"), 16);
        panel.header("Tools change");
        Btn pl = new Btn("The plan", () -> setWorld(false)), wo = new Btn("Real blocks", () -> setWorld(true));
        pl.active(() -> !real()).tip("The tools only change guide blocks  [O]");
        wo.active(this::real).tip("Creative: the tools change the real world, with undo  [O]");
        panel.row(16, pl, wo);
        panel.header("Edits");
        panel.label(() -> { int[] c = LiveEdit.counts(); return c[0] + " added \u00b7 " + c[1] + " kept empty"; }, () -> TEXT_DIM);
        DangerBtn clr = new DangerBtn("Clear all", () -> { LiveEdit.clearAll(); undo.clear(); redo.clear(); say("All live edits removed"); });
        clr.tip("Removes every added block and puts back every removed one (this world)");
        panel.add(clr, 16);
    }

    /** The first time: how this works, with the cursor shown so the buttons can be clicked. */
    private void introSection() {
        panel.header("How this works");
        wrapLabel("1. Choose on the left what to place.", TEXT);
        panel.gap(3);
        wrapLabel("2. Tap Alt: now the mouse turns the view. W A S D flies, Space and Shift go up and down.", TEXT);
        panel.gap(3);
        wrapLabel("3. Right click places it, left click takes it away. Ctrl+Z takes back.", TEXT);
        panel.gap(3);
        wrapLabel("4. Tap Alt again to use the buttons. Esc: done.", TEXT);
        panel.gap(3);
        panel.add(new Btn("Got it", () -> { Settings.liveSeen = true; ShapeManager.markDirty(); box = BOX_TOOL; stickyCursor = false; Sounds.click(); buildPanel(); }).accent(), 16);
    }

    /** Box "Keys and help". */
    private void helpSection() {
        panel.header("Keys");
        String[][] keys = Settings.liveCreative ? new String[][]{
                {"Mouse", "look around"}, {"Right click", "use the tool"}, {"Left click", "remove"}, {"Middle click", "pick a block"},
                {"Alt", "cursor (tap = keep)"}}
                : new String[][]{{"Right drag", "look around"}, {"Left click", "use the tool"}, {"Middle click", "pick a block"}};
        String[][] more = {{"W A S D", "fly"}, {"Space / Shift", "up / down"}, {"Ctrl", "fast"}, {"Ctrl + wheel", "speed"},
                {"1-9 / wheel", "hotbar slot"}, {"E", "edit the hotbar"}, {"+ / -", "brush size"}, {"Shift + click", "two corners: box"},
                {"F X Q G B V C P T", "tools"}, {"O", "plan / real blocks"}, {"Area: hold a wall", "push / pull it"},
                {"Path: hold a point", "pull it"}, {"Path: hold the line", "bend it"}, {"Path: wheel", "width"}, {"Path: H", "gate at a point"}, {"Path: B on the line", "split off"}, {"Path: Enter", "new line"}, {"Tab", "next tool"}, {"R", "turn (also the block)"}, {"Ctrl+C / X / V", "area: copy, cut, paste"}, {"Del", "area: take away"}, {"Terrain: wheel", "brush size"}, {"Ctrl+Z / Y", "undo / redo"}, {"Esc", "done"}};
        for (String[][] part : new String[][][]{keys, more}) for (String[] k : part) panel.add(new Info(k[0], () -> k[1], () -> ACCENT_LIGHT), 9);
    }

    /** The selected hotbar slot as a row. */
    private void slotRow() {
        panel.add(new W() {
            @Override public void render(DrawContext c, int mx, int my, boolean hover) {
                String b = space != null ? space.host.block() : brush();
                BlockState st = b == null ? null : BlockStates.parse(b);
                Ui.box(c, x, y, w, h, a(PANEL_LIGHT), a(PANEL_BORDER));
                if (st != null) try { ItemStack s = new ItemStack(st.getBlock()); if (!s.isEmpty()) c.drawItem(s, x + 3, y + 2); } catch (Exception ignored) {}
                String n = b == null ? "Empty slot" : st == null ? b : st.getBlock().getName().getString();
                Ui.text(c, Ui.fit(space != null ? n : (Settings.liveSlot + 1) + "  " + n, w - 26), x + 23, y + 7, b == null ? TEXT_MUTED : WHITE);
            }
        }, 20);
    }

    /** Brush: area mode, size, hold to paint. */
    private void brushSizeRows() {
        panel.add(new Dropdown("", () -> Surface.MODES, () -> Settings.liveBrushMode, i -> { Settings.liveBrushMode = i; previewKey = ""; ShapeManager.markDirty(); })
                .tip("Square: the whole area. Surface: only where the clicked surface goes on (like Building Gadgets)"), 16);
        panel.add(new Slider("Size", () -> Settings.liveBrush, v -> { Settings.liveBrush = (int) Math.round(v); previewKey = ""; ShapeManager.markDirty(); }, 1, Surface.MAX_SIZE, 1,
                d -> d.intValue() + "\u00d7" + d.intValue()).tip("Size of the area one click places or removes (on the clicked face)  [+ / -]"), 16);
        panel.add(new Toggle("Hold to paint", () -> Settings.liveHoldPaint, v -> { Settings.liveHoldPaint = v; ShapeManager.markDirty(); })
                .tip("Off: every click places / removes once. On: hold the button and turn to paint lines and areas"), 16);
    }

    /** Block to place: the slot, hotbar buttons and (for the Place tool) the brush. */
    private void brushSection(boolean brush) {
        slotRow();
        panel.row(16, new Btn("All blocks...", this::openHotbarEditor)
                        .tip("All blocks (mods too): click, drag onto a slot or point + 1-9 to fill the hotbar  [E]"),
                new Btn("Clear slot", () -> setBrush(null)).tip("Empties the selected slot (right click on a slot does the same)"));
        panel.row(16, new Btn("My hotbar", this::copyHotbar).tip("Fills the 9 slots with the blocks of your own hotbar"),
                new Btn("From hand", this::fromHand).tip("The block in your main hand goes into the selected slot"));
        if (!brush) return;
        panel.add(new Dropdown("", () -> Settings.BRUSH_DOES, () -> Settings.brushDoes, i -> { Settings.brushDoes = i; previewKey = ""; ShapeManager.markDirty(); })
                .tip("Where the block goes: in front of the clicked face, the clicked blocks one further (extrude), or instead of the clicked block (stairs and logs keep their direction)"), 16);
        brushSizeRows();
        panel.add(new Toggle("Also in the air", () -> Settings.liveAir, v -> { Settings.liveAir = v; ShapeManager.markDirty(); buildPanel(); })
                .tip("Places blocks, shapes and blueprints in the air when nothing is nearer"), 16);
        if (Settings.liveAir) panel.add(new Slider("Distance", () -> Settings.liveAirDist, v -> { Settings.liveAirDist = (int) Math.round(v); ShapeManager.markDirty(); }, 2, 64, 1,
                d -> d.intValue() + " blocks").tip("How far away from you"), 16);
    }

    private void shapeSection() {
        ShapeType t = shapeType();
        panel.add(new Dropdown("", () -> ShapeCatalog.names, () -> shapeIndex, i -> {
            if (ShapeCatalog.map[i] != null) { shapeIndex = i; shapeVoxKey = null; buildPanel(); }
        }).tip("Which shape to place"), 18);
        panel.label(() -> {
            Voxels v = shapeVoxels();
            return v == null ? "" : v.error != null ? v.error : Ui.num(v.size) + " blocks  " + v.sizeX() + "×" + v.sizeY() + "×" + v.sizeZ();
        }, () -> TEXT_DIM);
        panel.row(16, new Btn("Turn", () -> { shapeTurn = (shapeTurn + 1) & 3; shapeVoxKey = null; }).tip("Turn before placing (R)"),
                new Btn("Reset", () -> { ShapeCatalog.reset(t); shapeVoxKey = null; buildPanel(); }).tip("Default values"));
        ShapeCatalog.paramWidgets(panel, t, () -> shapeVoxKey = null);
        if (t.params.stream().anyMatch(ParamSpec::rare))
            panel.add(new Btn(() -> ShapeCatalog.more ? "Less" : "More...", () -> { ShapeCatalog.more = !ShapeCatalog.more; buildPanel(); }).tip("Rounding, wall style, several shells"), 16);
        panel.header("Block");
        if (space != null) { slotRow(); if (t.palette == null || t.palette.apply(ShapeCatalog.params(t)) == null) fillRow(panel); placeRows(panel); }
        else brushSection(false);
    }

    // ------------------------------------------------------------------ area: mark it, move its walls, save it
    private static String areaName = "";
    /** The wall that is held (-1 none), the button that holds it, where it was grabbed, the corners before. */
    private int areaDrag = -1, areaButton = -1;
    private double[] areaGrabPoint;
    private int[] areaWasA, areaWasB;
    private long areaTick;

    private void areaSection() {
        if (!area.top(panel)) return;
        panel.label(() -> { String m = ShapeManager.measure(); return m != null ? m : ShapeManager.markA == null ? "No corner yet" : "Corner A set - click the other one"; },
                () -> ShapeManager.measure() != null ? TEXT : TEXT_MUTED);
        panel.label(() -> ShapeManager.capturing() ? "Saving...  " + ShapeManager.captureProgress() + " %"
                : ShapeManager.markA != null && ShapeManager.markB != null ? (AreaTool.count() >= 0 ? Ui.num(AreaTool.count()) + " blocks marked" : Ui.num(AreaBox.volume(ShapeManager.markA, ShapeManager.markB)) + " blocks")
                + (ShapeManager.markFace >= 0 ? "  \u00b7  " + AreaBox.WALLS[ShapeManager.markFace] : "") : "", () -> ShapeManager.capturing() ? ACCENT_LIGHT : TEXT_DIM);
        area.actions(panel);
        panel.header("Keep it");
        panel.add(new TextInput(() -> areaName, v -> areaName = v, 32).labeled("Name", "e.g. Windmill").tip("Name of the blueprint or zone"), 18);
        panel.row(16, new Btn("Save blueprint", () -> ShapeManager.startCapture(areaName, Settings.capturePlants)).accent()
                .enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null && !ShapeManager.capturing())
                .tip("Saves all blocks inside the area as a blueprint with this name"));
        panel.add(new Toggle("Plants & water", () -> Settings.capturePlants, v -> { Settings.capturePlants = v; ShapeManager.markDirty(); })
                .tip("The blueprint also keeps flowers, grass, carpets, snow and fluids"), 16);
        if (space == null) {      // zones, measures and the buttons of other mods belong to the real world
            panel.row(16, new Btn("Zone", () -> {
                Plan.addZone(areaName.isBlank() ? "Zone " + (Plan.zones.size() + 1) : areaName.trim(), "", ShapeManager.markA, ShapeManager.markB);
                say("Zone made");
            }).enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null).tip("Makes a zone of the area (shown in the world and in the plan)"),
                    new Btn("Measure", () -> { Plan.keepMeasure(ShapeManager.markA, ShapeManager.markB); say("Measure kept"); })
                            .enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null).tip("Keeps the distance between the corners as a measure"));
            for (dev.poxshapes.api.PoxShapesApi.AreaButton ab : dev.poxshapes.api.PoxShapesApi.areaActions())      // buttons of other mods
                panel.row(16, new Btn(ab.label(), () -> {
                    int[] box = dev.poxshapes.api.PoxShapesApi.markedArea();
                    String name = areaName.trim();
                    close();
                    if (box != null) ab.action().run(name, box);
                }).enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null).tip(ab.tip()));
        }
        panel.row(16, new Btn("New area", () -> {
            int[] a = ShapeManager.markA, b = ShapeManager.markB;
            if (a == null && b == null) return;
            push(() -> { ShapeManager.markA = a; ShapeManager.markB = b; });
            ShapeManager.clearMarks();
            buildPanel();
        }).enabled(() -> ShapeManager.markA != null || ShapeManager.markB != null).tip("Takes the corners away: click two new ones"));
    }

    /** A click on a block: first corner, second corner, after that the area grows to take the block in. */
    private void areaCorner(Hit h) {
        int[] p = {h.x, h.y, h.z}, a = ShapeManager.markA, b = ShapeManager.markB;
        if (a == null) ShapeManager.markA = p;
        else if (b == null) ShapeManager.markB = p;
        else {
            int[][] box = AreaBox.sorted(a, b);
            for (int k = 0; k < 3; k++) { box[0][k] = Math.min(box[0][k], p[k]); box[1][k] = Math.max(box[1][k], p[k]); }
            ShapeManager.markA = box[0]; ShapeManager.markB = box[1];
        }
        push(() -> { ShapeManager.markA = a; ShapeManager.markB = b; });
        Sounds.click();
        String m = ShapeManager.measure();
        say(m != null ? m : "Corner A set - click the other corner");
        buildPanel();
    }

    /** Takes hold of the wall under the cursor. @return false if there is none (the click sets a corner then) */
    private boolean areaGrab(int button, double mx, double my) {
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        double[] w = AreaBox.wallAt(a, b, mouseRay(mx, my), 512);
        if (w == null) return false;
        areaWasA = a; areaWasB = b;
        int[][] box = AreaBox.sorted(a, b);
        ShapeManager.markA = box[0]; ShapeManager.markB = box[1];
        areaDrag = (int) w[0]; areaButton = button;
        areaGrabPoint = new double[]{w[1], w[2], w[3]};
        pressButton = -1;
        Sounds.click();
        return true;
    }

    private void areaPull(double mx, double my) {
        if (areaDrag < 0 || areaGrabPoint == null || ShapeManager.markA == null || ShapeManager.markB == null) return;
        double to = AreaBox.pull(areaGrabPoint, areaDrag / 2, mouseRay(mx, my));
        if (Double.isNaN(to)) return;
        if (AreaBox.setWall(ShapeManager.markA, ShapeManager.markB, areaDrag, to) && System.currentTimeMillis() - areaTick > 60) {
            areaTick = System.currentTimeMillis();
            Sounds.hover();
        }
    }

    private void areaRelease() {
        int[] a = areaWasA, b = areaWasB;
        areaDrag = -1; areaButton = -1; areaGrabPoint = null;
        if (a != null && b != null && ShapeManager.markA != null && AreaBox.volume(a, b) != AreaBox.volume(ShapeManager.markA, ShapeManager.markB)) {
            push(() -> { ShapeManager.markA = a; ShapeManager.markB = b; });
            say(ShapeManager.measure());
        }
        buildPanel();
    }

    /** Mouse wheel on a wall: one block out or in. */
    private void areaNudge(int wall, int out) {
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        if (a == null || b == null) return;
        int[][] box = AreaBox.sorted(a, b);
        int k = wall / 2;
        boolean high = (wall & 1) == 1;
        if (!AreaBox.setWall(box[0], box[1], wall, high ? box[1][k] + 1 + out : box[0][k] - out)) return;
        ShapeManager.markA = box[0]; ShapeManager.markB = box[1];
        push(() -> { ShapeManager.markA = a; ShapeManager.markB = b; });
        Sounds.hover();
        say(ShapeManager.measure(), TEXT_DIM);
    }

    private void blueprintSection() {
        String[] names = PoxScreen.bpNames();
        if (names.length == 0) { panel.label(() -> "No blueprints saved yet", () -> TEXT_MUTED); return; }
        panel.add(new TextInput(() -> bpFilter, v -> bpFilter = v, 32).search(Icon.SEARCH, "Filter the list"), 16).tip("Only blueprints with these words are in the list, e.g. japan");
        panel.add(new Dropdown("", LiveEditorScreen::shownNames, () -> Math.max(0, Arrays.asList(shownNames()).indexOf(names[Math.min(bpIndex, names.length - 1)])), i -> {
            String[] l = shownNames();
            if (i >= 0 && i < l.length) { bpIndex = Math.max(0, Arrays.asList(PoxScreen.bpNames()).indexOf(l[i])); previewKey = ""; }
        }).tip("Which blueprint to place. The mouse wheel goes on to the next one of the same theme"), 18);
        panel.label(() -> { Blueprint b = blueprint(); return b == null ? "" : Ui.num(b.size()) + " blocks  " + b.sizeX + "×" + b.sizeY + "×" + b.sizeZ; }, () -> TEXT_DIM);
        Btn sl = new Btn("45\u00b0", () -> { bpSlant = !bpSlant; previewKey = ""; });
        sl.active(() -> bpSlant).tip("Stands diagonally: walls, roofs and stairs are worked out again on the slanted grid  (Shift+R)");
        panel.row(16, new Btn("Turn", this::turnBlueprint).tip("Turn before placing (R)"), sl,
                new Btn("Files", PoxScreen::openBlueprintFolder).icon(Icon.FOLDER).tip("Opens the folder with the blueprint files"));
        if (!real() || space != null) panel.add(new Toggle("Snap together", () -> Settings.liveSnap, v -> { Settings.liveSnap = v; previewKey = ""; ShapeManager.markDirty(); })
                .tip("Aim at the end of a corridor, wall or road that stands as a guide: the next part joins there, turned so that it fits. R: the next way it fits"), 16);
        placeRows(panel);
    }

    private static String bpFilter = "";

    private static String[] shownNames() {
        String[] n = PoxScreen.bpNames(), w = bpFilter.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String[] l = Arrays.stream(n).filter(x -> Arrays.stream(w).allMatch(x.toLowerCase(Locale.ROOT)::contains)).toArray(String[]::new);
        return l.length == 0 ? n : l;
    }

    /** The next blueprint of the same theme (the first word of its name), or of the filtered list. */
    private void nextBlueprint(int by) {
        String[] all = PoxScreen.bpNames();
        if (all.length == 0) return;
        String now = all[Math.min(bpIndex, all.length - 1)], theme = now.split("[ _]")[0].toLowerCase(Locale.ROOT);
        String[] l = bpFilter.isBlank() ? Arrays.stream(all).filter(x -> x.split("[ _]")[0].toLowerCase(Locale.ROOT).equals(theme)).toArray(String[]::new) : shownNames();
        if (l.length == 0) return;
        String to = l[Math.floorMod(Arrays.asList(l).indexOf(now) + by, l.length)];
        bpIndex = Arrays.asList(all).indexOf(to);
        previewKey = "";
        say(to, ACCENT_LIGHT);
        Sounds.hover();
    }

    /** How whole builds are set as real blocks (World mode). */
    private void placeRows(Panel p) {
        if (!real()) return;
        p.header(space != null ? "When it is set" : "Real blocks");
        p.add(new Dropdown("", () -> Settings.PLACE_MODES, () -> Settings.placeMode, i -> { Settings.placeMode = i; ShapeManager.markDirty(); }).tip("What happens with the blocks that stand there already"), 16);
        if (WorldWriter.way() == WorldWriter.Way.DIRECT) p.add(new Slider("Grows in", () -> Settings.placeGrow, v -> { Settings.placeGrow = (float) v; ShapeManager.markDirty(); }, 0, 60, 1,
                d -> d < 0.5 ? "at once" : Math.round(d) + " s").tip("The build grows from the bottom up over this time"), 16);
    }

    // ------------------------------------------------------------------ edit a placed shape
    /** Puts all editable values of {@code from} into {@code s}. */
    private static void restoreShape(Shape s, Shape from) {
        s.type = from.type; s.name = from.name;
        s.values.clear(); s.values.putAll(from.values);
        s.turn = from.turn; s.mirrorX = from.mirrorX; s.mirrorZ = from.mirrorZ;
        s.text = from.text; s.blueprint = from.blueprint; s.foot = from.foot; s.mods.copyFrom(from.mods);
        s.color = from.color; s.alpha = from.alpha; s.visible = from.visible;
        s.x = from.x; s.y = from.y; s.z = from.z;
        s.rep = from.rep; s.repX = from.repX; s.repY = from.repY; s.repZ = from.repZ;
        s.part = from.part == null ? null : from.part.clone();
        s.block = from.block;
        ShapeManager.changed(s, true);
    }

    private static String fmtC(float v) { return v == Math.floor(v) ? Integer.toString((int) v) : String.format(Locale.ROOT, "%.1f", v); }

    private Shape editMergeShape;
    private long editMergeUntil;

    /** Changes a shape with undo; quick changes in a row (clicking + several times) are one undo step. */
    private void editShape(Shape s, Runnable change, boolean geometry) {
        if (s.locked) { say("Shape is locked", CONFLICT); return; }
        long now = System.currentTimeMillis();
        boolean merge = s == editMergeShape && now < editMergeUntil;
        Shape before = merge ? null : s.copy();
        change.run();
        ShapeManager.changed(s, geometry);
        editMergeShape = s;
        editMergeUntil = now + 1200;
        if (before != null) {
            Shape[] after = new Shape[1];
            push(() -> { after[0] = s.copy(); restoreShape(s, before); },
                    () -> {
                        Shape cur = s.copy();
                        if (after[0] != null) restoreShape(s, after[0]);
                        return () -> { after[0] = s.copy(); restoreShape(s, cur); };
                    });
        } else if (!undo.isEmpty()) {
            redo.clear();
        }
    }

    private void selectSection() {
        Shape s = ShapeManager.selected();
        if (s == null || !ShapeManager.inThisDim(s)) { panel.label(() -> space != null ? "Nothing chosen" : "Click a shape to edit it", () -> TEXT_MUTED); if (tools != null) tools.setRows(panel, null); return; }
        if (s.locked) {
            panel.label(() -> s.name + " is locked", () -> CONFLICT);
            panel.add(new Toggle("Locked", () -> s.locked, v -> { s.locked = v; ShapeManager.markDirty(); buildPanel(); }).tip("Unlock to edit"), 16);
            return;
        }
        if (tools != null) tools.setRows(panel, s);
        else panel.add(new TextInput(() -> s.name, v -> { s.name = v; ShapeManager.markDirty(); }, 40).labeled("Name", "shape name"), 18);
        if (!s.type.id.equals("blueprint")) panel.add(new Dropdown("", () -> ShapeCatalog.names, () -> Math.max(0, ShapeCatalog.indexOf(s.type)), i -> {
            ShapeType t = ShapeCatalog.map[i];
            if (t == null || t == s.type) return;
            editShape(s, () -> {
                ShapeType old = s.type;
                s.type = t;
                if (s.name.startsWith(old.name)) s.name = t.name + s.name.substring(old.name.length());
            }, true);
            buildPanel();
        }).tip("Change the shape type (the values that fit are kept)"), 18);
        panel.label(() -> s.rt.generating ? "..." : Ui.num(s.rt.total) + " blocks  " + s.rt.sizeX + "×" + s.rt.sizeY + "×" + s.rt.sizeZ, () -> TEXT_DIM);
        if (s.type.id.equals("blueprint")) {
            panel.add(new Dropdown("", PoxScreen::bpNames, () -> Math.max(0, java.util.Arrays.asList(PoxScreen.bpNames()).indexOf(Blueprint.base(s.blueprint))), i -> {
                String[] n = PoxScreen.bpNames();
                if (i >= 0 && i < n.length) editShape(s, () -> s.blueprint = n[i], true);
            }).tip("Which blueprint this shape shows"), 18);
        }
        if (s.rt.full != null && !dev.poxshapes.LiveEdit.isLive(s)) panel.add(new Dropdown("Part", () -> dev.poxshapes.Part.NAMES, () -> dev.poxshapes.Part.choice(s), i -> {
            if (i == dev.poxshapes.Part.OWN) { say("Own range: menu > Edit shape > Build a part"); return; }
            int[] was = s.part == null ? null : s.part.clone();
            dev.poxshapes.Part.choose(s, i);
            push(() -> { s.part = was; ShapeManager.changed(s, true); });
            buildPanel();
        }).tip("Shows and counts only this part of it; the rest waits"), 18);
        if (s.type.id.equals("text"))
            panel.add(new TextInput(() -> s.text, v -> editShape(s, () -> s.text = v.isEmpty() ? " " : v, true), 64).labeled("Text", "type text"), 18);

        if (!s.type.params.isEmpty()) {
            panel.header("Properties");
            boolean rare = false;
            for (ParamSpec ps : s.type.params) rare |= ps.rare();
            for (ParamSpec ps : ShapeCatalog.inOrder(s.type)) {
                W w;
                switch (ps.kind) {
                    case BOOL -> w = new Toggle(ps.label, () -> s.get(ps.key) >= 0.5, v -> editShape(s, () -> s.set(ps.key, v ? 1 : 0), true));
                    case ENUM -> w = new Dropdown(ps.label, () -> ps.options, () -> (int) s.get(ps.key), i -> editShape(s, () -> s.set(ps.key, i), true));
                    default -> w = new Num(ps.label, () -> s.get(ps.key), v -> {
                        if (Math.abs(s.get(ps.key) - v) > 1e-9) editShape(s, () -> s.set(ps.key, v), true);
                    }, ps.step, ps.kind == ParamSpec.Kind.INT);
                }
                w.tip(ps.hint);
                panel.add(w, ps.kind == ParamSpec.Kind.BOOL ? 16 : 18);
            }
            if (rare) panel.add(new Btn(() -> ShapeCatalog.more ? "Less" : "More...", () -> { ShapeCatalog.more = !ShapeCatalog.more; buildPanel(); }).tip("Rounding, wall style, several shells"), 16);
            panel.add(new Btn("Reset properties", () -> editShape(s, s::resetParams, true)).tip("Default values of this type"), 16);
        }

        if (space == null && WorldWriter.creative()) {
            panel.add(new Btn("Build it now", () -> {
                WorldWriter.Edit e = Placing.shape(s, parsed(brush()));
                if (e == null) return;
                pushEdit(e);
                say(s.name + "...  (Ctrl+Z undoes it)");
                buildPanel();
            }).accent().enabled(WorldWriter::allowed).tip("Creative: builds this guide with real blocks right away"), 16);
        }
        panel.header("Place & turn");
        panel.label(() -> "Origin " + s.x + " / " + s.y + " / " + s.z, () -> TEXT_DIM);
        panel.label(() -> {
            float[] c = dev.poxshapes.render.ShapeRenderer.centre(s);
            return "Centre " + fmtC(c[0]) + " / " + fmtC(c[1]);
        }, () -> TEXT_MUTED);
        panel.row(16, new Btn("Up", () -> nudge(s, 0, 1, 0)).tip("Page Up"), new Btn("Away", () -> nudgeView(s, 0, 1)).tip("Arrow up"),
                new Btn("Down", () -> nudge(s, 0, -1, 0)).tip("Page Down"));
        panel.row(16, new Btn("Left", () -> nudgeView(s, -1, 0)).tip("Arrow left"), new Btn("Closer", () -> nudgeView(s, 0, -1)).tip("Arrow down"),
                new Btn("Right", () -> nudgeView(s, 1, 0)).tip("Arrow right"));
        Btn mxb = new Btn("Flip X", () -> editShape(s, () -> s.mirrorX = !s.mirrorX, true));
        mxb.active(() -> s.mirrorX).tip("Flip east / west");
        Btn mzb = new Btn("Flip Z", () -> editShape(s, () -> s.mirrorZ = !s.mirrorZ, true));
        mzb.active(() -> s.mirrorZ).tip("Flip north / south");
        panel.row(16, new Btn("Turn", () -> turnShape(s)).tip("R"), mxb, mzb);
        if (s.type.id.equals("blueprint") && s.route.isEmpty()) {
            Btn d = new Btn("45\u00b0 further", () -> slantShape(s));
            d.active(() -> Blueprint.slanted(s.blueprint)).tip("Stands diagonally: walls, roofs and stairs are worked out again on the slanted grid  [Shift+R]");
            panel.add(d, 16);
        }
        panel.add(new Btn("Here (crosshair)", () -> {
            Hit h = pick(width / 2.0, height / 2.0);
            if (h == null) { say("Aim at a block first", CONFLICT); return; }
            editShape(s, () -> { s.x = h.ax(); s.y = h.ay(); s.z = h.az(); }, true);
        }).tip("Moves the shape's origin to the spot the crosshair points at"), 16);

        if (space == null) {
        panel.header("Look");
        panel.add(new Swatches(Theme.CATEGORY, () -> s.color, c -> editShape(s, () -> s.color = c, false)), 14);
        panel.add(new Toggle("Visible", () -> s.visible, v -> editShape(s, () -> s.visible = v, false)), 16);
        panel.add(new Toggle("Locked", () -> s.locked, v -> { s.locked = v; ShapeManager.markDirty(); buildPanel(); }).tip("Protects the shape from changes"), 16);
        }

        Btn dup = new Btn("Duplicate", () -> {
            Shape c = s.copy();
            c.name = s.name + " copy";
            int dx = s.rt.sizeX > 0 ? s.rt.sizeX + 2 : 4;
            double ry = Math.toRadians(yaw);
            double rx = -Math.cos(ry), rz = -Math.sin(ry);   // to the right of the view
            if (Math.abs(rx) > Math.abs(rz)) c.x += (int) Math.signum(rx) * dx; else c.z += (int) Math.signum(rz) * (s.rt.sizeZ > 0 ? s.rt.sizeZ + 2 : 4);
            ShapeManager.addShapes(List.of(c));
            ShapeManager.select(ShapeManager.shapes.indexOf(c));
            push(() -> ShapeManager.delete(c), () -> { ShapeManager.addShapes(List.of(c)); return () -> ShapeManager.delete(c); });
            say("Copy placed to the right", GOOD);
            buildPanel();
        });
        dup.tip("A copy next to it (to the right of your view)");
        DangerBtn del = new DangerBtn("Delete", () -> {
            Shape c = s.copy();
            ShapeManager.delete(s);
            push(() -> { ShapeManager.shapes.add(c); ShapeManager.rebuild(c); ShapeManager.markDirty(); }, () -> { ShapeManager.delete(c); return () -> ShapeManager.putBack(c); });
            buildPanel();
        });
        del.tip("Delete this shape (Ctrl+Z brings it back)");
        panel.row(16, dup, del);
        if (space == null) panel.add(new Btn("All settings...", () -> { restoreCamera(); client.setScreen(new PoxScreen(parent)); }).tip("Opens the PoxShapes menu for this shape"), 16);
    }

    private ShapeType shapeType() {
        ShapeType t = shapeIndex >= 0 && shapeIndex < ShapeCatalog.map.length ? ShapeCatalog.map[shapeIndex] : null;
        return t != null ? t : ShapeType.byId("sphere");
    }

    private Voxels shapeVoxels() {
        ShapeType t = shapeType();
        String k = ShapeCatalog.key(t, shapeTurn, "HELLO");
        if (!k.equals(shapeVoxKey)) {
            shapeVoxKey = k;
            try { shapeVox = ShapeCatalog.generate(t, shapeTurn, "HELLO"); } catch (Exception e) { shapeVox = null; }
        }
        return shapeVox;
    }

    private Blueprint blueprint() {
        String[] n = PoxScreen.bpNames();
        return n.length == 0 ? null : Blueprint.get(Blueprint.slant(n[Math.min(bpIndex, n.length - 1)], bpSlant));
    }

    /** Where the blueprint goes: {x, y, z, turn}. With "Snap together" the end of a part next to the aim takes it. */
    private int[] blueprintSpot(Hit h, Blueprint b) {
        int[] at = {h.ax(), h.ay(), h.az(), bpTurn};
        snapped = null;
        if (b == null || !Settings.liveSnap || real() && space == null) return at;
        snapped = Snap.near(b, bpTurn, h.ax() + 0.5, h.ay() + 0.5, h.az() + 0.5, 5);
        if (snapped == null) return at;
        snapTurn = snapped.turn();
        return new int[]{snapped.dx(), snapped.dy(), snapped.dz(), snapTurn};
    }

    /** The end the blueprint to place joins right now, or null. */
    private Snap.Fit snapped;
    private int snapTurn;

    private void turnBlueprint() { bpTurn = ((snapped != null ? snapTurn : bpTurn) + 1) & 3; previewKey = ""; }

    // ================================================================== actions
    void say(String m) { say(m, GOOD); }
    void say(String m, int c) {
        if (space != null) { space.host.say(m, c); return; }
        message = m; messageColor = c; messageUntil = System.currentTimeMillis() + 2500; }

    private void undoLast() {
        checkWorld();
        Step st = undo.poll();
        if (st == null) { say("Nothing to undo", TEXT_DIM); return; }
        st.undo().run();
        if (st.redo() != null) redo.push(st);
        Sounds.click();
        say("Undone  (" + undo.size() + " more" + (redo.isEmpty() ? "" : " · Ctrl+Y redo") + ")", TEXT_DIM);
    }

    private void redoLast() {
        checkWorld();
        Step st = redo.poll();
        if (st == null) { say("Nothing to redo", TEXT_DIM); return; }
        Runnable u = st.redo().get();
        if (u != null) undo.push(new Step(u, st.redo()));
        Sounds.click();
        say("Redone", TEXT_DIM);
    }

    /**
     * The letter a key types on the player's keyboard layout (German Z / Y are swapped compared to the key codes).
     */
    private static boolean isLetter(int key, int scan, char c) {
        try {
            String n = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, scan);
            if (n != null && n.length() == 1) return Character.toLowerCase(n.charAt(0)) == Character.toLowerCase(c);
        } catch (Throwable ignored) {}
        return key == Character.toUpperCase(c);
    }

    private void fromHand() {
        var p = client.player;
        if (p == null) return;
        ItemStack s = p.getMainHandStack();
        if (s == null || s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) { say("Hold a block in your main hand", CONFLICT); return; }
        setBrush(BlockStates.toText(bi.getBlock().getDefaultState()));
        say("Slot " + (Settings.liveSlot + 1) + ": " + bi.getBlock().getName().getString());
    }

    /** E: all blocks with the hotbar below, like the creative inventory. */
    private void openHotbarEditor() {
        endPaint();
        openingPicker = true;
        client.setScreen(new BlockPickerScreen(this, new BlockPickerScreen.Hotbar() {
            public int size() { return SLOTS; }
            public String get(int i) { return bar()[i]; }
            public void set(int i, String st) { bar()[i] = st == null ? "" : st; saveBar(); }
            public int selected() { return Settings.liveSlot; }
            public void select(int i) { Settings.liveSlot = i; ShapeManager.markDirty(); }
        }));
    }

    private void copyHotbar() {
        var p = client.player;
        if (p == null) return;
        int n = 0;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s != null && !s.isEmpty() && s.getItem() instanceof BlockItem bi) { bar()[i] = BlockStates.toText(bi.getBlock().getDefaultState()); n++; }
            else bar()[i] = "";
        }
        saveBar();
        showSlotName();
        say(n == 0 ? "No blocks in your hotbar" : n + " blocks taken from your hotbar", n == 0 ? CONFLICT : GOOD);
    }

    /** The letter of a key in lower case, blank for all others. */
    private static char letter(int key, int scan) {
        for (char c : new char[]{'c', 'x', 'v', 'r'}) if (isLetter(key, scan, c)) return c;
        return ' ';
    }

    /** Another tool: what the last one was doing ends. */
    private void leaveTool(int to) {
        if (to == tool) return;
        terrain.end();
        if (area.op != null) area.cancel();
    }

    /** R with a block in hand: its next direction (Shift: upside down). */
    private void turnBrush() {
        BlockState st = parsed(brush());
        if (st == null) return;
        BlockState n = Screen.hasShiftDown() ? Builds.flip(st) : Builds.turned(st);
        if (n == st) { say("This block has no direction", TEXT_DIM); return; }
        bar()[Settings.liveSlot] = BlockStates.toText(n);
        saveBar();
        Sounds.click();
        String t = BlockStates.toText(n);
        say("Turned: " + t.substring(t.indexOf('[') + 1, t.length() - 1).replace(",", ", "), TEXT_DIM);
    }

    private void nudge(Shape s, int dx, int dy, int dz) {
        if (s.locked) { say("Shape is locked", CONFLICT); return; }
        int ox = s.x, oy = s.y, oz = s.z;
        s.x += dx; s.y += dy; s.z += dz;
        ShapeManager.changed(s, true);
        pushMove(s, ox, oy, oz);
    }

    /** A shape was moved from there: undo and redo. */
    private void pushMove(Shape s, int ox, int oy, int oz) {
        int nx = s.x, ny = s.y, nz = s.z;
        Runnable back = () -> { s.x = ox; s.y = oy; s.z = oz; ShapeManager.changed(s, true); };
        push(back, () -> { s.x = nx; s.y = ny; s.z = nz; ShapeManager.changed(s, true); return back; });
    }

    private void nudgeView(Shape s, int right, int fwd) {
        double ry = Math.toRadians(yaw);
        double fx = -Math.sin(ry), fz = Math.cos(ry);
        int[] f = Math.abs(fx) > Math.abs(fz) ? new int[]{fx > 0 ? 1 : -1, 0} : new int[]{0, fz > 0 ? 1 : -1};
        int[] r = {-f[1], f[0]};    // right of forward (seen from above)
        nudge(s, f[0] * fwd + r[0] * right, 0, f[1] * fwd + r[1] * right);
    }

    private void turnShape(Shape s) {
        if (s.locked) { say("Shape is locked", CONFLICT); return; }
        s.turn = (s.turn + 1) & 3;
        ShapeManager.changed(s, true);
        Runnable back = () -> { s.turn = (s.turn + 3) & 3; ShapeManager.changed(s, true); };
        push(back, () -> { s.turn = (s.turn + 1) & 3; ShapeManager.changed(s, true); return back; });
    }

    private void slantShape(Shape s) {
        if (s.locked) { say("Shape is locked", CONFLICT); return; }
        if (!s.type.id.equals("blueprint") || !s.route.isEmpty() || LiveEdit.isLive(s)) { say("Only blueprints can stand diagonally", CONFLICT); return; }
        ShapeManager.slant(s);
        push(() -> ShapeManager.slant(s), () -> { ShapeManager.slant(s); return () -> ShapeManager.slant(s); });
        buildPanel();
    }

    private void click(Hit h) {
        if (h == null) return;
        switch (tool) {
            case ADD, REMOVE -> { }   // done by startPaint (press)
            case PICK -> pickFrom(h);
            case AREA -> { if (AreaTool.select == AreaTool.BOX) areaCorner(h); else area.flood(h.x, h.y, h.z, Screen.hasShiftDown()); }
            case PATH, TERRAIN -> { } // done by the tools themselves (press)
            case SHAPE -> {
                ShapeType t = shapeType();
                if (real() && space == null) {
                    Voxels v = shapeVoxels();
                    String[] pal = t.palette == null ? null : t.palette.apply(ShapeCatalog.params(t));
                    if (pal == null && brush() == null) { say("Empty slot - pick a block first (middle click or E)", CONFLICT); return; }
                    if (v != null) apply(t.name, Builds.mode(Builds.of(v, pal, parsed(brush()), h.ax(), h.ay(), h.az(), shapeTurn), Settings.placeMode), 1, null, null);
                    return;
                }
                Shape s = ShapeManager.add(t);
                for (ParamSpec ps : t.params) s.set(ps.key, ShapeCatalog.get(t, ps.key));
                s.x = h.ax(); s.y = h.ay(); s.z = h.az();
                s.turn = shapeTurn;
                ShapeManager.changed(s, true);
                push(() -> ShapeManager.delete(s), () -> { ShapeManager.addShapes(List.of(s)); return () -> ShapeManager.delete(s); });
                Sounds.layerDone();
                say(t.name + " placed");
            }
            case BLUEPRINT -> {
                Blueprint b = blueprint();
                if (b == null) { say("No blueprint", CONFLICT); return; }
                if (real() && space == null) {
                    WorldWriter.Edit e = Placing.blueprint(b, h.ax(), h.ay(), h.az(), bpTurn);
                    if (e != null) { pushEdit(e); Sounds.layerDone(); say(b.name + "...  (Ctrl+Z undoes it)"); }
                    return;
                }
                int[] at = blueprintSpot(h, b);
                String to = snapped == null ? null : snapped.name();
                Shape s = ShapeManager.placeBlueprint(b.name);
                if (s == null) return;
                s.x = at[0]; s.y = at[1]; s.z = at[2];
                s.turn = at[3];
                ShapeManager.changed(s, true);
                push(() -> ShapeManager.delete(s), () -> { ShapeManager.addShapes(List.of(s)); return () -> ShapeManager.delete(s); });
                Sounds.layerDone();
                say(Blueprint.base(b.name) + (to != null ? " joined to " + to : " placed"));
            }
            default -> {
                if (h.shape != null && LiveEdit.isLive(h.shape)) { say("Those are your live blocks - change them with Place / Remove", TEXT_DIM); return; }
                if (h.shape != null) {
                    say("Editing " + h.shape.name, ACCENT_LIGHT);
                    ShapeManager.select(ShapeManager.shapes.indexOf(h.shape));
                    Sounds.click();
                    buildPanel();
                }
            }
        }
    }

    private void pickFrom(Hit h) {
        String st = stateAt(h);
        if (st == null) return;
        setBrush(st);
        BlockState bs = BlockStates.parse(st);
        say("Slot " + (Settings.liveSlot + 1) + ": " + (bs == null ? st : bs.getBlock().getName().getString()));
        Sounds.click();
        if (tool == PICK) { tool = ADD; buildPanel(); }
    }

    /** The tools in the window of another mod. */
    SpaceTools tools;
    /** There: name of the key of this tool, upper left corner of the panel and the lowest line it may reach. */
    String spaceKey;
    int spaceX, spaceY, spaceBottom;

    private static boolean sel_locked(Shape s) { return s == null || s.locked; }

    /** While dragging, the centre follows the new origin right away (the blocks are generated a moment later). */
    private double[] gizmoCentreDuringDrag(Shape s) {
        if (s == null || dragStartOrigin == null) return gizmoCentre(s);
        return new double[]{dragStartPlane[5] + (s.x - dragStartOrigin[0]), dragStartPlane[6] + (s.y - dragStartOrigin[1]), dragStartPlane[7] + (s.z - dragStartOrigin[2])};
    }

    /** Hover / target / preview overlays for the world renderer. */
    private void updateOverlays(int mx, int my, boolean overPanel) {
        hit = overPanel || looking ? null : pick(mx, my);
        ShapeManager.markThrough = tool == AREA;
        double[] wall = tool != AREA || overPanel || looking || area.op != null || AreaTool.select != AreaTool.BOX ? null : AreaBox.wallAt(ShapeManager.markA, ShapeManager.markB, mouseRay(mx, my), 512);
        ShapeManager.markFace = tool != AREA ? -1 : areaDrag >= 0 ? areaDrag : wall == null ? -1 : (int) wall[0];
        LiveRender.hover = hit == null || !Settings.liveOutline ? null : new int[]{hit.x, hit.y, hit.z};
        LiveRender.target = null;
        if (dragAxis < 0) LiveRender.joint = null;
        LiveRender.axes = tool == MOVE;
        if (tool == TERRAIN || tool == AREA) {
            LiveRender.gizmo = null;
            LiveRender.selBox = null;
            if (tool == TERRAIN) { terrain.tick(hit); terrain.preview(hit); area.stale(); LiveRender.hover = null; }
            else { area.hover(mx, my, overPanel); area.preview(hit); terrain.stale(); if (area.op != null) LiveRender.hover = null; }
            previewKey = "";
            if (dev.poxshapes.route.Routes.toolOpen) path.close();
            return;
        }
        area.stale();
        terrain.stale();
        if (tool == PATH) { path.hover(mx, my, overPanel || looking); if (dev.poxshapes.route.Routes.hot >= 0 || dev.poxshapes.route.Routes.hotLine != null) LiveRender.hover = null; }
        else if (dev.poxshapes.route.Routes.toolOpen) path.close();
        Shape sel = ShapeManager.selected();
        double[] gc = tool == MOVE && !sel_locked(sel) ? (dragAxis >= 0 && dragStartPlane != null ? gizmoCentreDuringDrag(sel) : gizmoCentre(sel)) : null;
        LiveRender.gizmo = gc;
        if (gc != null) {
            LiveRender.gizmoLen = gizmoLength(gc);
            LiveRender.gizmoHot = dragAxis >= 0 ? dragAxis : overPanel ? -1 : gizmoAt(mx, my, gc);
        }
        LiveRender.selBox = tool == MOVE && sel != null && sel.rt.total > 0
                ? new int[]{sel.rt.minX, sel.rt.minY, sel.rt.minZ, sel.rt.maxX, sel.rt.maxY, sel.rt.maxZ} : null;
        List<Long> cells = List.of();
        int[] anchor = {0, 0, 0};
        String key = "none";
        int[] tint = null;
        if (hit != null) {
            switch (tool) {
                case ADD, REMOVE -> {
                    boolean add = tool == ADD;
                    LiveRender.target = front(tool) ? new int[]{hit.ax(), hit.ay(), hit.az()} : new int[]{hit.x, hit.y, hit.z};
                    LiveRender.targetColor = add ? GOOD : DANGER;
                    if (Settings.liveBrush > 1 || Settings.liveBrushMode != Surface.SQUARE) {
                        anchor = LiveRender.target.clone();
                        key = "p" + tool + Settings.brushDoes + Settings.liveBrushMode + Settings.liveBrush + "@" + hit.x + "," + hit.y + "," + hit.z + "/" + hit.nx + hit.ny + hit.nz;
                        if (!key.equals(previewKey)) {
                            List<Long> l = new ArrayList<>();
                            for (int[] c : clickCells(tool, hit)) l.add(BlueprintModel.pack(c[0] - anchor[0], c[1] - anchor[1], c[2] - anchor[2]));
                            cells = l;
                        }
                    }
                }
                case SHAPE -> {
                    Voxels v = shapeVoxels();
                    anchor = new int[]{hit.ax(), hit.ay(), hit.az()};
                    key = "s" + shapeVoxKey + "@" + Arrays.toString(anchor);
                    if (v != null && !key.equals(previewKey)) {
                        List<Long> l = new ArrayList<>(v.size);
                        for (int i = 0; i < v.size && i < 80_000; i++) l.add(BlueprintModel.pack(v.x(i), v.y(i), v.z(i)));
                        cells = l;
                    }
                }
                case BLUEPRINT -> {
                    Blueprint b = blueprint();
                    int[] at = blueprintSpot(hit, b);
                    anchor = new int[]{at[0], at[1], at[2]};
                    key = "b" + (b == null ? "" : b.name + Blueprint.version(b.name)) + at[3] + "@" + Arrays.toString(anchor);
                    LiveRender.joint = snapped == null ? null : snapped.to().frame(snapped.side());
                    if (b != null && !key.equals(previewKey)) {
                        Voxels v = new Voxels();
                        for (int i = 0; i < b.size() && i < 80_000; i++) v.add(b.xyz[3 * i], b.xyz[3 * i + 1], b.xyz[3 * i + 2]);
                        v = v.transformed(at[3], false, false);
                        List<Long> l = new ArrayList<>(v.size);
                        tint = new int[v.size];
                        for (int i = 0; i < v.size; i++) {
                            l.add(BlueprintModel.pack(v.x(i), v.y(i), v.z(i)));
                            int col = b.colors[b.pal[i] & 0xFFFF];
                            tint[i] = col == 0 ? 0x9CA3AF : col;
                        }
                        cells = l;
                    }
                }
                default -> { }
            }
        }
        if (!key.equals(previewKey)) {
            previewKey = key;
            if (key.equals("none")) cells = List.of();
            LiveRender.preview = Settings.livePreview ? cells : List.of();
            LiveRender.anchor = anchor;
            LiveRender.previewTint = tint;
            LiveRender.previewFlat = false;
            LiveRender.previewColor = tool == BLUEPRINT ? ACCENT_LIGHT : tool == REMOVE ? DANGER : GOOD;
            LiveRender.previewVersion++;
        }
    }

    // ================================================================== painting, brush, box fill
    /** Brush square around a cell on the plane across {@code axis} (0 X, 1 Y, 2 Z). */
    private List<int[]> brushCells(int x, int y, int z, int axis) {
        int n = Math.max(1, Settings.liveBrush), lo = -(n - 1) / 2, hi = n / 2;
        List<int[]> l = new ArrayList<>();
        for (int a = lo; a <= hi; a++) for (int b = lo; b <= hi; b++) {
            if (axis == 0) l.add(new int[]{x, y + a, z + b});
            else if (axis == 1) l.add(new int[]{x + a, y, z + b});
            else l.add(new int[]{x + a, y + b, z});
        }
        return l;
    }

    private static int axisOf(Hit h) { return h.nx != 0 ? 0 : h.ny != 0 ? 1 : 2; }

    /** One block of a stroke; {@code st} null = take it away. */
    private record Cell(int x, int y, int z, String st) {}

    /** Puts a guide block, or takes one away. */
    private static void planCell(Cell c, List<Runnable> u) { u.add(c.st == null ? LiveEdit.erase(c.x, c.y, c.z) : LiveEdit.add(c.x, c.y, c.z, c.st)); }

    /** The block (text) a place gets from the brush, null when nothing goes there. {@code n}: away from the clicked face. */
    private String brushState(int x, int y, int z, int[] n) {
        String b = brush();
        if (Settings.brushDoes == 0 || n[0] == 0 && n[1] == 0 && n[2] == 0) return b;
        boolean front = Settings.brushDoes == 1;
        BlockState st = front ? blockAt(x - n[0], y - n[1], z - n[2]) : blockAt(x, y, z);
        if (st.isAir() || st.isLiquid()) return null;
        if (front) return BlockStates.toText(st);
        BlockState w = parsed(b);
        return w == null || w.getBlock() == st.getBlock() ? null : BlockStates.toText(Builds.like(w, st));
    }

    /** Adds a block to the stroke, with its mirror images when the mirror helper is on. */
    private void stroke(int tool, int x, int y, int z, List<Cell> out) {
        if (!painted.add(BlueprintModel.pack(x, y, z))) return;
        String st = null;
        if (tool == ADD && (st = brushState(x, y, z, paintNormal)) == null) return;
        out.add(new Cell(x, y, z, st));
        if (tool != ADD || !Settings.mirrorOn) return;
        BlockState bs = parsed(st);
        for (dev.poxshapes.Mirror.Image q : dev.poxshapes.Mirror.images(x, z))
            out.add(new Cell(q.x(), y, q.z(), bs == null ? st : BlockStates.toText(BlockStates.transform(bs, q.turn(), q.flipX(), q.flipZ()))));
    }

    /** Carries out a part of the stroke, in the world or in the plan. */
    private void doCells(List<Cell> l) {
        if (l.isEmpty()) return;
        paintCells.addAll(l);
        if (paintEdit != null) paintEdit.add(changes(l), 2, 0);
        else for (Cell c : l) planCell(c, paintUndo);
    }

    private static Changes changes(List<Cell> l) {
        Changes c = new Changes();
        for (Cell q : l) { BlockState st = q.st == null ? Changes.AIR : parsed(q.st); if (st != null) c.set(q.x, q.y, q.z, st); }
        return c;
    }

    /** Real blocks and guide cubes, for the surface brush. */
    private Surface.World editorWorld() {
        Surface.World r = Surface.real();
        return new Surface.World() {
            public String typeAt(int x, int y, int z) {
                String t = r.typeAt(x, y, z);
                if (t != null) return t;
                Shape g = guideAt(x, y, z);
                if (g == null) return null;
                String st = stateAt(new Hit(x, y, z, 0, 0, 0, g, false));
                if (st == null) return "guide:" + g.name;
                int br = st.indexOf('[');
                return br < 0 ? st : st.substring(0, br);
            }
            public boolean free(int x, int y, int z) { return r.free(x, y, z) && guideAt(x, y, z) == null; }
        };
    }

    /** The cells one click covers (brush size and mode), for the action and the preview. */
    private List<int[]> clickCells(int tool, Hit h) {
        if (h.air()) return brushCells(h.x, h.y, h.z, lookAxis()[0]);
        return Surface.cells(editorWorld(), h.x, h.y, h.z, h.nx, h.ny, h.nz, Settings.liveBrush, Settings.liveBrushMode, front(tool));
    }

    /** Goes in front of the clicked face (else: the clicked block itself). */
    private static boolean front(int tool) { return tool == ADD && Settings.brushDoes != 2; }

    private long paintStart;

    private int[] paintNormal = {0, 0, 0};
    private final List<Cell> paintCells = new ArrayList<>();
    /** The stroke changes real blocks. */
    private WorldWriter.Edit paintEdit;
    private long paintShown;

    /** Press with Place / Remove: one click = one brush; with "hold to paint" holding the button keeps painting. */
    private void startPaint(int button, int tool, Hit h) {
        if (h == null) return;
        if (tool == ADD && brush() == null && Settings.brushDoes != 1) { say("Empty slot - pick a block first (middle click or E)", CONFLICT); return; }
        if (Screen.hasShiftDown()) { boxClick(tool, h); return; }
        corner = null;
        painted.clear();
        paintCells.clear();
        paintUndo = new ArrayList<>();
        paintNormal = new int[]{h.nx, h.ny, h.nz};
        paintTool = tool;
        boolean rl = real();
        paintEdit = rl ? WorldWriter.begin(tool == ADD ? "Place" : "Remove") : null;
        if (!rl) LiveEdit.begin();
        List<int[]> cells = clickCells(tool, h);
        // a big remove brush only takes out guide blocks; real blocks are marked "keep empty" only with a single click
        boolean guidesOnly = !rl && tool == REMOVE && cells.size() > 1;
        List<Cell> l = new ArrayList<>();
        for (int[] c : cells) if (!guidesOnly || guideAt(c[0], c[1], c[2]) != null) stroke(tool, c[0], c[1], c[2], l);
        doCells(l);
        if (tool == ADD) Sounds.click(); else Sounds.danger();
        if (!rl && tool == REMOVE && h.real && h.shape == null && paintCells.size() == 1) say("Marked: this spot must stay empty", CONFLICT);
        if (Settings.liveHoldPaint && (Settings.liveBrushMode == Surface.SQUARE || h.air())) {
            // keep the batch open: holding the button (longer than a click) paints on this plane
            paintButton = button;
            paintAxis = h.air() ? lookAxis()[0] : axisOf(h);
            int[] p = front(tool) ? new int[]{h.ax(), h.ay(), h.az()} : new int[]{h.x, h.y, h.z};
            paintCoord = p[paintAxis];
            paintStart = paintShown = System.currentTimeMillis();
        } else {
            paintButton = -2;    // finish right away
            endPaint();
        }
    }

    /** While a paint button is held: the pointer ray meets the paint plane - paint there. */
    private void paintTick(double mx, double my) {
        if (paintButton < 0 || paintUndo == null) return;
        long now = System.currentTimeMillis();
        if (now - paintStart < 250) return;   // a normal click never paints
        double[] r = mouseRay(mx, my);
        double dir = r[3 + paintAxis];
        if (Math.abs(dir) < 1e-6) return;
        double t = (paintCoord + 0.5 - r[paintAxis]) / dir;
        if (t < 0 || t > Settings.liveReach) return;
        int x = (int) Math.floor(r[0] + r[3] * t), y = (int) Math.floor(r[1] + r[4] * t), z = (int) Math.floor(r[2] + r[5] * t);
        if (paintAxis == 0) x = paintCoord; else if (paintAxis == 1) y = paintCoord; else z = paintCoord;
        List<Cell> l = new ArrayList<>();
        for (int[] c : brushCells(x, y, z, paintAxis)) stroke(paintTool, c[0], c[1], c[2], l);
        doCells(l);
        if (!l.isEmpty()) Sounds.hover();
        if (paintEdit == null && now - paintShown > 400) { paintShown = now; LiveEdit.show(); }
    }

    private void endPaint() {
        if (paintUndo == null) { paintButton = -1; return; }
        List<Runnable> u = paintUndo;
        paintUndo = null;
        paintButton = -1;
        List<Cell> l = new ArrayList<>(paintCells);
        if (paintEdit != null) {
            if (!l.isEmpty()) pushEdit(paintEdit);
            paintEdit = null;
        } else {
            LiveEdit.end();
            if (!u.isEmpty()) push(() -> { LiveEdit.begin(); try { for (int i = u.size() - 1; i >= 0; i--) u.get(i).run(); } finally { LiveEdit.end(); } },
                    () -> LiveEdit.batch(list -> { for (Cell c : l) planCell(c, list); }));
        }
        if (l.isEmpty() && paintTool == ADD) say(Settings.brushDoes == 2 ? "Nothing to change there" : "Nothing to place there", TEXT_DIM);
        else if (l.size() > 1) say(l.size() + (paintTool == ADD ? " blocks placed" : " blocks taken out"), paintTool == ADD ? GOOD : CONFLICT);
        painted.clear();
        paintCells.clear();
    }

    /** Shift+click: first click sets a corner, the second fills (or clears) the box between them. */
    private void boxClick(int tool, Hit h) {
        int[] p = front(tool) ? new int[]{h.ax(), h.ay(), h.az()} : new int[]{h.x, h.y, h.z};
        if (corner == null || cornerTool != tool) {
            corner = p;
            cornerTool = tool;
            say("Corner set - Shift+click the opposite corner (a click without Shift cancels)", ACCENT_LIGHT);
            Sounds.click();
            return;
        }
        int x0 = Math.min(corner[0], p[0]), x1 = Math.max(corner[0], p[0]);
        int y0 = Math.min(corner[1], p[1]), y1 = Math.max(corner[1], p[1]);
        int z0 = Math.min(corner[2], p[2]), z1 = Math.max(corner[2], p[2]);
        long vol = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1), max = real() ? 1_000_000 : 65_536;
        if (vol > max) { say("Box too big (" + Ui.num(vol) + " blocks, max " + Ui.num(max) + ")", CONFLICT); return; }
        if (tool == ADD && brush() == null) { say("Empty slot - pick a block first (middle click or E)", CONFLICT); return; }
        // the whole box in one go; "extrude" has nothing to copy inside a box, there the hotbar block is used
        paintNormal = Settings.brushDoes == 2 ? new int[]{h.nx, h.ny, h.nz} : new int[]{0, 0, 0};
        painted.clear();
        List<Cell> l = new ArrayList<>();
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) stroke(tool, x, y, z, l);
        painted.clear();
        corner = null;
        if (real()) { apply(tool == ADD ? "Fill the box" : "Clear the box", changes(l), 2, null, null); return; }
        java.util.function.Supplier<Runnable> fill = () -> LiveEdit.batch(list -> { for (Cell c : l) planCell(c, list); });
        push(fill.get(), fill);
        Sounds.layerDone();
        say(Ui.num(l.size()) + (tool == ADD ? " blocks filled" : " blocks taken out") + "  (Ctrl+Z undoes it)", tool == ADD ? GOOD : CONFLICT);
    }

    // ================================================================== creative controls (mouse look, Alt = cursor)
    private boolean altDown() {
        long win = client.getWindow().getHandle();
        return InputUtil.isKeyPressed(win, 342) || InputUtil.isKeyPressed(win, 346);
    }

    /** Hides the cursor (the mouse turns the view) or shows it again in the middle of the screen. */
    private void setLook(boolean on) {
        if (on == lookMode) return;
        lookMode = on;
        MinecraftClient mc = client != null ? client : MinecraftClient.getInstance();
        try {
            long win = mc.getWindow().getHandle();
            if (on) org.lwjgl.glfw.GLFW.glfwSetInputMode(win, org.lwjgl.glfw.GLFW.GLFW_CURSOR, org.lwjgl.glfw.GLFW.GLFW_CURSOR_DISABLED);
            else {
                org.lwjgl.glfw.GLFW.glfwSetInputMode(win, org.lwjgl.glfw.GLFW.GLFW_CURSOR, org.lwjgl.glfw.GLFW.GLFW_CURSOR_NORMAL);
                org.lwjgl.glfw.GLFW.glfwSetCursorPos(win, mc.getWindow().getWidth() / 2.0, mc.getWindow().getHeight() / 2.0);
            }
        } catch (Throwable ignored) {}
        lastRawX = Double.NaN;
    }

    /**
     * Degrees per mouse pixel. With "Minecraft's sensitivity" the same formula as the game (Options > Controls >
     * Mouse Settings > Sensitivity), so turning feels exactly like playing; otherwise PoxShapes' own slider.
     */
    private float lookFactor() {
        if (Settings.liveMcSens) {
            double sens = 0.5;
            try { sens = client.options.getMouseSensitivity().getValue(); } catch (Throwable ignored) {}
            double f = sens * 0.6 + 0.2;
            return (float) (f * f * f * 8.0 * 0.15);
        }
        return 0.15f * Settings.liveLook;
    }

    private boolean mcInvert() {
        try { return client.options.getInvertYMouse().getValue(); } catch (Throwable t) { return false; }
    }

    /** Alt held: cursor. Alt tapped (short, nothing clicked): cursor stays until the next tap. */
    private void updateLookMode() {
        boolean alt = altDown();
        long now = System.currentTimeMillis();
        if (alt && !altWas) { altDownAt = now; altUsed = false; }
        if (!alt && altWas && !altUsed && now - altDownAt < 300) stickyCursor = !stickyCursor;
        altWas = alt;
        boolean want = Settings.liveCreative && cam != null && !alt && !stickyCursor && !panel.typing() && !panel.overlayOpen() && !path.menuOpen()
                && client.isWindowFocused() && client.currentScreen == this;
        setLook(want);
        if (lookMode) {
            double rx = client.mouse.getX(), ry = client.mouse.getY();
            if (!Double.isNaN(lastRawX)) {
                float k = lookFactor();
                boolean inv = Settings.liveInvertY ^ (Settings.liveMcSens && mcInvert());
                yaw += (float) (rx - lastRawX) * k;
                pitch = Math.max(-90f, Math.min(90f, pitch + (float) (ry - lastRawY) * k * (inv ? -1 : 1)));
            }
            lastRawX = rx;
            lastRawY = ry;
        }
    }

    private void drawHotbar(DrawContext c, int mx, int my) {
        int n = SLOTS, sw = 20, x0 = hotbarX(), y0 = height - 22 - 24;
        Ui.box(c, x0 - 3, y0 - 3, n * sw + 6, sw + 6, a(PANEL, 0xE0), a(PANEL_BORDER));
        for (int i = 0; i < n; i++) {
            int x = x0 + i * sw;
            boolean sel = i == Settings.liveSlot;
            boolean hv = !lookMode && mx >= x && mx < x + sw && my >= y0 && my < y0 + sw;
            Ui.box(c, x + 1, y0 + 1, sw - 2, sw - 2, a(sel ? SELECTED : hv ? ROW_HOVER : PANEL_LIGHT), a(sel ? ACCENT : PANEL_BORDER));
            String b = bar()[i];
            BlockState st = b == null || b.isEmpty() ? null : BlockStates.parse(b);
            if (st != null) try { ItemStack s = new ItemStack(st.getBlock()); if (!s.isEmpty()) c.drawItem(s, x + 2, y0 + 2); } catch (Exception ignored) {}
            else Ui.textCentered(c, Integer.toString(i + 1), x + sw / 2, y0 + 6, TEXT_MUTED);
        }
        long age = System.currentTimeMillis() - slotNameAt;
        if (slotName != null && age < 2000) {
            int al = age < 1500 ? 0xFF : (int) (0xFF * (2000 - age) / 500.0);
            if (al > 8) Ui.textCentered(c, slotName, x0 + n * sw / 2, y0 - 14, (al << 24) | WHITE);
        }
    }

    private int hotbarSlotAt(double mx, double my) {
        int n = SLOTS, sw = 20, x0 = hotbarX(), y0 = height - 22 - 24;
        if (my < y0 || my >= y0 + sw || mx < x0 || mx >= x0 + n * sw) return -1;
        return (int) ((mx - x0) / sw);
    }

    // ================================================================== render & input
    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) { }

    /** Where the editor aims: the crosshair (creative controls) or the mouse. */
    private double aimX(double mx) { return lookMode ? width / 2.0 : mx; }
    private double aimY(double my) { return lookMode ? height / 2.0 : my; }

    @Override
    public void render(DrawContext c, int mx0, int my0, float delta) {
        if (cam != null) cam.hold(client);
        updateLookMode();
        int mx = lookMode ? -1000 : mx0, my = lookMode ? -1000 : my0;
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        fly(dt);
        int ax = (int) aimX(mx0), ay = (int) aimY(my0);
        if (path.menuOpen() && tool != PATH) path.closeMenu();
        boolean overPanel = !lookMode && (path.menuOpen() && (path.menu().inside(mx, my) || path.menu().overlayOpen()) || panel.inside(mx, my) || panel.overlayOpen() || tool != PATH && hotbarSlotAt(mx, my) >= 0 || overRail(mx, my) || overChip(mx, my));
        if (paintButton >= 0) paintTick(ax, ay);
        if (areaDrag >= 0) areaPull(ax, ay);
        if (area.dragging()) area.pull(ax, ay);
        updateOverlays(ax, ay, overPanel);
        if (corner != null && hit != null) {
            int[] p = cornerTool == ADD ? new int[]{hit.ax(), hit.ay(), hit.az()} : new int[]{hit.x, hit.y, hit.z};
            LiveRender.selBox = new int[]{Math.min(corner[0], p[0]), Math.min(corner[1], p[1]), Math.min(corner[2], p[2]),
                    Math.max(corner[0], p[0]), Math.max(corner[1], p[1]), Math.max(corner[2], p[2])};
        }

        if (boxOpen && panel.h != Math.min(height - 30, panel.contentH)) panel.h = Math.min(height - 30, panel.contentH);
        boolean overMenu = path.menuOpen() && !lookMode && (path.menu().inside(mx, my) || path.menu().overlayOpen());
        W hov = panel.h > 0 ? panel.render(c, mx, my, !lookMode && !overMenu) : null;
        if (panel.h > 0) panel.renderOverlay(c, mx, my, height);
        drawRail(c, mx, my);
        if (path.menuOpen()) {
            c.getMatrices().push();
            c.getMatrices().translate(0f, 0f, 400f);
            W mh = path.menu().render(c, mx, my, !lookMode);
            path.menu().renderOverlay(c, mx, my, height);
            c.getMatrices().pop();
            if (overMenu) hov = mh;
        }
        int railHov = lookMode ? -1 : railAt(mx, my);
        if (tool != PATH) drawHotbar(c, mx, my);
        if (lookMode) {   // crosshair
            int cx = width / 2, cy = height / 2;
            c.fill(cx - 4, cy, cx + 5, cy + 1, 0xE0FFFFFF);
            c.fill(cx, cy - 4, cx + 1, cy + 5, 0xE0FFFFFF);
        }
        // info about the aimed spot
        if (hit != null && !hit.air() && !overPanel && !path.menuOpen()) {
            String st = stateAt(hit);
            BlockState bs = st == null ? null : BlockStates.parse(st);
            String what = hit.real ? (bs == null ? "Block" : bs.getBlock().getName().getString()) : "Guide: " + (bs == null ? hit.shape.name : bs.getBlock().getName().getString());
            String info = what + "   " + hit.x + ", " + hit.y + ", " + hit.z;
            int w = Ui.width(info) + 10;
            int ix = ax + 12 + w > width - 2 ? Math.max(2, ax - 12 - w) : ax + 12;
            Ui.box(c, ix, ay + 10, w, 14, a(PANEL, 0xE0), a(PANEL_BORDER));
            Ui.text(c, info, ix + 5, ay + 13, hit.real ? TEXT : ACCENT_LIGHT);
        }
        // status bar
        int fy = height - 18;
        c.fill(0, fy - 4, width, height, a(PANEL, 0xE0));
        String hint;
        int col;
        if (message != null && System.currentTimeMillis() < messageUntil) { hint = message; col = messageColor; }
        else if (railHov >= 0) { hint = (railHov < TOOLS.length ? "[" + TOOL_KEY_NAMES[railHov] + "]  " : "") + railTip(railHov); col = ACCENT_LIGHT; }
        else if (!lookMode && overChip(mx, my)) { String no = WorldWriter.why(); hint = no != null ? "World: " + no : "Plan: the tools change guide blocks  \u00b7  World: they change the real blocks  [O]"; col = no != null ? CONFLICT : ACCENT_LIGHT; }
        else if (hov != null && hov.tip != null) { hint = hov.tip; col = ACCENT_LIGHT; }
        else if (lookMode) {
            hint = "Right click: " + TOOLS[tool].toLowerCase(Locale.ROOT) + "  \u00b7  Left click: remove  \u00b7  tap Alt: buttons  \u00b7  Esc: done";
            if (tool == AREA) hint = "Click: corner  \u00b7  Hold a wall and look: push or pull it  \u00b7  Wheel on a wall: one block  \u00b7  Alt: cursor  \u00b7  Esc: done";
            col = TEXT_MUTED;
        } else if (Settings.liveCreative) {
            hint = "Choose on the left  \u00b7  tap Alt: the mouse turns the view  \u00b7  Esc: done";
            col = TEXT_MUTED;
        } else {
            hint = "Left click: " + TOOLS[tool].toLowerCase(Locale.ROOT) + "  \u00b7  Right drag: look  \u00b7  W A S D: fly  \u00b7  ? shows all keys  \u00b7  Esc: done";
            if (tool == AREA) hint = "Click: corner  \u00b7  Hold a wall: push or pull it  \u00b7  Wheel on a wall: one block  \u00b7  Right drag: look  \u00b7  Esc: done";
            col = TEXT_MUTED;
        }
        if (tool == PATH && col == TEXT_MUTED) hint = path.hint(lookMode);
        if (tool == TERRAIN && col == TEXT_MUTED) hint = terrain.hint(lookMode);
        if (tool == AREA && col == TEXT_MUTED && area.hint(lookMode) != null) hint = area.hint(lookMode);
        Ui.text(c, Ui.fit(hint, width - 16), 8, fy, col);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (altWas) altUsed = true;
        if (button == 3) { undoLast(); return true; }      // mouse "back" button
        if (button == 4) { redoLast(); return true; }      // mouse "forward" button
        if (path.menuOpen()) {
            Panel m = path.menu();
            if (!lookMode && (m.overlayOpen() || m.inside(mx, my))) { m.click(mx, my, button); return true; }
            path.closeMenu();
            if (button == 0) return true;      // the click only closes it; a right click opens the next one
        }
        if (!lookMode) {
            if (panel.overlayOpen() || panel.inside(mx, my)) { panel.click(mx, my, button); return true; }
            int ri = railAt(mx, my);
            if (ri >= 0) { railClick(ri); return true; }
            if (overRail(mx, my)) return true;
            if (overChip(mx, my)) {
                int[] ch = chipRect();
                if (mx >= ch[4] && mx < ch[4] + ch[5]) { Sounds.click(); close(); }
                else if (mx >= ch[6] && mx < ch[6] + ch[7]) setWorld(false);
                else if (mx >= ch[8] && mx < ch[8] + ch[9]) setWorld(true);
                return true;
            }
            int slot = tool == PATH ? -1 : hotbarSlotAt(mx, my);
            if (slot >= 0) {
                if (button == 1) { Settings.liveSlot = slot; setBrush(null); }
                else selectSlot(slot);
                Sounds.click();
                buildPanel();
                return true;
            }
        }
        panel.blur();
        double ax = aimX(mx), ay = aimY(my);
        if (tool == PATH && path.press(button, ax, ay)) return true;
        if (tool == TERRAIN && terrain.press(button, pick(ax, ay))) return true;
        if (tool == AREA && area.press(button, ax, ay, pick(ax, ay))) return true;
        if (tool == AREA && AreaTool.select == AreaTool.BOX && (button == 0 || (button == 1 && (lookMode || Settings.liveCreative))) && areaGrab(button, ax, ay)) return true;
        if (lookMode) {
            // creative: right = tool (place), left = remove, middle = pick; everything happens on press
            Hit h = pick(ax, ay);
            if (button == 2) { if (h != null) pickFrom(h); return true; }
            int t = button == 0 && tool != AREA ? REMOVE : tool;
            if (t == ADD || t == REMOVE) startPaint(button, t, h);
            else { corner = null; click(h); }
            return true;
        }
        if (Settings.liveCreative && !(button == 0 && tool == MOVE && gizmoAt(mx, my, sel_locked(ShapeManager.selected()) ? null : gizmoCentre(ShapeManager.selected())) >= 0)) {
            // same buttons as without the cursor (like in the game): left removes, right uses the tool, middle picks
            Hit h = pick(mx, my);
            if (button == 2) { if (h != null) pickFrom(h); return true; }
            int t = button == 0 && tool != AREA ? REMOVE : tool;
            if (t == ADD || t == REMOVE) startPaint(button, t, h);
            else { corner = null; click(h); }
            return true;
        }
        pressButton = button;
        moved = false;
        downX = lastX = mx; downY = lastY = my;
        looking = button == 1;
        if (button == 0 && (tool == ADD || tool == REMOVE)) { startPaint(0, tool, pick(mx, my)); pressButton = -1; return true; }
        if (button == 0 && tool == MOVE) {
            Shape s = ShapeManager.selected();
            double[] c = sel_locked(s) ? null : gizmoCentre(s);
            int part = gizmoAt(mx, my, c);
            if (part >= 0) {
                dragAxis = part;
                dragShape = s;
                dragStartOrigin = new int[]{s.x, s.y, s.z};
                double[] g = part == 3 ? onGround(mx, my, c[1]) : null;
                dragStartPlane = part == 3 ? new double[]{g == null ? c[0] : g[0], g == null ? c[2] : g[1], c[1], mx, my, c[0], c[1], c[2]}
                        : new double[]{c[0], c[1], c[2], mx, my, c[0], c[1], c[2]};
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (lookMode) return true;
        if (path.menuOpen()) { path.menu().drag(mx, my); return true; }
        panel.drag(mx, my);
        if (pressButton < 0) return true;
        if (!moved && Math.abs(mx - downX) + Math.abs(my - downY) > 3) moved = true;
        if (dragAxis >= 0 && pressButton == 0) { dragGizmo(mx, my); lastX = mx; lastY = my; return true; }
        if (pressButton == 1) {
            float k = lookFactor() * (float) client.getWindow().getScaleFactor();
            yaw += (float) (mx - lastX) * k;
            pitch = Math.max(-90f, Math.min(90f, pitch + (float) (my - lastY) * k * (Settings.liveInvertY ? -1 : 1)));
        }
        lastX = mx; lastY = my;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        panel.release();
        if (path.menuOpen()) path.menu().release();
        if (path.release(button) || area.release(button) || terrain.release(button)) return true;
        if (areaDrag >= 0 && button == areaButton) { areaRelease(); return true; }
        if (button == paintButton) { endPaint(); return true; }
        if (lookMode) return true;
        if (button != pressButton) return true;
        pressButton = -1;
        looking = false;
        if (dragAxis >= 0) {
            Shape s = dragShape;
            int[] o = dragStartOrigin;
            if (s != null && o != null && (s.x != o[0] || s.y != o[1] || s.z != o[2])) {
                pushMove(s, o[0], o[1], o[2]);
                Sounds.click();
                buildPanel();
            }
            dragAxis = -1; dragShape = null; dragStartOrigin = null; dragStartPlane = null;
            LiveRender.joint = null;
            return true;
        }
        if (moved) return true;
        if (button == 1 && tool == PATH) { path.context(mx, my); return true; }
        Hit h = pick(mx, my);
        if (button == 0) { corner = null; click(h); }
        else if (button == 2 && h != null) pickFrom(h);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (path.menuOpen() && !lookMode && (path.menu().overlayOpen() || path.menu().inside(mx, my))) return path.menu().scroll(mx, my, v);
        if (!lookMode && (panel.overlayOpen() || panel.inside(mx, my))) return panel.scroll(mx, my, v);
        if (Screen.hasControlDown()) {
            Settings.liveSpeed = (float) Math.max(2, Math.min(60, Settings.liveSpeed * Math.pow(1.15, v)));
            ShapeManager.markDirty();
            say("Flight speed " + Math.round(Settings.liveSpeed) + " blocks/s", TEXT_DIM);
            return true;
        }
        if (tool == PATH && v != 0) return path.wheel(v);
        if (tool == BLUEPRINT && v != 0) { nextBlueprint(v > 0 ? -1 : 1); return true; }
        if (tool == TERRAIN && v != 0) return terrain.wheel(v);
        if (tool == AREA && v != 0 && area.wheel(v)) return true;
        if (tool == AREA && v != 0 && areaDrag < 0 && ShapeManager.markFace >= 0) { areaNudge(ShapeManager.markFace, v > 0 ? 1 : -1); return true; }
        if (v != 0) { selectSlot(Settings.liveSlot + (v > 0 ? -1 : 1)); buildPanel(); }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (path.menuOpen()) {
            if (path.menu().key(key, mods)) return true;
            if (path.menu().typing()) return true;
            if (key == 256) { path.closeMenu(); return true; }
        }
        if (panel.key(key, mods)) return true;
        if (panel.typing()) return true;
        if (tool == AREA && area.key(key, Screen.hasControlDown(), letter(key, scan))) return true;
        if (key == 256 && tool == PATH && path.cancel()) return true;
        if (key == 256) { close(); return true; }
        if (Screen.hasControlDown() && isLetter(key, scan, 'z')) { if (Screen.hasShiftDown()) redoLast(); else undoLast(); return true; }
        if (Screen.hasControlDown() && isLetter(key, scan, 'y')) { redoLast(); return true; }
        if (tool == PATH && path.key(key, isLetter(key, scan, 'h') ? 'h' : isLetter(key, scan, 'b') ? 'b' : ' ')) return true;
        if (key == 259) { undoLast(); return true; }                                          // Backspace: undo
        Shape s = ShapeManager.selected();
        if (key >= 49 && key <= 57) { selectSlot(key - 49); buildPanel(); return true; }   // 1-9: hotbar
        if (isLetter(key, scan, 'e')) { openHotbarEditor(); return true; }                                   // E: hotbar editor
        String kn = null;
        try { kn = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, scan); } catch (Throwable ignored) {}
        boolean bigger = key == 93 || key == 334 || "+".equals(kn), smaller = key == 91 || key == 333 || "-".equals(kn);
        if ((bigger || smaller) && tool == TERRAIN) { terrain.stronger(bigger); return true; }
        if (bigger || smaller) {                                                                // + / - (or [ ]): brush size
            Settings.liveBrush = Math.max(1, Math.min(Surface.MAX_SIZE, Settings.liveBrush + (bigger ? (Settings.liveBrush >= 15 ? 4 : 1) : (Settings.liveBrush > 15 ? -4 : -1))));
            previewKey = "";
            ShapeManager.markDirty();
            say("Brush " + Settings.liveBrush + "×" + Settings.liveBrush + " · " + Surface.MODES[Settings.liveBrushMode], TEXT_DIM);
            buildPanel();
            return true;
        }                                   // E: hotbar editor
        if (isLetter(key, scan, 'o')) { setWorld(!real()); return true; }                                      // O: plan / world
        for (int t = 0; t < TOOL_KEYS.length; t++) if (isLetter(key, scan, TOOL_KEY_NAMES[t].charAt(0))) { leaveTool(t); tool = t; Settings.liveSeen = true; corner = null; box = BOX_TOOL; boxOpen = true; Sounds.click(); buildPanel(); return true; }
        switch (key) {
            case 258 -> { int to = Math.floorMod(tool + (Screen.hasShiftDown() ? -1 : 1), TOOLS.length); leaveTool(to); tool = to; corner = null; box = BOX_TOOL; boxOpen = true; Sounds.click(); buildPanel(); return true; }   // Tab
            case 82 -> {                                                     // R
                if (tool == ADD || tool == PICK || tool == REMOVE) turnBrush();
                else if (tool == SHAPE) { shapeTurn = (shapeTurn + 1) & 3; shapeVoxKey = null; }
                else if (tool == BLUEPRINT && Screen.hasShiftDown()) { bpSlant = !bpSlant; previewKey = ""; say(bpSlant ? "45\u00b0 further" : "Straight", TEXT_DIM); }
                else if (tool == BLUEPRINT) turnBlueprint();
                else if (tool == MOVE && s != null) { if (Screen.hasShiftDown()) slantShape(s); else turnShape(s); }
                return true;
            }
            default -> { }
        }
        if (tool == MOVE && s != null) {
            switch (key) {
                case 263 -> { nudgeView(s, -1, 0); return true; }
                case 262 -> { nudgeView(s, 1, 0); return true; }
                case 265 -> { nudgeView(s, 0, 1); return true; }
                case 264 -> { nudgeView(s, 0, -1); return true; }
                case 266 -> { nudge(s, 0, 1, 0); return true; }
                case 267 -> { nudge(s, 0, -1, 0); return true; }
                default -> { }
            }
        }
        return true;   // keys never reach the game while the editor is open
    }

    @Override
    public boolean charTyped(char ch, int mods) { return path.menuOpen() && path.menu().chr(ch) || panel.chr(ch); }

    // ================================================================== in the window of another mod
    /** The editor for {@link PoxShapesApi#openSpace}: no camera, rail, hotbar and messages of its own, those belong to the window. */
    static final class SpaceTools implements dev.poxshapes.api.SpaceEditor {
        private static final int[] MINE = {LiveEditorScreen.SHAPE, LiveEditorScreen.BLUEPRINT, MOVE, LiveEditorScreen.AREA, LiveEditorScreen.PATH, LiveEditorScreen.TERRAIN};
        private final Space sp;
        private final LiveEditorScreen ed;
        private boolean on;
        private List<String> keys = List.of("G", "N", "M", "X", "P", "T");
        private int held = -1;
        /** The tool the real editor had: it gets it back. */
        private final int toolWas = LiveEditorScreen.tool, boxWas = box;
        private final boolean openWas = boxOpen;
        /** Pieces that are set as soon as their blocks are worked out. */
        private List<Shape> waiting;
        private long waitUntil;
        private boolean stale = true;
        private double[] grab;

        SpaceTools(dev.poxshapes.api.SpaceHost host) {
            sp = new Space(host);
            ed = new LiveEditorScreen(null);
            ed.space = sp;
            ed.tools = this;
            ed.client = MinecraftClient.getInstance();
            ed.width = 640; ed.height = 360;
            ed.spaceBottom = 300;
            ed.spaceEye = new double[]{0, 0, 0, 0, 0, 70};
            sp.after = () -> stale = true;
            LiveRender.active = false;
        }

        @Override public int way() { return Settings.placeMode; }

        @Override public int tool() {
            if (!on) return NONE;
            for (int i = 0; i < MINE.length; i++) if (MINE[i] == LiveEditorScreen.tool) return i;
            return NONE;
        }

        @Override public void tool(int t) {
            sp.run(() -> {
                if (on && t == tool()) { boxOpen = !boxOpen; ed.buildPanel(); }      // the same one again folds the panel away
                else to(t);
            });
        }

        @Override public int right() { return on && boxOpen && ed.panel.h > 0 && !covers() ? ed.panel.x + ed.panel.w : ed.spaceX; }

        private boolean covers() { return ed.lookMode && ed.panel.x + ed.panel.w > ed.width / 2 - 12; }

        private void to(int t) {
            if (t < 0 || t >= MINE.length) {
                if (!on) return;
                ed.terrain.end();
                if (ed.area.op != null) ed.area.cancel();
                ed.path.close();
                on = false;
                quiet();
                return;
            }
            if (on) ed.leaveTool(MINE[t]);
            on = true;
            LiveEditorScreen.tool = MINE[t];
            box = BOX_TOOL;
            boxOpen = true;
            ed.corner = null;
            ed.spaceKey = t < keys.size() ? keys.get(t) : "";
            ed.previewKey = "";
            ed.panel.scroll = 0;
            ed.buildPanel();
        }

        private static void quiet() {
            LiveRender.hover = LiveRender.target = LiveRender.selBox = null;
            LiveRender.joint = LiveRender.gizmo = null;
            LiveRender.preview = List.of();
            LiveRender.previewTint = null;
            LiveRender.previewVersion++;
        }

        @Override public void view(int w, int h, Vec3d eye, float yaw, float pitch, double fov, boolean looking) {
            if (ed.width != w || ed.height != h) stale = true;
            ed.width = w; ed.height = h;
            ed.spaceEye = new double[]{eye.x, eye.y, eye.z, yaw, pitch, fov};
            ed.yaw = yaw; ed.pitch = pitch;
            ed.lookMode = looking;
        }

        @Override public void panel(int x, int y, int bottom) {
            if (ed.spaceX == x && ed.spaceY == y && ed.spaceBottom == bottom) return;
            ed.spaceX = x; ed.spaceY = y; ed.spaceBottom = bottom;
            stale = true;
        }

        @Override public void keys(List<String> names) { keys = List.copyOf(names); }

        private boolean menu() { return ed.path.menuOpen(); }

        private boolean overMenu(double mx, double my) { return menu() && (ed.path.menu().inside(mx, my) || ed.path.menu().overlayOpen()); }

        @Override public boolean over(double mx, double my) { return on && !ed.lookMode && (overMenu(mx, my) || ed.panel.overlayOpen() || ed.panel.h > 0 && ed.panel.inside(mx, my)); }

        @Override public boolean typing() { return on && (ed.panel.typing() || menu() && ed.path.menu().typing()); }

        @Override public void render(DrawContext g, int x, int y, double mx0, double my0) { if (on) sp.run(() -> frame(g, x, y, mx0, my0)); }

        private void frame(DrawContext g, int x, int y, double mx0, double my0) {
            if (stale && !typing() && held < 0) { stale = false; ed.previewKey = ""; ed.buildPanel(); }
            boolean look = ed.lookMode;
            int mx = look ? -1000 : (int) mx0, my = look ? -1000 : (int) my0;
            double ax = ed.aimX(mx0), ay = ed.aimY(my0);
            boolean out = !look && (mx0 < 0 || my0 < 0 || mx0 >= ed.width || my0 >= ed.height);
            if (menu() && LiveEditorScreen.tool != LiveEditorScreen.PATH) ed.path.closeMenu();
            boolean off = out || over(mx0, my0);
            if (ed.areaDrag >= 0) ed.areaPull(ax, ay);
            if (ed.area.dragging()) ed.area.pull(ax, ay);
            if (grab != null) pull(ax, ay);
            ed.updateOverlays((int) ax, (int) ay, off);
            if (ed.panel.h != Math.min(ed.spaceBottom - ed.spaceY, ed.panel.contentH)) ed.panel.h = Math.min(ed.spaceBottom - ed.spaceY, ed.panel.contentH);
            Ui.atX = x; Ui.atY = y;
            g.getMatrices().push();
            g.getMatrices().translate(x, y, 0);
            try {
                boolean m = overMenu(mx, my);
                // in a small window it would lie over the middle, where the mouse aims
                W hov = covers() ? null : ed.panel.render(g, mx, my, !look && !m);
                if (!covers()) ed.panel.renderOverlay(g, mx, my, ed.height);
                if (menu()) {
                    g.getMatrices().push();
                    g.getMatrices().translate(0f, 0f, 400f);
                    W mh = ed.path.menu().render(g, mx, my, !look);
                    ed.path.menu().renderOverlay(g, mx, my, ed.height);
                    g.getMatrices().pop();
                    if (m) hov = mh;
                }
                tip = hov == null ? null : hov.tip;
            } finally {
                g.getMatrices().pop();
                Ui.atX = Ui.atY = 0;
            }
        }

        private String tip;

        @Override public void draw(Vec3d eye, org.joml.Matrix4f view, org.joml.Matrix4f projection) {
            if (on) sp.run(() -> {
                LiveRender.draw(eye, view, projection);
                dev.poxshapes.render.ShapeRenderer.drawTools((float) ed.spaceEye[3], eye, view, projection);
            });
        }

        // ------------------------------------------------------------------ mouse and keys
        @Override public boolean press(double mx, double my, int button) { return on && sp.call(() -> click(mx, my, button)); }

        private boolean click(double mx, double my, int button) {
            boolean look = ed.lookMode;
            if (menu()) {
                Panel m = ed.path.menu();
                if (!look && (m.overlayOpen() || m.inside(mx, my))) { held = button; m.click(mx, my, button); return true; }
                ed.path.closeMenu();
                if (button == 0) return true;
            }
            if (!look && (ed.panel.overlayOpen() || ed.panel.h > 0 && ed.panel.inside(mx, my))) { held = button; ed.panel.click(mx, my, button); return true; }
            ed.panel.blur();
            if (button > 1) return false;
            double ax = ed.aimX(mx), ay = ed.aimY(my);
            int t = LiveEditorScreen.tool;
            held = button;
            if (t == LiveEditorScreen.PATH) { ed.path.press(button, ax, ay); return true; }
            if (t == LiveEditorScreen.TERRAIN) { ed.terrain.press(button, ed.pick(ax, ay)); return true; }
            Hit h = ed.pick(ax, ay);
            if (t == LiveEditorScreen.AREA) {
                if (ed.area.press(button, ax, ay, h)) return true;
                if (AreaTool.select == AreaTool.BOX && ed.areaGrab(button, ax, ay)) return true;
                ed.click(h);
                return true;
            }
            Shape sel = ShapeManager.selected();
            if (t == MOVE) {
                double[] c = ed.gizmoCentre(sel);
                int part = ed.gizmoAt(ax, ay, c);
                if (part >= 0) { grab(sel, c, part, ax, ay); return true; }
                if (h != null && h.shape != null) choose(h.shape);
                return true;
            }
            if (button == 0) {          // left: takes hold of a piece, all others is the window's
                held = -1;
                if (h == null || h.shape == null) return false;
                to(EDIT);
                choose(h.shape);
                return true;
            }
            if (h == null) { ed.say("Aim at a block first", CONFLICT); return true; }
            int n = ShapeManager.shapes.size();
            String block = brush();
            if (t == LiveEditorScreen.SHAPE && block == null && mix.isEmpty()) {
                ShapeType ty = ed.shapeType();
                if (ty.palette == null || ty.palette.apply(ShapeCatalog.params(ty)) == null) { ed.say("Empty slot: choose a block first", CONFLICT); return true; }
            }
            ed.click(h);
            if (ShapeManager.shapes.size() <= n) return true;
            Shape s = ShapeManager.selected();
            if (t == LiveEditorScreen.SHAPE) {
                s.block = block == null ? "" : block;
                if (!mix.isEmpty()) { s.mods.mixes.put("*", mix); ShapeManager.changed(s, true); }
            }
            if (!Screen.hasShiftDown()) to(EDIT);       // the arrows are there at once; with Shift the next one can follow
            ed.say(s.name + ": pull the arrows, Enter sets it");
            return true;
        }

        private void choose(Shape s) {
            ShapeManager.select(ShapeManager.shapes.indexOf(s));
            if (!s.route.isEmpty()) dev.poxshapes.route.Routes.open(s);
            Sounds.click();
            ed.buildPanel();
        }

        /** Takes hold of an arrow (or the middle: over the ground). */
        private void grab(Shape s, double[] c, int part, double mx, double my) {
            ed.dragAxis = part;
            ed.dragShape = s;
            ed.dragStartOrigin = new int[]{s.x, s.y, s.z};
            double[] g = part == 3 ? flat(mx, my, c[1]) : null;
            ed.dragStartPlane = new double[]{c[0], c[1], c[2], mx, my, c[0], c[1], c[2]};
            grab = part == 3 ? g == null ? new double[]{c[0], c[2]} : g : new double[]{along(c, part, ed.mouseRay(mx, my))};
            Sounds.click();
        }

        /** Where the look meets the height y, never further off than the piece could be seen. */
        private double[] flat(double mx, double my, double y) {
            double[] g = ed.onGround(mx, my, y), e = ed.spaceEye;
            return g == null || Math.hypot(g[0] - e[0], g[1] - e[2]) > 256 ? null : g;
        }

        /** How far along an arrow the look comes closest to it. */
        private static double along(double[] c, int axis, double[] r) {
            double b = r[3 + axis], d = (c[0] - r[0]) * r[3] + (c[1] - r[1]) * r[4] + (c[2] - r[2]) * r[5], a = c[axis] - r[axis], n = 1 - b * b;
            return n < 1e-4 ? Double.NaN : (b * d - a) / n;
        }

        private void pull(double mx, double my) {
            Shape s = ed.dragShape;
            int[] o = ed.dragStartOrigin;
            int ax = ed.dragAxis, nx = o[0], ny = o[1], nz = o[2];
            if (ax == 3) {
                double[] g = flat(mx, my, ed.dragStartPlane[1]);
                if (g == null) return;
                nx += (int) Math.round(g[0] - grab[0]);
                nz += (int) Math.round(g[1] - grab[1]);
            } else {
                double t = along(ed.dragStartPlane, ax, ed.mouseRay(mx, my));
                if (Double.isNaN(t) || Double.isNaN(grab[0]) || Math.abs(t - grab[0]) > 512) return;
                int d = (int) Math.round(t - grab[0]);
                if (ax == 0) nx += d; else if (ax == 1) ny += d; else nz += d;
            }
            LiveRender.joint = null;
            if (Settings.liveSnap && s.type.id.equals("blueprint") && s.route.isEmpty()) {
                Snap.Fit f = Snap.pulled(s, nx, ny, nz, ax == 3 ? 3 : 2);
                if (f != null && (ax == 3 || (ax == 0 || f.dx() == nx) && (ax == 1 || f.dy() == ny) && (ax == 2 || f.dz() == nz))) {
                    nx = f.dx(); ny = f.dy(); nz = f.dz();
                    LiveRender.joint = f.to().frame(f.side());
                }
            }
            if (nx == s.x && ny == s.y && nz == s.z) return;
            s.x = nx; s.y = ny; s.z = nz;
            ShapeManager.changed(s, true);
            Sounds.hover();
        }

        private void drop() {
            Shape s = ed.dragShape;
            int[] o = ed.dragStartOrigin;
            grab = null;
            ed.dragAxis = -1; ed.dragShape = null; ed.dragStartOrigin = null; ed.dragStartPlane = null;
            LiveRender.joint = null;
            if (s == null || s.x == o[0] && s.y == o[1] && s.z == o[2]) return;
            ed.pushMove(s, o[0], o[1], o[2]);
            if (!s.route.isEmpty()) dev.poxshapes.route.Routes.open(s);       // the line goes along
            ed.buildPanel();
        }

        @Override public void drag(double mx, double my) { if (on && !ed.lookMode) sp.run(() -> { if (menu()) ed.path.menu().drag(mx, my); else ed.panel.drag(mx, my); }); }

        @Override public void release(double mx, double my, int button) {
            if (on) sp.run(() -> {
                held = -1;
                ed.panel.release();
                if (menu()) ed.path.menu().release();
                if (grab != null) { drop(); return; }
                if (ed.path.release(button) || ed.area.release(button) || ed.terrain.release(button)) return;
                if (ed.areaDrag >= 0 && button == ed.areaButton) ed.areaRelease();
            });
        }

        @Override public boolean scroll(double mx, double my, double v) {
            return on && v != 0 && sp.call(() -> {
                if (overMenu(mx, my)) return ed.path.menu().scroll(mx, my, v);
                if (!ed.lookMode && (ed.panel.overlayOpen() || ed.panel.h > 0 && ed.panel.inside(mx, my))) return ed.panel.scroll(mx, my, v);
                int t = LiveEditorScreen.tool;
                if (t == LiveEditorScreen.PATH) return ed.path.wheel(v);
                if (t == LiveEditorScreen.BLUEPRINT) { ed.nextBlueprint(v > 0 ? -1 : 1); return true; }
                if (t == LiveEditorScreen.TERRAIN) return ed.terrain.wheel(v);
                if (t == LiveEditorScreen.AREA && ed.area.wheel(v)) return true;
                if (t == LiveEditorScreen.AREA && ed.areaDrag < 0 && ShapeManager.markFace >= 0) { ed.areaNudge(ShapeManager.markFace, v > 0 ? 1 : -1); return true; }
                return false;
            });
        }

        @Override public boolean key(int key, int scan, int mods, char c) { return on && sp.call(() -> press(key, mods, c)); }

        private boolean press(int key, int mods, char c) {
            if (menu()) {
                if (ed.path.menu().key(key, mods) || ed.path.menu().typing()) return true;
                if (key == 256) { ed.path.closeMenu(); return true; }
            }
            if (ed.panel.key(key, mods) || ed.panel.typing()) return true;
            boolean ctrl = (mods & 2) != 0, shift = (mods & 1) != 0;
            int t = LiveEditorScreen.tool;
            char q = c == 'c' || c == 'x' || c == 'v' || c == 'r' ? c : ' ';
            if (t == LiveEditorScreen.AREA && ed.area.key(key, ctrl, q)) return true;
            if (key == 256) return t == LiveEditorScreen.PATH && ed.path.cancel();
            if (ctrl) return false;
            if (t == LiveEditorScreen.PATH && ed.path.key(key, c == 'h' || c == 'b' ? c : ' ')) return true;
            if (t == LiveEditorScreen.TERRAIN && (c == '+' || c == '-' || key == 334 || key == 333)) { ed.terrain.stronger(c == '+' || key == 334); return true; }
            Shape s = ShapeManager.selected();
            if (c == 'r') {
                if (t == LiveEditorScreen.SHAPE) { shapeTurn = (shapeTurn + 1) & 3; ed.shapeVoxKey = null; }
                else if (t == LiveEditorScreen.BLUEPRINT && shift) { bpSlant = !bpSlant; ed.previewKey = ""; ed.say(bpSlant ? "45\u00b0 further" : "Straight", TEXT_DIM); }
                else if (t == LiveEditorScreen.BLUEPRINT) ed.turnBlueprint();
                else if (t == MOVE && s != null && !s.route.isEmpty()) ed.say("A line is changed with the Path tool", TEXT_DIM);
                else if (t == MOVE && s != null) { if (shift) ed.slantShape(s); else ed.turnShape(s); }
                else return false;
                return true;
            }
            if (t != MOVE) return false;
            if (key == 257 || key == 335) { set(shift); return true; }
            if (s == null) return false;
            switch (key) {
                case 261 -> { delete(s); return true; }
                case 263 -> { ed.nudgeView(s, -1, 0); return true; }
                case 262 -> { ed.nudgeView(s, 1, 0); return true; }
                case 265 -> { ed.nudgeView(s, 0, 1); return true; }
                case 264 -> { ed.nudgeView(s, 0, -1); return true; }
                case 266 -> { ed.nudge(s, 0, 1, 0); return true; }
                case 267 -> { ed.nudge(s, 0, -1, 0); return true; }
                default -> { return false; }
            }
        }

        @Override public boolean type(char ch, int mods) { return on && sp.call(() -> menu() && ed.path.menu().chr(ch) || ed.panel.chr(ch)); }

        @Override public String hint() {
            return !on ? null : sp.call(() -> {
                if (tip != null && !ed.lookMode) return tip;
                boolean look = ed.lookMode;
                return switch (LiveEditorScreen.tool) {
                    case LiveEditorScreen.SHAPE -> "Right click places it, R turns" + (look ? "" : ", tap Alt: the mouse turns the view");
                    case LiveEditorScreen.BLUEPRINT -> "Right click places it, R turns, wheel: the next one" + (look ? "" : ", tap Alt: look around");
                    case LiveEditorScreen.AREA -> { String h = ed.area.hint(look); yield h != null ? h : "Click two corners, hold a wall to push or pull it" + (look ? "" : ", tap Alt: look around"); }
                    case LiveEditorScreen.PATH -> ed.path.hint(look);
                    case LiveEditorScreen.TERRAIN -> ed.terrain.hint(look);
                    default -> ShapeManager.selected() == null ? "Click a piece to choose it" : "Hold an arrow and pull, R turns, Enter sets it, Del takes it away";
                };
            });
        }

        @Override public String aimed() {
            Hit h = ed.hit;
            return on && h != null && h.shape != null ? h.shape.name : null;
        }

        // ------------------------------------------------------------------ pieces
        private final Map<Shape, Piece> pieces = new WeakHashMap<>();
        private final Map<Shape, String> made = new WeakHashMap<>();
        private long stamps;

        private static BlockState blockOf(Shape s) {
            BlockState b = s.block.isEmpty() ? null : parsed(s.block);
            return b != null ? b : net.minecraft.block.Blocks.STONE.getDefaultState();
        }

        @Override public List<Piece> pieces() {
            return sp.call(() -> {
                List<Piece> l = new ArrayList<>();
                Shape sel = ShapeManager.selected();
                for (Shape s : ShapeManager.shapes) {
                    Piece p = pieces.get(s);
                    if (!s.rt.generating && s.rt.vox != null) {
                        String k = s.rt.voxKey + "|" + s.block + "|" + s.removed.hashCode();
                        if (p == null || !k.equals(made.get(s))) {
                            if (p == null) pieces.put(s, p = new Piece(s));
                            made.put(s, k);
                            Changes c = Builds.of(s, blockOf(s));
                            int ox = s.rt.ox, oy = s.rt.oy, oz = s.rt.oz;
                            var rel = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<BlockState>(c.size());
                            for (var e : c.blocks.long2ObjectEntrySet()) rel.put(Changes.key(Changes.x(e.getLongKey()) - ox, Changes.y(e.getLongKey()) - oy, Changes.z(e.getLongKey()) - oz), e.getValue());
                            Map<Long, net.minecraft.nbt.NbtCompound> data = new HashMap<>();
                            c.data.forEach((a, n) -> data.put(Changes.key(Changes.x(a) - ox, Changes.y(a) - oy, Changes.z(a) - oz), n));
                            p.blocks = rel;
                            p.data = data;
                            p.stamp = ++stamps;
                            if (s == sel) stale = true;
                        }
                    }
                    if (p == null) continue;
                    p.name = s.name;
                    p.x = s.x; p.y = s.y; p.z = s.z;
                    p.selected = s == sel && on && LiveEditorScreen.tool == MOVE;
                    p.moving = s == ed.dragShape || !s.route.isEmpty() && LiveEditorScreen.tool == LiveEditorScreen.PATH && ed.path.dragging();
                    l.add(p);
                }
                return l;
            });
        }

        /** Top of the box of the Edit tool: what is chosen, and setting it. */
        void setRows(Panel p, Shape s) {
            int n = ShapeManager.shapes.size();
            if (s != null) {
                p.label(() -> s.name, () -> WHITE);
                p.row(18, new Btn("Set", () -> set(false)).accent().tip("Makes it real blocks here  [Enter]"),
                        new Btn(n > 1 ? "Set all " + n : "Set all", () -> set(true)).enabled(() -> ShapeManager.shapes.size() > 1).tip("All floating pieces at once  [Shift+Enter]"));
                p.add(new Dropdown("", () -> Settings.PLACE_MODES, () -> Settings.placeMode, i -> { Settings.placeMode = i; ShapeManager.markDirty(); }).tip("What happens with the blocks that are there already when it is set"), 16);
                if (!s.type.id.equals("blueprint") && !s.rt.generating && Builds.needsBlock(s) || s.mods.mixes.containsKey("*")) {
                    p.add(new Info("Made of", () -> s.mods.mixes.containsKey("*") ? s.mods.mixes.get("*") : blockOf(s).getBlock().getName().getString(), () -> TEXT), 11);
                    p.row(16, new Btn("Use my block", () -> {
                        String b = brush();
                        if (b == null) { ed.say("Empty slot: choose a block first", CONFLICT); return; }
                        ed.editShape(s, () -> { s.block = b; s.mods.mixes.remove("*"); }, true);
                        stale = true;
                    }).tip("The block of the chosen hotbar slot"));
                }
                if (!s.route.isEmpty()) p.row(16, new Btn("Change the line", () -> { dev.poxshapes.route.Routes.open(s); to(PATH); }).tip("Back to the Path tool with this line"));
            } else if (n > 0) {
                p.label(() -> ShapeManager.shapes.size() + " floating", () -> TEXT_DIM);
                p.row(18, new Btn("Set all", () -> set(true)).accent().tip("Makes all floating pieces real blocks"));
                for (Shape o : ShapeManager.shapes) p.add(new Btn(o.name, () -> choose(o)).tip("Choose it"), 16);
            } else p.label(() -> "Place a shape or blueprint first", () -> TEXT_MUTED);
        }

        private void delete(Shape s) {
            ShapeManager.delete(s);
            push(() -> bring(List.of(s), Map.of()), () -> { ShapeManager.delete(s); return () -> bring(List.of(s), Map.of()); });
            stale = true;
        }

        private void bring(List<Shape> l, Map<Shape, Blueprint> own) {
            for (Shape s : l) {
                Blueprint b = own.get(s);
                if (b != null && Blueprint.get(s.blueprint) == null) try { Blueprint.save(b); } catch (Exception e) { dev.poxshapes.PoxShapes.LOG.warn("PoxShapes: the line could not be brought back: {}", e.toString()); }
                ShapeManager.putBack(s);
            }
            stale = true;
        }

        private void take(List<Shape> l) {
            for (Shape s : l) ShapeManager.delete(s);
            stale = true;
        }

        @Override public void set(boolean all) {
            sp.run(() -> {
                Shape s = ShapeManager.selected();
                List<Shape> l = all ? new ArrayList<>(ShapeManager.shapes) : s == null ? List.of() : List.of(s);
                if (l.isEmpty()) { ed.say("Nothing is floating here", TEXT_DIM); return; }
                waiting = l;
                waitUntil = System.currentTimeMillis() + 30_000;
                ready();
            });
        }

        /** The line of the Path tool. */
        void setLine() {
            Shape s = dev.poxshapes.route.Routes.shape();
            if (s == null) return;
            waiting = List.of(s);
            waitUntil = System.currentTimeMillis() + 30_000;
            ready();
        }

        /** Sets what was asked for once all its blocks are known. */
        private void ready() {
            List<Shape> l = waiting;
            if (l == null) return;
            if (System.currentTimeMillis() > waitUntil) { waiting = null; return; }
            for (Shape s : l) if (s.rt.generating) return;
            waiting = null;
            if (ed.path.dragging() || grab != null) return;
            ed.path.close();
            Changes c = new Changes();
            for (Shape s : l) c.all(Builds.mode(Builds.of(s, blockOf(s)), Settings.placeMode));
            if (c.size() > Placing.MAX) { ed.say("Too big to set at once (" + Ui.num(c.size()) + " blocks, max " + Ui.num(Placing.MAX) + ")", CONFLICT); return; }
            if (c.isEmpty()) { ed.say(Settings.placeMode == 2 ? "There is no free place for it" : "It has no blocks", CONFLICT); return; }
            Map<Shape, Blueprint> own = new HashMap<>();
            for (Shape s : l) if (!s.route.isEmpty() && Blueprint.get(s.blueprint) != null) own.put(s, Blueprint.get(s.blueprint));
            String name = l.size() == 1 ? l.get(0).name : l.size() + " pieces";
            WorldWriter.Edit e = WorldWriter.begin(name);
            e.alsoUndo = () -> bring(l, own);
            e.alsoRedo = () -> take(l);
            e.add(c, 1, 0);
            int n = e.changed(), out = e.refused();
            if (n == 0 && out > 0) { ed.say("It lies outside of the area", CONFLICT); return; }
            take(l);
            if (n == 0) push(() -> bring(l, own), () -> { take(l); return () -> bring(l, own); });      // the same blocks were there already
            Sounds.shapeDone();
            ed.say(name + " set: " + Ui.num(n) + (n == 1 ? " block" : " blocks") + (out > 0 ? ", " + Ui.num(out) + " lie outside of the area" : c.entities.isEmpty() ? "  (Ctrl+Z undoes it)" : ", frames and stands are left out"), out > 0 ? CONFLICT : GOOD);
        }

        @Override public String write() { return sp.call(() -> ShapeManager.shapes.isEmpty() ? "" : Storage.shapesToJson(ShapeManager.shapes, ShapeManager.selected).toString()); }

        @Override public void read(String text) {
            sp.run(() -> {
                ShapeManager.shapes.clear();
                ShapeManager.selected = -1;
                if (text == null || text.isBlank()) return;
                try {
                    ShapeManager.selected = Storage.shapesFromJson(com.google.gson.JsonParser.parseString(text).getAsJsonObject(), ShapeManager.shapes);
                } catch (Exception e) {
                    dev.poxshapes.PoxShapes.LOG.warn("PoxShapes: the floating pieces could not be read: {}", e.toString());
                }
                ShapeManager.shapes.removeIf(s -> s.type.id.equals("blueprint") && Blueprint.get(s.blueprint) == null && s.route.isEmpty());
                for (Shape s : ShapeManager.shapes) { s.dim = Space.DIM; ShapeManager.rebuild(s); }
                if (ShapeManager.selected >= ShapeManager.shapes.size()) ShapeManager.selected = ShapeManager.shapes.size() - 1;
            });
        }

        @Override public void tick() { sp.run(() -> { dev.poxshapes.route.Routes.tick(); ready(); }); }

        @Override public void close() {
            sp.run(() -> {
                if (grab != null) drop();
                to(NONE);
                dev.poxshapes.route.Routes.flush();
            });
            sp.close();
            quiet();
            LiveEditorScreen.tool = toolWas;
            box = boxWas;
            boxOpen = openWas;
        }
    }

    /** See {@link dev.poxshapes.api.PoxShapesApi#openSpace}. */
    public static dev.poxshapes.api.SpaceEditor inSpace(dev.poxshapes.api.SpaceHost host) { return new SpaceTools(host); }
}
