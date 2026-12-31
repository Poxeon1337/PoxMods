package dev.poxshapes.ui;

import dev.poxshapes.Details;
import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.Stats;
import dev.poxshapes.creative.Builds;
import dev.poxshapes.creative.Changes;
import dev.poxshapes.render.Timelapse;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;

import java.util.List;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Plays how a build grows while the camera flies around it (for videos, or just to look at). Nothing is built: it is only
 * on the own screen, in Survival and on servers too. Bar and panel go away while the mouse rests.
 */
public class TimelapseScreen extends Screen {
    static final String[] CAMERAS = {"Round the build", "Half a round", "Rise up", "Fly over", "From here", "Fly yourself"};
    static final String[] PLACES = {"In its place", "Beside it", "High above"};
    private static final double HOLD = 4;        // seconds the finished build is shown

    private static int place = -1;
    private static boolean open = true;

    private final Screen parent;
    private final Changes blocks;
    private final List<Details.Place> details;
    private final String name;
    private final int standing;
    private final Panel panel = new Panel();
    private Timelapse show;
    private FlyCam cam;
    private double time, startYaw, grown;
    private double homeX, homeY, homeZ, freeYaw, freePitch;
    private boolean playing = true, dragging, seeking;
    private long last, moved = System.currentTimeMillis();
    private double lastMx, lastMy;

    private TimelapseScreen(Screen parent, String name, Changes blocks, List<Details.Place> details) {
        super(Text.literal("Time-lapse"));
        this.parent = parent;
        this.name = name;
        this.blocks = blocks;
        this.details = details;
        MinecraftClient mc = MinecraftClient.getInstance();
        BlockPos.Mutable p = new BlockPos.Mutable();
        int same = 0;
        for (var e : blocks.blocks.long2ObjectEntrySet()) if (mc.world.getBlockState(p.set(e.getLongKey())).getBlock() == e.getValue().getBlock()) same++;
        standing = (int) (100L * same / Math.max(1, blocks.size()));
        place = standing > 15 ? 1 : 0;            // what is built already would hide it
    }

    /** A guide that stands in the world. */
    public static void open(Screen parent, Shape s) {
        if (s == null) { Stats.toast("Select a shape or blueprint first"); return; }
        BlockState one = Builds.hand();
        Changes c = Builds.of(s, one != null ? one : Blocks.STONE_BRICKS.getDefaultState());
        start(parent, s.name, c, Details.of(s));
    }

    /** A saved blueprint, on the block you look at. */
    public static void open(Screen parent, String blueprint) {
        Blueprint b = Blueprint.get(blueprint);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (b == null || mc.player == null) { Stats.toast("Blueprint not found"); return; }
        int[] a = ShapeManager.crosshairBlock();
        int x = a != null ? a[0] : (int) Math.floor(mc.player.getX()), y = a != null ? a[1] + 1 : (int) Math.floor(mc.player.getY()), z = a != null ? a[2] : (int) Math.floor(mc.player.getZ());
        start(parent, b.name, Builds.blueprint(b, x, y, z, 0), Details.of(b, x, y, z, 0, false, false));
    }

    private static void start(Screen parent, String name, Changes c, List<Details.Place> d) {
        c.blocks.values().removeIf(BlockState::isAir);
        if (c.isEmpty()) { Stats.toast("It has no blocks"); return; }
        if (c.size() > 600_000) { Stats.toast("Too big for a time-lapse (" + Ui.num(c.size()) + " blocks, max 600,000)"); return; }
        MinecraftClient.getInstance().setScreen(new TimelapseScreen(parent, name, c, d));
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        if (cam == null) {
            cam = FlyCam.open(client, true);
            startYaw = cam.yaw;
            homeX = cam.x; homeY = cam.y; homeZ = cam.z;
            freeYaw = cam.yaw; freePitch = cam.pitch;
        }
        if (show == null) load();
        last = System.nanoTime();
        rows();
    }

    private void load() {
        double was = show == null ? 0 : time;
        if (show != null) show.close();
        show = new Timelapse(blocks.blocks, details, Settings.lapseOrder, startYaw);
        Timelapse.active = show;
        time = was;
        grown = show.box[1];
        where();
    }

