package dev.poxshapes.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * A scrollable column of widgets with its own layout cursor (used by the editors' side panels).
 * Handles clicks, dragging, the mouse wheel (only on a control that was clicked), typing and open dropdowns.
 */
final class Panel {
    int x, y, w, h;
    final List<W> ws = new ArrayList<>();
    double scroll;
    int contentH;
    private int cur;
    W wheel;
    Dropdown open;
    boolean frame = true;

    void bounds(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }

    void clear() { blur(); ws.clear(); cur = 0; open = null; wheel = null; }

    int iw() { return w - 12; }

    <T extends W> T add(T wd, int height) {
        wd.at(x + 6, y + 6 + cur, iw(), height);
        ws.add(wd);
        cur += height + 3;
        contentH = cur + 8;
        return wd;
    }

    void row(int height, W... list) {
        int n = list.length, gap = 3;
        int bw = (iw() - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            int bx = x + 6 + i * (bw + gap);
            list[i].at(bx, y + 6 + cur, i == n - 1 ? x + 6 + iw() - bx : bw, height);
            ws.add(list[i]);
        }
        cur += height + 3;
        contentH = cur + 8;
    }

    void header(String t) {
        if (cur > 0) cur += 3;
        add(new Header(t), 10);
    }

    void label(Supplier<String> s, IntSupplier color) { add(new Label(s, color), 9); }

    void gap(int g) { cur += g; contentH = cur + 8; }

    // ------------------------------------------------------------------ frame
    private void place() {
        double max = Math.max(0, contentH - h);
        scroll = Math.max(0, Math.min(max, scroll));
        for (W wd : ws) wd.y = wd.baseY - (int) scroll;
    }

    boolean inside(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    W render(DrawContext c, int mx, int my, boolean allowHover) {
        place();
        if (frame) Ui.box(c, x, y, w, h, a(PANEL, 0xF2), a(PANEL_BORDER));
        W hovered = null;
        boolean overlay = open != null && open.open && open.overOverlay(mx, my);
        c.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        for (W wd : ws) {
            if (wd.y + wd.h < y || wd.y > y + h) continue;
            boolean hv = allowHover && !overlay && inside(mx, my) && wd.over(mx, my);
            if (hv) hovered = wd;
            wd.render(c, mx, my, hv);
        }
        c.disableScissor();
        double max = Math.max(0, contentH - h);
        if (max > 0) {
            int th = Math.max(10, (int) (h * (h / (double) contentH)));
            int ty = y + (int) ((h - th) * (scroll / max));
            c.fill(x + w - 3, ty, x + w - 1, ty + th, a(LINE_A));
        }
        return hovered;
    }

    void renderOverlay(DrawContext c, int mx, int my, int screenH) {
        if (open == null || !open.open) { open = null; return; }
        Dropdown.viewTop = 4;
        Dropdown.viewBottom = screenH - 4;
        c.getMatrices().push();
        c.getMatrices().translate(0f, 0f, 300f);
        open.renderOverlay(c, mx, my);
        c.getMatrices().pop();
    }

    // ------------------------------------------------------------------ input
    /** @return true if the click was used (also when it only closed a dropdown) */
    boolean click(double mx, double my, int b) {
        if (open != null && open.open) {
            Dropdown dd = open;
            if (dd.overOverlay(mx, my)) dd.clickOverlay(mx, my);
            else if (!(dd.over(mx, my) && dd.click(mx, my, b))) dd.open = false;
            if (!dd.open) open = null;
            return true;
        }
        place();
        for (W wd : new ArrayList<>(ws)) if (wd.focused() && !wd.over(mx, my)) wd.blur();
        wheel = null;
        if (!inside(mx, my)) return false;
        for (W wd : new ArrayList<>(ws)) {
            if (wd.y + wd.h < y || wd.y > y + h) continue;
            if (wd.over(mx, my) && wd.click(mx, my, b)) {
                if (wd instanceof Dropdown dd && dd.open) open = dd;
                if (wd instanceof Num || wd instanceof Slider) wheel = wd;
                return true;
            }
        }
        return true;   // a click on the panel never reaches the world / view behind it
    }

    boolean overlayOpen() { return open != null && open.open; }

    void drag(double mx, double my) { for (W wd : ws) wd.drag(mx, my); }

    void release() { for (W wd : ws) wd.release(); }

    boolean scroll(double mx, double my, double amount) {
        if (open != null && open.open) { open.scrollOverlay(amount); return true; }
        if (!inside(mx, my)) return false;
        if (wheel != null && wheel.over(mx, my) && wheel.scroll(mx, my, amount)) return true;
        scroll -= amount * 14;
        return true;
    }

    boolean key(int key, int mods) {
        if (key == 256 && open != null) { open.open = false; open = null; return true; }
        for (W wd : ws) if (wd.focused() && wd.key(key, mods)) return true;
        return false;
    }

    boolean chr(char ch) {
        for (W wd : ws) if (wd.focused() && wd.chr(ch)) return true;
        return false;
    }

    boolean typing() {
        for (W wd : ws) if (wd.focused()) return true;
        return false;
    }

    void blur() { for (W wd : ws) wd.blur(); }
}
