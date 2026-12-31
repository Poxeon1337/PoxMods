package dev.poxshapes.ui;

import dev.poxshapes.Settings;
import dev.poxshapes.Sounds;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.Locale;
import java.util.function.*;

import static dev.poxshapes.ui.Theme.*;

/** Small Keyscope-styled widget kit (own widgets, so the look is fully under our control). */
public final class Widgets {
    private Widgets() {}

    public static final int ROW = 18;

    static final int GLFW_ENTER = 257, GLFW_KP_ENTER = 335, GLFW_ESCAPE = 256, GLFW_BACKSPACE = 259, GLFW_DELETE = 261,
            GLFW_A = 65, GLFW_UP = 265, GLFW_DOWN = 264;

    public abstract static class W {
        public int x, y, w, h;
        public String tip;
        /** Set by the screen after a click: only an armed control reacts to the mouse wheel. */
        public boolean armed;
        /** Position in the scrollable content; {@link #y} = baseY - scroll. */
        public int baseY;

        public boolean over(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
        public abstract void render(DrawContext c, int mx, int my, boolean hover);
        public boolean click(double mx, double my, int button) { return false; }
        public void drag(double mx, double my) {}
        public void release() {}
        public boolean scroll(double mx, double my, double amount) { return false; }
        public boolean key(int key, int mods) { return false; }
        public boolean chr(char ch) { return false; }
        public boolean focused() { return false; }
        public void blur() {}
        /** Identifies the hovered sub-part, for hover sounds. */
        public Object hoverId(double mx, double my) { return over(mx, my) ? this : null; }
        /** What it does; "[not set]" of a key that has none is left out. */
        public W tip(String t) { this.tip = t == null ? null : t.replace("  [not set]", ""); return this; }
        W at(int x, int y, int w, int h) { this.x = x; this.y = y; this.baseY = y; this.w = w; this.h = h; return this; }
    }

    static int labelWidth(int w) { return Math.max(70, (int) (w * 0.42)); }

    static double mult() {
        if (Screen.hasShiftDown()) return 10;
        if (Screen.hasControlDown()) return 0.5;
        return 1;
    }

    // ------------------------------------------------------------------ header & labels
    public static final class Header extends W {
        final String text;
        public Header(String text) { this.text = text; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) { Ui.header(c, text, x, y + 2, w); }
    }

    public static final class Label extends W {
        final Supplier<String> text; final IntSupplier color;
        public Label(Supplier<String> text, IntSupplier color) { this.text = text; this.color = color; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.text(c, Ui.fit(text.get(), w), x, y + 1, color.getAsInt());
        }
    }

    /** Label left, value right. */
    public static final class Info extends W {
        final String label; final Supplier<String> value; final IntSupplier color;
        public Info(String label, Supplier<String> value, IntSupplier color) { this.label = label; this.value = value; this.color = color; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.text(c, label, x, y + 1, TEXT_DIM);
            String v = Ui.fit(value.get(), w - Ui.width(label) - 8);
            Ui.textRight(c, v, x + w, y + 1, color.getAsInt());
        }
    }

    // ------------------------------------------------------------------ button
    public static class Btn extends W {
        final Supplier<String> label; final Runnable action;
        BooleanSupplier active = () -> false, enabled = () -> true;
        boolean accent, danger;
        Icon icon;
        String confirmTitle, confirmRisk, confirmAction;
        public Btn(String label, Runnable action) { this(() -> label, action); }
        public Btn(Supplier<String> label, Runnable action) { this.label = label; this.action = action; }
        public Btn active(BooleanSupplier s) { this.active = s; return this; }
        public Btn enabled(BooleanSupplier s) { this.enabled = s; return this; }
        public Btn accent() { this.accent = true; return this; }
        public Btn danger() { this.danger = true; return this; }
        public Btn icon(Icon i) { this.icon = i; return this; }
        /** Destructive action: asks once in a red popup (if the screen supports it and it is switched on). */
        public Btn confirm(String title, String risk, String actionLabel) {
            this.danger = true; this.confirmTitle = title; this.confirmRisk = risk; this.confirmAction = actionLabel; return this;
        }
        public Btn tipped(String t) { this.tip = t; return this; }

        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            // PoxUI keys (2026-11): face on an edge to the bottom right; pressed, pressed-in and unusable keys sit low
            boolean en = enabled.getAsBoolean(), on = active.getAsBoolean(), act = on || accent;
            int fill, border = PANEL_BORDER, tc, ac = ACCENT, edge = 0x24272D;
            if (!en) { fill = 0x1C1E22; border = 0x26292E; tc = TEXT_MUTED; ac = TEXT_MUTED; edge = -1; }
            else if (danger) { fill = hover ? DANGER : DANGER_DARK; border = DANGER; tc = WHITE; ac = WHITE; edge = 0x651C1C; }
            else if (on) { fill = hover ? 0x22457F : 0x1B3A6F; border = ACCENT; tc = WHITE; ac = WHITE; edge = -1; }
            else if (act) { fill = hover ? ACCENT_LIGHT : ACCENT; border = hover ? ACCENT_LIGHT : ACCENT; tc = WHITE; ac = WHITE; edge = 0x24539F; }
            else { fill = hover ? ROW_HOVER : PANEL_LIGHT; tc = hover ? WHITE : TEXT; }
            boolean low = edge < 0 || (hover && Ui.mouseDown());
            int y0 = y, h0 = h;
            h = h0 - 2;
            w = w - 1;
            if (low) y = y0 + 2;
            else Ui.box(c, x + 1, y0 + 2, w, h, a(edge), a(edge));
            Ui.box(c, x, y, w, h, a(fill), a(border));
            try {
                drawLabel(c, tc, ac);
            } finally {
                y = y0;
                h = h0;
                w = w + 1;
            }
        }