    private void where() {
        int[] b = show.box;
        show.dx = show.dy = show.dz = 0;
        if (place == 1) {
            // to the right of the view
            double r = Math.toRadians(startYaw);
            double rx = -Math.cos(r), rz = -Math.sin(r);
            if (Math.abs(rx) > Math.abs(rz)) show.dx = (int) Math.signum(rx) * (b[3] - b[0] + 9); else show.dz = (int) Math.signum(rz) * (b[5] - b[2] + 9);
        } else if (place == 2) show.dy = Math.max(20, b[4] - b[1] + 12);
    }

    private void rows() {
        panel.clear();
        panel.bounds(6, 6, Math.max(150, Math.min(196, width / 3)), Math.min(height - 44, 178));
        panel.header("Time-lapse");
        panel.add(new Dropdown("Camera", () -> CAMERAS, () -> Settings.lapseCamera, i -> { Settings.lapseCamera = i; freeYaw = cam.yaw; freePitch = cam.pitch; keep(); }).tip("How the camera moves. Fly yourself: W A S D, hold the mouse to look"), 16);
        panel.add(new Dropdown("Order", () -> Timelapse.ORDERS, () -> Settings.lapseOrder, i -> { Settings.lapseOrder = i; keep(); load(); }).tip("Which blocks come first"), 16);
        panel.add(new Slider("Takes", () -> Settings.lapseSeconds, v -> { double p = time / Settings.lapseSeconds; Settings.lapseSeconds = (float) v; time = p * v; keep(); }, 3, 120, 1, d -> Math.round(d) + " s").tip("Seconds until it stands"), 16);
        panel.add(new Slider("Rounds", () -> Settings.lapseRounds, v -> { Settings.lapseRounds = (float) v; keep(); }, -4, 4, 0.25, d -> String.format(java.util.Locale.ROOT, "%.2f", d)).tip("How often the camera goes round (minus: the other way)"), 16);
        panel.add(new Slider("Distance", () -> Settings.lapseFar, v -> { Settings.lapseFar = (float) v; keep(); }, 0.4, 3, 0.05, d -> Math.round(d * 100) + " %").tip("How far away the camera is  [wheel]"), 16);
        panel.add(new Dropdown("Where", () -> PLACES, () -> place, i -> { place = i; where(); }).tip(standing > 0 ? standing + " % of it stands there already and would hide it" : "Where it is shown"), 16);
        panel.add(new Toggle("Again and again", () -> Settings.lapseLoop, v -> { Settings.lapseLoop = v; keep(); }).tip("Starts over at the end"), 16);
        panel.row(16, new Btn("Restart", () -> { time = 0; playing = true; lift = Double.NaN; }).tip("From the start  [R]"), new Btn("Done", this::close).tip("Esc"));
    }

    private static void keep() { ShapeManager.markDirty(); }

    // ================================================================== the camera
    private void camera(double dt) {
        int[] b = show.box;
        double cx = (b[0] + b[3] + 1) / 2.0 + show.dx, cz = (b[2] + b[5] + 1) / 2.0 + show.dz, by = b[1] + show.dy;
        double w = Math.hypot(b[3] - b[0] + 1, b[5] - b[2] + 1) / 2, tall = b[4] - b[1] + 1;
        // the look follows the growing build
        double top = Math.max(show.top() - by + 1, Math.min(tall, 4));
        grown += ((by + top) - grown) * Math.min(1, dt * 1.6);
        double seen = grown - by, fov = Math.toRadians(client.options.getFov().getValue()) / 2, side = Math.atan(Math.tan(fov) * width / (double) height);
        double far = (Math.max(w / Math.tan(side) + w * 0.5, tall * 0.62 / Math.tan(fov) + w * 0.6) + 2) * Settings.lapseFar;
        double c = Math.min(1, time / (Settings.lapseSeconds + HOLD));
        double a0 = Math.toRadians(startYaw) + Math.PI, ty = by + Math.min(tall * 0.5, seen * 0.55), x, y, z;
        switch (Settings.lapseCamera) {
            case 1, 0, 2 -> {
                double turn = Settings.lapseCamera == 0 ? 2 * Math.PI * Settings.lapseRounds * c : Settings.lapseCamera == 1 ? Math.PI * (Settings.lapseRounds < 0 ? -0.95 : 0.95) * (c - 0.5) : 0.25 * (c - 0.5);
                double up = Math.toRadians(Settings.lapseCamera == 2 ? 4 + 44 * smooth(c) : 10 + 20 * smooth(c));
                double a = a0 + turn;
                x = cx - Math.sin(a) * Math.cos(up) * far; z = cz + Math.cos(a) * Math.cos(up) * far; y = ty + Math.sin(up) * far;
            }
            case 3 -> {
                double q = 1 - 2 * smooth(c);
                x = cx - Math.sin(a0) * far * q * 1.05; z = cz + Math.cos(a0) * far * q * 1.05;
                y = by + tall * 0.4 + (tall * 0.75 + w * 0.7 + 6) * Math.sin(Math.PI * c) + 3;
            }
            case 4 -> { x = homeX; y = homeY + cam.eye; z = homeZ; }
            default -> { free(dt); return; }
        }
        if (Settings.lapseCamera != 4) y = Math.max(y, clear(x, z, y) + 1.6);
        double dx = cx - x, dz = cz - z;
        if (Double.isNaN(lift)) lift = y;
        lift += (y - lift) * Math.min(1, dt * 3);
        double yy = Settings.lapseCamera == 4 ? y : lift;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = MathHelper.clamp((float) Math.toDegrees(-Math.atan2(ty - yy, Math.hypot(dx, dz))), -89f, 89f);
        cam.put(x, yy - cam.eye, z, yaw, pitch);
        freeYaw = yaw; freePitch = pitch;
    }

