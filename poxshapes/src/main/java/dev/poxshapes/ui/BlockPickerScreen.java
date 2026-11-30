package dev.poxshapes.ui;

import dev.poxshapes.Sounds;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static dev.poxshapes.ui.Theme.*;

/**
 * Every block of the game (mods included) as an icon grid with a search field. Typing searches right away.
 * With a {@link Hotbar} it works like the creative inventory: the 9 slots of the live editor hotbar are at the
 * bottom; click a block (or drag it onto a slot, or point at it and press 1-9) to put it into the hotbar.
 */
public class BlockPickerScreen extends Screen {
    /** One block in the list. */
    record Entry(Block block, String id, String name, String mod, ItemStack icon, int color) {}

    private static List<Entry> all;
    private static String lastSearch = "";

    private final Screen parent;
    private final Consumer<BlockState> pick;
    private String search;
    private List<Entry> shown = new ArrayList<>();
    private double scroll;
    private int px, py, pw, ph, gx, gy, gw, gh, cols;
    private static final int CELL = 22;

    /** The hotbar the picker edits (live editor). */
    public interface Hotbar {
        int size();
        String get(int i);
        void set(int i, String state);
        int selected();
        void select(int i);
    }

    private final Hotbar bar;
    private boolean searchFocused;
    private Entry dragEntry;
    private int dragSlot = -1;
    private double downX, downY;
    private boolean dragMoved;
    private static final int SLOT = 22;

    /** Hotbar editor: the picker stays open, blocks go into the slots. */
    public BlockPickerScreen(Screen parent, Hotbar bar) {
        super(Text.literal("Hotbar blocks"));
        this.parent = parent;
        this.pick = null;
        this.bar = bar;
        this.search = lastSearch;
    }

    public BlockPickerScreen(Screen parent, Consumer<BlockState> pick) {
        super(Text.literal("Choose a block"));
        this.parent = parent;
        this.pick = pick;
        this.bar = null;
        this.search = lastSearch;
        this.searchFocused = true;
    }

    @Override public boolean shouldPause() { return false; }

    static List<Entry> all() {
        if (all != null) return all;
        List<Entry> l = new ArrayList<>();
        for (Block b : Registries.BLOCK) {
            try {
                BlockState st = b.getDefaultState();
                if (st.isAir()) continue;
                String id = Registries.BLOCK.getId(b).toString();
                String name;
                try { name = b.getName().getString(); } catch (Exception e) { name = id; }
                ItemStack icon = new ItemStack(b);
                int color = 0x9CA3AF;
                try { color = st.getMapColor(null, null).color; } catch (Exception ignored) {}
                int c = id.indexOf(':');
                l.add(new Entry(b, id, name, c < 0 ? "minecraft" : id.substring(0, c), icon.isEmpty() ? null : icon, color == 0 ? 0x9CA3AF : color));
            } catch (Exception ignored) {}
        }
        // vanilla first, then by mod, then by name
        l.sort((p, q) -> {
            boolean pv = p.mod.equals("minecraft"), qv = q.mod.equals("minecraft");
            if (pv != qv) return pv ? -1 : 1;
            int m = p.mod.compareTo(q.mod);
            return m != 0 ? m : p.name.compareToIgnoreCase(q.name);
        });
        all = l;
        return l;
    }

