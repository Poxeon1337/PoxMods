package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Check list of the selected shape (like a schematic verifier): missing blocks, wrong block types, blocks turned
 * the wrong way and blocks that should not be there - nearest first. Clicking an entry points the guide beam at it.
 */
public class CheckScreen extends Screen {
    private final Screen parent;
    private final Shape shape;
    private static int mask = 0b1110;
    private List<Problems.P> rows = new ArrayList<>();
    private final int[] counts = new int[4];
    private long rowsAt;
    private int px, py, pw, ph, ty, th;
    private double scroll;
    private final List<W> buttons = new ArrayList<>();
    private Object lastHover;
    private static final int ROW_H = 16, MAX = 1000;

    public CheckScreen(Screen parent, Shape shape) {
        super(Text.literal("Check"));
        this.parent = parent;
        this.shape = shape;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        pw = Math.min(400, width - 16);
        ph = Math.min(height - 16, 340);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        ty = py + 24 + 22 + 4;
        th = ph - (ty - py) - 40;
        buttons.clear();
        int bw = (pw - 12 - 3 * 4) / 4;
        for (int k = 0; k < 4; k++) {
            final int kk = k;
            Btn b = new Btn(() -> Problems.KIND_NAMES[kk] + " " + Ui.num(counts[kk]), () -> { mask ^= 1 << kk; rowsAt = 0; scroll = 0; });
            b.active(() -> (mask & (1 << kk)) != 0);
            b.tip("Show / hide this kind");
            buttons.add(b.at(px + 6 + k * (bw + 4), py + 26, k == 3 ? pw - 12 - 3 * (bw + 4) : bw, 18));
        }
        int by = py + ph - 22, bw2 = (pw - 12 - 8) / 3;
        buttons.add(new Btn("Beam to nearest", () -> { if (!rows.isEmpty()) { Problems.pin(shape, rows.get(0)); close(); } })
                .icon(Icon.ARROW_RIGHT).accent().enabled(() -> !rows.isEmpty())
                .tipped("Points the guide beam at the nearest entry  [" + PoxShapes.keyName(PoxShapes.NEXT_PROBLEM) + "]").at(px + 6, by, bw2, 18));
        buttons.add(new Btn("Clear beam", () -> { Problems.pin = null; }).icon(Icon.CLOSE).enabled(() -> Problems.pin != null)
                .tipped("Stop pointing at a block").at(px + 6 + bw2 + 4, by, bw2, 18));
        buttons.add(new Btn("Close", this::close).icon(Icon.CLOSE).tipped("Back  [Esc]").at(px + 6 + 2 * (bw2 + 4), by, pw - 12 - 2 * (bw2 + 4), 18));
    }

    @Override public void close() { client.setScreen(parent); }

    private List<Problems.P> visible() {
        if (System.currentTimeMillis() - rowsAt > 700) {
            java.util.Arrays.fill(counts, 0);
            rows = Problems.collect(shape, mask, MAX, counts);
            rowsAt = System.currentTimeMillis();
        }
        return rows;
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0xB0)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        List<Problems.P> l = visible();
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.SHIELD, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, "Check", px + 24, py + 8, WHITE);
        Ui.text(c, Ui.fit(shape.name, pw - 100), px + 24 + Ui.width("Check") + 8, py + 8, TEXT_DIM);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));
        Object hover = null;
        String tip = null;
        for (W w : buttons) {
            boolean hv = w.over(mx, my);
            if (hv) { hover = w; tip = w.tip; }
            w.render(c, mx, my, hv);
        }
        int max = Math.max(0, l.size() * ROW_H - th);
        scroll = Math.max(0, Math.min(max, scroll));
        c.enableScissor(px + 1, ty, px + pw - 1, ty + th);
        for (int k = 0; k < l.size(); k++) {
            Problems.P p = l.get(k);
            int ry = ty + k * ROW_H - (int) scroll;
            if (ry + ROW_H < ty || ry > ty + th) continue;
            boolean pinned = Problems.pin != null && Problems.pin[0] == p.x() && Problems.pin[1] == p.y() && Problems.pin[2] == p.z();
            boolean hv = mx >= px + 6 && mx < px + pw - 6 && my >= ry && my < ry + ROW_H && my >= ty && my < ty + th;
            if (pinned) c.fill(px + 6, ry, px + pw - 6, ry + ROW_H, a(SELECTED));
            else if (hv) c.fill(px + 6, ry, px + pw - 6, ry + ROW_H, a(ROW_HOVER));
            c.fill(px + 10, ry + 5, px + 16, ry + 11, a(Problems.KIND_COLORS[p.kind()]));
            Ui.text(c, Problems.KIND_NAMES[p.kind()], px + 22, ry + 4, hv || pinned ? WHITE : TEXT);
            String nm = p.pv() >= 0 && shape.rt.paletteNames != null && p.pv() < shape.rt.paletteNames.length ? shape.rt.paletteNames[p.pv()] : "";
            if (p.kind() == Problems.EXTRA) nm = "remove the block";
            Ui.text(c, Ui.fit(nm, pw - 260), px + 110, ry + 4, TEXT_DIM);
            Ui.textRight(c, p.x() + " " + p.y() + " " + p.z(), px + pw - 58, ry + 4, TEXT_DIM);
            Ui.textRight(c, Math.round(p.dist()) + " m", px + pw - 10, ry + 4, TEXT_MUTED);
            if (hv) { hover = "r" + k; tip = "Click: guide beam to this block"; }
        }
        c.disableScissor();
        if (l.isEmpty()) Ui.textCentered(c, mask == 0 ? "Choose what to show above" : "Nothing to fix here", px + pw / 2, ty + 20, GOOD);
        if (max > 0) {
            int bh = Math.max(10, th * th / (l.size() * ROW_H));
            int bby = ty + (int) ((th - bh) * (scroll / max));
            c.fill(px + pw - 4, bby, px + pw - 2, bby + bh, a(LINE_A));
        }
        int sy = py + ph - 38;
        c.fill(px + 6, sy - 3, px + pw - 6, sy - 2, a(PANEL_BORDER));
        String foot = tip != null ? tip : (l.size() >= MAX ? "Showing the " + MAX + " nearest" : l.size() + " entries, nearest first");
        Ui.text(c, Ui.fit(foot, pw - 14), px + 8, sy + 2, tip != null ? ACCENT_LIGHT : TEXT_DIM);
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (W w : buttons) if (w.over(mx, my) && w.click(mx, my, button)) return true;
        if (mx >= px + 6 && mx < px + pw - 6 && my >= ty && my < ty + th) {
            int k = (int) ((my - ty + scroll) / ROW_H);
            if (k >= 0 && k < rows.size()) { Problems.pin(shape, rows.get(k)); Sounds.click(); close(); }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) { scroll -= v * ROW_H; return true; }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { close(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
