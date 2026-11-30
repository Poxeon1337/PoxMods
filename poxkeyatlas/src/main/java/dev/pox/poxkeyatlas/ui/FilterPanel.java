package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import dev.pox.poxkeyatlas.binding.BindingIndex;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Drop-down under the filter button: highlight one mod's keys, or only keys with several functions. */
final class FilterPanel {
    private static final int ROW = 14;
    private static final int W = 190;

    private record Option(String id, String label, int color, int count) {
    }

    private final AtlasScreen screen;
    private final List<Option> options = new ArrayList<>();
    private float scroll;
    int x, y, w, h;

    FilterPanel(AtlasScreen screen) {
        this.screen = screen;
        int conflicts = 0;
        for (List<KeyBinding> list : screen.index.byKey.values()) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (KeyBinding kb : list) {
                if (!seen.add(dev.pox.poxkeyatlas.binding.Combos.signature(kb))) {
                    conflicts++;
                    break;
                }
            }
        }
        options.add(new Option(null, "All keys", Theme.TEXT_DIM, -1));
        options.add(new Option(AtlasScreen.FILTER_CONFLICTS, "Conflicts (same keys twice)", Theme.CONFLICT, conflicts));
        for (Map.Entry<String, List<KeyBinding>> e : screen.index.byMod.entrySet()) {
            int bound = 0;
            for (KeyBinding kb : e.getValue()) {
                if (!BindingIndex.isUnbound(kb)) {
                    bound++;
                }
            }
            if (bound > 0) {
                options.add(new Option(e.getKey(), BindingIndex.modName(e.getKey()), Theme.modColor(e.getKey()), bound));
            }
        }
    }

    private void layout() {
        w = W;
        h = Math.min(options.size() * ROW + 8, screen.height - 40);
        x = Math.max(6, screen.width - 28 - w);
        y = 28;
    }

    boolean contains(double mx, double my) {
        layout();
        return Ui.inside(mx, my, x, y, w, h);
    }

    void render(DrawContext ctx, int mx, int my) {
        layout();
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        Ui.panel(ctx, x, y, w, h, Math.max(0.95f, PoxKeyAtlasConfig.get().panelOpacity));
        float maxScroll = Math.max(0, options.size() * ROW + 8 - h);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        ctx.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        int ry = y + 4 - Math.round(scroll);
        for (Option o : options) {
            boolean selected = o.id == null ? screen.filterMod == null : o.id.equals(screen.filterMod);
            boolean hover = Ui.inside(mx, my, x + 2, ry, w - 4, ROW);
            if (selected || hover) {
                Ui.rect(ctx, x + 2, ry, w - 4, ROW, Theme.opaque(selected ? Theme.darken(Theme.ACCENT, 0.45f) : Theme.ROW_HOVER));
            }
            Ui.rect(ctx, x + 8, ry + 4, 5, 5, Theme.opaque(o.color));
            String count = o.count >= 0 ? String.valueOf(o.count) : "";
            ctx.drawText(tr, Ui.trim(tr, o.label, w - 40), x + 18, ry + 3, Theme.opaque(selected ? 0xFFFFFF : Theme.TEXT), false);
            Ui.textRight(ctx, tr, count, x + w - 8, ry + 3, Theme.opaque(Theme.TEXT_MUTED));
            ry += ROW;
        }
        ctx.disableScissor();
    }

    void mouseClicked(double mx, double my, int button) {
        int i = (int) ((my - (y + 4) + scroll) / ROW);
        if (i < 0 || i >= options.size()) {
            return;
        }
        screen.filterMod = options.get(i).id;
        screen.rebuild();
    }

    void mouseScrolled(double amount) {
        scroll -= (float) (amount * ROW * 2);
    }
}
