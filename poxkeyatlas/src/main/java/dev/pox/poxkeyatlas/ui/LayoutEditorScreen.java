package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import dev.pox.poxkeyatlas.layout.KeyDef;
import dev.pox.poxkeyatlas.layout.KeyLegends;
import dev.pox.poxkeyatlas.layout.KeyLegends.LegendSet;
import dev.pox.poxkeyatlas.layout.KeyboardLayout;
import dev.pox.poxkeyatlas.layout.LayoutManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Build your own keyboard: drag keys around (snaps to 1/4 key, Shift for fine steps), resize them,
 * give them a legend, and press the physical key to tell PoxKeyAtlas which key it is.
 */
public class LayoutEditorScreen extends net.minecraft.client.gui.screen.Screen {
    private static final int TOP_H = 30;
    private static final int BOTTOM_H = 58;

    private final AtlasScreen parent;
    private final PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
    private final List<DarkButton> buttons = new ArrayList<>();

    private KeyboardLayout layout;
    private String savedName;
    private boolean dirty;
    private KeyDef sel;
    private boolean dragging;
    private boolean capturing;
    private float grabX, grabY;
    private String status = "";
    private int statusColor = Theme.TEXT_DIM;
    private long statusAt;
    private long deleteArmedAt;

    private TextFieldWidget nameField;
    private TextFieldWidget legendField;
    private boolean syncing;

    private float u = 20f;
    private float minX, minY;
    private int ox, oy, canvasTop, canvasBottom;