        private void drawLabel(DrawContext c, int tc, int ac) {
            String text = label == null ? "" : label.get();
            if (icon != null && (text == null || text.isEmpty())) {
                int sz = Math.min(15, Math.min(w, h) - 5);
                Ui.iconIn(c, icon, x, y, w, h, sz, tc, ac);
                return;
            }
            if (icon != null) {
                int avail = w - 6 - 14;
                String l = Ui.fit(text, avail);
                int tw = 11 + 3 + Ui.width(l), sx = x + (w - tw) / 2;
                Ui.icon(c, icon, sx, y + (h - 11) / 2, 11, tc, ac);
                Ui.text(c, l, sx + 14, y + (h - 8) / 2 + 1, tc);
                return;
            }
            String l = Ui.fit(text, w - 6);
            Ui.textCentered(c, l, x + w / 2, y + (h - 8) / 2 + 1, tc);
        }

        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my) || !enabled.getAsBoolean()) return false;
            if (confirmTitle != null && confirmHook != null && Settings.confirmDanger) {
                Sounds.danger();
                confirmHook.ask(confirmTitle, confirmRisk, confirmAction, action);
                return true;
            }
            Sounds.click();
            action.run();
            return true;
        }
    }

    /** Opens the red "Sure?" popup of the current screen. */
    public interface ConfirmHook { void ask(String title, String risk, String actionLabel, Runnable action); }
    public static ConfirmHook confirmHook;

    /** Red button that asks "Sure?" once before running. */
    public static final class DangerBtn extends Btn {
        long armedUntil;
        final String text;
        public DangerBtn(String text, Runnable action) {
            super((Supplier<String>) null, action);
            this.text = text;
        }
        boolean armed() { return System.currentTimeMillis() < armedUntil; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            boolean en = enabled.getAsBoolean();
            int fill = !en ? 0x1C1E22 : armed() ? DANGER : hover ? DANGER : DANGER_DARK;
            int border = en ? DANGER : 0x26292E;
            boolean low = !en || (hover && Ui.mouseDown());
            int ky = low ? y + 2 : y;
            if (!low) Ui.box(c, x + 1, y + 2, w - 1, h - 2, a(0x651C1C), a(0x651C1C));
            Ui.box(c, x, ky, w - 1, h - 2, a(fill), a(border));
            String l = armed() ? "Sure?" : text;
            Ui.textCentered(c, Ui.fit(l, w - 7), x + (w - 1) / 2, ky + (h - 2 - 8) / 2 + 1, en ? WHITE : TEXT_MUTED);
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my) || !enabled.getAsBoolean()) return false;
            if (armed()) { armedUntil = 0; Sounds.click(); action.run(); }
            else { armedUntil = System.currentTimeMillis() + 3000; Sounds.danger(); }
            return true;
        }
    }

    // ------------------------------------------------------------------ toggle
    public static final class Toggle extends W {
        final String label; final BooleanSupplier get; final Consumer<Boolean> set;
        public Toggle(String label, BooleanSupplier get, Consumer<Boolean> set) { this.label = label; this.get = get; this.set = set; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            // PoxUI switch row: label left, On / Off box right, whole row highlights on hover
            boolean on = get.getAsBoolean();
            if (hover) c.fill(x - 4, y, x + w + 4, y + h, a(ROW_HOVER));
            Ui.text(c, Ui.fit(label, w - 44), x, y + (h - 8) / 2 + 1, hover ? WHITE : TEXT);
            // PoxUI lever (2026-11): sunken slot, pivot, stem to the side it points to, raised head
            int bw = 30, bh = Math.min(14, h - 2), bx = x + w - bw - 1, by = y + (h - bh) / 2;
            Ui.box(c, bx, by, bw, bh, a(on ? 0x1B3A6F : INPUT_BG), a(on ? ACCENT : PANEL_BORDER));
            c.fill(bx + 1, by + 1, bx + bw - 1, by + 2, 0x73000000);
            c.fill(bx + 1, by + 2, bx + 2, by + bh - 1, 0x73000000);
            int cx = bx + bw / 2, cy = by + bh / 2;
            c.fill(cx - 3, cy - 2, cx + 3, cy + 2, 0xFF0B0C0E);
            c.fill(on ? cx : cx - 8, cy - 1, on ? cx + 8 : cx, cy + 2, a(0x7C8594));
            int hs = bh - 4, hx = on ? bx + bw - 3 - hs : bx + 2;
            Ui.box(c, hx + 1, by + 2, hs, hs, a(on ? 0x24539F : 0x3C4048), a(on ? 0x24539F : 0x3C4048));
            Ui.box(c, hx, by + 1, hs, hs, a(on ? WHITE : TEXT_DIM), a(on ? ACCENT : PANEL_BORDER));
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) return false;
            boolean v = !get.getAsBoolean();
            set.accept(v);
            Sounds.toggle(v);
            return true;
        }
    }

    // ------------------------------------------------------------------ cycle  [<] value [>]
    public static final class Cycle extends W {
        final String label; final Supplier<String> value; final IntConsumer step;
        public Cycle(String label, Supplier<String> value, IntConsumer step) { this.label = label; this.value = value; this.step = step; }
        int bx() { return label.isEmpty() ? x : x + labelWidth(w); }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            int bx = bx(), bw = x + w - bx;
            if (!label.isEmpty()) Ui.text(c, Ui.fit(label, bx - x - 4), x, y + (h - 8) / 2 + 1, hover ? WHITE : TEXT_DIM);
            boolean hl = hover && mx < bx + 14 && mx >= bx, hr = hover && mx >= x + w - 14;
            Ui.box(c, bx, y, bw, h, a(KEY_FILL), a(PANEL_BORDER));
            Ui.box(c, bx, y, 14, h, a(hl ? ROW_HOVER : PANEL_LIGHT), a(PANEL_BORDER));
            Ui.box(c, x + w - 14, y, 14, h, a(hr ? ROW_HOVER : PANEL_LIGHT), a(PANEL_BORDER));
            Ui.icon(c, "left", bx + 3, y + (h - 7) / 2, hl ? WHITE : TEXT_DIM);
            Ui.icon(c, "right", x + w - 11, y + (h - 7) / 2, hr ? WHITE : TEXT_DIM);
            Ui.textCentered(c, Ui.fit(value.get(), bw - 32), bx + bw / 2, y + (h - 8) / 2 + 1, TEXT);
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my) || mx < bx()) return false;
            int dir = (mx < bx() + (x + w - bx()) / 2.0) ? -1 : 1;
            if (b == 1) dir = -dir;
            step.accept(dir);
            Sounds.click();
            return true;
        }
        @Override public boolean scroll(double mx, double my, double amount) {
            if (!over(mx, my)) return false;
            step.accept(amount > 0 ? -1 : 1);
            Sounds.click();
            return true;
        }
        @Override public Object hoverId(double mx, double my) {
            if (!over(mx, my)) return null;
            if (mx >= bx() && mx < bx() + 14) return "L" + System.identityHashCode(this);
            if (mx >= x + w - 14) return "R" + System.identityHashCode(this);
            return this;
        }
    }


    // ------------------------------------------------------------------ dropdown
    public static final class Dropdown extends W {
        public static final int ROW_H = 14, MAX_ROWS = 15;
        /** Options starting with this char are category headers: shown, but not selectable. */
        public static final char HEADER = '\u0001';
        public static boolean isHeader(String o) { return o != null && !o.isEmpty() && o.charAt(0) == HEADER; }
        /** Visible area in screen coordinates, set by the screen every frame. */
        public static int viewTop, viewBottom;

        final String label; final Supplier<String[]> options; final IntSupplier get; final IntConsumer set;
        public boolean open;
        double listScroll;

        public Dropdown(String label, Supplier<String[]> options, IntSupplier get, IntConsumer set) {
            this.label = label; this.options = options; this.get = get; this.set = set;
        }

        int bx() { return label.isEmpty() ? x : x + labelWidth(w); }
        int bw() { return x + w - bx(); }
        int count() { return options.get().length; }
        int spaceBelow() { return viewBottom - (y + h + 1); }
        int spaceAbove() { return (y - 1) - viewTop; }
        /** Opens downwards if the whole list fits there (or there is more room below), else upwards. */
        boolean upward() {
            int need = Math.min(count(), MAX_ROWS) * ROW_H + 2;
            return spaceBelow() < need && spaceAbove() > spaceBelow();
        }
        int listH() {
            int space = upward() ? spaceAbove() : spaceBelow();
            int rows = Math.min(count(), Math.min(MAX_ROWS, Math.max(3, (space - 2) / ROW_H)));
            return rows * ROW_H + 2;
        }
        int ly() { return upward() ? y - listH() - 1 : y + h + 1; }
        int maxScroll() { return Math.max(0, count() * ROW_H - (listH() - 2)); }

        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            int bx = bx(), bw = bw();
            if (!label.isEmpty()) Ui.text(c, Ui.fit(label, bx - x - 4), x, y + (h - 8) / 2 + 1, hover || open ? WHITE : TEXT_DIM);
            boolean hb = hover && mx >= bx;
            Ui.box(c, bx, y, bw, h, a(hb || open ? ROW_HOVER : KEY_FILL), a(open ? ACCENT : hb ? TEXT_MUTED : PANEL_BORDER));
            String[] opts = options.get();
            int cur = get.getAsInt();
            String v = cur >= 0 && cur < opts.length ? opts[cur] : "";
            Ui.text(c, Ui.fit(v, bw - 24), bx + 6, y + (h - 8) / 2 + 1, open || hb ? WHITE : TEXT);
            c.fill(x + w - 15, y + 3, x + w - 14, y + h - 3, a(PANEL_BORDER));
            Ui.icon(c, open ? "up" : "down", x + w - 11, y + (h - 7) / 2, open || hb ? WHITE : TEXT_DIM);
        }

        public void renderOverlay(DrawContext c, int mx, int my) {
            int bx = bx(), bw = bw(), ly = ly(), lh = listH();
            listScroll = Math.max(0, Math.min(maxScroll(), listScroll));
            c.fill(bx + 2, ly + 2, bx + bw + 2, ly + lh + 2, a(BG, 0x90)); // soft shadow
            Ui.box(c, bx, ly, bw, lh, a(PANEL), a(ACCENT));
            String[] opts = options.get();
            int cur = get.getAsInt();
            c.enableScissor(bx + 1, ly + 1, bx + bw - 1, ly + lh - 1);
            for (int i = 0; i < opts.length; i++) {
                int ry = ly + 1 + i * ROW_H - (int) listScroll;
                if (ry + ROW_H < ly || ry > ly + lh) continue;
                if (isHeader(opts[i])) {
                    String hdr = opts[i].substring(1).toUpperCase(java.util.Locale.ROOT);
                    Ui.text(c, Ui.fit(hdr, bw - 12), bx + 5, ry + 4, TEXT_MUTED);
                    int lx = bx + 5 + Ui.width(hdr) + 4;
                    if (lx < bx + bw - 6) c.fill(lx, ry + 7, bx + bw - 6, ry + 8, a(PANEL_BORDER));
                    continue;
                }
                boolean hv = mx >= bx && mx < bx + bw - 3 && my >= ry && my < ry + ROW_H && my >= ly && my < ly + lh;
                if (i == cur) c.fill(bx + 1, ry, bx + bw - 3, ry + ROW_H, a(SELECTED));
                else if (hv) c.fill(bx + 1, ry, bx + bw - 3, ry + ROW_H, a(ROW_HOVER));
                if (i == cur) c.fill(bx + 4, ry + 5, bx + 8, ry + 9, a(ACCENT_LIGHT));
                boolean grouped = opts.length > 0 && isHeader(opts[0]);
                Ui.text(c, Ui.fit(opts[i], bw - 18 - (grouped ? 4 : 0)), bx + 12 + (grouped ? 4 : 0), ry + 3, i == cur || hv ? WHITE : TEXT);
            }
            c.disableScissor();
            int ms = maxScroll();
            if (ms > 0) {
                int inner = lh - 2;
                int th = Math.max(8, inner * inner / (opts.length * ROW_H));
                int ty = ly + 1 + (int) ((inner - th) * (listScroll / ms));
                c.fill(bx + bw - 3, ty, bx + bw - 1, ty + th, a(LINE_A));
            }
        }

        public boolean overOverlay(double mx, double my) {
            int ly = ly();
            return open && mx >= bx() && mx < bx() + bw() && my >= ly && my < ly + listH();
        }

        public int rowAt(double my) {
            int i = (int) ((my - ly() - 1 + listScroll) / ROW_H);
            return i >= 0 && i < count() ? i : -1;
        }

        /** Click on the overlay list. */
        public void clickOverlay(double mx, double my) {
            int i = rowAt(my);
            if (i >= 0 && isHeader(options.get()[i])) return; // headers do nothing, list stays open
            if (i >= 0) {
                if (i != get.getAsInt()) set.accept(i);
                Sounds.click();
            }
            open = false;
        }

        public void scrollOverlay(double amount) {
            listScroll = Math.max(0, Math.min(maxScroll(), listScroll - amount * ROW_H));
        }

        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my) || mx < bx()) return false;
            open = !open;
            if (open) {
                // show the selected entry
                int cur = get.getAsInt();
                listScroll = Math.max(0, Math.min(maxScroll(), (cur - MAX_ROWS / 2) * ROW_H));
            }
            Sounds.click();
            return true;
        }

        @Override public Object hoverId(double mx, double my) {
            if (!over(mx, my) || mx < bx()) return null;
            return this;
        }
    }

    // ------------------------------------------------------------------ number field  [-] value [+]
    public static final class Num extends W {
        final String label; final DoubleSupplier get; final DoubleConsumer set; final double step; final boolean integer;
        boolean editing; String buf = "";
        public Num(String label, DoubleSupplier get, DoubleConsumer set, double step, boolean integer) {
            this.label = label; this.get = get; this.set = set; this.step = step; this.integer = integer;
        }
        int bx() { return label.isEmpty() ? x : x + labelWidth(w); }
        String fmt(double v) {
            if (integer) return Long.toString(Math.round(v));
            return String.format(Locale.ROOT, "%.1f", v);
        }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            int bx = bx(), bw = x + w - bx;
            if (!label.isEmpty()) Ui.text(c, Ui.fit(label, bx - x - 4), x, y + (h - 8) / 2 + 1, hover || editing ? WHITE : TEXT_DIM);
            boolean hm = hover && mx >= bx && mx < bx + 16, hp = hover && mx >= x + w - 16;
            Ui.box(c, bx, y, 16, h, a(hm ? ROW_HOVER : PANEL_LIGHT), a(PANEL_BORDER));
            Ui.box(c, x + w - 16, y, 16, h, a(hp ? ROW_HOVER : PANEL_LIGHT), a(PANEL_BORDER));
            Ui.icon(c, "minus", bx + 4, y + (h - 7) / 2, hm ? WHITE : TEXT_DIM);
            Ui.icon(c, "plus", x + w - 12, y + (h - 7) / 2, hp ? WHITE : TEXT_DIM);
            int fx = bx + 17, fw = bw - 34;
            Ui.box(c, fx, y, fw, h, a(INPUT_BG), a(editing ? ACCENT_LIGHT : armed ? ACCENT : PANEL_BORDER));
            String t = editing ? buf + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "") : fmt(get.getAsDouble());
            Ui.text(c, Ui.fit(t, fw - 8), fx + 4, y + (h - 8) / 2 + 1, editing ? WHITE : TEXT);
        }
        void add(double d) {
            set.accept(get.getAsDouble() + d);
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) { if (editing) commit(); return false; }
            int bx = bx();
            if (mx >= bx && mx < bx + 16) { if (editing) commit(); add(-step * mult()); Sounds.click(); return true; }
            if (mx >= x + w - 16) { if (editing) commit(); add(step * mult()); Sounds.click(); return true; }
            if (mx >= bx + 16) {
                if (!editing) { editing = true; buf = fmt(get.getAsDouble()); Sounds.click(); }
                return true;
            }
            return false;
        }
        void commit() {
            editing = false;
            try {
                double v = Double.parseDouble(buf.trim().replace(',', '.'));
                set.accept(v);
            } catch (NumberFormatException ignored) {}
        }
        @Override public boolean scroll(double mx, double my, double amount) {
            if (!over(mx, my) || mx < bx()) return false;
            add((amount > 0 ? step : -step) * mult());
            Sounds.click();
            return true;
        }
        @Override public boolean key(int key, int mods) {
            if (!editing) return false;
            if (key == GLFW_ENTER || key == GLFW_KP_ENTER) { commit(); Sounds.click(); return true; }
            if (key == GLFW_ESCAPE) { editing = false; return true; }
            if (key == GLFW_BACKSPACE) { if (!buf.isEmpty()) buf = buf.substring(0, buf.length() - 1); return true; }
            if (key == GLFW_UP) { commit(); add(step * mult()); editing = true; buf = fmt(get.getAsDouble()); return true; }
            if (key == GLFW_DOWN) { commit(); add(-step * mult()); editing = true; buf = fmt(get.getAsDouble()); return true; }
            if (key == GLFW_A && (mods & 2) != 0) { buf = ""; return true; }
            return true; // swallow other keys while typing (e.g. inventory key)
        }
        @Override public boolean chr(char ch) {
            if (!editing) return false;
            if ((ch >= '0' && ch <= '9') || ch == '-' || ch == '.' || ch == ',') {
                if (buf.length() < 12) buf += ch;
            }
            return true;
        }
        @Override public boolean focused() { return editing; }
        @Override public void blur() { if (editing) commit(); }
        @Override public Object hoverId(double mx, double my) {
            if (!over(mx, my) || mx < bx()) return null;
            if (mx < bx() + 16) return "M" + System.identityHashCode(this);
            if (mx >= x + w - 16) return "P" + System.identityHashCode(this);
            return this;
        }
    }

    // ------------------------------------------------------------------ slider
    public static final class Slider extends W {
        final String label; final DoubleSupplier get; final DoubleConsumer set; final double min, max, step;
        final Function<Double, String> fmt;
        boolean dragging;
        public Slider(String label, DoubleSupplier get, DoubleConsumer set, double min, double max, double step, Function<Double, String> fmt) {
            this.label = label; this.get = get; this.set = set; this.min = min; this.max = max; this.step = step; this.fmt = fmt;
        }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            double v = get.getAsDouble();
            double t = (v - min) / (max - min);
            t = Math.max(0, Math.min(1, t));
            Ui.box(c, x, y, w, h, a(hover || dragging ? ROW_HOVER : PANEL_LIGHT), a(armed ? ACCENT : PANEL_BORDER));
            int fw = (int) Math.round((w - 2) * t);
            if (fw > 0) c.fill(x + 1, y + 1, x + 1 + fw, y + h - 1, a(SELECTED));
            int kx = x + 1 + Math.min(w - 5, Math.max(0, fw - 2));
            c.fill(kx, y + 1, kx + 3, y + h - 1, a(dragging ? WHITE : ACCENT_LIGHT));
            Ui.textCentered(c, label + ": " + fmt.apply(v), x + w / 2, y + (h - 8) / 2 + 1, hover || dragging ? WHITE : TEXT);
        }
        void setFrom(double mx) {
            double t = (mx - x - 1) / (double) (w - 2);
            t = Math.max(0, Math.min(1, t));
            double v = min + (max - min) * t;
            v = Math.round(v / step) * step;
            set.accept(Math.max(min, Math.min(max, v)));
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) return false;
            dragging = true;
            setFrom(mx);
            Sounds.click();
            return true;
        }
        @Override public void drag(double mx, double my) { if (dragging) setFrom(mx); }
        @Override public void release() { dragging = false; }
        @Override public boolean scroll(double mx, double my, double amount) {
            if (!over(mx, my)) return false;
            double v = get.getAsDouble() + (amount > 0 ? step : -step) * (Screen.hasShiftDown() ? 10 : 1);
            set.accept(Math.max(min, Math.min(max, Math.round(v / step) * step)));
            return true;
        }
    }

    // ------------------------------------------------------------------ text input
    public static final class TextInput extends W {
        final Supplier<String> get; final Consumer<String> set; final int maxLen;
        boolean editing; String buf = "";
        String label = "", placeholder = "";
        boolean allowEmpty, live;
        Icon icon;
        /** Search field style: icon in front, every key press is applied at once. */
        public TextInput search(Icon i, String placeholder) { this.icon = i; this.placeholder = placeholder; this.allowEmpty = true; this.live = true; return this; }
        public TextInput(Supplier<String> get, Consumer<String> set, int maxLen) { this.get = get; this.set = set; this.maxLen = maxLen; }
        /** Label on the left (like other rows), grey hint when empty, and empty text allowed. */
        public TextInput labeled(String label, String placeholder) { this.label = label; this.placeholder = placeholder; this.allowEmpty = true; return this; }
        int fx() { return label.isEmpty() ? x : x + labelWidth(w); }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            // PoxUI text box: dark input field, blue border while typing
            int x = fx(), w = this.x + this.w - x;
            if (!label.isEmpty()) Ui.text(c, Ui.fit(label, x - this.x - 4), this.x, y + (h - 8) / 2 + 1, hover || editing ? WHITE : TEXT_DIM);
            Ui.box(c, x, y, w, h, a(INPUT_BG), a(editing ? ACCENT : hover ? LINE_A : PANEL_BORDER));
            if (icon != null) { Ui.icon(c, icon, x + 4, y + (h - 9) / 2, 9, editing ? WHITE : TEXT_DIM, ACCENT); x += 12; w -= 12; }
            String t = editing ? buf : get.get();
            String shown = Ui.fit(t, w - 12);
            if (editing && Ui.width(t) > w - 12) {
                // show the end of the text while typing
                int start = 0;
                while (start < t.length() && Ui.width(t.substring(start)) > w - 12) start++;
                shown = t.substring(start);
            }
            int tx = x + 4;
            if (!editing && t.isEmpty() && !placeholder.isEmpty()) Ui.text(c, Ui.fit(placeholder, w - 8), tx, y + (h - 8) / 2 + 1, TEXT_MUTED);
            Ui.text(c, shown, tx, y + (h - 8) / 2 + 1, editing ? WHITE : TEXT);
            if (editing && (System.currentTimeMillis() / 500) % 2 == 0) Ui.text(c, "_", tx + Ui.width(shown), y + (h - 8) / 2 + 1, WHITE);
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) { if (editing) commit(); return false; }
            if (!editing) { editing = true; buf = get.get(); Sounds.click(); }
            return true;
        }
        void commit() {
            editing = false;
            String v = buf.trim();
            if (!v.isEmpty() || allowEmpty) set.accept(v);
        }
        @Override public boolean key(int key, int mods) {
            if (!editing) return false;
            if (key == GLFW_ENTER || key == GLFW_KP_ENTER) { commit(); Sounds.click(); return true; }
            if (key == GLFW_ESCAPE) { if (live && !buf.isEmpty()) { buf = ""; set.accept(""); } editing = false; return true; }
            if (key == GLFW_BACKSPACE) {
                if (!buf.isEmpty()) {
                    if ((mods & 2) != 0) {
                        int i = buf.trim().lastIndexOf(' ');
                        buf = i < 0 ? "" : buf.substring(0, i);
                    } else buf = buf.substring(0, buf.length() - 1);
                }
                if (live) set.accept(buf);
                return true;
            }
            if (key == GLFW_A && (mods & 2) != 0) { buf = ""; if (live) set.accept(buf); return true; }
            return true;
        }
        @Override public boolean chr(char ch) {
            if (!editing) return false;
            if (ch >= 32 && ch != 127 && buf.length() < maxLen) buf += ch;
            if (live) set.accept(buf);
            return true;
        }
        /** Starts typing (e.g. Ctrl+F). */
        public void focus() { if (!editing) { editing = true; buf = get.get(); } }
        @Override public boolean focused() { return editing; }
        @Override public void blur() { if (editing) commit(); }
    }

    // ------------------------------------------------------------------ colour swatches
    public static final class Swatches extends W {
        final int[] colors; final IntSupplier get; final IntConsumer set;
        public Swatches(int[] colors, IntSupplier get, IntConsumer set) { this.colors = colors; this.get = get; this.set = set; }
        int cell() { return Math.max(10, Math.min(16, (w - (colors.length - 1) * 2) / colors.length)); }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            int cs = cell(), cur = get.getAsInt() & 0xFFFFFF;
            for (int i = 0; i < colors.length; i++) {
                int cx = x + i * (cs + 2);
                boolean sel = colors[i] == cur;
                boolean hv = hover && mx >= cx && mx < cx + cs;
                Ui.box(c, cx, y, cs, cs, a(colors[i]), a(sel ? WHITE : hv ? TEXT_DIM : colors[i]));
                if (sel) c.fill(cx + cs / 2 - 1, y + cs / 2 - 1, cx + cs / 2 + 1, y + cs / 2 + 1, a(WHITE));
            }
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) return false;
            int cs = cell();
            int i = (int) ((mx - x) / (cs + 2));
            if (i >= 0 && i < colors.length) { set.accept(colors[i]); Sounds.click(); return true; }
            return false;
        }
        @Override public Object hoverId(double mx, double my) {
            if (!over(mx, my)) return null;
            return "S" + System.identityHashCode(this) + ":" + (int) ((mx - x) / (cell() + 2));
        }
    }

    // ------------------------------------------------------------------ layer list
    /** Rows {y, total, left}; click selects a layer. Done layers turn green, the active one is highlighted. */
    public static final class LayerList extends W {
        final Supplier<int[][]> rows; final IntSupplier active; final IntConsumer pick;
        double scroll; int[][] cache = new int[0][]; long cacheAt;
        public LayerList(Supplier<int[][]> rows, IntSupplier active, IntConsumer pick) { this.rows = rows; this.active = active; this.pick = pick; }
        int[][] data() {
            long now = System.currentTimeMillis();
            if (now - cacheAt > 250) { cache = rows.get(); cacheAt = now; }
            return cache;
        }
        int maxScroll() { return Math.max(0, data().length * 14 - (h - 2)); }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.box(c, x, y, w, h, a(INPUT_BG), a(PANEL_BORDER));
            int[][] d = data();
            scroll = Math.max(0, Math.min(maxScroll(), scroll));
            c.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
            if (d.length == 0) Ui.textCentered(c, "No layers", x + w / 2, y + h / 2 - 4, TEXT_MUTED);
            int act = active.getAsInt();
            // top layer first, like looking at a building
            for (int k = 0; k < d.length; k++) {
                int[] r = d[d.length - 1 - k];
                int ry = y + 1 + k * 14 - (int) scroll;
                if (ry + 14 < y || ry > y + h) continue;
                boolean hv = hover && my >= ry && my < ry + 14 && mx < x + w - 4;
                boolean done = r[2] == 0;
                if (r[0] == act) c.fill(x + 1, ry, x + w - 3, ry + 14, a(SELECTED));
                else if (hv) c.fill(x + 1, ry, x + w - 3, ry + 14, a(ROW_HOVER));
                Ui.text(c, "Y " + r[0], x + 5, ry + 3, done ? GOOD : r[0] == act || hv ? WHITE : TEXT);
                int bx = x + 52, bw = Math.max(20, w - 52 - 78);
                Ui.pill(c, bx, ry + 5, bw, 4, a(PANEL_LIGHT));
                int fw = r[1] == 0 ? 0 : Math.round(bw * (r[1] - r[2]) / (float) r[1]);
                if (fw >= 2) Ui.pill(c, bx, ry + 5, fw, 4, a(done ? GOOD : ACCENT));
                Ui.textRight(c, done ? "done" : Ui.num(r[2]) + " / " + Ui.num(r[1]), x + w - 7, ry + 3, done ? GOOD : TEXT_DIM);
            }
            c.disableScissor();
            int ms = maxScroll();
            if (ms > 0) {
                int th = Math.max(8, (h - 2) * (h - 2) / (d.length * 14));
                int ty = y + 1 + (int) ((h - 2 - th) * (scroll / ms));
                c.fill(x + w - 3, ty, x + w - 1, ty + th, a(LINE_A));
            }
        }
        int rowAt(double my) {
            int k = (int) ((my - y - 1 + scroll) / 14);
            int[][] d = data();
            return k >= 0 && k < d.length ? d[d.length - 1 - k][0] : Integer.MIN_VALUE;
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) return false;
            int yy = rowAt(my);
            if (yy != Integer.MIN_VALUE) { pick.accept(yy); Sounds.click(); }
            return true;
        }
        @Override public boolean scroll(double mx, double my, double amount) {
            if (!over(mx, my) || maxScroll() == 0) return false;
            double ns = Math.max(0, Math.min(maxScroll(), scroll - amount * 14));
            if (ns == scroll) return false;
            scroll = ns;
            return true;
        }
        @Override public Object hoverId(double mx, double my) {
            if (!over(mx, my)) return null;
            int yy = rowAt(my);
            return yy == Integer.MIN_VALUE ? null : "layer" + yy;
        }
        /** Scrolls so the given layer is visible. */
        public void reveal(int layerY) {
            int[][] d = data();
            for (int k = 0; k < d.length; k++) if (d[d.length - 1 - k][0] == layerY) {
                double top = k * 14, bottom = top + 14;
                if (top < scroll) scroll = top;
                else if (bottom > scroll + h - 2) scroll = bottom - (h - 2);
            }
        }
    }

    // ------------------------------------------------------------------ list
    public interface ListModel {
        int size();
        String name(int i);
        String right(int i);
        int dot(int i);
        boolean dim(int i);
        boolean selected(int i);
        boolean visible(int i);
        void select(int i);
        void toggleVisible(int i);
        /** Double click on a row. */
        default void open(int i) {}
        default String empty() { return "No shapes yet"; }
    }

    public static final class ListBox extends W {
        final ListModel m;
        double scroll;
        int lastRow = -1; long lastClick;
        public ListBox(ListModel m) { this.m = m; }
        int rows() { return (h - 2) / 16; }
        int maxScroll() { return Math.max(0, m.size() * 16 - (h - 2)); }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.box(c, x, y, w, h, a(INPUT_BG), a(PANEL_BORDER));
            scroll = Math.max(0, Math.min(maxScroll(), scroll));
            c.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
            int n = m.size();
            if (n == 0) Ui.textCentered(c, m.empty(), x + w / 2, y + h / 2 - 4, TEXT_MUTED);
            for (int i = 0; i < n; i++) {
                int ry = y + 1 + i * 16 - (int) scroll;
                if (ry + 16 < y || ry > y + h) continue;
                boolean hv = hover && my >= ry && my < ry + 16 && mx < x + w - 4;
                if (m.selected(i)) c.fill(x + 1, ry, x + w - 3, ry + 16, a(SELECTED));
                else if (hv) c.fill(x + 1, ry, x + w - 3, ry + 16, a(ROW_HOVER));
                boolean vis = m.visible(i);
                c.fill(x + 5, ry + 6, x + 9, ry + 10, a(vis ? m.dot(i) : TEXT_MUTED));
                int eyeX = x + w - 16;
                String right = m.right(i);
                int rw = Ui.width(right);
                Ui.text(c, Ui.fit(m.name(i), w - 36 - rw), x + 13, ry + 4, m.dim(i) || !vis ? TEXT_MUTED : (m.selected(i) || hv ? WHITE : TEXT));
                Ui.textRight(c, right, eyeX - 4, ry + 4, TEXT_MUTED);
                boolean he = hv && mx >= eyeX - 1 && mx < eyeX + 9;
                Ui.icon(c, vis ? "eye" : "eye_off", eyeX, ry + 5, he ? WHITE : vis ? TEXT_DIM : TEXT_MUTED);
            }
            c.disableScissor();
            int ms = maxScroll();
            if (ms > 0) {
                int th = Math.max(8, (h - 2) * (h - 2) / (n * 16));
                int ty = y + 1 + (int) ((h - 2 - th) * (scroll / ms));
                c.fill(x + w - 3, ty, x + w - 1, ty + th, a(LINE_A));
            }
        }
        int rowAt(double my) {
            int i = (int) ((my - y - 1 + scroll) / 16);
            return i >= 0 && i < m.size() ? i : -1;
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) return false;
            int i = rowAt(my);
            if (i < 0) return true;
            if (mx >= x + w - 17) { m.toggleVisible(i); Sounds.toggle(m.visible(i)); return true; }
            long now = System.currentTimeMillis();
            if (i == lastRow && now - lastClick < 350) { m.open(i); lastClick = 0; Sounds.click(); return true; }
            lastRow = i; lastClick = now;
            m.select(i); Sounds.click();
            return true;
        }
        @Override public boolean scroll(double mx, double my, double amount) {
            if (!over(mx, my) || maxScroll() == 0) return false;
            double ns = Math.max(0, Math.min(maxScroll(), scroll - amount * 16));
            if (ns == scroll) return false; // at the end: let the page scroll
            scroll = ns;
            return true;
        }
        @Override public Object hoverId(double mx, double my) {
            if (!over(mx, my)) return null;
            int i = rowAt(my);
            return i < 0 ? null : "row" + i + (mx >= x + w - 17 ? "e" : "");
        }
    }

    /** Converts a toggle state change into a Settings save request. */
    public static Consumer<Boolean> saving(Consumer<Boolean> c, Runnable after) {
        return v -> { c.accept(v); after.run(); };
    }

    static boolean animations() { return Settings.animations; }
}
