package dev.poxshapes.ui;

import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.Locale;

import static dev.poxshapes.ui.Theme.*;

/** Drag the HUD anywhere. Arrow keys nudge, mouse wheel scales, R resets, Esc / Done closes. */
public class HudEditScreen extends Screen {
    private static final int SNAP = 6;

    private final Screen parent;
    private boolean dragging;
    private double grabX, grabY;
    private int[] box = {0, 0, 0, 0};
    private boolean snapX, snapY, snapCX, snapCY;
    private Widgets.Btn done, reset;
    private boolean lastHover;

    public HudEditScreen(Screen parent) {
        super(Text.literal("PoxShapes HUD"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        // switch to free positioning, starting where the HUD currently is
        if (Settings.hudCorner != 4) {
            int h = Hud.previewHeight();
            int[] p = Hud.position(width, height, h);
            Settings.hudCorner = 4;
            setPos(p[0], p[1], p[2], p[3]);
        }
        int bw = 70, by = height / 2 + 30;
        done = new Widgets.Btn("Done", this::close);
        done.accent();
        reset = new Widgets.Btn("Reset", this::resetPos);
        done.at(width / 2 + 2, by, bw, Widgets.ROW);
        reset.at(width / 2 - bw - 2, by, bw, Widgets.ROW);
    }

    private void resetPos() {
        Settings.hudScale = 1f;
        Settings.hudCorner = 0;
        int[] p = Hud.position(width, height, Hud.previewHeight());
        Settings.hudCorner = 4;
        setPos(p[0], p[1], p[2], p[3]);
        ShapeManager.markDirty();
    }

    /** Stores the position as fractions of the free space, so it survives window resizing. */
    private void setPos(int x, int y, int w, int h) {
        int fw = Math.max(1, width - w), fh = Math.max(1, height - h);
        Settings.hudFx = Math.max(0f, Math.min(1f, x / (float) fw));
        Settings.hudFy = Math.max(0f, Math.min(1f, y / (float) fh));
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        ShapeManager.save();
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        c.fill(0, 0, width, height, a(BG, 0x50));
        // guides while snapping
        if (dragging) {
            if (snapCX) c.fill(width / 2, 0, width / 2 + 1, height, a(ACCENT, 0x90));
            if (snapCY) c.fill(0, height / 2, width, height / 2 + 1, a(ACCENT, 0x90));
        }
        // help panel
        int pw = 250, ph = 56, px = width / 2 - pw / 2, py = height / 2 - 30;
        Ui.box(c, px, py, pw, ph, a(PANEL, 0xF0), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.textCentered(c, "MOVE HUD", width / 2, py + 7, WHITE);
        Ui.textCentered(c, "Drag it anywhere · Arrows nudge (Shift = 10)", width / 2, py + 21, TEXT_DIM);
        Ui.textCentered(c, String.format(Locale.ROOT, "Scroll on the HUD to resize · Size %.0f%%", Hud.scale() * 100), width / 2, py + 33, TEXT_DIM);
        Ui.textCentered(c, "R = reset · Esc = done", width / 2, py + 45, TEXT_MUTED);
        reset.render(c, mx, my, reset.over(mx, my) && !dragging);
        done.render(c, mx, my, done.over(mx, my) && !dragging);
        box = Hud.drawPreview(c);
        boolean hv = over(mx, my);
        if (hv != lastHover && hv) Sounds.hover();
        lastHover = hv;
        int bc = dragging ? ACCENT_LIGHT : hv ? ACCENT : TEXT_MUTED;
        c.drawBorder(box[0] - 2, box[1] - 2, box[2] + 4, box[3] + 4, a(bc));
    }

    private boolean over(double mx, double my) {
        return mx >= box[0] && mx < box[0] + box[2] && my >= box[1] && my < box[1] + box[3];
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && over(mx, my)) {
            dragging = true;
            grabX = mx - box[0];
            grabY = my - box[1];
            Sounds.click();
            return true;
        }
        return done.click(mx, my, button) || reset.click(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!dragging) return false;
        int w = box[2], h = box[3];
        int x = (int) Math.round(mx - grabX), y = (int) Math.round(my - grabY);
        x = Math.max(0, Math.min(width - w, x));
        y = Math.max(0, Math.min(height - h, y));
        snapCX = snapCY = false;
        // snap to edges (with the usual 6 px margin) and to the screen centre
        if (Math.abs(x - SNAP) <= SNAP) x = SNAP;
        if (Math.abs(x + w - (width - SNAP)) <= SNAP) x = width - SNAP - w;
        if (Math.abs(y - SNAP) <= SNAP) y = SNAP;
        if (Math.abs(y + h - (height - SNAP)) <= SNAP) y = height - SNAP - h;
        if (Math.abs(x + w / 2 - width / 2) <= SNAP) { x = width / 2 - w / 2; snapCX = true; }
        if (Math.abs(y + h / 2 - height / 2) <= SNAP) { y = height / 2 - h / 2; snapCY = true; }
        setPos(x, y, w, h);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging) { dragging = false; ShapeManager.markDirty(); }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (!over(mx, my)) return false;
        float old = Hud.scale();
        Settings.hudScale = Math.max(0.5f, Math.min(2f, Math.round((old + (v > 0 ? 0.05f : -0.05f)) * 20f) / 20f));
        // keep the panel's top-left in place
        int nw = Math.round(Hud.width() * Settings.hudScale), nh = Math.round(Hud.previewHeight() * Settings.hudScale);
        setPos(Math.min(box[0], width - nw), Math.min(box[1], height - nh), nw, nh);
        ShapeManager.markDirty();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        int step = Screen.hasShiftDown() ? 10 : 1;
        int dx = 0, dy = 0;
        switch (key) {
            case 263 -> dx = -step; // left
            case 262 -> dx = step;  // right
            case 265 -> dy = -step; // up
            case 264 -> dy = step;  // down
            case 82 -> { resetPos(); Sounds.click(); return true; } // R
            case 256, 257, 335 -> { close(); return true; }          // Esc, Enter
            default -> { return super.keyPressed(key, scan, mods); }
        }
        int x = Math.max(0, Math.min(width - box[2], box[0] + dx));
        int y = Math.max(0, Math.min(height - box[3], box[1] + dy));
        setPos(x, y, box[2], box[3]);
        ShapeManager.markDirty();
        return true;
    }
}
