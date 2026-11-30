package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import dev.pox.poxkeyatlas.layout.KeyLegends.LegendSet;
import dev.pox.poxkeyatlas.layout.LayoutManager;
import dev.pox.poxkeyatlas.layout.PresetLayouts.Form;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Settings panel under the gear button: toggles, sliders and drop-down choices. */
final class SettingsPanel {
    private static final int ROW = 15;
    private static final int W = 232;
    private static final int VALUE_W = 100;
    private static final int ITEM_H = 13;

    private enum Kind {HEADER, TOGGLE, SLIDER, CHOICE, BUTTON}

    private static final class Row {
        Kind kind;
        String label;
        BooleanSupplier visible = () -> true;
        // toggle
        BooleanSupplier on;
        Runnable flip;
        // slider
        Supplier<Float> get;
        Consumer<Float> set;
        float min, max;
        // choice
        Supplier<List<String>> options;
        IntSupplier selected;
        IntConsumer choose;
        // button
        Runnable action;
        // called when a slider is released
        Runnable onRelease;
        // slider value text; percent when null
        java.util.function.Function<Float, String> format;
    }

    private final AtlasScreen screen;
    private final PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
    private final List<Row> rows = new ArrayList<>();
    private float scroll;
    int x, y, w, h;

    private Row openChoice;
    private int ddX, ddY, ddW, ddH;
    private float ddScroll;
    private Row dragging;
    private final java.util.Map<Row, Integer> rowY = new java.util.HashMap<>();

    SettingsPanel(AtlasScreen screen) {
        this.screen = screen;

        header("Display");
        slider("Size", () -> cfg.sizeFactor, v -> cfg.sizeFactor = v, 0.4f, 1.0f);
        toggle("Animations", () -> cfg.animations, () -> cfg.animations = !cfg.animations);
        choice("Page Animations", () -> List.of("Slide", "Fade", "Off"),
                () -> "FADE".equals(cfg.pageTransition) ? 1 : "OFF".equals(cfg.pageTransition) ? 2 : 0,
                i -> cfg.pageTransition = i == 1 ? "FADE" : i == 2 ? "OFF" : "SLIDE");
        slider("Animation Speed", () -> cfg.animationSpeed, v -> cfg.animationSpeed = v, 0.25f, 2f);
        toggle("Background Blur", () -> cfg.blur, () -> cfg.blur = !cfg.blur);
        slider("Background Dim", () -> cfg.dim, v -> cfg.dim = v, 0f, 1f);
        toggle("Alternating Line Colors", () -> cfg.altLineColors, () -> cfg.altLineColors = !cfg.altLineColors);
        choice("Key Colors", () -> List.of("Single", "By Mod"), () -> cfg.colorByMod ? 1 : 0, i -> cfg.colorByMod = i == 1);

        header("Keyboard");
        choice("Form Factor", this::formOptions, this::formIndex, this::chooseForm);
        choice("Physical Layout", () -> List.of("ANSI", "ISO"), () -> cfg.iso ? 1 : 0, i -> cfg.iso = i == 1)
                .visible = () -> !LayoutManager.CUSTOM.equals(cfg.form);
        choice("Custom Layout", this::customOptions, this::customIndex, this::chooseCustom)
                .visible = () -> LayoutManager.CUSTOM.equals(cfg.form);
        choice("Key Legends", this::legendOptions, () -> LegendSet.parse(cfg.legends).ordinal(), this::chooseLegends);
        header("Mouse");
        choice("Mouse Design", this::mouseStyleOptions, () -> MouseShapes.Style.parse(cfg.mouseStyle).ordinal(),
                i -> cfg.mouseStyle = MouseShapes.Style.values()[i].name());
        choice("Mouse Buttons", () -> List.of("3", "5", "8"),
                () -> cfg.mouseButtons >= 8 ? 2 : cfg.mouseButtons >= 5 ? 1 : 0,
                i -> cfg.mouseButtons = i == 2 ? 8 : i == 1 ? 5 : 3);
        header("Sound");
        toggle("Sounds", () -> cfg.sounds, () -> cfg.sounds = !cfg.sounds);
        slider("Sound Volume", () -> cfg.soundVolume, v -> cfg.soundVolume = v, 0f, 1f).onRelease = Sounds::key;

        header("Layouts");
        Row editor = add(Kind.BUTTON, "Open Layout Editor");
        editor.action = () -> MinecraftClient.getInstance().setScreen(new LayoutEditorScreen(screen));
        header("Keystrokes HUD");
        toggle("Show Keystrokes", () -> cfg.keystrokes, () -> cfg.keystrokes = !cfg.keystrokes);
        choice("Show", () -> List.of("Keys + Recent", "Keys", "Recent Keys"),
                () -> "KEYS".equals(cfg.keystrokesMode) ? 1 : "HISTORY".equals(cfg.keystrokesMode) ? 2 : 0,
                i -> cfg.keystrokesMode = i == 1 ? "KEYS" : i == 2 ? "HISTORY" : "BOTH").visible = () -> cfg.keystrokes;
        toggle("Mouse Buttons", () -> cfg.keystrokesMouse, () -> cfg.keystrokesMouse = !cfg.keystrokesMouse);
        toggle("Clicks per Second", () -> cfg.keystrokesCps, () -> cfg.keystrokesCps = !cfg.keystrokesCps);
        toggle("Jump / Sneak / Sprint", () -> cfg.keystrokesExtraRow, () -> cfg.keystrokesExtraRow = !cfg.keystrokesExtraRow);
        slider("Recent Keys", () -> cfg.keystrokesHistory, v -> cfg.keystrokesHistory = Math.round(v), 1f, 10f)
                .format = v -> String.valueOf(Math.round(v));
        slider("Fade After", () -> cfg.keystrokesFade, v -> cfg.keystrokesFade = Math.round(v * 2f) / 2f, 1f, 10f)
                .format = v -> (Math.round(v * 2f) / 2f) + " s";
        toggle("Action Names", () -> cfg.keystrokesNames, () -> cfg.keystrokesNames = !cfg.keystrokesNames);
        slider("Background Opacity", () -> cfg.keystrokesOpacity, v -> cfg.keystrokesOpacity = v, 0f, 1f);

        if (dev.pox.poxkeyatlas.core.PoxHud.editorAvailable()) { // the HUD editor is in PoxHud now
            header("HUD");
            Row hud = add(Kind.BUTTON, "Open HUD Editor");
            hud.action = () -> dev.pox.poxkeyatlas.core.PoxHud.openEditor(screen);
        }
        layout();
    }