    private double lift = Double.NaN;

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    /** The camera stays above the ground. */
    private double clear(double x, double z, double y) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (client.world == null || !client.world.isChunkLoaded(bx >> 4, bz >> 4)) return -1e9;
        int t = client.world.getTopY(Heightmap.Type.MOTION_BLOCKING, bx, bz);
        return t > y + 24 ? -1e9 : t;            // under a roof or in a cave: leave it
    }

    private void free(double dt) {
        long win = client.getWindow().getHandle();
        double f = 0, s = 0, u = 0;
        if (InputUtil.isKeyPressed(win, 87)) f++;
        if (InputUtil.isKeyPressed(win, 83)) f--;
        if (InputUtil.isKeyPressed(win, 65)) s--;
        if (InputUtil.isKeyPressed(win, 68)) s++;
        if (InputUtil.isKeyPressed(win, 69)) u++;
        if (InputUtil.isKeyPressed(win, 81)) u--;
        double v = Settings.liveSpeed * (InputUtil.isKeyPressed(win, 341) ? Settings.liveFast : 1) * dt, r = Math.toRadians(freeYaw);
        cam.put(cam.x + (-Math.sin(r) * f - Math.cos(r) * s) * v, cam.y + u * v, cam.z + (Math.cos(r) * f - Math.sin(r) * s) * v, (float) freeYaw, (float) freePitch);
    }

    // ================================================================== frame
    @Override public void renderBackground(DrawContext c, int mx, int my, float delta) { }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        if (cam == null || show == null) return;
        cam.hold(client);
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        if (!show.ready()) {
            show.prepare(14_000_000L);
            grown = show.box[1];
            camera(1);
            int w = 160, x = (width - w) / 2, y = height / 2 - 12;
            Ui.box(c, x, y, w, 24, a(PANEL, 0xF2), a(PANEL_BORDER));
            Ui.textCentered(c, "Preparing " + Ui.num(show.size) + " blocks", width / 2, y + 4, TEXT);
            c.fill(x + 6, y + 16, x + 6 + (int) ((w - 12) * show.prepared()), y + 19, a(ACCENT));
            c.fill(x + 6 + (int) ((w - 12) * show.prepared()), y + 16, x + w - 6, y + 19, a(PANEL_BORDER));
            return;
        }
        double all = Settings.lapseSeconds + HOLD;
        if (playing && !seeking) {
            time += dt;
            if (time >= all) { if (Settings.lapseLoop) time = 0; else { time = all; playing = false; moved = System.currentTimeMillis(); } }
        }
        show.at = time;
        show.length = Settings.lapseSeconds;
        camera(dt);
        boolean bar = System.currentTimeMillis() - moved < 2200 || !playing || seeking || panel.overlayOpen() || open && panel.inside(mx, my);
        if (!bar) return;
        if (open) {
            W hov = panel.render(c, mx, my, true);
            panel.renderOverlay(c, mx, my, height);
            if (hov != null && hov.tip != null && Settings.tooltips && !panel.overlayOpen()) {
                int tw = Math.min(200, width - panel.x - panel.w - 16), ty = Math.min(hov.y, height - 60), i = 0;
                List<String> l = Ui.wrap(hov.tip, tw - 10);
                Ui.box(c, panel.x + panel.w + 4, ty, tw, l.size() * 10 + 8, a(BG), a(ACCENT));
                for (String t : l) Ui.text(c, t, panel.x + panel.w + 9, ty + 5 + 10 * i++, TEXT);
            }
        }
        int[] r = barRect();
        Ui.box(c, r[0], r[1], r[2], r[3], a(PANEL, 0xF2), a(PANEL_BORDER));
        Ui.icon(c, playing ? Icon.PAUSE : Icon.PLAY, r[0] + 5, r[1] + 5, 11, WHITE, ACCENT);
        int x0 = r[0] + 22, x1 = r[0] + r[2] - 62, y = r[1] + 9;
        c.fill(x0, y, x1, y + 3, a(PANEL_BORDER));
        c.fill(x0, y, x0 + (int) ((x1 - x0) * time / all), y + 3, a(ACCENT));
        int kx = x0 + (int) ((x1 - x0) * time / all);
        c.fill(kx - 1, y - 3, kx + 2, y + 6, a(WHITE));
        int fin = x0 + (int) ((x1 - x0) * Settings.lapseSeconds / all);
        c.fill(fin, y - 2, fin + 1, y + 5, a(TEXT_MUTED));
        Ui.textRight(c, String.format(java.util.Locale.ROOT, "%.0f / %.0f s", time, all), r[0] + r[2] - 6, r[1] + 7, TEXT_DIM);
        String h = "Space: pause  \u00b7  Arrows: back and on  \u00b7  R: from the start  \u00b7  Wheel: distance  \u00b7  H: hide this  \u00b7  Esc: done";
        Ui.textCentered(c, Ui.fit(h, width - 20), width / 2, r[1] - 11, a(TEXT_DIM));
    }

    private int[] barRect() { int w = Math.min(420, width - 20); return new int[]{(width - w) / 2, height - 28, w, 21}; }

    private void seek(double mx) {
        int[] r = barRect();
        int x0 = r[0] + 22, x1 = r[0] + r[2] - 62;
        time = Math.max(0, Math.min(1, (mx - x0) / (x1 - x0))) * (Settings.lapseSeconds + HOLD);
        grown = show.top();
        lift = Double.NaN;
    }

    // ================================================================== input
    @Override public void mouseMoved(double mx, double my) { if (Math.abs(mx - lastMx) + Math.abs(my - lastMy) > 1) { moved = System.currentTimeMillis(); lastMx = mx; lastMy = my; } }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        moved = System.currentTimeMillis();
        if (open && (panel.overlayOpen() || panel.inside(mx, my)) && panel.click(mx, my, button)) return true;
        int[] r = barRect();
        if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
            if (mx < r[0] + 20) toggle();
            else if (mx < r[0] + r[2] - 58) { seeking = true; seek(mx); }
            return true;
        }
        dragging = true;
        lastMx = mx; lastMy = my;
        return true;
    }

    private void toggle() {
        if (!playing && time >= Settings.lapseSeconds + HOLD) time = 0;
        playing = !playing;
        Sounds.click();
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        moved = System.currentTimeMillis();
        panel.drag(mx, my);
        if (seeking) { seek(mx); return true; }
        if (dragging) {
            if (Settings.lapseCamera == 5) { freeYaw += dx * 0.35; freePitch = Math.max(-89, Math.min(89, freePitch + dy * 0.35)); }
            else if (Settings.lapseCamera != 4) startYaw += dx * 0.4;         // look at it from another side
        }
        lastMx = mx; lastMy = my;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        panel.release();
        dragging = seeking = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (open && (panel.overlayOpen() || panel.inside(mx, my))) return panel.scroll(mx, my, v);
        Settings.lapseFar = (float) Math.max(0.4, Math.min(3, Settings.lapseFar * Math.pow(0.92, v)));
        keep();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (panel.key(key, mods)) return true;
        switch (key) {
            case 256 -> close();
            case 32 -> toggle();
            case 82 -> { time = 0; playing = true; lift = Double.NaN; }        // R
            case 72 -> { open = !open; moved = open ? System.currentTimeMillis() : 0; }   // H
            case 263 -> { time = Math.max(0, time - 2); grown = show.top(); }
            case 262 -> time = Math.min(Settings.lapseSeconds + HOLD, time + 2);
            default -> { }
        }
        return true;
    }

    @Override
    public void close() {
        end();
        client.setScreen(parent);
    }

    private void end() {
        if (show != null) { show.close(); show = null; }
        if (cam != null) { cam.close(client); cam = null; }
        ShapeManager.save();
    }

    @Override public void removed() { end(); }
}
