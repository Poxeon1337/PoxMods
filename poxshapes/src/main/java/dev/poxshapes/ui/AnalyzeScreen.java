package dev.poxshapes.ui;

import dev.poxshapes.Analysis;
import dev.poxshapes.Materials;
import dev.poxshapes.Sounds;
import dev.poxshapes.Stats;
import net.minecraft.block.Block;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.*;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/** Result of "count blocks in area": every block type with its count, most first. */
public class AnalyzeScreen extends Screen {
    private final Screen parent;
    private int px, py, pw, ph, ty, th;
    private double scroll;
    private final List<W> buttons = new ArrayList<>();
    private final Map<Object, ItemStack> icons = new HashMap<>();
    private Object lastHover;
    private static final int ROW_H = 18;

    public AnalyzeScreen(Screen parent) {
        super(Text.literal("Blocks in area"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        pw = Math.min(360, width - 16);
        ph = Math.min(height - 16, 320);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        ty = py + 24 + 16;
        th = ph - (ty - py) - 40;
        buttons.clear();
        int by = py + ph - 22, bw = (pw - 12 - 4) / 2;
        buttons.add(new Btn("Copy list", () -> { client.keyboard.setClipboard(Analysis.text()); Stats.toast("List copied"); })
                .icon(Icon.COPY).enabled(() -> !Analysis.running && !Analysis.result.isEmpty()).tipped("Copies the counts to the clipboard").at(px + 6, by, bw, 18));
        buttons.add(new Btn("Close", this::close).icon(Icon.CLOSE).tipped("Back  [Esc]").at(px + 6 + bw + 4, by, pw - 12 - bw - 4, 18));
    }

    @Override public void close() { client.setScreen(parent); }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0xB0)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        Ui.box(c, px, py, pw, ph, a(PANEL), a(PANEL_BORDER));
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        Ui.icon(c, Icon.SEARCH, px + 7, py + 6, 13, WHITE, ACCENT);
        Ui.text(c, "Blocks in the area", px + 24, py + 8, WHITE);
        c.fill(px + 1, py + 23, px + pw - 1, py + 24, a(PANEL_BORDER));
        Ui.text(c, "BLOCK", px + 30, py + 28, TEXT_MUTED);
        Ui.textRight(c, "COUNT", px + pw - 110, py + 28, TEXT_MUTED);
        Ui.textRight(c, "STACKS", px + pw - 10, py + 28, TEXT_MUTED);
        Object hover = null;
        String tip = null;
        for (W w : buttons) { boolean hv = w.over(mx, my); if (hv) { hover = w; tip = w.tip; } w.render(c, mx, my, hv); }
        List<Map.Entry<String, Integer>> l = new ArrayList<>(Analysis.result.entrySet());
        if (Analysis.running) l.sort((p, q) -> Integer.compare(q.getValue(), p.getValue()));
        int max = Math.max(0, l.size() * ROW_H - th);
        scroll = Math.max(0, Math.min(max, scroll));
        c.enableScissor(px + 1, ty, px + pw - 1, ty + th);
        for (int k = 0; k < l.size(); k++) {
            int ry = ty + k * ROW_H - (int) scroll;
            if (ry + ROW_H < ty || ry > ty + th) continue;
            var e = l.get(k);
            Block b = Analysis.blocks.get(e.getKey());
            ItemStack st = b == null ? null : icons.computeIfAbsent(b, q -> { try { return new ItemStack(b); } catch (Exception ex) { return null; } });
            if (st != null && !st.isEmpty()) {
                c.getMatrices().push();
                c.getMatrices().translate((float) px + 10, (float) ry + 2, 0f);
                c.getMatrices().scale(0.875f, 0.875f, 1f);
                c.drawItem(st, 0, 0);
                c.getMatrices().pop();
            }
            Ui.text(c, Ui.fit(b == null ? e.getKey() : b.getName().getString(), pw - 190), px + 30, ry + 5, TEXT);
            Ui.textRight(c, Ui.num(e.getValue()), px + pw - 110, ry + 5, WHITE);
            Ui.textRight(c, Materials.stacks(e.getValue()), px + pw - 10, ry + 5, TEXT_MUTED);
        }
        c.disableScissor();
        int sy = py + ph - 38;
        c.fill(px + 6, sy - 3, px + pw - 6, sy - 2, a(PANEL_BORDER));
        String foot = tip != null ? tip : Analysis.running ? "Counting... " + Analysis.progress() + "%"
                : Analysis.result.size() + " block types, " + Ui.num(Analysis.air) + " air";
        Ui.text(c, Ui.fit(foot, pw - 14), px + 8, sy + 2, tip != null ? ACCENT_LIGHT : Analysis.running ? ACCENT_LIGHT : TEXT_DIM);
        if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (W w : buttons) if (w.over(mx, my) && w.click(mx, my, button)) return true;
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
