package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.shape.Shape;
import net.minecraft.block.Block;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * Material list of the selected shape: what is still needed, what you carry, what is in your chests and what you
 * still have to get. Click a row to focus on that block ("Select several": more than one), right click swaps the
 * block for this placed shape; the field in the title bar filters the list by name.
 */
public class MaterialScreen extends Screen {
    private final Screen parent;
    private final Shape shape;
    private static boolean layerOnly, hideDone = true, useChests = true, several;
    private String filter = "";
    private TextInput filterBox;
    private List<Materials.Row> rows = new ArrayList<>();
    private long rowsAt;
    private int px, py, pw, ph, ty, th;
    private double scroll;
    private final List<W> buttons = new ArrayList<>();
    private Object lastHover;
    private static final int ROW_H = 18;
    /** Which part of the shape is built now. */
    private Dropdown part;

    public MaterialScreen(Screen parent, Shape shape) {
        super(Text.literal("Materials"));
        this.parent = parent;
        this.shape = shape;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        pw = Math.min(440, width - 16);
        ph = Math.min(height - 16, 360);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        ty = py + 24 + 20 + 14;
        th = ph - (ty - py) - 42;   // the list ends above the totals line
        buttons.clear();
        int by = py + 24 + 1, x = px + 6;
        buttons.add(toggle("Shown layers", () -> layerOnly, () -> layerOnly = !layerOnly, "Count only the layers shown in layer mode").at(x, by, 92, 18));
        buttons.add(toggle("Hide done", () -> hideDone, () -> hideDone = !hideDone, "Hide blocks that are finished").at(x + 96, by, 74, 18));
        buttons.add(toggle("Use chests", () -> useChests, () -> useChests = !useChests,
                "\"To get\" also counts what is in your remembered chests").at(x + 174, by, 78, 18));
        buttons.add(toggle("Select several", () -> several, () -> several = !several,
                "On: every block you click is shown clearly, the others are dimmed (click again: take it out)").at(x + 256, by, Math.min(96, pw - 12 - 256), 18));
        part = shape.rt.full == null || dev.poxshapes.LiveEdit.isLive(shape) ? null : new Dropdown("", () -> dev.poxshapes.Part.NAMES, () -> dev.poxshapes.Part.choice(shape), i -> {
            if (i == dev.poxshapes.Part.OWN) {
                ShapeManager.select(ShapeManager.shapes.indexOf(shape));
                PoxScreen.openCard("part");
                client.setScreen(new PoxScreen(null));
                return;
            }
            dev.poxshapes.Part.choose(shape, i);
            rowsAt = 0;
        });
        if (part != null) part.tip("Only the blocks of this part of the shape; the rest is hidden until you choose it again").at(px + pw - 6 - Math.min(150, pw / 3) - 96, py + 4, 90, 16);
        int fw = Math.min(150, pw / 3);
        filterBox = new TextInput(() -> filter, v -> { filter = v; scroll = 0; }, 40).search(Icon.SEARCH, "Filter, e.g. glass");
        filterBox.tip("Shows only blocks whose name has these words  [Ctrl+F]").at(px + pw - 6 - fw, py + 4, fw, 16);
        buttons.add(filterBox);
        if (part != null) buttons.add(part);
        int bw = (pw - 12 - 3 * 4) / 4, bby = py + ph - 22;
        buttons.add(new Btn("Copy list", this::copy).icon(Icon.COPY).tipped("Copies the shopping list to the clipboard").at(px + 6, bby, bw, 18));
        buttons.add(new Btn("Save list", this::saveFile).icon(Icon.SAVE).tipped("Writes the shopping list to config/poxshapes/lists").at(px + 6 + (bw + 4), bby, bw, 18));
        buttons.add(new Btn("Reset swaps", () -> { shape.swaps.clear(); ShapeManager.changed(shape, true); rowsAt = 0; })
                .icon(Icon.RESET).enabled(() -> !shape.swaps.isEmpty()).tipped("Back to the original blocks of this shape").at(px + 6 + 2 * (bw + 4), bby, bw, 18));
        buttons.add(new Btn("Close", this::close).icon(Icon.CLOSE).tipped("Back  [Esc]").at(px + 6 + 3 * (bw + 4), bby, pw - 12 - 3 * (bw + 4), 18));
    }

    private static Btn toggle(String label, java.util.function.BooleanSupplier on, Runnable flip, String tip) {
        Btn b = new Btn(label, flip);
        b.active(on);
        b.tip(tip);
        return b;
    }

    @Override
    public void close() { client.setScreen(parent); }

    private List<Materials.Row> visible() {
        if (System.currentTimeMillis() - rowsAt > 500) {
            rows = Materials.rows(shape, layerOnly);
            rowsAt = System.currentTimeMillis();
        }
        String[] words = filter.trim().toLowerCase(java.util.Locale.ROOT).split("\\s+");
        if (!hideDone && filter.isBlank()) return rows;
        List<Materials.Row> l = new ArrayList<>();
        for (Materials.Row r : rows) if ((!hideDone || r.left > 0) && matches(r, words)) l.add(r);
        return l;
    }