    private void filter() {
        String q = search.trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        String mod = null;
        if (q.startsWith("@")) {   // @modid limits to one mod
            int sp = q.indexOf(' ');
            mod = sp < 0 ? q.substring(1) : q.substring(1, sp);
            q = sp < 0 ? "" : q.substring(sp + 1).trim();
        }
        for (Entry e : all()) {
            if (mod != null && !e.mod.startsWith(mod)) continue;
            if (!q.isEmpty() && !e.name.toLowerCase(Locale.ROOT).contains(q) && !e.id.contains(q)) continue;
            shown.add(e);
        }
        scroll = 0;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 20, 520);
        ph = height - 20;
        px = (width - pw) / 2;
        py = 10;
        gx = px + 8;
        gy = py + 46;
        gw = pw - 16;
        gh = ph - 46 - 26 - (bar != null ? SLOT + 14 : 0);
        cols = Math.max(1, gw / CELL);
        filter();
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float d) {
        c.fill(0, 0, width, height, a(BG, 0xD0));
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        Ui.box(c, px, py, pw, ph, a(PANEL, 0xF6), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.text(c, bar != null ? "HOTBAR BLOCKS" : "CHOOSE A BLOCK", px + 8, py + 7, WHITE);
        Ui.textRight(c, Ui.num(shown.size()) + " of " + Ui.num(all().size()) + " blocks", px + pw - 8, py + 7, TEXT_MUTED);

        // search field (always focused: just type)
        int sx = px + 8, sy = py + 20, sw = pw - 16;
        c.fill(sx, sy, sx + sw, sy + 18, a(0x000000));
        c.drawBorder(sx, sy, sw, 18, a(searchFocused ? WHITE : PANEL_BORDER));
        if (search.isEmpty()) Ui.text(c, searchFocused ? "Search name or id   (@mod to filter by mod)" : "Type to search (not E) or click here", sx + 5, sy + 5, TEXT_MUTED);
        String shownText = search;
        while (Ui.width(shownText) > sw - 14 && shownText.length() > 0) shownText = shownText.substring(1);
        Ui.text(c, shownText, sx + 5, sy + 5, WHITE);
        if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) Ui.text(c, "_", sx + 5 + Ui.width(shownText), sy + 5, WHITE);

        // grid
        int rows = (shown.size() + cols - 1) / cols;
        double max = Math.max(0, rows * CELL - gh);
        scroll = Math.max(0, Math.min(max, scroll));
        int ox = gx + (gw - cols * CELL) / 2;
        Entry hover = null;
        c.enableScissor(gx, gy, gx + gw, gy + gh);
        int first = (int) (scroll / CELL);
        for (int r = first; r < rows; r++) {
            int ry = gy + r * CELL - (int) scroll;
            if (ry > gy + gh) break;
            for (int k = 0; k < cols; k++) {
                int i = r * cols + k;
                if (i >= shown.size()) break;
                Entry e = shown.get(i);
                int cx = ox + k * CELL;
                boolean hv = mx >= cx && mx < cx + CELL && my >= ry && my < ry + CELL && my >= gy && my < gy + gh;
                if (hv) { hover = e; Ui.box(c, cx, ry, CELL, CELL, a(ROW_HOVER), a(ACCENT)); }
                if (e.icon != null) c.drawItem(e.icon, cx + 3, ry + 3);
                else Ui.box(c, cx + 5, ry + 5, 12, 12, a(e.color), a(PANEL_BORDER));
            }
        }
        c.disableScissor();
        if (shown.isEmpty()) Ui.textCentered(c, "Nothing found", px + pw / 2, gy + 20, TEXT_MUTED);
        if (max > 0) {
            int th = Math.max(12, (int) (gh * (gh / (double) (rows * CELL))));
            int ty = gy + (int) ((gh - th) * (scroll / max));
            c.fill(px + pw - 4, ty, px + pw - 2, ty + th, a(LINE_A));
        }

        // footer: hovered block
        int fy = py + ph - 18;
        c.fill(px + 8, fy - 4, px + pw - 8, fy - 3, a(PANEL_BORDER));
        if (hover != null) {
            Ui.text(c, Ui.fit(hover.name, pw / 2), px + 8, fy + 2, WHITE);
            Ui.textRight(c, Ui.fit(hover.id, pw / 2 - 16), px + pw - 8, fy + 2, hover.mod.equals("minecraft") ? TEXT_MUTED : ACCENT_LIGHT);
        } else Ui.text(c, bar != null ? "Click: into the selected slot · drag onto a slot · point + 1-9 · right click a slot: empty · E / Esc: back"
                : "Click a block to use it as brush  ·  Esc: back", px + 8, fy + 2, TEXT_MUTED);
        if (bar != null) renderBar(c, mx, my);
    }

    // ------------------------------------------------------------------ hotbar
    private int barX() { return px + pw / 2 - bar.size() * SLOT / 2; }
    private int barY() { return py + ph - 26 - SLOT - 6; }

    private int slotAt(double mx, double my) {
        if (bar == null) return -1;
        int x0 = barX(), y0 = barY();
        if (my < y0 || my >= y0 + SLOT || mx < x0 || mx >= x0 + bar.size() * SLOT) return -1;
        return (int) ((mx - x0) / SLOT);
    }

    private static ItemStack iconOf(String state) {
        if (state == null || state.isEmpty()) return null;
        BlockState st = dev.poxshapes.render.BlockStates.parse(state);
        if (st == null) return null;
        try { ItemStack s = new ItemStack(st.getBlock()); return s.isEmpty() ? null : s; } catch (Exception e) { return null; }
    }

    private void renderBar(DrawContext c, int mx, int my) {
        int x0 = barX(), y0 = barY();
        Ui.text(c, "HOTBAR", x0, y0 - 11, TEXT_MUTED);
        for (int i = 0; i < bar.size(); i++) {
            int x = x0 + i * SLOT;
            boolean sel = i == bar.selected(), hv = slotAt(mx, my) == i;
            Ui.box(c, x + 1, y0 + 1, SLOT - 2, SLOT - 2, a(sel ? SELECTED : hv ? ROW_HOVER : PANEL_LIGHT), a(sel || (hv && dragEntry != null) ? ACCENT : PANEL_BORDER));
            ItemStack icon = iconOf(bar.get(i));
            if (icon != null && !(dragSlot == i && dragMoved)) c.drawItem(icon, x + 3, y0 + 3);
            else if (icon == null) Ui.textCentered(c, Integer.toString(i + 1), x + SLOT / 2, y0 + 7, TEXT_MUTED);
        }
        // the dragged block follows the mouse
        if (dragMoved) {
            ItemStack icon = dragEntry != null ? dragEntry.icon : dragSlot >= 0 ? iconOf(bar.get(dragSlot)) : null;
            if (icon != null) c.drawItem(icon, mx - 8, my - 8);
        }
    }

    private void put(int slot, Entry e) {
        bar.set(slot, dev.poxshapes.render.BlockStates.toText(e.block.getDefaultState()));
        bar.select(slot);
        Sounds.click();
    }

    private Entry at(double mx, double my) {
        if (mx < gx || mx >= gx + gw || my < gy || my >= gy + gh) return null;
        int ox = gx + (gw - cols * CELL) / 2;
        int k = (int) Math.floor((mx - ox) / CELL);
        if (k < 0 || k >= cols) return null;
        int r = (int) ((my - gy + scroll) / CELL);
        int i = r * cols + k;
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (bar != null) {
            int sx = px + 8, sy = py + 20;
            searchFocused = mx >= sx && mx < px + pw - 8 && my >= sy && my < sy + 18;
            downX = mx; downY = my; dragMoved = false;
            int slot = slotAt(mx, my);
            if (slot >= 0) {
                if (button == 1) { bar.set(slot, ""); Sounds.click(); }
                else { bar.select(slot); dragSlot = slot; Sounds.click(); }
                return true;
            }
            Entry e = at(mx, my);
            if (e != null && button == 0) { dragEntry = e; return true; }
            if (mx < px || mx >= px + pw || my < py || my >= py + ph) { close(); return true; }
            return true;
        }
        Entry e = at(mx, my);
        if (e != null) {
            Sounds.click();
            lastSearch = search;
            client.setScreen(parent);
            pick.accept(e.block.getDefaultState());
            return true;
        }
        if (mx < px || mx >= px + pw || my < py || my >= py + ph) { close(); return true; }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if ((dragEntry != null || dragSlot >= 0) && Math.abs(mx - downX) + Math.abs(my - downY) > 4) dragMoved = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (bar == null) return true;
        int slot = slotAt(mx, my);
        if (dragEntry != null) {
            if (dragMoved) { if (slot >= 0) put(slot, dragEntry); }
            else put(bar.selected(), dragEntry);     // plain click: into the selected slot
        } else if (dragSlot >= 0 && dragMoved && slot >= 0 && slot != dragSlot) {   // drag a slot onto another: swap
            String a = bar.get(dragSlot), b = bar.get(slot);
            bar.set(dragSlot, b);
            bar.set(slot, a);
            bar.select(slot);
            Sounds.click();
        }
        dragEntry = null;
        dragSlot = -1;
        dragMoved = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= v * CELL * 2;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (bar != null && !searchFocused) {
            if (key == 256 || key == 69) { close(); return true; }      // Esc / E
            if (key >= 49 && key <= 57) {                               // 1-9: hovered block into that slot
                double mx = client.mouse.getX() * width / client.getWindow().getWidth(), my = client.mouse.getY() * height / client.getWindow().getHeight();
                Entry e = at(mx, my);
                int slot = key - 49;
                if (slot < bar.size()) { if (e != null) put(slot, e); else bar.select(slot); }
                return true;
            }
            if (key == 266) { scroll -= gh; return true; }
            if (key == 267) { scroll += gh; return true; }
            return true;
        }
        if (bar != null && (key == 256 || key == 257 || key == 335)) { searchFocused = false; return true; }   // leave the search field
        if (key == 256) { close(); return true; }                       // Esc
        if (key == 259) {                                               // Backspace
            if (!search.isEmpty()) {
                search = Screen.hasControlDown() ? "" : search.substring(0, search.length() - 1);
                filter();
            }
            return true;
        }
        if (key == 257 || key == 335) {                                 // Enter: take the first hit
            if (!shown.isEmpty()) {
                lastSearch = search;
                client.setScreen(parent);
                pick.accept(shown.get(0).block.getDefaultState());
            }
            return true;
        }
        if (key == 266) { scroll -= gh; return true; }
        if (key == 267) { scroll += gh; return true; }
        return true;
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        if (bar != null && !searchFocused) {
            // just start typing to search (E closes, 1-9 fill slots)
            if (Character.isLetter(ch) && ch != 'e' && ch != 'E' || ch == '@') searchFocused = true;
            else return true;
        }
        if (ch >= 32 && ch != 127 && search.length() < 60) { search += ch; filter(); }
        return true;
    }

    @Override
    public void close() {
        lastSearch = search;
        client.setScreen(parent);
    }
}