    // ------------------------------------------------------------------ row builders

    private Row add(Kind kind, String label) {
        Row r = new Row();
        r.kind = kind;
        r.label = label;
        rows.add(r);
        return r;
    }

    private void header(String label) {
        add(Kind.HEADER, label);
    }

    private void toggle(String label, BooleanSupplier on, Runnable flip) {
        Row r = add(Kind.TOGGLE, label);
        r.on = on;
        r.flip = flip;
    }

    private Row slider(String label, Supplier<Float> get, Consumer<Float> set, float min, float max) {
        Row r = add(Kind.SLIDER, label);
        r.get = get;
        r.set = set;
        r.min = min;
        r.max = max;
        return r;
    }

    private Row choice(String label, Supplier<List<String>> options, IntSupplier selected, IntConsumer choose) {
        Row r = add(Kind.CHOICE, label);
        r.options = options;
        r.selected = selected;
        r.choose = choose;
        return r;
    }

    // ------------------------------------------------------------------ geometry

    private List<Row> visibleRows() {
        List<Row> out = new ArrayList<>();
        for (Row r : rows) {
            if (r.visible.getAsBoolean()) {
                out.add(r);
            }
        }
        return out;
    }

    private void layout() {
        w = W;
        int contentH = visibleRows().size() * ROW + 8;
        h = Math.min(contentH, screen.height - 40);
        x = screen.width - w - 6;
        y = 28;
    }

    private int valueX() {
        return x + w - VALUE_W - 6;
    }

    boolean contains(double mx, double my) {
        layout();
        if (openChoice != null && Ui.inside(mx, my, ddX, ddY, ddW, ddH)) {
            return true;
        }
        return Ui.inside(mx, my, x, y, w, h);
    }

    // ------------------------------------------------------------------ rendering

