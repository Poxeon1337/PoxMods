package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import dev.pox.poxkeyatlas.api.Assignment;
import dev.pox.poxkeyatlas.binding.BindingIndex;
import dev.pox.poxkeyatlas.binding.Combos;
import dev.pox.poxkeyatlas.layout.KeyLegends;
import dev.pox.poxkeyatlas.layout.MouseLayout;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pop-up next to a key: what is bound here, plus a searchable, collapsible list of all functions by mod. */
final class KeyPopup {
    private static final int W = 236;
    private static final int ROW = 14;
    private static final int HEADER = 0, ENTRY = 1;

    private record Row(int kind, String mod, KeyBinding kb, int count) {
    }

    final AtlasScreen screen;
    final PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
    final InputUtil.Key key;
    final List<Long> ids;
    final String legend;
    final TextFieldWidget search;
    final long opened = Util.getMeasuringTimeMs();
    final int x, y, w, h;

    private float scroll;
    private int assignedTop;
    private List<Object> assigned = new ArrayList<>(); // KeyBinding or add-on Assignment
    private KeyBinding captureFor;
    private final java.util.LinkedHashMap<Long, InputUtil.Key> captureHeld = new java.util.LinkedHashMap<>();
    private int searchY;
    private int listTop, listBottom;
    private final List<Row> rows = new ArrayList<>();

    KeyPopup(AtlasScreen screen, InputUtil.Key key, List<Long> ids, String legend, int ax, int ay, int aw, int ah) {
        this.screen = screen;
        this.key = key;
        this.ids = ids;
        this.legend = legend == null || legend.isEmpty() ? KeyLegends.shortName(key, screen.legendSet) : legend;
        this.w = W;
        this.h = Math.min(screen.height - AtlasScreen.TOOLBAR_H - 8, 280);
        int px = ax + aw + 10;
        if (px + w > screen.width - 6) {
            px = ax - w - 10;
        }
        if (px < 6) {
            px = Math.max(6, Math.min(screen.width - w - 6, ax + aw / 2 - w / 2));
        }
        int py = ay + ah / 2 - h / 2;
        py = Math.max(AtlasScreen.TOOLBAR_H + 2, Math.min(screen.height - h - 6, py));
        this.x = px;
        this.y = py;

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        search = new TextFieldWidget(tr, x + 12, y, w - 28, 10, Text.literal("Search"));
        search.setDrawsBackground(false);
        search.setMaxLength(64);
        search.setPlaceholder(Text.literal("Search functions or mods..."));
        search.setEditableColor(Theme.opaque(Theme.TEXT));
        search.setChangedListener(s -> scroll = 0);
    }

    boolean contains(double mx, double my) {
        return Ui.inside(mx, my, x, y, w, h);
    }

    private boolean isHere(KeyBinding kb) {
        InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(kb);
        return bound != null && ids.contains(BindingIndex.keyId(bound));
    }

    private void buildRows() {
        rows.clear();
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        for (Map.Entry<String, List<KeyBinding>> e : screen.index.byMod.entrySet()) {
            String mod = e.getKey();
            String modName = BindingIndex.modName(mod);
            boolean modMatches = !q.isEmpty() && modName.toLowerCase(Locale.ROOT).contains(q);
            List<KeyBinding> matches = new ArrayList<>();
            for (KeyBinding kb : e.getValue()) {
                if (q.isEmpty() || modMatches || BindingIndex.name(kb).toLowerCase(Locale.ROOT).contains(q)) {
                    matches.add(kb);
                }
            }
            if (matches.isEmpty()) {
                continue;
            }
            rows.add(new Row(HEADER, mod, null, matches.size()));
            boolean open = !q.isEmpty() || cfg.expandedMods.contains(mod);
            if (open) {
                for (KeyBinding kb : matches) {
                    rows.add(new Row(ENTRY, mod, kb, 0));
                }
            }
        }
    }

