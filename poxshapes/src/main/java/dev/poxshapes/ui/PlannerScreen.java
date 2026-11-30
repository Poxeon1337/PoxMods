package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeRuntime;
import dev.poxshapes.shape.Voxels;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.*;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Top-down planner: the area around you like a map, with all shapes of this dimension as coloured footprints.
 * Drag a shape to move it, drag the empty map (or with the right mouse button) to look around, scroll to zoom.
 * Zones, notes and kept measurements are drawn too.
 */
public class PlannerScreen extends Screen {
    private final Screen parent;
    private int px, py, pw, ph, mx0, my0, mw, mh;
    private final List<W> buttons = new ArrayList<>();
    private Object lastHover;

    private static final double[] ZOOMS = {0.5, 0.75, 1, 1.5, 2, 3, 4, 6, 8, 12, 16};
    private static int zoom = 5;
    private double camX, camZ;
    private static boolean centered;
    private static double keepX, keepZ;

    // terrain (1 pixel per block)
    private static final int T = 256;
    private final DynTex terrain = new DynTex("planner_terrain");
    private final int[] tpx = new int[T * T];
    private int tcx = Integer.MIN_VALUE, tcz, trow = T;
    private final int[] theight = new int[T * T];

    private record Foot(String key, DynTex tex, int x0, int z0, int w, int h, boolean[] mask) {}
    private final Map<Shape, Foot> feet = new HashMap<>();

    // interaction
    private Shape drag;
    private double dragStartX, dragStartZ;
    private int dragDX, dragDZ;
    private boolean panning;
    private double panLastX, panLastY;

