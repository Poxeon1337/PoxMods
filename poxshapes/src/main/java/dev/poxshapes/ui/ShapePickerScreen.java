package dev.poxshapes.ui;

import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.Stats;
import dev.poxshapes.Thumbs;
import dev.poxshapes.PoxShapes;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

import static dev.poxshapes.ui.Theme.*;

/**
 * Shape gallery: search field, category chips, the last used shapes and a grid of shape types with a small 3D picture
 * each. Two uses: "New shape" (click = the shape appears where you look, the menu closes) and choosing a type for an
 * existing shape. Right click a picture = favourite.
 */
public class ShapePickerScreen extends Screen {
    private final Screen parent;
    private final IntConsumer pick;
    /** Click places the shape in the world (instead of handing the type to {@link #pick}). */
    private final boolean place;
    private static String category = "All";
    private String query = "";
    private int px, py, pw, ph, cols;
    private double scroll;
    private Object lastHover;
    private static final int TILE = 76, TILE_H = 88;
    // layout of this frame
    private final List<int[]> chipRects = new ArrayList<>();
    private List<String> chips = new ArrayList<>();
    private int recentY, gridY, gridH;

    /** Choose a type: {@code pick} gets its index in {@link ShapeType#ALL}. */
    public ShapePickerScreen(Screen parent, IntConsumer pick) {
        super(Text.literal("Choose a shape"));
        this.parent = parent;
        this.pick = pick;
        this.place = false;
    }

    private ShapePickerScreen(Screen parent) {
        super(Text.literal("New shape"));
        this.parent = parent;
        this.pick = null;
        this.place = true;
    }