    void render(DrawContext ctx, int mx, int my, float delta) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        long now = Util.getMeasuringTimeMs();
        float t = cfg.animations ? Math.min(1f, (now - opened) / (130f / Math.max(0.1f, cfg.animationSpeed))) : 1f;
        float ease = 1f - (1f - t) * (1f - t);
        MatrixStack m = ctx.getMatrices();
        m.push();
        if (ease < 1f) {
            float s = 0.94f + 0.06f * ease;
            float cx = x + w / 2f, cy = y + h / 2f;
            m.translate(cx, cy, 0f);
            m.scale(s, s, 1f);
            m.translate(-cx, -cy, 0f);
        }

        float opacity = Math.max(0.95f, cfg.panelOpacity);
        Ui.panel(ctx, x, y, w, h, opacity);
        Ui.rect(ctx, x + 1, y + 1, w - 2, 1, Theme.opaque(Theme.ACCENT));

        // Header: key cap + full name + close
        int capW = Math.max(18, tr.getWidth(legend) + 10);
        KeyRenderer.drawKey(ctx, tr, x + 8, y + 7, capW, 16, 0, 0, 0, 0, Theme.ACCENT, 0xFFFFFF, legend);
        String full = key.getCategory() == InputUtil.Type.MOUSE ? MouseLayout.buttonName(key.getCode()) : key.getLocalizedText().getString();
        ctx.drawText(tr, Ui.trim(tr, full, w - capW - 44), x + 14 + capW, y + 11, Theme.opaque(Theme.TEXT), false);
        boolean closeHover = Ui.inside(mx, my, x + w - 17, y + 7, 12, 12);
        Icons.draw(ctx, Icons.CLOSE, x + w - 14, y + 10, Theme.opaque(closeHover ? 0xFFFFFF : Theme.TEXT_MUTED));

        // Assigned functions (bindings and add-on assignments)
        int cy = y + 30;
        assigned = new ArrayList<>();
        for (long id : ids) {
            assigned.addAll(screen.index.at(id));
        }
        for (long id : ids) {
            assigned.addAll(screen.extrasByKey.getOrDefault(id, List.of()));
        }
        ctx.drawText(tr, "ASSIGNED (" + assigned.size() + ")", x + 8, cy, Theme.opaque(Theme.TEXT_MUTED), false);
        cy += 11;
        assignedTop = cy;
        String hint = "Click a function to bind it to " + legend;
        if (assigned.isEmpty()) {
            ctx.drawText(tr, "Nothing is bound to this key yet.", x + 10, cy + 3, Theme.opaque(Theme.TEXT_DIM), false);
            cy += ROW;
        } else {
            for (Object o : assigned) {
                boolean rowHover = captureFor == null && Ui.inside(mx, my, x + 4, cy, w - 8, ROW);
                boolean removeHover = rowHover && Ui.inside(mx, my, x + w - 20, cy, 16, ROW);
                boolean comboHover = rowHover && o instanceof KeyBinding && Ui.inside(mx, my, x + w - 34, cy, 14, ROW);
                if (rowHover) {
                    Ui.rect(ctx, x + 4, cy, w - 8, ROW, Theme.opaque(Theme.ROW_HOVER));
                }
                String prefix, name, source;
                int dot;
                if (o instanceof KeyBinding kb) {
                    String mod = screen.index.modOf(kb);
                    prefix = Combos.prefix(kb, screen.legendSet);
                    name = BindingIndex.name(kb);
                    source = BindingIndex.modName(mod);
                    dot = Theme.modColor(mod);
                } else {
                    Assignment as = (Assignment) o;
                    prefix = Combos.prefix(as.modifiers(), screen.legendSet);
                    name = as.name();
                    source = as.group();
                    dot = as.color();
                }
                Ui.rect(ctx, x + 9, cy + 5, 4, 4, Theme.opaque(dot));
                String srcText = Ui.trim(tr, source, 60);
                int srcW = tr.getWidth(srcText);
                int tx = x + 17;
                int nameMax = w - 56 - srcW;
                if (!prefix.isEmpty()) {
                    String pre = Ui.trim(tr, prefix, nameMax / 2);
                    ctx.drawText(tr, pre, tx, cy + 3, Theme.opaque(Theme.ACCENT_LIGHT), false);
                    tx += tr.getWidth(pre);
                    nameMax -= tr.getWidth(pre);
                }
                ctx.drawText(tr, Ui.trim(tr, name, nameMax), tx, cy + 3, Theme.opaque(Theme.TEXT), false);
                Ui.textRight(ctx, tr, srcText, x + w - 37, cy + 3, Theme.opaque(Theme.TEXT_MUTED));
                if (o instanceof KeyBinding) {
                    Icons.draw(ctx, Icons.PLUS, x + w - 30, cy + 4, Theme.opaque(comboHover ? Theme.ACCENT_LIGHT : Theme.TEXT_MUTED));
                }
                Icons.draw(ctx, Icons.SMALL_X, x + w - 15, cy + 4, Theme.opaque(removeHover ? Theme.DANGER : Theme.TEXT_MUTED));
                if (removeHover) {
                    hint = "Remove " + name + " from " + legend;
                } else if (comboHover) {
                    hint = prefix.isEmpty() ? "Add a key combination (e.g. Alt + " + legend + ")" : "Change or remove the key combination";
                }
                cy += ROW;
            }
        }