    /** Every word of the filter is in the block's name or id ("glass" finds all stained glass and panes). */
    public static boolean matches(Materials.Row r, String[] words) {
        String n = (r.name == null ? "" : r.name).toLowerCase(java.util.Locale.ROOT);
        String id = r.block instanceof Block b ? net.minecraft.registry.Registries.BLOCK.getId(b).getPath() : r.itemId != null ? r.itemId : "";
        for (String w : words) if (!w.isEmpty() && !n.contains(w) && !id.contains(w)) return false;
        return true;
    }

    private void copy() {
        client.keyboard.setClipboard(Materials.shoppingList(shape, visible(), useChests));
        Stats.toast("Shopping list copied");
    }

    private void saveFile() {
        try {
            java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("poxshapes").resolve("lists");
            java.nio.file.Files.createDirectories(dir);
            String fn = shape.name.replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
            java.nio.file.Path f = dir.resolve((fn.isEmpty() ? "shape" : fn) + ".txt");
            java.nio.file.Files.writeString(f, Materials.shoppingList(shape, visible(), useChests));
            Stats.toast("Saved " + f.getFileName());
        } catch (Exception e) {
            Stats.toast("Could not save the list");
        }
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) {
        c.fill(0, 0, width, height, a(BG, 0xB0));
    }