    /** "New shape": a click on a picture puts that shape where the player looks. */
    public static ShapePickerScreen place(Screen parent) { return new ShapePickerScreen(parent); }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 484);
        ph = Math.min(height - 16, 344);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cols = Math.max(1, (pw - 16) / TILE);
        if (!categories().contains(category)) category = "All";
    }

    @Override
    public void removed() { Thumbs.release(); }

    @Override public void close() { client.setScreen(parent); }

    // ------------------------------------------------------------------ recent and favourites
    private static List<ShapeType> typesOf(String ids) {
        List<ShapeType> l = new ArrayList<>();
        for (String id : ids.split(",")) {
            if (id.isBlank()) continue;
            ShapeType t = ShapeType.byIdOrNull(id.trim());
            if (t != null && !l.contains(t)) l.add(t);
        }
        return l;
    }

    /** Types of the last shapes chosen, newest first. */
    public static List<ShapeType> recent() { return typesOf(Settings.recentTypes); }

    public static List<ShapeType> favourites() { return typesOf(Settings.favTypes); }

    /** Remembers a chosen type for the "Recent" row (8 at most). */
    public static void used(ShapeType t) {
        if (t == null || t.id.equals("blueprint")) return;
        List<String> ids = new ArrayList<>();
        ids.add(t.id);
        for (ShapeType o : recent()) if (o != t && ids.size() < 8) ids.add(o.id);
        Settings.recentTypes = String.join(",", ids);
        ShapeManager.markDirty();
    }

    static void toggleFavourite(ShapeType t) {
        List<ShapeType> f = favourites();
        if (!f.remove(t)) f.add(0, t);
        List<String> ids = new ArrayList<>();
        for (ShapeType o : f) ids.add(o.id);
        Settings.favTypes = String.join(",", ids);
        ShapeManager.markDirty();
    }

    private List<String> categories() {
        List<String> l = new ArrayList<>();
        l.add("All");
        if (!favourites().isEmpty()) l.add("Favourites");
        for (String c : ShapeType.CATEGORIES) {
            if (c.equals("Blueprints")) continue;
            for (ShapeType t : ShapeType.ALL) if (t.category.equals(c)) { l.add(c); break; }
        }
        return l;
    }

    private static int all() {
        int n = 0;
        for (ShapeType t : ShapeType.ALL) if (!t.id.equals("blueprint")) n++;
        return n;
    }

    private List<ShapeType> shown() {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<ShapeType> l = new ArrayList<>();
        if (!q.isEmpty()) {
            for (ShapeType t : ShapeType.ALL)
                if (!t.id.equals("blueprint") && (t.name.toLowerCase(Locale.ROOT).contains(q) || t.description.toLowerCase(Locale.ROOT).contains(q)
                        || t.category.toLowerCase(Locale.ROOT).contains(q))) l.add(t);
            return l;
        }
        if (category.equals("Favourites")) return favourites();
        for (ShapeType t : ShapeType.ALL) if (!t.id.equals("blueprint") && (category.equals("All") || t.category.equals(category))) l.add(t);
        return l;
    }

    private boolean recentRow() { return query.isEmpty() && category.equals("All") && !recent().isEmpty(); }

    /** Works out where the chips, the recent row and the grid are. */
    private void layout() {
        chips = categories();
        chipRects.clear();
        int x = px + 8, y = py + 48;
        for (String ch : chips) {
            int w = Ui.width(ch) + 10;
            if (x + w > px + pw - 8) { x = px + 8; y += 15; }
            chipRects.add(new int[]{x, y, w, 13});
            x += w + 3;
        }
        y += 18;
        recentY = -1;
        if (recentRow()) { recentY = y + 12; y += 12 + 22 + 4; }
        gridY = y + 12;
        gridH = py + ph - 20 - gridY;
    }

    private void choose(ShapeType t) {
        used(t);
        Sounds.click();
        if (!place) {
            client.setScreen(parent);
            pick.accept(ShapeType.indexOf(t));
            return;
        }
        Shape s = ShapeManager.addWhereLooking(t);
        client.setScreen(null);
        Stats.toast(s.name + " placed  ·  hold " + PoxShapes.keyName(PoxShapes.ADJUST) + ": wheel = size, arrows = move");
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0x90)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        layout();
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.CUBE, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, place ? "New shape" : "Choose a shape", px + 24, py + 8, WHITE);
        Ui.text(c, "click a picture", px + 24 + Ui.width(place ? "New shape" : "Choose a shape") + 8, py + 8, TEXT_DIM);
        Ui.textRight(c, "Esc: back", px + pw - 8, py + 8, TEXT_MUTED);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));
        Object hover = null;
        String status = null;
        // search field
        int sx = px + 8, sy = py + 28, sw = pw - 16;
        Ui.box(c, sx, sy, sw, 16, a(INPUT_BG), a(query.isEmpty() ? PANEL_BORDER : ACCENT));
        Ui.icon(c, Icon.SEARCH, sx + 4, sy + 4, 9, TEXT_DIM, ACCENT);
        boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
        Ui.text(c, query.isEmpty() ? "Type to search " + all() + " shapes" : query + (caret ? "_" : ""), sx + 16, sy + 4, query.isEmpty() ? TEXT_MUTED : WHITE);
        // category chips
        for (int i = 0; i < chips.size(); i++) {
            int[] r = chipRects.get(i);
            boolean sel = query.isEmpty() && chips.get(i).equals(category);
            boolean hv = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            Ui.box(c, r[0], r[1], r[2], r[3], a(sel ? SELECTED : hv ? ROW_HOVER : PANEL_LIGHT), a(sel ? ACCENT : PANEL_BORDER));
            Ui.text(c, chips.get(i), r[0] + 5, r[1] + 3, sel ? WHITE : hv ? TEXT : TEXT_DIM);
            if (hv) { hover = "c" + i; status = chips.get(i).equals("All") ? "Every shape" : "Only: " + chips.get(i); }
        }
        // recent row
        if (recentY >= 0) {
            Ui.header(c, "Recent", px + 8, recentY - 10, pw - 16);
            List<ShapeType> rec = recent();
            int n = Math.min(4, rec.size()), rw = (pw - 16 - (n - 1) * 4) / Math.max(1, n);
            for (int i = 0; i < n; i++) {
                ShapeType t = rec.get(i);
                int rx = px + 8 + i * (rw + 4);
                boolean hv = mx >= rx && mx < rx + rw && my >= recentY && my < recentY + 22;
                Ui.box(c, rx, recentY, rw, 22, a(hv ? ROW_HOVER : PANEL_LIGHT), a(hv ? ACCENT : PANEL_BORDER));
                DynTex tex = Thumbs.get(t);
                if (tex != null && tex.ready()) tex.draw(c, rx + 3, recentY + 2, 18, 18);
                Ui.text(c, Ui.fit(t.name, rw - 28), rx + 24, recentY + 7, hv ? WHITE : TEXT);
                if (hv) { hover = "r" + i; status = describe(t); }
            }
        }
        // grid
        List<ShapeType> l = shown();
        Ui.header(c, query.isEmpty() ? (category.equals("All") ? "All shapes" : category) : "Found", px + 8, gridY - 10, pw - 16);
        Ui.textRight(c, String.valueOf(l.size()), px + pw - 8, gridY - 10, TEXT_MUTED);
        int rows = (l.size() + cols - 1) / cols;
        int max = Math.max(0, rows * TILE_H - gridH);
        scroll = Math.max(0, Math.min(max, scroll));
        int gx = px + 8 + (pw - 16 - cols * TILE) / 2;
        List<ShapeType> fav = favourites();
        c.enableScissor(px + 1, gridY, px + pw - 1, gridY + gridH);
        for (int i = 0; i < l.size(); i++) {
            ShapeType t = l.get(i);
            int tx = gx + (i % cols) * TILE, ty = gridY + (i / cols) * TILE_H - (int) scroll;
            if (ty + TILE_H < gridY || ty > gridY + gridH) continue;
            boolean hv = mx >= tx + 2 && mx < tx + TILE - 2 && my >= ty + 2 && my < ty + TILE_H - 2 && my >= gridY && my < gridY + gridH;
            Ui.box(c, tx + 2, ty + 2, TILE - 4, TILE_H - 4, a(hv ? ROW_HOVER : PANEL_LIGHT), a(hv ? ACCENT : PANEL_BORDER));
            DynTex tex = Thumbs.get(t);
            int ts = TILE - 16;
            if (tex != null && tex.ready()) tex.draw(c, tx + 8, ty + 6, ts, ts);
            else Ui.textCentered(c, "...", tx + TILE / 2, ty + 6 + ts / 2 - 4, TEXT_MUTED);
            if (fav.contains(t)) Ui.icon(c, Icon.STAR, tx + TILE - 16, ty + 6, 9, CONFLICT, CONFLICT);
            Ui.textCentered(c, Ui.fit(t.name, TILE - 8), tx + TILE / 2, ty + TILE_H - 15, hv ? WHITE : TEXT);
            if (hv) { hover = t; status = describe(t); }
        }
        c.disableScissor();
        if (l.isEmpty()) Ui.textCentered(c, query.isEmpty() ? "Nothing here yet - right click a picture to make it a favourite" : "No shape matches \"" + query + "\"",
                px + pw / 2, gridY + 30, TEXT_MUTED);
        if (max > 0) {
            int bh = Math.max(12, gridH * gridH / (rows * TILE_H));
            int bby = gridY + (int) ((gridH - bh) * (scroll / max));
            c.fill(px + pw - 4, bby, px + pw - 2, bby + bh, a(LINE_A));
        }
        // status line
        int fy = py + ph - 16;
        c.fill(px + 1, fy - 3, px + pw - 1, fy - 2, a(PANEL_BORDER));
        String right = "Right click: favourite";
        Ui.textRight(c, right, px + pw - 8, fy + 2, TEXT_MUTED);
        String foot = status != null ? status : place ? "Click a picture: the shape appears where you look" : "Click a picture to choose that shape";
        Ui.text(c, Ui.fit(foot, pw - 24 - Ui.width(right)), px + 8, fy + 2, status != null ? ACCENT_LIGHT : TEXT_DIM);
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    private static String describe(ShapeType t) { return t.name + ": " + t.description; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        layout();
        for (int i = 0; i < chips.size(); i++) {
            int[] r = chipRects.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                category = chips.get(i); query = ""; scroll = 0; Sounds.click();
                return true;
            }
        }
        if (recentY >= 0 && my >= recentY && my < recentY + 22) {
            List<ShapeType> rec = recent();
            int n = Math.min(4, rec.size()), rw = (pw - 16 - (n - 1) * 4) / Math.max(1, n);
            int i = (int) ((mx - px - 8) / (rw + 4));
            if (mx >= px + 8 && i >= 0 && i < n) { choose(rec.get(i)); return true; }
        }
        int gx = px + 8 + (pw - 16 - cols * TILE) / 2;
        if (mx >= gx && mx < gx + cols * TILE && my >= gridY && my < gridY + gridH) {
            List<ShapeType> l = shown();
            int col = (int) ((mx - gx) / TILE), row = (int) ((my - gridY + scroll) / TILE_H);
            int i = row * cols + col;
            if (col < cols && i >= 0 && i < l.size()) {
                if (button == 1) { toggleFavourite(l.get(i)); Sounds.click(); }
                else choose(l.get(i));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) { scroll -= v * TILE_H / 2.0; return true; }

    @Override
    public boolean charTyped(char ch, int mods) {
        if (ch >= ' ' && query.length() < 32) { query += ch; scroll = 0; return true; }
        return super.charTyped(ch, mods);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { if (!query.isEmpty()) { query = ""; return true; } close(); return true; }
        if (key == 259 && !query.isEmpty()) { query = query.substring(0, query.length() - 1); scroll = 0; return true; }
        if (key == 257) {   // Enter: first match
            List<ShapeType> l = shown();
            if (!l.isEmpty()) choose(l.get(0));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