    void render(DrawContext ctx, int mx, int my) {
        layout();
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        Ui.panel(ctx, x, y, w, h, Math.max(0.95f, cfg.panelOpacity));
        List<Row> visible = visibleRows();
        float maxScroll = Math.max(0, visible.size() * ROW + 8 - h);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        boolean ddOpen = openChoice != null;
        rowY.clear();

        ctx.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        int ry = y + 4 - Math.round(scroll);
        boolean first = true;
        for (Row r : visible) {
            rowY.put(r, ry);
            boolean rowHover = !ddOpen && Ui.inside(mx, my, x + 2, ry, w - 4, ROW);
            int vx = valueX();
            switch (r.kind) {
                case HEADER -> {
                    if (!first) {
                        Ui.rect(ctx, x + 6, ry + 1, w - 12, 1, Theme.opaque(Theme.PANEL_BORDER));
                    }
                    ctx.drawText(tr, r.label.toUpperCase(), x + 8, ry + 5, Theme.opaque(Theme.TEXT_MUTED), false);
                }
                case BUTTON -> {
                    Ui.cutRect(ctx, x + 6, ry + 1, w - 12, ROW - 2, Theme.opaque(rowHover ? Theme.ACCENT : Theme.PANEL_BORDER));
                    Ui.rect(ctx, x + 7, ry + 2, w - 14, ROW - 4, Theme.opaque(rowHover ? Theme.darken(Theme.ACCENT, 0.2f) : Theme.PANEL_LIGHT));
                    ctx.drawText(tr, r.label, x + (w - tr.getWidth(r.label)) / 2, ry + 4, Theme.opaque(Theme.TEXT), false);
                }
                case TOGGLE -> {
                    label(ctx, tr, r, ry, rowHover);
                    boolean on = r.on.getAsBoolean();
                    // switch: track with a sliding knob
                    int sw = 26, sh = 11;
                    int sx = vx + VALUE_W - sw, sy = ry + 2;
                    Ui.cutRect(ctx, sx, sy, sw, sh, Theme.opaque(on ? Theme.darken(Theme.ACCENT, 0.3f) : Theme.PANEL_BORDER));
                    Ui.rect(ctx, sx + 1, sy + 1, sw - 2, sh - 2, Theme.opaque(on ? Theme.ACCENT : Theme.INPUT_BG));
                    int kx = on ? sx + sw - 10 : sx + 1;
                    Ui.cutRect(ctx, kx, sy + 1, 9, sh - 2, Theme.opaque(on ? 0xFFFFFF : Theme.TEXT_MUTED));
                    String s = on ? "On" : "Off";
                    Ui.textRight(ctx, tr, s, sx - 5, ry + 4, Theme.opaque(on ? Theme.TEXT : Theme.TEXT_MUTED));
                }
                case SLIDER -> {
                    label(ctx, tr, r, ry, rowHover || dragging == r);
                    float v = r.get.get();
                    float t = (v - r.min) / (r.max - r.min);
                    t = Math.max(0, Math.min(1, t));
                    int tx = vx, tw = VALUE_W - 30;
                    int ty = ry + ROW / 2;
                    Ui.rect(ctx, tx, ty - 1, tw, 3, Theme.opaque(Theme.INPUT_BG));
                    Ui.rect(ctx, tx, ty - 1, Math.round(tw * t), 3, Theme.opaque(Theme.ACCENT));
                    int kx = tx + Math.round(tw * t) - 3;
                    boolean active = dragging == r || (rowHover && Ui.inside(mx, my, tx - 4, ry, tw + 8, ROW));
                    Ui.cutRect(ctx, kx, ty - 4, 7, 9, Theme.opaque(active ? 0xFFFFFF : Theme.ACCENT_LIGHT));
                    Ui.textRight(ctx, tr, r.format != null ? r.format.apply(v) : Math.round(v * 100) + "%", vx + VALUE_W, ry + 4, Theme.opaque(Theme.TEXT_DIM));
                }
                case CHOICE -> {
                    label(ctx, tr, r, ry, rowHover);
                    boolean open = openChoice == r;
                    boolean boxHover = !ddOpen && Ui.inside(mx, my, vx, ry + 1, VALUE_W, ROW - 2);
                    Ui.cutRect(ctx, vx, ry + 1, VALUE_W, ROW - 2, Theme.opaque(open || boxHover ? Theme.ACCENT : Theme.PANEL_BORDER));
                    Ui.rect(ctx, vx + 1, ry + 2, VALUE_W - 2, ROW - 4, Theme.opaque(Theme.INPUT_BG));
                    List<String> opts = r.options.get();
                    int sel = r.selected.getAsInt();
                    String text = sel >= 0 && sel < opts.size() ? opts.get(sel) : "-";
                    ctx.drawText(tr, Ui.trim(tr, text, VALUE_W - 18), vx + 5, ry + 4, Theme.opaque(Theme.TEXT), false);
                    Icons.draw(ctx, open ? flip(Icons.TRI_DOWN) : Icons.TRI_DOWN, vx + VALUE_W - 10, ry + 6, Theme.opaque(Theme.TEXT_DIM));
                }
            }
            ry += ROW;
            first = false;
        }
        ctx.disableScissor();

        if (openChoice != null) {
            renderDropdown(ctx, tr, mx, my);
        }
    }