    private final Map<Object, ItemStack> icons = new HashMap<>();

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.LIST, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, "Materials", px + 24, py + 8, WHITE);
        Ui.text(c, Ui.fit(shape.name, pw - 120 - filterBox.w - (part == null ? 0 : 96)), px + 24 + Ui.width("Materials") + 8, py + 8, TEXT_DIM);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));
        Object hover = null;
        String tip = null;
        for (W w : buttons) {
            boolean hv = w.over(mx, my);
            if (hv) { hover = w; tip = w.tip; }
            w.render(c, mx, my, hv);
        }
        // column header
        int hy = py + 24 + 22;
        int cName = px + 30, cLeft = px + pw - 236, cHave = px + pw - 178, cChest = px + pw - 120, cGet = px + pw - 58;
        Ui.text(c, "BLOCK", cName, hy, TEXT_MUTED);
        Ui.textRight(c, "LEFT", cLeft + 44, hy, TEXT_MUTED);
        Ui.textRight(c, "HAVE", cHave + 44, hy, TEXT_MUTED);
        Ui.textRight(c, "CHESTS", cChest + 44, hy, TEXT_MUTED);
        Ui.textRight(c, "TO GET", cGet + 44, hy, TEXT_MUTED);
        c.fill(px + 6, ty - 2, px + pw - 6, ty - 1, a(PANEL_BORDER));

        List<Materials.Row> l = visible();
        int max = Math.max(0, l.size() * ROW_H - th);
        scroll = Math.max(0, Math.min(max, scroll));
        c.enableScissor(px + 1, ty, px + pw - 1, ty + th);
        boolean canSwap = shape.rt.paletteSource != null;
        for (int k = 0; k < l.size(); k++) {
            Materials.Row r = l.get(k);
            int ry = ty + k * ROW_H - (int) scroll;
            if (ry + ROW_H < ty || ry > ty + th) continue;
            boolean focused = r.block instanceof Block b && Focus.has(b);
            boolean hv = mx >= px + 6 && mx < px + pw - 6 && my >= ry && my < ry + ROW_H && my >= ty && my < ty + th;
            if (focused) c.fill(px + 6, ry, px + pw - 6, ry + ROW_H, a(SELECTED));
            else if (hv) c.fill(px + 6, ry, px + pw - 6, ry + ROW_H, a(ROW_HOVER));
            ItemStack st = r.block instanceof Block b ? icons.computeIfAbsent(b, q -> { try { return new ItemStack(b); } catch (Exception e) { return null; } }) : r.item != null ? icons.computeIfAbsent(r.item, q -> new ItemStack(r.item)) : null;
            if (st != null && !st.isEmpty()) {
                c.getMatrices().push();
                c.getMatrices().translate((float) px + 10, (float) ry + 2, 0f);
                c.getMatrices().scale(0.875f, 0.875f, 1f);
                c.drawItem(st, 0, 0);
                c.getMatrices().pop();
            }
            boolean swapped = r.sourceId != null && shape.swaps.containsKey(r.sourceId);
            int swapX = px + pw - 6 - 0;
            Ui.text(c, Ui.fit(r.name + (swapped ? "  (swapped)" : ""), cLeft - cName - 4), cName, ry + 5, r.left == 0 ? TEXT_MUTED : hv || focused ? WHITE : TEXT);
            Ui.textRight(c, r.left == 0 ? "done" : Ui.num(r.left), cLeft + 44, ry + 5, r.left == 0 ? GOOD : TEXT);
            Ui.textRight(c, Ui.num(r.have), cHave + 44, ry + 5, r.have >= r.left && r.left > 0 ? GOOD : TEXT_DIM);
            Ui.textRight(c, r.chest == 0 ? "-" : Ui.num(r.chest), cChest + 44, ry + 5, TEXT_DIM);
            int get = useChests ? r.toGetAfterChests() : r.toGet();
            Ui.textRight(c, get == 0 ? (r.left == 0 ? "" : "✓") : Ui.num(get), cGet + 44, ry + 5, get == 0 ? GOOD : CONFLICT);
            if (hv) {
                hover = "row" + k;
                tip = r.item != null ? "Item frames, armour stands, paintings and what is in them" + (r.chests > 0 ? "  \u00b7  in " + r.chests + (r.chests == 1 ? " chest" : " chests") : "") : (several ? "Click: show this block clearly too (again: take it out)" : "Click: focus on this block") + (canSwap ? "  ·  Right click: swap it for another block" : "")
                        + (r.chests > 0 ? "  ·  in " + r.chests + (r.chests == 1 ? " chest" : " chests") : "");
            }
        }
        c.disableScissor();
        if (l.isEmpty()) Ui.textCentered(c, rows.isEmpty() ? "This shape has no block list (only blueprints, trees ...)"
                : !filter.isBlank() ? "No block matches \"" + Ui.fit(filter.trim(), 120) + "\"" : "Everything is done", px + pw / 2, ty + 20, TEXT_MUTED);
        if (max > 0) {
            int bh = Math.max(10, th * th / (l.size() * ROW_H));
            int by = ty + (int) ((th - bh) * (scroll / max));
            c.fill(px + pw - 4, by, px + pw - 2, by + bh, a(LINE_A));
        }
        // totals
        int left = 0, get = 0;
        boolean filtered = !filter.isBlank();
        for (Materials.Row r : filtered ? l : rows) { left += r.left; get += useChests ? r.toGetAfterChests() : r.toGet(); }
        int sy = py + ph - 38;
        c.fill(px + 6, sy - 3, px + pw - 6, sy - 2, a(PANEL_BORDER));
        Ui.text(c, tip != null ? Ui.fit(tip, pw - 14) : (filtered ? l.size() + " of " + rows.size() + " blocks  \u00b7  " : Focus.chosen() > 1 ? Focus.chosen() + " blocks shown clearly  \u00b7  " : "") + "Left " + Ui.num(left) + "  ·  to get " + Ui.num(get) + "  (" + Materials.stacks(get) + ")",
                px + 8, sy + 2, tip != null ? ACCENT_LIGHT : TEXT_DIM);
        if (part != null && part.open) {
            Dropdown.viewTop = 4;
            Dropdown.viewBottom = height - 4;
            c.draw();
            c.getMatrices().push();
            c.getMatrices().translate(0f, 0f, 300f);
            part.renderOverlay(c, mx, my);
            c.getMatrices().pop();
        }
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (part != null && part.open) {
            if (part.overOverlay(mx, my)) part.clickOverlay(mx, my); else if (!part.over(mx, my)) part.open = false; else part.click(mx, my, button);
            return true;
        }
        if (!filterBox.over(mx, my)) filterBox.blur();
        for (W w : buttons) if (w.over(mx, my) && w.click(mx, my, button)) { rowsAt = 0; return true; }
        if (mx >= px + 6 && mx < px + pw - 6 && my >= ty && my < ty + th) {
            List<Materials.Row> l = visible();
            int k = (int) ((my - ty + scroll) / ROW_H);
            if (k >= 0 && k < l.size()) {
                Materials.Row r = l.get(k);
                if (button == 1 && r.sourceId != null && shape.rt.paletteSource != null) {
                    String from = r.sourceId;
                    client.setScreen(new BlockPickerScreen(this, st -> {
                        String to = net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString();
                        if (to.equals(from)) shape.swaps.remove(from); else shape.swaps.put(from, to);
                        ShapeManager.changed(shape, true);
                        ShapeManager.markDirty();
                        rowsAt = 0;
                    }));
                    return true;
                }
                if (r.block instanceof Block b) {
                    if (several) Focus.toggle(b);
                    else Focus.choose(Focus.has(b) && Focus.chosen() == 1 ? null : b);
                    Sounds.click();
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (part != null && part.open) { part.scrollOverlay(v); return true; }
        scroll -= v * ROW_H;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (filterBox.key(key, mods)) return true;
        if (filterBox.focused()) return true;
        if (key == 256 && part != null && part.open) { part.open = false; return true; }
        if (key == 256) { close(); return true; }
        if (hasControlDown() && key == 70) { filterBox.focus(); return true; }   // Ctrl+F: filter
        if (hasControlDown() && key == 67) { copy(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char ch, int mods) { return filterBox.chr(ch) || super.charTyped(ch, mods); }
}