        // Search
        cy += 5;
        Ui.rect(ctx, x + 6, cy, w - 12, 1, Theme.opaque(Theme.PANEL_BORDER));
        cy += 6;
        ctx.drawText(tr, "ADD FUNCTION", x + 8, cy, Theme.opaque(Theme.TEXT_MUTED), false);
        cy += 11;
        searchY = cy;
        boolean focused = search.isFocused();
        Ui.cutRect(ctx, x + 6, cy, w - 12, 16, Theme.opaque(focused ? Theme.ACCENT : Theme.PANEL_BORDER));
        Ui.rect(ctx, x + 7, cy + 1, w - 14, 14, Theme.opaque(Theme.INPUT_BG));
        search.setX(x + 12);
        search.setY(cy + 4);
        search.render(ctx, mx, my, delta);
        cy += 20;

        // Function list
        listTop = cy;
        listBottom = y + h - 16;
        buildRows();
        int contentH = rows.size() * ROW;
        float maxScroll = Math.max(0, contentH - (listBottom - listTop));
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        ctx.enableScissor(x + 2, listTop, x + w - 2, listBottom);
        for (int i = 0; i < rows.size(); i++) {
            int ry = listTop + i * ROW - Math.round(scroll);
            if (ry + ROW < listTop || ry > listBottom) {
                continue;
            }
            Row row = rows.get(i);
            boolean hover = my >= listTop && my < listBottom && Ui.inside(mx, my, x + 4, ry, w - 12, ROW);
            if (row.kind == HEADER) {
                boolean open = !search.getText().trim().isEmpty() || cfg.expandedMods.contains(row.mod);
                Ui.rect(ctx, x + 4, ry, w - 12, ROW - 1, Theme.opaque(hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT));
                Icons.draw(ctx, open ? Icons.TRI_DOWN : Icons.TRI_RIGHT, x + 8, ry + (open ? 5 : 4), Theme.opaque(Theme.TEXT_DIM));
                Ui.rect(ctx, x + 17, ry + 4, 5, 5, Theme.opaque(Theme.modColor(row.mod)));
                ctx.drawText(tr, Ui.trim(tr, BindingIndex.modName(row.mod), w - 70), x + 26, ry + 3, Theme.opaque(Theme.TEXT), false);
                Ui.textRight(ctx, tr, String.valueOf(row.count), x + w - 12, ry + 3, Theme.opaque(Theme.TEXT_MUTED));
                if (hover) {
                    hint = open ? "Collapse " + BindingIndex.modName(row.mod) : "Expand " + BindingIndex.modName(row.mod);
                }
            } else {
                if (hover) {
                    Ui.rect(ctx, x + 4, ry, w - 12, ROW, Theme.opaque(Theme.ROW_HOVER));
                }
                boolean here = isHere(row.kb);
                boolean unbound = BindingIndex.isUnbound(row.kb);
                int rightW;
                if (here) {
                    Icons.draw(ctx, Icons.CHECK, x + w - 20, ry + 4, Theme.opaque(Theme.GOOD));
                    rightW = 14;
                } else if (unbound) {
                    Ui.textRight(ctx, tr, "-", x + w - 12, ry + 3, Theme.opaque(Theme.TEXT_MUTED));
                    rightW = 10;
                } else {
                    String other = Combos.prefix(row.kb, screen.legendSet).replace(" + ", "+")
                            + KeyLegends.shortName(KeyBindingHelper.getBoundKeyOf(row.kb), screen.legendSet);
                    other = Ui.trim(tr, other, 50);
                    rightW = KeyRenderer.miniCap(ctx, tr, other, x + w - 11, ry + 1, 0x2E3238, Theme.TEXT_DIM) + 4;
                }
                int nameColor = here ? Theme.GOOD : unbound ? Theme.TEXT_DIM : Theme.TEXT;
                ctx.drawText(tr, Ui.trim(tr, BindingIndex.name(row.kb), w - 34 - rightW), x + 18, ry + 3, Theme.opaque(nameColor), false);
                if (hover) {
                    if (here) {
                        hint = "Click to unbind from " + legend;
                    } else if (unbound) {
                        hint = "Click to bind to " + legend;
                    } else {
                        hint = "Click to move from " + KeyLegends.shortName(KeyBindingHelper.getBoundKeyOf(row.kb), screen.legendSet) + " to " + legend;
                    }
                }
            }
        }
        ctx.disableScissor();