    private void label(DrawContext ctx, TextRenderer tr, Row r, int ry, boolean hover) {
        if (hover) {
            Ui.rect(ctx, x + 2, ry, w - 4, ROW, Theme.opaque(Theme.ROW_HOVER));
        }
        ctx.drawText(tr, Ui.trim(tr, r.label, w - VALUE_W - 20), x + 8, ry + 4, Theme.opaque(Theme.TEXT), false);
    }

    private static String[] flip(String[] icon) {
        String[] out = new String[icon.length];
        for (int i = 0; i < icon.length; i++) {
            out[i] = icon[icon.length - 1 - i];
        }
        return out;
    }

    private void renderDropdown(DrawContext ctx, TextRenderer tr, int mx, int my) {
        Integer boxY = rowY.get(openChoice);
        if (boxY == null) {
            openChoice = null;
            return;
        }
        List<String> opts = openChoice.options.get();
        int sel = openChoice.selected.getAsInt();
        int maxText = 0;
        for (String o : opts) {
            maxText = Math.max(maxText, tr.getWidth(o));
        }
        ddW = Math.max(VALUE_W, maxText + 22);
        int fullH = opts.size() * ITEM_H + 4;
        int below = screen.height - 4 - (boxY + ROW);
        int above = boxY - 4;
        boolean down = below >= Math.min(fullH, 80) || below >= above;
        ddH = Math.min(fullH, down ? below : above);
        ddX = valueX() + VALUE_W - ddW;
        ddY = down ? boxY + ROW - 1 : boxY - ddH + 1;
        float maxScroll = Math.max(0, fullH - ddH);
        ddScroll = Math.max(0, Math.min(maxScroll, ddScroll));

        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(0f, 0f, 50f);
        Ui.cutRect(ctx, ddX, ddY, ddW, ddH, Theme.opaque(Theme.ACCENT));
        Ui.rect(ctx, ddX + 1, ddY + 1, ddW - 2, ddH - 2, Theme.opaque(Theme.PANEL));
        ctx.enableScissor(ddX + 1, ddY + 1, ddX + ddW - 1, ddY + ddH - 1);
        int iy = ddY + 2 - Math.round(ddScroll);
        for (int i = 0; i < opts.size(); i++) {
            boolean hover = Ui.inside(mx, my, ddX + 1, iy, ddW - 2, ITEM_H) && my >= ddY && my < ddY + ddH;
            boolean selected = i == sel;
            if (hover || selected) {
                Ui.rect(ctx, ddX + 2, iy, ddW - 4, ITEM_H, Theme.opaque(hover ? Theme.ROW_HOVER : Theme.darken(Theme.ACCENT, 0.5f)));
            }
            if (selected) {
                Icons.draw(ctx, Icons.CHECK, ddX + 5, iy + 4, Theme.opaque(Theme.ACCENT_LIGHT));
            }
            ctx.drawText(tr, opts.get(i), ddX + 15, iy + 3, Theme.opaque(selected || hover ? 0xFFFFFF : Theme.TEXT_DIM), false);
            iy += ITEM_H;
        }
        ctx.disableScissor();
        if (fullH > ddH) {
            int barH = Math.max(10, ddH * ddH / fullH);
            int barY = ddY + Math.round((ddH - barH) * (ddScroll / Math.max(1f, maxScroll)));
            Ui.rect(ctx, ddX + ddW - 3, barY, 2, barH, Theme.opaque(Theme.TEXT_MUTED));
        }
        m.pop();
    }

    // ------------------------------------------------------------------ input

