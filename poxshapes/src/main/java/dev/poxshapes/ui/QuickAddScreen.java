package dev.poxshapes.ui;

import dev.poxshapes.PoxShapes;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.Stats;
import dev.poxshapes.Thumbs;
import dev.poxshapes.shape.ParamSpec;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static dev.poxshapes.ui.Theme.*;

/**
 * "New shape" as a search field: type a name and, if you like, sizes ("circle 21", "cuboid 15 10 11"), Enter puts the
 * shape where you look. Numbers fill the size properties in their order. Saved blueprints are found too.
 */
public class QuickAddScreen extends Screen {
    private final Screen parent;
    private String query = "";
    private int sel;
    private static final String[] EXAMPLES = {"circle 21", "dome", "roof", "spiral stairs 5", "tree", "cuboid 15 10 11"};

    public QuickAddScreen(Screen parent) {
        super(Text.literal("New shape"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void close() { client.setScreen(parent); }
    @Override public void removed() { Thumbs.release(); }

    /** A hit: a shape type or a saved blueprint. */
    private record Hit(ShapeType type, String blueprint, String info, double[] sizes) {}

    /** Size properties of a type, in the order numbers fill them. */
    private static List<ParamSpec> sizeParams(ShapeType t) {
        List<ParamSpec> l = new ArrayList<>();
        for (ParamSpec p : t.params) if ((p.kind == ParamSpec.Kind.INT || p.kind == ParamSpec.Kind.NUMBER) && p.sectionName().equals("Size")) l.add(p);
        if (l.isEmpty()) for (ParamSpec p : t.params) if (p.kind == ParamSpec.Kind.INT || p.kind == ParamSpec.Kind.NUMBER) { l.add(p); break; }
        return l;
    }

    private static String num(double v) { return v == Math.floor(v) ? Long.toString((long) v) : Double.toString(v); }

    private List<Hit> hits() {
        List<String> words = new ArrayList<>();
        List<Double> nums = new ArrayList<>();
        for (String tok : query.toLowerCase(Locale.ROOT).trim().split("[\\s,x×]+")) {
            if (tok.isEmpty()) continue;
            try { nums.add(Double.parseDouble(tok)); } catch (NumberFormatException e) { words.add(tok); }
        }
        List<Hit> first = new ArrayList<>(), rest = new ArrayList<>();
        if (words.isEmpty()) return first;
        double[] sizes = nums.stream().mapToDouble(Double::doubleValue).toArray();
        for (ShapeType t : ShapeType.ALL) {
            if (t.id.equals("blueprint")) continue;
            String name = t.name.toLowerCase(Locale.ROOT), all = name + " " + t.category.toLowerCase(Locale.ROOT) + " " + t.description.toLowerCase(Locale.ROOT);
            boolean inName = true, inAll = true;
            for (String w : words) { if (!name.contains(w)) inName = false; if (!all.contains(w)) inAll = false; }
            if (!inAll) continue;
            List<ParamSpec> sp = sizeParams(t);
            StringBuilder info = new StringBuilder();
            for (int i = 0; i < Math.min(sizes.length, sp.size()); i++) info.append(i > 0 ? "  ·  " : "").append(sp.get(i).label).append(' ').append(num(sizes[i]));
            if (info.length() == 0) info.append(t.category);
            Hit h = new Hit(t, null, info.toString(), sizes);
            if (inName && name.startsWith(words.get(0))) first.add(h); else if (inName) first.add(h); else rest.add(h);
        }
        first.sort((a, b) -> Boolean.compare(!a.type.name.toLowerCase(Locale.ROOT).startsWith(words.get(0)), !b.type.name.toLowerCase(Locale.ROOT).startsWith(words.get(0))));
        for (String bp : PoxScreen.bpNames()) {
            boolean ok = true;
            for (String w : words) if (!bp.toLowerCase(Locale.ROOT).contains(w) && !"blueprint".contains(w)) ok = false;
            if (ok) rest.add(new Hit(null, bp, "your blueprint", sizes));
        }
        first.addAll(rest);
        return first.size() > 7 ? first.subList(0, 7) : first;
    }

    private void place(Hit h, boolean edit) {
        Sounds.click();
        Shape s;
        if (h.blueprint != null) {
            s = ShapeManager.placeBlueprint(h.blueprint);
            int[] b = ShapeManager.crosshairBlock();
            if (s != null && b != null) { s.x = b[0]; s.y = b[1] + 1; s.z = b[2]; ShapeManager.changed(s, true); }
        } else {
            ShapePickerScreen.used(h.type);
            s = ShapeManager.addWhereLooking(h.type);
            List<ParamSpec> sp = sizeParams(h.type);
            for (int i = 0; i < Math.min(h.sizes.length, sp.size()); i++) s.set(sp.get(i).key, h.sizes[i]);
            if (h.sizes.length > 0) ShapeManager.changed(s, true);
        }
        if (edit) { PoxScreen.openAt(PoxScreen.T_EDIT, null); client.setScreen(new PoxScreen(null)); return; }
        client.setScreen(null);
        if (s != null) Stats.toast(s.name + " placed  ·  hold " + PoxShapes.keyName(PoxShapes.ADJUST) + ": wheel = size, arrows = move");
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0x70)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        int w = Math.min(width - 16, 340), x = (width - w) / 2, y = Math.max(8, height / 6);
        List<Hit> l = hits();
        sel = Math.max(0, Math.min(l.size() - 1, sel));
        int h = 26 + l.size() * 22 + 20;
        Ui.box(c, x, y, w, h, a(PANEL), a(ACCENT));
        Ui.icon(c, Icon.SEARCH, x + 7, y + 8, 11, ACCENT_LIGHT, ACCENT_LIGHT);
        boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
        Ui.text(c, query.isEmpty() ? "What do you want to build?" : query + (caret ? "_" : ""), x + 24, y + 9, query.isEmpty() ? TEXT_MUTED : WHITE);
        c.fill(x + 1, y + 25, x + w - 1, y + 26, a(PANEL_BORDER));
        for (int i = 0; i < l.size(); i++) {
            Hit hit = l.get(i);
            int ry = y + 26 + i * 22;
            boolean hv = mx >= x && mx < x + w && my >= ry && my < ry + 22;
            if (i == sel) c.fill(x + 1, ry, x + w - 1, ry + 22, a(SELECTED));
            else if (hv) c.fill(x + 1, ry, x + w - 1, ry + 22, a(ROW_HOVER));
            if (hit.type != null) {
                DynTex tex = Thumbs.get(hit.type);
                if (tex != null && tex.ready()) tex.draw(c, x + 5, ry + 2, 18, 18);
            } else Ui.icon(c, Icon.FOLDER, x + 8, ry + 5, 12, TEXT, ACCENT);
            String name = hit.type != null ? hit.type.name : hit.blueprint;
            int nx = x + 28 + Ui.text(c, Ui.fit(name, 150), x + 28, ry + 7, i == sel ? WHITE : TEXT);
            Ui.text(c, Ui.fit(hit.info, w - 40 - Ui.width(Ui.fit(name, 150)) - (i == sel ? 110 : 0)), x + 36 + Ui.width(Ui.fit(name, 150)), ry + 7, TEXT_DIM);
            if (i == sel) Ui.textRight(c, "Enter: place it", x + w - 8, ry + 7, WHITE);
        }
        int fy = y + h - 20;
        if (!l.isEmpty()) c.fill(x + 1, fy, x + w - 1, fy + 1, a(PANEL_BORDER));
        Ui.text(c, l.isEmpty() ? (query.isEmpty() ? "Name first, then sizes if you like" : "Nothing found - try another word")
                : "Tab: place and edit   ·   Up / Down: choose   ·   Esc: close", x + 8, fy + 7, TEXT_DIM);
        // examples
        int ey = y + h + 8, ex = x;
        Ui.box(c, x, ey, w, 34, a(PANEL), a(PANEL_BORDER));
        Ui.text(c, "Try:", x + 8, ey + 5, TEXT_DIM);
        ex = x + 8;
        for (String e : EXAMPLES) {
            int ew = Ui.width(e) + 10;
            if (ex + ew > x + w - 8) break;
            boolean hv = mx >= ex && mx < ex + ew && my >= ey + 16 && my < ey + 29;
            Ui.box(c, ex, ey + 16, ew, 13, a(hv ? ROW_HOVER : PANEL_LIGHT), a(hv ? ACCENT : PANEL_BORDER));
            Ui.text(c, e, ex + 5, ey + 19, hv ? WHITE : TEXT_DIM);
            ex += ew + 3;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int w = Math.min(width - 16, 340), x = (width - w) / 2, y = Math.max(8, height / 6);
        List<Hit> l = hits();
        for (int i = 0; i < l.size(); i++) {
            int ry = y + 26 + i * 22;
            if (mx >= x && mx < x + w && my >= ry && my < ry + 22) { place(l.get(i), false); return true; }
        }
        int h = 26 + l.size() * 22 + 20, ey = y + h + 8, ex = x + 8;
        for (String e : EXAMPLES) {
            int ew = Ui.width(e) + 10;
            if (ex + ew > x + w - 8) break;
            if (mx >= ex && mx < ex + ew && my >= ey + 16 && my < ey + 29) { query = e; sel = 0; Sounds.click(); return true; }
            ex += ew + 3;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        if (ch >= ' ' && query.length() < 40) { query += ch; sel = 0; return true; }
        return super.charTyped(ch, mods);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        List<Hit> l = hits();
        if (key == 256) { close(); return true; }
        if (key == 259) { if (!query.isEmpty()) query = query.substring(0, query.length() - 1); sel = 0; return true; }
        if (key == 265) { sel = Math.max(0, sel - 1); return true; }
        if (key == 264) { sel = Math.min(Math.max(0, l.size() - 1), sel + 1); return true; }
        if ((key == 257 || key == 335 || key == 258) && !l.isEmpty()) { place(l.get(Math.min(sel, l.size() - 1)), key == 258); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