    public PlannerScreen(Screen parent) {
        super(Text.literal("Planner"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        pw = width - 16;
        ph = height - 16;
        px = 8;
        py = 8;
        mx0 = px + 6;
        my0 = py + 28;
        mw = pw - 12;
        mh = ph - 28 - 44;
        if (!centered) {
            Shape s = ShapeManager.selected();
            if (s != null && ShapeManager.inThisDim(s) && s.rt.vox != null) {
                camX = (s.rt.minX + s.rt.maxX) / 2.0 + 0.5;
                camZ = (s.rt.minZ + s.rt.maxZ) / 2.0 + 0.5;
            } else centerOnMe();
            centered = true;
        } else { camX = keepX; camZ = keepZ; }
        buttons.clear();
        int by = py + ph - 22, n = 5, bw = (pw - 12 - (n - 1) * 4) / n;
        int bx = px + 6;
        buttons.add(new Btn("Center on me", this::centerOnMe).icon(Icon.USER).tipped("Moves the view to where you stand  [C]").at(bx, by, bw, 18));
        bx += bw + 4;
        buttons.add(new Btn("Turn 90°", this::turnSelected).icon(Icon.RESET).enabled(() -> movable(ShapeManager.selected()))
                .tipped("Turns the selected shape clockwise  [R]").at(bx, by, bw, 18));
        bx += bw + 4;
        buttons.add(new Btn("To ground", () -> {
            Shape s = ShapeManager.selected();
            if (movable(s)) ShapeManager.dropToGround(s);
        }).icon(Icon.DOWN).enabled(() -> movable(ShapeManager.selected())).tipped("Puts the selected shape on the ground").at(bx, by, bw, 18));
        bx += bw + 4;
        buttons.add(new Btn("Layer PNG", () -> {
            Shape s = ShapeManager.selected();
            if (s != null) LayerPlan.export(s);
        }).icon(Icon.DOWNLOAD).enabled(() -> ShapeManager.selected() != null)
                .tipped("Saves all layers of the selected shape as a picture (screenshots/PoxShapes)").at(bx, by, bw, 18));
        bx += bw + 4;
        buttons.add(new Btn("Close", this::close).icon(Icon.CLOSE).tipped("Back  [Esc]").at(bx, by, px + pw - 6 - bx, 18));
    }

    private void centerOnMe() {
        if (client != null && client.player != null) { camX = client.player.getX(); camZ = client.player.getZ(); }
    }

    private static boolean movable(Shape s) { return s != null && !s.locked && ShapeManager.inThisDim(s); }

    private void turnSelected() {
        Shape s = ShapeManager.selected();
        if (!movable(s)) return;
        s.turn = (s.turn + 1) & 3;
        ShapeManager.changed(s, true);
    }

    @Override
    public void close() {
        keepX = camX; keepZ = camZ;
        terrain.close();
        for (Foot f : feet.values()) f.tex.close();
        feet.clear();
        client.setScreen(parent);
    }

    @Override public void removed() { keepX = camX; keepZ = camZ; }

    private double scale() { return ZOOMS[zoom]; }
    private double sx(double wx) { return mx0 + mw / 2.0 + (wx - camX) * scale(); }
    private double sy(double wz) { return my0 + mh / 2.0 + (wz - camZ) * scale(); }
    private double wx(double sx) { return camX + (sx - mx0 - mw / 2.0) / scale(); }
    private double wz(double sy) { return camZ + (sy - my0 - mh / 2.0) / scale(); }

    // ------------------------------------------------------------------ terrain
    private void tickTerrain() {
        var w = client.world;
        if (w == null) return;
        int cx = (int) Math.floor(camX) >> 4 << 4, cz = (int) Math.floor(camZ) >> 4 << 4;
        if (tcx == Integer.MIN_VALUE || Math.abs(cx - tcx) > T / 4 || Math.abs(cz - tcz) > T / 4) {
            tcx = cx; tcz = cz; trow = 0;
            Arrays.fill(tpx, 0);
        }
        if (trow >= T) return;
        long until = System.nanoTime() + 6_000_000L;
        Heightmap.Type surface = Heightmap.Type.values()[1];
        int x0 = tcx - T / 2, z0 = tcz - T / 2;
        while (trow < T && System.nanoTime() < until) {
            int z = z0 + trow;
            for (int i = 0; i < T; i++) {
                int x = x0 + i, q = trow * T + i;
                if (!w.isChunkLoaded(x >> 4, z >> 4)) { tpx[q] = 0xFF101114; theight[q] = Integer.MIN_VALUE; continue; }
                int top = w.getTopY(surface, x, z) - 1;
                theight[q] = top;
                int rgb = 0x3A3D44;
                try {
                    BlockPos p = new BlockPos(x, top, z);
                    var st = w.getBlockState(p);
                    var mc = st == null ? null : st.getMapColor(w, p);
                    if (mc != null && mc.color != 0) rgb = mc.color;
                } catch (Throwable ignored) {}
                // shade like a map: brighter if higher than the block to the north
                float f = 0.86f;
                if (trow > 0 && theight[q - T] != Integer.MIN_VALUE) {
                    int d = top - theight[q - T];
                    f = d > 0 ? 1.0f : d < 0 ? 0.72f : 0.86f;
                }
                tpx[q] = 0xFF000000 | mul(rgb, f * 0.62f);
            }
            trow++;
        }
        terrain.upload(tpx, T, T);
    }

    static int mul(int rgb, float f) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 255) * f)), g = Math.min(255, Math.round(((rgb >> 8) & 255) * f)), b = Math.min(255, Math.round((rgb & 255) * f));
        return (r << 16) | (g << 8) | b;
    }

    // ------------------------------------------------------------------ footprints
    private Foot foot(Shape s) {
        ShapeRuntime rt = s.rt;
        Voxels v = rt.vox;
        if (v == null || v.size == 0) return null;
        String key = rt.voxKey + "|" + rt.ox + "|" + rt.oz + "|" + s.color + "|" + rt.gen + "|" + (rt.paletteColors == null ? 0 : rt.paletteColors.length);
        Foot f = feet.get(s);
        if (f != null && f.key.equals(key)) return f;
        int w = v.sizeX(), h = v.sizeZ();
        if ((long) w * h > 4_000_000L) return null;
        int[] top = new int[w * h];
        int[] col = new int[w * h];
        Arrays.fill(top, Integer.MIN_VALUE);
        int base = s.color & 0xFFFFFF;
        for (int i = 0; i < v.size; i++) {
            int q = (v.z(i) - v.minZ) * w + (v.x(i) - v.minX);
            int y = v.y(i);
            if (y < top[q]) continue;
            top[q] = y;
            int t = v.tag(i);
            col[q] = t > 0 && !rt.paletteAny && rt.paletteColors != null && t - 1 < rt.paletteColors.length && rt.paletteColors[t - 1] != 0 ? rt.paletteColors[t - 1] : base;
        }
        int sy = Math.max(1, v.sizeY() - 1);
        int[] px = new int[w * h];
        boolean[] mask = new boolean[w * h];
        for (int q = 0; q < px.length; q++) {
            if (top[q] == Integer.MIN_VALUE) continue;
            mask[q] = true;
            float k = 0.6f + 0.4f * (top[q] - v.minY) / (float) sy;
            px[q] = 0xE0000000 | mul(col[q], k);
        }
        if (f != null) f.tex.close();
        DynTex tex = new DynTex("planner_shape");
        tex.upload(px, w, h);
        f = new Foot(key, tex, rt.ox + v.minX, rt.oz + v.minZ, w, h, mask);
        feet.put(s, f);
        return f;
    }

    private Shape shapeAt(double mx, double my) {
        double wx = wx(mx), wz = wz(my);
        Shape best = null;
        long bestArea = Long.MAX_VALUE;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.inThisDim(s) || !s.visible) continue;
            Foot f = feet.get(s);
            if (f == null) continue;
            int ix = (int) Math.floor(wx) - f.x0, iz = (int) Math.floor(wz) - f.z0;
            if (ix < 0 || iz < 0 || ix >= f.w || iz >= f.h) continue;
            // a click near the footprint counts too, so thin shapes can be grabbed
            boolean hit = f.mask[iz * f.w + ix];
            if (!hit) for (int d = 1; d <= 2 && !hit; d++)
                for (int[] o : new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}}) {
                    int a = ix + o[0], b = iz + o[1];
                    if (a >= 0 && b >= 0 && a < f.w && b < f.h && f.mask[b * f.w + a]) { hit = true; break; }
                }
            if (!hit) continue;
            long area = (long) f.w * f.h;
            if (s == ShapeManager.selected()) area = -1;
            if (area < bestArea) { bestArea = area; best = s; }
        }
        return best;
    }

    // ------------------------------------------------------------------ rendering
    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        tickTerrain();
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.MAP, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, "Planner", px + 24, py + 8, WHITE);
        Ui.text(c, "drag shapes to move them  ·  wheel = zoom  ·  drag the map to look around", px + 24 + Ui.width("Planner") + 8, py + 8, TEXT_MUTED);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));

        c.fill(mx0, my0, mx0 + mw, my0 + mh, a(INPUT_BG));
        c.enableScissor(mx0, my0, mx0 + mw, my0 + mh);
        double s = scale();
        if (terrain.ready()) terrain.draw(c, (float) sx(tcx - T / 2), (float) sy(tcz - T / 2), (float) (T * s), (float) (T * s));
        drawGrid(c, s);
        drawZones(c, s);
        String dim = ShapeManager.currentDim();
        Shape sel = ShapeManager.selected();
        for (Shape sh : ShapeManager.shapes) {
            if (!sh.dim.equals(dim) || !sh.visible) continue;
            Foot f = foot(sh);
            if (f == null) continue;
            int ox = sh == drag ? dragDX : 0, oz = sh == drag ? dragDZ : 0;
            float fx = (float) sx(f.x0 + ox), fz = (float) sy(f.z0 + oz);
            f.tex.draw(c, fx, fz, (float) (f.w * s), (float) (f.h * s));
            if (sh == sel || sh == drag) outline(c, (int) fx - 1, (int) fz - 1, (int) Math.ceil(f.w * s) + 2, (int) Math.ceil(f.h * s) + 2, a(ACCENT));
            if (f.w * s > Ui.width(sh.name) + 6 && f.h * s > 12)
                Ui.text(c, sh.name, (int) fx + 3, (int) fz + 3, sh == sel ? WHITE : TEXT);
        }
        drawMeasures(c);
        drawNotes(c);
        drawPlayer(c);
        c.disableScissor();
        // compass + scale
        Ui.text(c, "N ↑", mx0 + 6, my0 + 6, TEXT_DIM);
        int bar = (int) Math.round(16 * s);
        String bl = "16 blocks";
        if (bar < 30) { bar = (int) Math.round(64 * s); bl = "64 blocks"; }
        if (bar > 160) { bar = (int) Math.round(4 * s); bl = "4 blocks"; }
        int sbx = mx0 + mw - bar - 10, sby = my0 + mh - 12;
        c.fill(sbx, sby, sbx + bar, sby + 2, a(TEXT_DIM));
        Ui.textRight(c, bl, sbx - 6, sby - 3, TEXT_DIM);
        Ui.box(c, mx0, my0, mw, mh, 0, a(PANEL_BORDER));

        Object hover = null;
        String tip = null;
        for (W w : buttons) {
            boolean hv = w.over(mx, my);
            if (hv) { hover = w; tip = w.tip; }
            w.render(c, mx, my, hv);
        }
        if (tip == null && inMap(mx, my)) {
            int wx = (int) Math.floor(wx(mx)), wz = (int) Math.floor(wz(my));
            StringBuilder sb = new StringBuilder("X " + wx + "  Z " + wz);
            Shape h = drag != null ? drag : shapeAt(mx, my);
            if (h != null) {
                sb.append("  ·  ").append(h.name);
                if (drag != null) sb.append("  →  ").append(drag.x + dragDX).append(" ").append(drag.y).append(" ").append(drag.z + dragDZ);
                else if (h.locked) sb.append("  (locked)");
                hover = h;
            }
            Plan.Zone z = zoneAt2(wx + 0.5, wz + 0.5);
            if (z != null) sb.append("  ·  zone ").append(z.name).append(z.owner == null || z.owner.isEmpty() ? "" : " (" + z.owner + ")");
            String note = noteAt(mx, my);
            if (note != null) sb.append("  ·  note: ").append(note);
            tip = sb.toString();
        }
        int sy2 = py + ph - 38;
        Ui.text(c, Ui.fit(tip == null ? zoomLabel() : tip, pw - 14), px + 8, sy2 + 2, tip != null ? ACCENT_LIGHT : TEXT_DIM);
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    private String zoomLabel() { return "Zoom " + (scale() >= 1 ? (int) scale() + " px per block" : "1 px = " + Math.round(1 / scale()) + " blocks") + "  ·  " + ShapeManager.currentDim().replace("minecraft:", ""); }

    private boolean inMap(double mx, double my) { return mx >= mx0 && mx < mx0 + mw && my >= my0 && my < my0 + mh; }

    private static void outline(DrawContext c, int x, int y, int w, int h, int col) {
        c.fill(x, y, x + w, y + 1, col);
        c.fill(x, y + h - 1, x + w, y + h, col);
        c.fill(x, y, x + 1, y + h, col);
        c.fill(x + w - 1, y, x + w, y + h, col);
    }

    private void drawGrid(DrawContext c, double s) {
        int step = s >= 2 ? 16 : s >= 0.75 ? 64 : 512;
        int col = a(PANEL_BORDER, s >= 2 ? 0x70 : 0x90);
        double x0 = wx(mx0), x1 = wx(mx0 + mw), z0 = wz(my0), z1 = wz(my0 + mh);
        for (long gx = (long) Math.floor(x0 / step) * step; gx <= x1; gx += step) {
            int X = (int) sx(gx);
            c.fill(X, my0, X + 1, my0 + mh, gx % 512 == 0 ? a(LINE_B, 0x80) : col);
        }
        for (long gz = (long) Math.floor(z0 / step) * step; gz <= z1; gz += step) {
            int Z = (int) sy(gz);
            c.fill(mx0, Z, mx0 + mw, Z + 1, gz % 512 == 0 ? a(LINE_B, 0x80) : col);
        }
    }

    private Plan.Zone zoneAt2(double x, double z) {
        String dim = ShapeManager.currentDim();
        for (Plan.Zone q : Plan.zones) if (q.dim.equals(dim) && x >= q.x0 && x < q.x1 + 1 && z >= q.z0 && z < q.z1 + 1) return q;
        return null;
    }

    private void drawZones(DrawContext c, double s) {
        String dim = ShapeManager.currentDim();
        for (Plan.Zone z : Plan.zones) {
            if (!z.dim.equals(dim)) continue;
            int x = (int) sx(z.x0), y = (int) sy(z.z0), x2 = (int) sx(z.x1 + 1), y2 = (int) sy(z.z1 + 1);
            c.fill(x, y, x2, y2, a(z.color, 0x2C));
            outline(c, x, y, x2 - x, y2 - y, a(z.color, 0xD0));
            String label = z.name + (z.owner == null || z.owner.isEmpty() ? "" : " · " + z.owner);
            if (x2 - x > 30) Ui.text(c, Ui.fit(label, x2 - x - 6), x + 3, y2 - 11, z.color);
        }
    }

    private void drawMeasures(DrawContext c) {
        String dim = ShapeManager.currentDim();
        for (Plan.Measure m : Plan.measures) {
            if (!m.dim.equals(dim)) continue;
            line(c, sx(m.a[0] + 0.5), sy(m.a[2] + 0.5), sx(m.b[0] + 0.5), sy(m.b[2] + 0.5), a(CONFLICT));
            String l = String.format(Locale.US, "%.1f", m.length());
            Ui.text(c, l, (int) ((sx(m.a[0]) + sx(m.b[0])) / 2) + 3, (int) ((sy(m.a[2]) + sy(m.b[2])) / 2) - 4, CONFLICT);
        }
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        if (a != null) dot(c, sx(a[0] + 0.5), sy(a[2] + 0.5), 3, a(GOOD));
        if (b != null) dot(c, sx(b[0] + 0.5), sy(b[2] + 0.5), 3, a(DANGER));
        if (a != null && b != null) line(c, sx(a[0] + 0.5), sy(a[2] + 0.5), sx(b[0] + 0.5), sy(b[2] + 0.5), a(WHITE, 0xA0));
    }

    private void drawNotes(DrawContext c) {
        String dim = ShapeManager.currentDim();
        for (Plan.Note n : Plan.notes) {
            if (!n.dim.equals(dim)) continue;
            dot(c, sx(n.x + 0.5), sy(n.z + 0.5), 2, a(n.color));
        }
    }

    private String noteAt(double mx, double my) {
        String dim = ShapeManager.currentDim();
        for (Plan.Note n : Plan.notes)
            if (n.dim.equals(dim) && Math.abs(sx(n.x + 0.5) - mx) <= 4 && Math.abs(sy(n.z + 0.5) - my) <= 4) return n.text;
        return null;
    }

    private void drawPlayer(DrawContext c) {
        if (client.player == null) return;
        double x = sx(client.player.getX()), y = sy(client.player.getZ());
        float yaw = client.gameRenderer.getCamera().getYaw();
        double dx = -Math.sin(Math.toRadians(yaw)), dz = Math.cos(Math.toRadians(yaw));
        line(c, x, y, x + dx * 10, y + dz * 10, a(WHITE));
        dot(c, x, y, 3, a(BG));
        dot(c, x, y, 2, a(WHITE));
    }

    private static void dot(DrawContext c, double x, double y, int r, int col) {
        int X = (int) Math.round(x), Y = (int) Math.round(y);
        c.fill(X - r, Y - r, X + r + 1, Y + r + 1, col);
    }

    private static void line(DrawContext c, double x0, double y0, double x1, double y1, int col) {
        double len = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        int n = (int) Math.min(4000, Math.ceil(len));
        for (int i = 0; i <= n; i++) {
            double t = n == 0 ? 0 : i / (double) n;
            int X = (int) Math.round(x0 + (x1 - x0) * t), Y = (int) Math.round(y0 + (y1 - y0) * t);
            c.fill(X, Y, X + 1, Y + 1, col);
        }
    }

    // ------------------------------------------------------------------ input
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (W w : buttons) if (w.over(mx, my) && w.click(mx, my, button)) return true;
        if (!inMap(mx, my)) return super.mouseClicked(mx, my, button);
        if (button == 0) {
            Shape s = shapeAt(mx, my);
            if (s != null) {
                ShapeManager.select(ShapeManager.shapes.indexOf(s));
                Sounds.click();
                if (s.locked) { Stats.toast(s.name + " is locked"); return true; }
                drag = s;
                dragStartX = wx(mx);
                dragStartZ = wz(my);
                dragDX = dragDZ = 0;
                return true;
            }
        }
        panning = true;
        panLastX = mx;
        panLastY = my;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (drag != null) {
            int step = Settings.snapMoves ? Math.max(1, Settings.snapGrid) : 1;
            dragDX = (int) Math.round((wx(mx) - dragStartX) / step) * step;
            dragDZ = (int) Math.round((wz(my) - dragStartZ) / step) * step;
            return true;
        }
        if (panning) {
            camX -= (mx - panLastX) / scale();
            camZ -= (my - panLastY) / scale();
            panLastX = mx;
            panLastY = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (drag != null) {
            if (dragDX != 0 || dragDZ != 0) {
                drag.x += dragDX;
                drag.z += dragDZ;
                ShapeManager.changed(drag, true);
                Stats.toast("Moved " + drag.name + " to " + drag.x + " " + drag.y + " " + drag.z);
            }
            drag = null;
            dragDX = dragDZ = 0;
            return true;
        }
        panning = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (!inMap(mx, my) || v == 0) return true;
        double wx = wx(mx), wz = wz(my);
        zoom = Math.max(0, Math.min(ZOOMS.length - 1, zoom + (v > 0 ? 1 : -1)));
        // keep the point under the mouse in place
        camX = wx - (mx - mx0 - mw / 2.0) / scale();
        camZ = wz - (my - my0 - mh / 2.0) / scale();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { close(); return true; }
        if (key == 67) { centerOnMe(); return true; }                 // C
        if (key == 82) { turnSelected(); return true; }               // R
        Shape s = ShapeManager.selected();
        int step = Settings.snapMoves ? Math.max(1, Settings.snapGrid) : (mods & 1) != 0 ? 8 : 1;
        int dx = key == 262 ? 1 : key == 263 ? -1 : 0, dz = key == 264 ? 1 : key == 265 ? -1 : 0;   // arrows
        if ((dx != 0 || dz != 0) && movable(s)) {
            s.x += dx * step;
            s.z += dz * step;
            ShapeManager.changed(s, true);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