    void mouseClicked(double mx, double my, int button) {
        if (openChoice != null) {
            Row r = openChoice;
            if (Ui.inside(mx, my, ddX, ddY, ddW, ddH)) {
                int i = (int) ((my - (ddY + 2) + ddScroll) / ITEM_H);
                List<String> opts = r.options.get();
                if (i >= 0 && i < opts.size()) {
                    openChoice = null;
                    r.choose.accept(i);
                    screen.onSettingsChanged();
                }
                return;
            }
            openChoice = null;
            Integer ry = rowY.get(r);
            if (ry != null && Ui.inside(mx, my, valueX(), ry, VALUE_W, ROW)) {
                return; // clicking the open box again just closes it
            }
        }
        for (java.util.Map.Entry<Row, Integer> e : rowY.entrySet()) {
            Row r = e.getKey();
            int ry = e.getValue();
            if (!Ui.inside(mx, my, x + 2, ry, w - 4, ROW) || my < y || my >= y + h) {
                continue;
            }
            switch (r.kind) {
                case TOGGLE -> {
                    r.flip.run();
                    screen.onSettingsChanged();
                }
                case CHOICE -> {
                    openChoice = r;
                    ddScroll = 0;
                }
                case SLIDER -> {
                    if (mx >= valueX() - 4) {
                        dragging = r;
                        setSlider(r, mx);
                    }
                }
                case BUTTON -> r.action.run();
                default -> {
                }
            }
            return;
        }
    }

    private void setSlider(Row r, double mx) {
        int tx = valueX(), tw = VALUE_W - 30;
        float t = (float) ((mx - tx) / tw);
        t = Math.max(0, Math.min(1, t));
        float v = r.min + t * (r.max - r.min);
        r.set.accept(Math.round(v * 100f) / 100f);
        screen.rebuild();
    }

    boolean mouseDragged(double mx, double my) {
        if (dragging != null) {
            setSlider(dragging, mx);
            return true;
        }
        return false;
    }

    boolean mouseReleased() {
        if (dragging != null) {
            Row released = dragging;
            dragging = null;
            screen.onSettingsChanged();
            if (released.onRelease != null) {
                released.onRelease.run();
            }
            return true;
        }
        return false;
    }

    void mouseScrolled(double amount) {
        if (openChoice != null) {
            ddScroll -= (float) (amount * ITEM_H * 2);
        } else {
            scroll -= (float) (amount * ROW * 2);
        }
    }

    // ------------------------------------------------------------------ choice helpers

    private List<String> mouseStyleOptions() {
        List<String> out = new ArrayList<>();
        for (MouseShapes.Style s : MouseShapes.Style.values()) {
            out.add(s.display);
        }
        return out;
    }

    private List<String> formOptions() {
        List<String> out = new ArrayList<>();
        for (Form f : Form.values()) {
            out.add(f.display);
        }
        out.add("Custom");
        return out;
    }

    private int formIndex() {
        if (LayoutManager.CUSTOM.equals(cfg.form)) {
            return Form.values().length;
        }
        return Form.parse(cfg.form).ordinal();
    }

    private void chooseForm(int i) {
        if (i >= Form.values().length) {
            cfg.form = LayoutManager.CUSTOM;
            if (LayoutManager.names().isEmpty()) {
                MinecraftClient.getInstance().setScreen(new LayoutEditorScreen(screen));
            }
        } else {
            cfg.form = Form.values()[i].name();
        }
    }

    private List<String> customOptions() {
        List<String> names = LayoutManager.names();
        return names.isEmpty() ? List.of("None") : names;
    }

    private int customIndex() {
        List<String> names = LayoutManager.names();
        if (names.isEmpty()) {
            return 0;
        }
        int i = names.indexOf(cfg.customLayout);
        return Math.max(0, i);
    }

    private void chooseCustom(int i) {
        List<String> names = LayoutManager.names();
        if (i >= 0 && i < names.size()) {
            cfg.customLayout = names.get(i);
        }
    }

    private List<String> legendOptions() {
        List<String> out = new ArrayList<>();
        for (LegendSet s : LegendSet.values()) {
            out.add(s.display);
        }
        return out;
    }

    private void chooseLegends(int i) {
        LegendSet set = LegendSet.values()[i];
        cfg.legends = set.name();
        if (set != LegendSet.AUTO) {
            cfg.iso = set.isoDefault;
        }
    }
}
