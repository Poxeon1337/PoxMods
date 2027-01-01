package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.SchematicExport;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.util.*;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Blueprint library: all saved blueprints as cards with a picture from above, searchable by name, tag and
 * folder, with favourites. The selected blueprint shows a turning 3D preview and all actions: place, edit,
 * export for Litematica / WorldEdit, scale, copy, older versions and delete.
 */
public class LibraryScreen extends Screen {
    private final Screen parent;
    private static String query = "", folder = "";   // "" all, "*" favourites
    private static int sort = 0;                      // 0 name, 1 blocks, 2 size
    private static final String[] SORTS = {"Name", "Blocks", "Size"};
    private static String selected;
    private int px, py, pw, ph, gx, gy, gw, gh, sideX, sideW, cols;
    private double scroll, sideScroll;
    private int sideH;
    private final List<W> top = new ArrayList<>(), side = new ArrayList<>();
    private TextInput search;
    private List<String> shown = new ArrayList<>();
    private long listAt;
    private Object lastHover;
    private String tip;
    private static final int CARD_W = 84, CARD_H = 82;
    private static final Map<String, DynTex> THUMBS = new HashMap<>();
    private static final Map<String, Integer> THUMB_VER = new HashMap<>();

    public LibraryScreen(Screen parent) {
        super(Text.literal("Blueprint library"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        px = 8; py = 8; pw = width - 16; ph = height - 16;
        sideW = Math.min(190, Math.max(150, pw / 3));
        sideX = px + pw - sideW - 6;
        gx = px + 6; gy = py + 24 + 22 + 4; gw = sideX - gx - 8; gh = ph - (gy - py) - 6;
        cols = Math.max(1, (gw + 4) / (CARD_W + 4));
        top.clear();
        search = new TextInput(() -> query, v -> { query = v; listAt = 0; scroll = 0; }, 40).search(Icon.SEARCH, "Search name or tag");
        search.at(px + 6, py + 27, Math.min(170, gw / 2), 16);
        top.add(search);
        int x = px + 6 + Math.min(170, gw / 2) + 6;
        x = chip("All", "", x);
        x = chip("★", "*", x);
        for (String f : Library.folders()) { if (x > sideX - 70) break; x = chip(f, f, x); }
        Btn sb = new Btn(() -> "Sort: " + SORTS[sort], () -> { sort = (sort + 1) % SORTS.length; listAt = 0; });
        sb.tip("Sort by name, number of blocks or size");
        top.add(sb.at(sideX - 76, py + 26, 70, 18));
        Btn close = new Btn("", this::close).icon(Icon.CLOSE).tipped("Close  [Esc]");
        top.add(close.at(px + pw - 24, py + 3, 18, 18));
        Btn dir = new Btn("Open folder", PoxScreen::openBlueprintFolder).icon(Icon.FOLDER);
        dir.tip("Opens the folder with your blueprint files: copy files in, they show up here");
        int dw = Ui.width("Open folder") + 26;
        top.add(dir.at(px + pw - 28 - dw, py + 3, dw, 18));
        buildSide();
    }

    private int chip(String label, String value, int x) {
        int w = Ui.width(label) + 12;
        Btn b = new Btn(label, () -> { folder = value; listAt = 0; scroll = 0; });
        b.active(() -> folder.equals(value));
        b.tip(value.isEmpty() ? "All blueprints" : value.equals("*") ? "Favourites only" : "Folder " + value);
        top.add(b.at(x, py + 26, w, 18));
        return x + w + 4;
    }

    @Override public void close() { client.setScreen(parent); }

    private List<String> list() {
        if (System.currentTimeMillis() - listAt < 800) return shown;
        listAt = System.currentTimeMillis();
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<String> l = new ArrayList<>();
        for (String n : PoxScreen.bpNames()) {
            Library.Meta m = Library.meta(n);
            if (folder.equals("*") && !m.favorite) continue;
            if (!folder.isEmpty() && !folder.equals("*") && !m.folder.equalsIgnoreCase(folder)) continue;
            if (!q.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(q) && m.tags.stream().noneMatch(t -> t.toLowerCase(Locale.ROOT).contains(q))
                    && !m.folder.toLowerCase(Locale.ROOT).contains(q)) continue;
            l.add(n);
        }
        if (sort == 1) l.sort((a, b) -> Integer.compare(size(b), size(a)));
        else if (sort == 2) l.sort((a, b) -> Long.compare(vol(b), vol(a)));
        l.sort((a, b) -> Boolean.compare(Library.meta(b).favorite, Library.meta(a).favorite));   // favourites first (stable)
        shown = l;
        if (selected == null && !l.isEmpty()) { selected = l.get(0); buildSide(); }
        return l;
    }

    /** Files were replaced while this is open. */
    public void filesChanged() { listAt = 0; buildSide(); }

    private static int size(String n) { Blueprint b = Blueprint.get(n); return b == null ? 0 : b.size(); }
    private static long vol(String n) { Blueprint b = Blueprint.get(n); return b == null ? 0 : (long) b.sizeX * b.sizeY * b.sizeZ; }

    // ------------------------------------------------------------------ side panel (selected blueprint)
    private int sy;

    private <T extends W> T addSide(T w, int h) {
        w.at(sideX + 6, sy, sideW - 12, h);
        side.add(w);
        sy += h + 4;
        return w;
    }

    private void sideButtons(W... bs) {
        int n = bs.length, w = (sideW - 12 - (n - 1) * 4) / n;
        for (int i = 0; i < n; i++) {
            int bx = sideX + 6 + i * (w + 4);
            bs[i].at(bx, sy, i == n - 1 ? sideX + sideW - 6 - bx : w, 18);
            side.add(bs[i]);
        }
        sy += 22;
    }

    private void buildSide() {
        side.clear();
        sy = py + 24 + 6;
        String n = selected;
        Blueprint b = n == null ? null : Blueprint.get(n);
        if (b == null) { sideH = 0; return; }
        Library.Meta m = Library.meta(n);
        addSide(new BlueprintView.Preview(() -> selected, this::edit).tip("Drag to turn, click then scroll to zoom, double click to edit"), Math.max(70, Math.min(120, ph - 190)));
        addSide(new Label(() -> n, () -> WHITE), 9);
        addSide(new Info("Size", () -> b.sizeX + " × " + b.sizeY + " × " + b.sizeZ, () -> TEXT), 9);
        addSide(new Info("Blocks", () -> Ui.num(b.size()) + "  (" + b.palette.length + " types)", () -> TEXT), 9);
        sideButtons(new Btn("Place it", () -> put(n)).icon(Icon.DOWNLOAD).accent().tipped("Shows the blueprint as guide blocks where you look, in front of you  (or double click its picture)"),
                new Btn("Edit 3D", this::edit).icon(Icon.CUBE).tipped("Opens the 3D editor"));
        if (!b.extras.isEmpty()) addSide(new Info("Entities / signs", () -> Ui.num(b.extras.size()), () -> TEXT_DIM), 9);
        addSide(new Toggle("Favourite", () -> m.favorite, v -> { m.favorite = v; Library.save(); listAt = 0; }).tip("Favourites come first"), 16);
        addSide(new TextInput(() -> m.folder, v -> { m.folder = v.trim(); Library.save(); listAt = 0; init(); }, 24).labeled("Folder", "none")
                .tip("Sort blueprints into folders, e.g. Houses"), 16);
        addSide(new TextInput(() -> String.join(", ", m.tags), v -> {
            m.tags.clear();
            for (String t : v.split(",")) if (!t.isBlank()) m.tags.add(t.trim());
            Library.save();
            listAt = 0;
        }, 80).labeled("Tags", "e.g. medieval, small").tip("Words to find it with the search, separated by commas"), 16);
        sideButtons(new Btn("Time-lapse", () -> TimelapseScreen.open(this, n)).icon(Icon.PLAY).tipped("Shows how it grows, with a camera ride - only on your screen, also in Survival"));
        if (dev.poxshapes.creative.WorldWriter.creative()) {
            Btn now = new Btn("Build it now", () -> PoxScreen.buildNow(n));
            now.icon(Icon.BOLT).enabled(dev.poxshapes.creative.WorldWriter::allowed).tip("Creative: sets it with real blocks, on the block you looked at (else where you stand)");
            Btn un = new Btn("Undo", dev.poxshapes.creative.Placing::undo);
            un.icon(Icon.UNDO).enabled(() -> dev.poxshapes.creative.WorldWriter.last() != null).tip("Takes the last real blocks back");
            sideButtons(now, un);
        }
        sideButtons(new Btn(".litematic", () -> export(b, true)).icon(Icon.UPLOAD).tipped("Saves it for Litematica in .minecraft/schematics/PoxShapes"),
                new Btn(".schem", () -> export(b, false)).icon(Icon.UPLOAD).tipped("Saves it for WorldEdit in .minecraft/schematics/PoxShapes"));
        sideButtons(new Btn("×2", () -> copyAs(b.scaled(free(n + " x2"), true))).tipped("Twice as big: every block becomes 2 x 2 x 2 (as a new blueprint)"),
                new Btn("½", () -> copyAs(b.scaled(free(n + " half"), false))).tipped("Half as big (as a new blueprint)"),
                new Btn("Copy", () -> copyAs(b.renamed(free(n + " copy")))).icon(Icon.COPY).tipped("Makes a copy"));
        List<Path> hist = Blueprint.history(n);
        if (!hist.isEmpty()) {
            addSide(new Header("Older versions"), 12);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd.MM. HH:mm");
            for (int i = 0; i < Math.min(4, hist.size()); i++) {
                Path p = hist.get(i);
                String label;
                try { label = f.format(new Date(Long.parseLong(p.getFileName().toString().replace(".pxbp", "")))); } catch (Exception e) { label = p.getFileName().toString(); }
                Btn rb = new Btn("Restore " + label, () -> {
                    if (Blueprint.restore(n, p)) { Stats.toast("Older version restored"); ShapeManager.blueprintChanged(n); buildSide(); }
                });
                rb.icon(Icon.RESET).tip("Puts this version back (the current one is kept in the history)");
                sideButtons(rb);
            }
        }
        sideButtons(new DangerBtn("Delete", () -> {
            Blueprint.delete(n);
            selected = null;
            listAt = 0;
            PoxScreen.bpCacheAt = 0;
            buildSide();
        }));
        sideH = sy - (py + 24 + 6);
    }

    private void put(String n) {
        dev.poxshapes.shape.Shape s = ShapeManager.placeBlueprintAhead(n);
        if (s == null) return;
        client.setScreen(null);
        ShapeManager.sayPlaced(s);
    }

    private static String free(String base) {
        List<String> have = Blueprint.names();
        String n = base;
        for (int i = 2; containsIgnoreCase(have, n); i++) n = base + " " + i;
        return n;
    }

    private static boolean containsIgnoreCase(List<String> l, String s) { for (String x : l) if (x.equalsIgnoreCase(s)) return true; return false; }

    private void copyAs(Blueprint nb) {
        try {
            Blueprint.save(nb);
            PoxScreen.bpCacheAt = 0;
            selected = nb.name;
            listAt = 0;
            buildSide();
            Stats.toast("Saved \"" + nb.name + "\"");
        } catch (Exception e) { Stats.toast("Could not save"); }
    }

    private void export(Blueprint b, boolean lit) {
        try {
            Path dir = PoxScreen.schematicsDir().resolve("PoxShapes");
            String fn = b.name.replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
            Path f = dir.resolve(fn + (lit ? ".litematic" : ".schem"));
            String author = client.getSession() != null ? client.getSession().getUsername() : "PoxShapes";
            if (lit) SchematicExport.writeLitematic(b, f, author); else SchematicExport.writeSponge(b, f);
            Stats.toast("Saved schematics/PoxShapes/" + f.getFileName());
        } catch (Exception e) {
            Stats.toast("Export failed: " + e.getMessage());
        }
    }

    private void edit() {
        Blueprint b = selected == null ? null : Blueprint.get(selected);
        if (b != null) client.setScreen(new BlueprintEditorScreen(this, b));
    }

    // ------------------------------------------------------------------ rendering
    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0xC8)); }

    private DynTex thumb(String n) {
        Blueprint b = Blueprint.get(n);
        if (b == null) return null;
        int ver = Blueprint.version(n);
        DynTex t = THUMBS.get(n.toLowerCase(Locale.ROOT));
        if (t != null && THUMB_VER.getOrDefault(n.toLowerCase(Locale.ROOT), -1) == ver) return t;
        if (t == null) { t = new DynTex("bp"); THUMBS.put(n.toLowerCase(Locale.ROOT), t); }
        t.upload(Library.thumbnail(b, 64), 64, 64);
        THUMB_VER.put(n.toLowerCase(Locale.ROOT), ver);
        return t;
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.FOLDER, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, "Blueprint library", px + 24, py + 8, WHITE);
        List<String> l = list();
        Ui.text(c, l.size() + " of " + PoxScreen.bpNames().length, px + 24 + Ui.width("Blueprint library") + 8, py + 8, TEXT_DIM);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));
        c.fill(sideX - 4, py + 24, sideX - 3, py + ph - 1, a(PANEL_BORDER));
        tip = null;
        Object hover = null;
        for (W w : top) { boolean hv = w.over(mx, my); if (hv) { hover = w; tip = w.tip; } w.render(c, mx, my, hv); }

        // grid
        int rows = (l.size() + cols - 1) / cols;
        int max = Math.max(0, rows * (CARD_H + 4) - gh);
        scroll = Math.max(0, Math.min(max, scroll));
        c.enableScissor(gx, gy, gx + gw, gy + gh);
        for (int i = 0; i < l.size(); i++) {
            int cx = gx + (i % cols) * (CARD_W + 4), cy = gy + (i / cols) * (CARD_H + 4) - (int) scroll;
            if (cy + CARD_H < gy || cy > gy + gh) continue;
            String n = l.get(i);
            boolean sel = n.equalsIgnoreCase(selected);
            boolean hv = mx >= cx && mx < cx + CARD_W && my >= cy && my < cy + CARD_H && my >= gy && my < gy + gh;
            Ui.box(c, cx, cy, CARD_W, CARD_H, a(sel ? SELECTED : hv ? ROW_HOVER : PANEL_LIGHT), a(sel ? ACCENT : PANEL_BORDER));
            Ui.box(c, cx + (CARD_W - 60) / 2 - 1, cy + 4, 62, 54, a(INPUT_BG), a(PANEL_BORDER));
            DynTex t = thumb(n);
            if (t != null && t.ready()) t.draw(c, cx + (CARD_W - 52) / 2f, cy + 5, 52, 52);
            Library.Meta m = Library.meta(n);
            if (m.favorite) Ui.icon(c, Icon.STAR, cx + CARD_W - 13, cy + 3, 10, CONFLICT, CONFLICT);
            Ui.textCentered(c, Ui.fit(n, CARD_W - 6), cx + CARD_W / 2, cy + 61, hv || sel ? WHITE : TEXT);
            Blueprint b = Blueprint.get(n);
            if (b != null) Ui.textCentered(c, Ui.fit(Ui.num(b.size()) + " blocks", CARD_W - 6), cx + CARD_W / 2, cy + 71, TEXT_MUTED);
            if (hv) { hover = "c" + i; tip = n + (m.tags.isEmpty() ? "" : "  ·  " + String.join(", ", m.tags)) + "  ·  double click: place"; }
        }
        c.disableScissor();
        if (l.isEmpty()) Ui.textCentered(c, PoxScreen.bpNames().length == 0 ? "No blueprints yet - capture or import one" : "Nothing matches", gx + gw / 2, gy + 30, TEXT_MUTED);
        if (max > 0) {
            int bh = Math.max(10, gh * gh / Math.max(1, rows * (CARD_H + 4)));
            int bby = gy + (int) ((gh - bh) * (scroll / max));
            c.fill(gx + gw + 2, bby, gx + gw + 4, bby + bh, a(LINE_A));
        }

        // side
        int sTop = py + 24 + 6, sBot = py + ph - 6, sMax = Math.max(0, sideH - (sBot - sTop));
        sideScroll = Math.max(0, Math.min(sMax, sideScroll));
        for (W w : side) w.y = w.baseY - (int) sideScroll;
        c.enableScissor(sideX, sTop, sideX + sideW, sBot);
        for (W w : side) {
            if (w.y + w.h < sTop || w.y > sBot) continue;
            boolean hv = w.over(mx, my) && my >= sTop && my < sBot;
            if (hv) { hover = w; if (w.tip != null) tip = w.tip; }
            w.render(c, mx, my, hv);
        }
        c.disableScissor();
        if (side.isEmpty()) Ui.textCentered(c, "Choose a blueprint", sideX + sideW / 2, sTop + 40, TEXT_MUTED);
        if (tip != null) {
            int tw = Math.min(gw, Ui.width(tip) + 8);
            Ui.box(c, gx, py + ph - 20, tw, 14, a(PANEL), a(PANEL_BORDER));
            Ui.text(c, Ui.fit(tip, tw - 8), gx + 4, py + ph - 17, ACCENT_LIGHT);
        }
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    private long lastClick;
    private String lastClicked;

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (W w : top) {
            if (w.over(mx, my) && w.click(mx, my, button)) return true;
            else if (w.focused() && !w.over(mx, my)) w.blur();
        }
        for (W w : new ArrayList<>(side)) {
            if (w.over(mx, my)) { if (w.click(mx, my, button)) return true; }
            else if (w.focused()) w.blur();
        }
        if (mx >= gx && mx < gx + gw && my >= gy && my < gy + gh) {
            List<String> l = list();
            int col = (int) ((mx - gx) / (CARD_W + 4)), row = (int) ((my - gy + scroll) / (CARD_H + 4));
            int i = row * cols + col;
            if (col < cols && i >= 0 && i < l.size()) {
                String n = l.get(i);
                long now = System.currentTimeMillis();
                if (n.equals(lastClicked) && now - lastClick < 350) { put(n); return true; }
                lastClicked = n; lastClick = now;
                if (!n.equalsIgnoreCase(selected)) { selected = n; sideScroll = 0; buildSide(); }
                Sounds.click();
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        for (W w : side) w.drag(mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        for (W w : side) w.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (mx >= sideX) {
            for (W w : side) if (w instanceof BlueprintView.Preview && w.over(mx, my) && w.scroll(mx, my, v)) return true;
            sideScroll -= v * 14;
        } else scroll -= v * 24;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        for (W w : top) if (w.focused() && w.key(key, mods)) return true;
        for (W w : side) if (w.focused() && w.key(key, mods)) return true;
        if (key == 256) { close(); return true; }
        if (hasControlDown() && key == 70) { search.focus(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        for (W w : top) if (w.focused() && w.chr(chr)) return true;
        for (W w : side) if (w.focused() && w.chr(chr)) return true;
        return super.charTyped(chr, mods);
    }

    @Override
    public void removed() {
        BlueprintView.Preview.releaseCache();
    }
}
