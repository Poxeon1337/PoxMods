package dev.poxshapes.ui;

import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.Thumbs;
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
 * Shape picker with pictures: categories on the left ("Recent" first), a grid of shape types with a small 3D picture
 * each, search at the top, the description of the hovered shape at the bottom. Click = choose.
 */
public class ShapePickerScreen extends Screen {
    private final Screen parent;
    private final IntConsumer pick;
    private static String category = "Recent";
    private String query = "";
    private int px, py, pw, ph, gx, gy, gw, gh, cols;
    private double scroll;
    private Object lastHover;
    private static final int TILE = 76, TILE_H = 88, SIDE = 112;

    /** @param pick gets the index of the chosen type in {@link ShapeType#ALL} */
    public ShapePickerScreen(Screen parent, IntConsumer pick) {
        super(Text.literal("Choose a shape"));
        this.parent = parent;
        this.pick = pick;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 640);
        ph = Math.min(height - 16, 420);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        gx = px + SIDE + 8;
        gy = py + 24 + 22;
        gw = pw - SIDE - 14;
        gh = ph - (gy - py) - 22;
        cols = Math.max(1, gw / TILE);
        if (recent().isEmpty() && category.equals("Recent")) category = ShapeType.CATEGORIES.get(1);
    }

    @Override
    public void removed() { Thumbs.release(); }

    @Override public void close() { client.setScreen(parent); }

    /** Types of the last shapes chosen, newest first. */
    public static List<ShapeType> recent() {
        List<ShapeType> l = new ArrayList<>();
        for (String id : Settings.recentTypes.split(",")) {
            if (id.isBlank()) continue;
            ShapeType t = ShapeType.byIdOrNull(id.trim());
            if (t != null && !l.contains(t)) l.add(t);
        }
        return l;
    }

    /** Remembers a chosen type for the "Recent" row (8 at most). */
    public static void used(ShapeType t) {
        if (t == null || t.id.equals("blueprint")) return;
        List<String> ids = new ArrayList<>();
        ids.add(t.id);
        for (ShapeType o : recent()) if (o != t && ids.size() < 8) ids.add(o.id);
        Settings.recentTypes = String.join(",", ids);
        ShapeManager.markDirty();
    }

    private List<String> categories() {
        List<String> l = new ArrayList<>();
        if (!recent().isEmpty()) l.add("Recent");
        for (String c : ShapeType.CATEGORIES) {
            if (c.equals("Blueprints")) continue;
            for (ShapeType t : ShapeType.ALL) if (t.category.equals(c)) { l.add(c); break; }
        }
        return l;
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
        if (category.equals("Recent")) return recent();
        for (ShapeType t : ShapeType.ALL) if (t.category.equals(category) && !t.id.equals("blueprint")) l.add(t);
        return l;
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0xC0)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.CUBE, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, "Choose a shape", px + 24, py + 8, WHITE);
        Ui.textRight(c, "Esc: back", px + pw - 8, py + 8, TEXT_MUTED);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));
        Object hover = null;
        String status = null;
        // search field
        int sx = gx, sy = py + 27, sw = gw;
        Ui.box(c, sx, sy, sw, 16, a(INPUT_BG), a(query.isEmpty() ? PANEL_BORDER : ACCENT));
        Ui.icon(c, Icon.SEARCH, sx + 4, sy + 4, 9, TEXT_DIM, ACCENT);
        boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
        Ui.text(c, query.isEmpty() ? "Type to search all shapes" : query + (caret ? "_" : ""), sx + 16, sy + 4, query.isEmpty() ? TEXT_MUTED : WHITE);
        // categories
        List<String> cats = categories();
        int cy = py + 27;
        for (String cat : cats) {
            boolean sel = query.isEmpty() && cat.equals(category);
            boolean hv = mx >= px + 6 && mx < px + SIDE && my >= cy && my < cy + 15;
            if (sel) c.fill(px + 6, cy, px + SIDE, cy + 15, a(SELECTED));
            else if (hv) c.fill(px + 6, cy, px + SIDE, cy + 15, a(ROW_HOVER));
            if (sel) c.fill(px + 6, cy, px + 8, cy + 15, a(ACCENT));
            Ui.text(c, Ui.fit(cat, SIDE - 16), px + 12, cy + 4, sel ? WHITE : hv ? TEXT : TEXT_DIM);
            if (hv) { hover = "c" + cat; status = "Show the " + cat.toLowerCase(Locale.ROOT) + " shapes"; }
            cy += 16;
        }
        c.fill(px + SIDE + 3, py + 27, px + SIDE + 4, py + ph - 20, a(PANEL_BORDER));
        // grid
        List<ShapeType> l = shown();
        int rows = (l.size() + cols - 1) / cols;
        int max = Math.max(0, rows * TILE_H - gh);
        scroll = Math.max(0, Math.min(max, scroll));
        c.enableScissor(gx, gy, gx + gw, gy + gh);
        for (int i = 0; i < l.size(); i++) {
            ShapeType t = l.get(i);
            int tx = gx + (i % cols) * TILE, ty = gy + (i / cols) * TILE_H - (int) scroll;
            if (ty + TILE_H < gy || ty > gy + gh) continue;
            boolean hv = mx >= tx + 2 && mx < tx + TILE - 2 && my >= ty + 2 && my < ty + TILE_H - 2 && my >= gy && my < gy + gh;
            Ui.box(c, tx + 2, ty + 2, TILE - 4, TILE_H - 4, a(hv ? ROW_HOVER : PANEL_LIGHT), a(hv ? ACCENT : PANEL_BORDER));
            DynTex tex = Thumbs.get(t);
            int ts = TILE - 16;
            if (tex != null && tex.ready()) tex.draw(c, tx + 8, ty + 6, ts, ts);
            else Ui.textCentered(c, "...", tx + TILE / 2, ty + 6 + ts / 2 - 4, TEXT_MUTED);
            Ui.textCentered(c, Ui.fit(t.name, TILE - 8), tx + TILE / 2, ty + TILE_H - 15, hv ? WHITE : TEXT);
            if (hv) { hover = t; status = t.name + "  -  " + t.description; }
        }
        c.disableScissor();
        if (l.isEmpty()) Ui.textCentered(c, query.isEmpty() ? "No shapes here yet" : "No shape matches \"" + query + "\"", gx + gw / 2, gy + 30, TEXT_MUTED);
        if (max > 0) {
            int bh = Math.max(12, gh * gh / (rows * TILE_H));
            int bby = gy + (int) ((gh - bh) * (scroll / max));
            c.fill(gx + gw - 3, bby, gx + gw - 1, bby + bh, a(LINE_A));
        }
        // status line
        int fy = py + ph - 16;
        c.fill(px + 1, fy - 3, px + pw - 1, fy - 2, a(PANEL_BORDER));
        String foot = status != null ? status : l.size() + " shapes" + (query.isEmpty() ? " in " + category : " found") + "  ·  click to choose";
        Ui.text(c, Ui.fit(foot, pw - 14), px + 8, fy + 2, status != null ? ACCENT_LIGHT : TEXT_DIM);
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int cy = py + 27;
        for (String cat : categories()) {
            if (mx >= px + 6 && mx < px + SIDE && my >= cy && my < cy + 15) {
                category = cat; query = ""; scroll = 0; Sounds.click();
                return true;
            }
            cy += 16;
        }
        if (mx >= gx && mx < gx + gw && my >= gy && my < gy + gh) {
            List<ShapeType> l = shown();
            int col = (int) ((mx - gx) / TILE), row = (int) ((my - gy + scroll) / TILE_H);
            int i = row * cols + col;
            if (col < cols && i >= 0 && i < l.size()) {
                ShapeType t = l.get(i);
                used(t);
                Sounds.click();
                client.setScreen(parent);
                pick.accept(ShapeType.indexOf(t));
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
            if (!l.isEmpty()) { used(l.get(0)); client.setScreen(parent); pick.accept(ShapeType.indexOf(l.get(0))); }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