    public LayoutEditorScreen(AtlasScreen parent) {
        super(Text.translatable("poxkeyatlas.editor.title"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ setup

    @Override
    protected void init() {
        buttons.clear();

        nameField = new TextFieldWidget(textRenderer, 80, 7, 118, 16, Text.literal("Layout name"));
        nameField.setMaxLength(40);
        nameField.setChangedListener(s -> {
            if (!syncing) dirty = true;
        });
        addSelectableChild(nameField);

        legendField = new TextFieldWidget(textRenderer, 52, height - 51, 64, 16, Text.literal("Legend"));
        legendField.setMaxLength(12);
        legendField.setPlaceholder(Text.literal("auto"));
        legendField.setChangedListener(s -> {
            if (!syncing && sel != null) {
                sel.label = s.isEmpty() ? null : s;
                dirty = true;
            }
        });
        addSelectableChild(legendField);

        if (layout == null) {
            openInitial();
        }

        // Top bar
        buttons.add(new DarkButton(6, 6, 48, 18, () -> "< Back", this::close));
        buttons.add(new DarkButton(58, 6, 18, 18, () -> "<", () -> switchLayout(-1)));
        buttons.add(new DarkButton(202, 6, 18, 18, () -> ">", () -> switchLayout(1)));
        int rx = width - 6;
        rx -= 46;
        buttons.add(new DarkButton(rx, 6, 46, 18, () -> "Save", this::save).activeWhen(() -> dirty));
        rx -= 50;
        buttons.add(new DarkButton(rx, 6, 46, 18,
                () -> Util.getMeasuringTimeMs() - deleteArmedAt < 3000 ? "Sure?" : "Delete", this::deleteLayout).danger());
        rx -= 50;
        buttons.add(new DarkButton(rx, 6, 46, 18, () -> "Copy", this::copyLayout));
        rx -= 50;
        buttons.add(new DarkButton(rx, 6, 46, 18, () -> "New", this::newLayout));

        // Bottom bar, row 1
        int r1 = height - 52;
        buttons.add(new DarkButton(136, r1, 14, 18, () -> "-", () -> resize(-0.25f, 0)).enabledWhen(() -> sel != null));
        buttons.add(new DarkButton(178, r1, 14, 18, () -> "+", () -> resize(0.25f, 0)).enabledWhen(() -> sel != null));
        buttons.add(new DarkButton(212, r1, 14, 18, () -> "-", () -> resize(0, -0.25f)).enabledWhen(() -> sel != null));
        buttons.add(new DarkButton(254, r1, 14, 18, () -> "+", () -> resize(0, 0.25f)).enabledWhen(() -> sel != null));
        buttons.add(new DarkButton(276, r1, 64, 18,
                () -> sel == null ? "Page 1" : sel.section == 1 ? "Page 2" : "Page 1", this::togglePage).enabledWhen(() -> sel != null));

        // Bottom bar, row 2
        int r2 = height - 28;
        buttons.add(new DarkButton(10, r2, 150, 18, this::captureLabel, () -> capturing = !capturing)
                .enabledWhen(() -> sel != null).activeWhen(() -> capturing));
        buttons.add(new DarkButton(166, r2, 64, 18, () -> "Duplicate", this::duplicateKey).enabledWhen(() -> sel != null));
        buttons.add(new DarkButton(236, r2, 64, 18, () -> "Delete Key", this::deleteKey).enabledWhen(() -> sel != null).danger());
        buttons.add(new DarkButton(306, r2, 64, 18, () -> "+ Add Key", this::addKey));

        syncName();
        syncFields();
        fitCanvas();
    }

    private void openInitial() {
        List<String> names = LayoutManager.names();
        if (names.isEmpty()) {
            newLayout();
            return;
        }
        String pick = LayoutManager.exists(cfg.customLayout) ? cfg.customLayout : names.get(0);
        load(pick);
    }

    private void load(String name) {
        KeyboardLayout stored = LayoutManager.custom(name);
        if (stored == null) {
            return;
        }
        layout = stored.copy();
        savedName = stored.name;
        sel = null;
        dirty = false;
        capturing = false;
        syncName();
        syncFields();
        fitCanvas();
    }

    private void syncName() {
        if (nameField == null || layout == null) {
            return;
        }
        syncing = true;
        nameField.setText(layout.name);
        syncing = false;
    }

    private void syncFields() {
        if (legendField == null) {
            return;
        }
        syncing = true;
        legendField.setText(sel != null && sel.label != null ? sel.label : "");
        legendField.visible = sel != null;
        syncing = false;
    }

    private void setStatus(String text, int color) {
        status = text;
        statusColor = color;
        statusAt = Util.getMeasuringTimeMs();
    }

    // ------------------------------------------------------------------ layout actions

    private void save() {
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            name = "Custom";
        }
        if (!name.equalsIgnoreCase(savedName == null ? "" : savedName) && LayoutManager.exists(name)) {
            name = LayoutManager.uniqueName(name);
        }
        layout.name = name;
        LayoutManager.save(layout, savedName);
        savedName = name;
        syncName();
        cfg.customLayout = name;
        cfg.form = LayoutManager.CUSTOM;
        cfg.save();
        dirty = false;
        setStatus("Saved. \"" + name + "\" is now the active layout.", Theme.GOOD);
    }

    private void switchLayout(int dir) {
        if (dirty || savedName == null) {
            save();
        }
        List<String> names = LayoutManager.names();
        if (names.isEmpty()) {
            return;
        }
        int idx = names.indexOf(savedName);
        load(names.get(Math.floorMod(idx + dir, names.size())));
        cfg.customLayout = savedName;
        cfg.save();
    }

    private void newLayout() {
        if (layout != null && dirty) {
            save();
        }
        layout = LayoutManager.newFromPreset(LayoutManager.uniqueName("Custom"));
        savedName = null;
        sel = null;
        syncName();
        save();
        syncFields();
        fitCanvas();
        setStatus("New layout created from the selected preset. Drag keys to change it.", Theme.TEXT_DIM);
    }

    private void copyLayout() {
        if (dirty) {
            save();
        }
        KeyboardLayout copy = layout.copy();
        copy.name = LayoutManager.uniqueName(layout.name + " copy");
        layout = copy;
        savedName = null;
        sel = null;
        syncName();
        save();
        syncFields();
    }

    private void deleteLayout() {
        long now = Util.getMeasuringTimeMs();
        if (now - deleteArmedAt > 3000) {
            deleteArmedAt = now;
            setStatus("Click Delete again to remove \"" + layout.name + "\".", Theme.CONFLICT);
            return;
        }
        deleteArmedAt = 0;
        LayoutManager.delete(savedName);
        List<String> names = LayoutManager.names();
        if (names.isEmpty()) {
            layout = null;
            newLayout();
        } else {
            load(names.get(0));
            cfg.customLayout = savedName;
            cfg.save();
        }
        setStatus("Layout deleted.", Theme.TEXT_DIM);
    }

    // ------------------------------------------------------------------ key actions

    private void resize(float dw, float dh) {
        if (sel == null) return;
        sel.w = Math.max(0.25f, Math.min(10f, round(sel.w + dw)));
        sel.h = Math.max(0.25f, Math.min(4f, round(sel.h + dh)));
        dirty = true;
        fitCanvas();
    }

    private void togglePage() {
        if (sel == null) return;
        sel.section = sel.section == 1 ? 0 : 1;
        dirty = true;
    }

    private void duplicateKey() {
        if (sel == null) return;
        KeyDef c = sel.copy();
        c.translate(sel.w, 0);
        c.code = -1;
        c.altCode = -1;
        layout.keys.add(c);
        sel = c;
        dirty = true;
        syncFields();
        fitCanvas();
    }

    private void deleteKey() {
        if (sel == null) return;
        layout.keys.remove(sel);
        sel = null;
        capturing = false;
        dirty = true;
        syncFields();
        fitCanvas();
    }

    private void addKey() {
        float[] b = KeyboardLayout.bounds(layout.keys);
        KeyDef d = new KeyDef(KeyDef.KEY, -1, layout.keys.isEmpty() ? 0 : b[0], layout.keys.isEmpty() ? 0 : b[3] + 0.25f, 1, 1, 0);
        layout.keys.add(d);
        sel = d;
        capturing = true;
        dirty = true;
        syncFields();
        fitCanvas();
        setStatus("Press the physical key this new key stands for.", Theme.ACCENT_LIGHT);
    }

    private String captureLabel() {
        if (capturing) {
            return "Press a key... (Esc = cancel)";
        }
        if (sel == null || sel.code < 0) {
            return "Key: none - click to assign";
        }
        return "Key: " + InputUtil.Type.KEYSYM.createFromCode(sel.code).getLocalizedText().getString();
    }

    private static float round(float v) {
        return Math.round(v * 100f) / 100f;
    }

    // ------------------------------------------------------------------ canvas mapping

    private void fitCanvas() {
        if (layout == null) {
            return;
        }
        float[] b = KeyboardLayout.bounds(layout.keys);
        minX = b[0] - 1f;
        minY = b[1] - 1f;
        float w = Math.max(10f, (b[2] - b[0]) + 2f);
        float h = Math.max(4f, (b[3] - b[1]) + 2f);
        canvasTop = TOP_H + 14;
        canvasBottom = height - BOTTOM_H - 4;
        int areaW = width - 20;
        int areaH = Math.max(20, canvasBottom - canvasTop);
        u = (float) Math.floor(Math.min(areaW / w, areaH / h));
        u = Math.max(6f, Math.min(40f, u));
        ox = (width - Math.round(w * u)) / 2;
        oy = canvasTop + (areaH - Math.round(h * u)) / 2;
    }

    private int px(float ux) {
        return ox + Math.round((ux - minX) * u);
    }

    private int py(float uy) {
        return oy + Math.round((uy - minY) * u);
    }

    private float unitX(double mx) {
        return (float) ((mx - ox) / u + minX);
    }

    private float unitY(double my) {
        return (float) ((my - oy) / u + minY);
    }

    private KeyDef keyAt(double mx, double my) {
        float ux = unitX(mx), uy = unitY(my);
        for (int i = layout.keys.size() - 1; i >= 0; i--) {
            KeyDef d = layout.keys.get(i);
            if (d.containsUnit(ux, uy)) {
                return d;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (nameField.isMouseOver(mx, my) || (legendField.visible && legendField.isMouseOver(mx, my))) {
            return super.mouseClicked(mx, my, button);
        }
        setFocused(null);
        for (DarkButton b : buttons) {
            if (b.click(mx, my)) {
                return true;
            }
        }
        if (my >= TOP_H && my < height - BOTTOM_H) {
            KeyDef hit = keyAt(mx, my);
            if (hit != sel) {
                capturing = false;
            }
            sel = hit;
            if (hit != null && button == 0) {
                dragging = true;
                grabX = unitX(mx) - hit.x;
                grabY = unitY(my) - hit.y;
            }
            syncFields();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && sel != null) {
            float step = hasShiftDown() ? 0.05f : 0.25f;
            float nx = Math.round((unitX(mx) - grabX) / step) * step;
            float ny = Math.round((unitY(my) - grabY) / step) * step;
            if (nx != sel.x || ny != sel.y) {
                sel.translate(round(nx - sel.x), round(ny - sel.y));
                dirty = true;
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging) {
            dragging = false;
            fitCanvas();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (capturing && sel != null) {
            if (keyCode != GLFW.GLFW_KEY_ESCAPE && keyCode != GLFW.GLFW_KEY_UNKNOWN) {
                sel.code = keyCode;
                sel.altCode = -1;
                sel.type = KeyDef.KEY;
                dirty = true;
                setStatus("Assigned " + InputUtil.Type.KEYSYM.createFromCode(keyCode).getLocalizedText().getString() + ".", Theme.GOOD);
            }
            capturing = false;
            return true;
        }
        Element focused = getFocused();
        if (focused instanceof TextFieldWidget field) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER) {
                setFocused(null);
                return true;
            }
            field.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_S) {
            save();
            return true;
        }
        if (sel != null) {
            float step = hasShiftDown() ? 0.05f : 0.25f;
            switch (keyCode) {
                case GLFW.GLFW_KEY_LEFT -> nudge(-step, 0);
                case GLFW.GLFW_KEY_RIGHT -> nudge(step, 0);
                case GLFW.GLFW_KEY_UP -> nudge(0, -step);
                case GLFW.GLFW_KEY_DOWN -> nudge(0, step);
                case GLFW.GLFW_KEY_DELETE -> deleteKey();
                case GLFW.GLFW_KEY_D -> {
                    if (hasControlDown()) duplicateKey();
                }
                default -> {
                }
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void nudge(float dx, float dy) {
        sel.translate(dx, dy);
        dirty = true;
    }

    @Override
    public void close() {
        if (dirty) {
            save();
        }
        if (client != null) {
            client.setScreen(parent);
        }
        parent.onSettingsChanged();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (client != null && client.world == null) {
            renderPanoramaBackground(ctx, delta);
        }
        ctx.fill(0, 0, width, height, Theme.argb(Math.max(0.75f, cfg.dim), Theme.BG));
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        LegendSet legends = LegendSet.parse(cfg.legends);

        // bars
        Ui.rect(ctx, 0, 0, width, TOP_H, Theme.argb(0.92f, Theme.PANEL));
        Ui.rect(ctx, 0, TOP_H, width, 1, Theme.opaque(Theme.PANEL_BORDER));
        Ui.rect(ctx, 0, height - BOTTOM_H, width, BOTTOM_H, Theme.argb(0.92f, Theme.PANEL));
        Ui.rect(ctx, 0, height - BOTTOM_H, width, 1, Theme.opaque(Theme.PANEL_BORDER));

        // grid
        int gx0 = px(minX), gy0 = py(minY);
        float[] b = KeyboardLayout.bounds(layout.keys);
        int gx1 = px(Math.max(minX + 10f, b[2] + 1f)), gy1 = py(Math.max(minY + 4f, b[3] + 1f));
        int dot = Theme.argb(0.5f, Theme.PANEL_BORDER);
        for (float ux = (float) Math.ceil(minX); px(ux) <= gx1; ux += 1f) {
            for (float uy = (float) Math.ceil(minY); py(uy) <= gy1; uy += 1f) {
                Ui.rect(ctx, px(ux), py(uy), 1, 1, dot);
            }
        }
        Ui.outline(ctx, gx0 - 1, gy0 - 1, gx1 - gx0 + 2, gy1 - gy0 + 2, Theme.argb(0.4f, Theme.PANEL_BORDER));

        // duplicate key codes
        Map<Integer, Integer> counts = new HashMap<>();
        for (KeyDef d : layout.keys) {
            if (d.code >= 0) counts.merge(d.code, 1, Integer::sum);
        }
        int duplicates = 0;

        int gap = Math.max(1, Math.round(u / 14f));
        KeyDef hover = dragging ? null : keyAt(mx, my);
        for (KeyDef d : layout.keys) {
            int x = px(d.x), y = py(d.y);
            int w = px(d.x + d.w) - x - gap, h = py(d.y + d.h) - y - gap;
            int x2 = 0, y2 = 0, w2 = 0, h2 = 0;
            if (d.hasExtra()) {
                x2 = px(d.x2);
                y2 = py(d.y2);
                w2 = px(d.x2 + d.w2) - x2 - gap;
                h2 = py(d.y2 + d.h2) - y2 - gap;
                if (Math.abs(d.y2 - (d.y + d.h)) < 0.01f) h += gap;
            }
            boolean selected = d == sel;
            boolean dup = d.code >= 0 && counts.getOrDefault(d.code, 0) > 1;
            if (dup) duplicates++;
            int fill = selected ? Theme.ACCENT : d.code < 0 ? 0x2A2024 : d.section == 1 ? 0x22303A : Theme.KEY_FILL;
            if (d == hover && !selected) fill = Theme.lighten(fill, 0.1f);
            int text = selected ? 0xFFFFFF : d.code < 0 ? 0xB98A8A : Theme.TEXT_DIM;
            KeyRenderer.drawKey(ctx, textRenderer, x, y, w, h, x2, y2, w2, h2, fill, text, KeyLegends.legendFor(d, legends));
            if (dup) {
                Ui.outline(ctx, x - 1, y - 1, w + 2, h + 2, Theme.opaque(Theme.DANGER));
            }
            if (selected) {
                for (int i = 1; i <= 2; i++) {
                    Ui.outline(ctx, x - i, y - i, w + 2 * i, h + 2 * i, Theme.argb(0.6f / i, Theme.ACCENT_LIGHT));
                }
            }
        }

        // top bar contents
        nameField.render(ctx, mx, my, delta);
        for (DarkButton bt : buttons) {
            if (sel == null && bt.y == height - 52) {
                continue; // size / page controls only make sense with a selected key
            }
            bt.render(ctx, textRenderer, mx, my);
        }

        // status line
        long now = Util.getMeasuringTimeMs();
        String info;
        int infoColor;
        if (!status.isEmpty() && now - statusAt < 4000) {
            info = status;
            infoColor = statusColor;
        } else if (duplicates > 0) {
            info = duplicates + " keys share the same key code (red outline).";
            infoColor = Theme.DANGER;
        } else {
            info = "Drag to move (Shift = fine)  -  arrows nudge  -  Ctrl+D duplicate  -  Del removes  -  blue-grey keys go on page 2";
            infoColor = Theme.TEXT_MUTED;
        }
        ctx.drawText(textRenderer, Ui.trim(textRenderer, info, width - 16), 8, TOP_H + 4, Theme.opaque(infoColor), false);

        // bottom bar contents
        int r1 = height - 52;
        if (sel != null) {
            ctx.drawText(textRenderer, "Legend", 10, r1 + 5, Theme.opaque(Theme.TEXT_DIM), false);
            legendField.render(ctx, mx, my, delta);
            ctx.drawText(textRenderer, "W", 124, r1 + 5, Theme.opaque(Theme.TEXT_DIM), false);
            Ui.textCentered(ctx, textRenderer, fmt(sel.w), 164, r1 + 9, 1f, Theme.opaque(Theme.TEXT));
            ctx.drawText(textRenderer, "H", 200, r1 + 5, Theme.opaque(Theme.TEXT_DIM), false);
            Ui.textCentered(ctx, textRenderer, fmt(sel.h), 240, r1 + 9, 1f, Theme.opaque(Theme.TEXT));
        } else {
            ctx.drawText(textRenderer, "Click a key to edit it, or add a new one.", 10, r1 + 5, Theme.opaque(Theme.TEXT_MUTED), false);
        }
    }

    private static String fmt(float v) {
        if (v == Math.round(v)) {
            return String.valueOf(Math.round(v));
        }
        return String.valueOf(round(v));
    }
}