        // Scrollbar
        int areaH = listBottom - listTop;
        if (contentH > areaH && areaH > 0) {
            int barH = Math.max(12, areaH * areaH / contentH);
            int barY = listTop + Math.round((areaH - barH) * (scroll / Math.max(1f, maxScroll)));
            Ui.rect(ctx, x + w - 6, listTop, 2, areaH, Theme.opaque(Theme.PANEL_LIGHT));
            Ui.rect(ctx, x + w - 6, barY, 2, barH, Theme.opaque(Theme.TEXT_MUTED));
        }

        // Footer hint
        Ui.rect(ctx, x + 6, y + h - 15, w - 12, 1, Theme.opaque(Theme.PANEL_BORDER));
        ctx.drawText(tr, Ui.trim(tr, hint, w - 14), x + 8, y + h - 11, Theme.opaque(Theme.TEXT_MUTED), false);
        if (captureFor != null) {
            renderCapture(ctx, tr);
        }
        m.pop();
    }

    void mouseClicked(double mx, double my, int button) {
        if (Ui.inside(mx, my, x + w - 17, y + 7, 12, 12)) {
            screen.closePopup();
            return;
        }
        if (captureFor != null) {
            return; // waiting for keys
        }
        if (!assigned.isEmpty() && my >= assignedTop && my < assignedTop + assigned.size() * ROW) {
            int i = (int) ((my - assignedTop) / ROW);
            if (i < 0 || i >= assigned.size()) {
                return;
            }
            Object o = assigned.get(i);
            if (mx >= x + w - 20) {
                if (o instanceof KeyBinding kb) {
                    BindingIndex.unbind(kb);
                    Combos.set(kb, null);
                } else if (((Assignment) o).remove() != null) {
                    ((Assignment) o).remove().run();
                }
                screen.onBindingsChanged();
            } else if (mx >= x + w - 34 && o instanceof KeyBinding kb) {
                captureFor = kb;
                captureHeld.clear();
            }
            return;
        }
        if (Ui.inside(mx, my, x + 6, searchY, w - 12, 16)) {
            screen.focusField(search);
            search.mouseClicked(mx, my, button);
            return;
        }
        screen.focusField(null); // clicking anywhere else in the pop-up leaves the search bar
        if (my >= listTop && my < listBottom && mx >= x + 4 && mx < x + w - 8) {
            int i = (int) ((my - listTop + scroll) / ROW);
            if (i < 0 || i >= rows.size()) {
                return;
            }
            Row row = rows.get(i);
            if (row.kind == HEADER) {
                if (!cfg.expandedMods.remove(row.mod)) {
                    cfg.expandedMods.add(row.mod);
                }
                cfg.save();
            } else {
                if (isHere(row.kb)) {
                    BindingIndex.unbind(row.kb);
                } else {
                    BindingIndex.bind(row.kb, key);
                }
                screen.onBindingsChanged();
            }
        }
    }

    void mouseScrolled(double mx, double my, double amount) {
        scroll -= (float) (amount * ROW * 2);
    }

    // ------------------------------------------------------------------ key combination capture

    boolean capturing() {
        return captureFor != null;
    }

    void captureMouse(int button) {
        InputUtil.Key k = InputUtil.Type.MOUSE.createFromCode(button);
        captureHeld.putIfAbsent(BindingIndex.keyId(k), k);
    }

    void captureKey(int keyCode, int scanCode) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            captureFor = null;
            captureHeld.clear();
            return;
        }
        InputUtil.Key k = InputUtil.fromKeyCode(keyCode, scanCode);
        captureHeld.putIfAbsent(BindingIndex.keyId(k), k);
    }

    /** First key released ends the capture: everything held except this key becomes the combination. */
    void captureRelease(int keyCode, int scanCode) {
        if (captureFor == null || captureHeld.isEmpty()) {
            return;
        }
        List<InputUtil.Key> mods = new ArrayList<>();
        for (java.util.Map.Entry<Long, InputUtil.Key> e : captureHeld.entrySet()) {
            if (!ids.contains(e.getKey())) {
                mods.add(e.getValue());
            }
        }
        Combos.set(captureFor, mods);
        captureFor = null;
        captureHeld.clear();
        Sounds.key();
        screen.onBindingsChanged();
    }

    private void renderCapture(DrawContext ctx, TextRenderer tr) {
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(0f, 0f, 20f);
        Ui.rect(ctx, x + 1, y + 1, w - 2, h - 2, Theme.argb(0.94f, Theme.PANEL));
        int cy = y + h / 2 - 34;
        String title = "Key combination for";
        ctx.drawText(tr, title, x + (w - tr.getWidth(title)) / 2, cy, Theme.opaque(Theme.TEXT_MUTED), false);
        String name = Ui.trim(tr, BindingIndex.name(captureFor), w - 20);
        ctx.drawText(tr, name, x + (w - tr.getWidth(name)) / 2, cy + 11, Theme.opaque(0xFFFFFF), false);
        String held = captureHeld.isEmpty() ? "..." : Combos.prefix(new ArrayList<>(captureHeld.values()), screen.legendSet);
        if (held.endsWith(" + ")) held = held.substring(0, held.length() - 3);
        ctx.drawText(tr, held, x + (w - tr.getWidth(held)) / 2, cy + 28, Theme.opaque(Theme.ACCENT_LIGHT), false);
        String[] lines = {"Hold the extra key(s) or mouse buttons,",
                "e.g. Alt, A or Right Mouse, then let go.", "Press only " + legend + " to remove it.", "Esc = cancel."};
        for (int i = 0; i < lines.length; i++) {
            String l = Ui.trim(tr, lines[i], w - 12);
            ctx.drawText(tr, l, x + (w - tr.getWidth(l)) / 2, cy + 46 + i * 10, Theme.opaque(Theme.TEXT_DIM), false);
        }
        m.pop();
    }
}
