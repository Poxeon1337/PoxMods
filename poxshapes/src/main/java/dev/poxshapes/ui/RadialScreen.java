package dev.poxshapes.ui;

import dev.poxshapes.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.BooleanSupplier;

import static dev.poxshapes.ui.Theme.*;

/**
 * Quick menu: hold the key, point at an action and let go (or tap the key and click). The most used switches and
 * windows of PoxShapes in a ring around the crosshair.
 */
public class RadialScreen extends Screen {
    record Action(String name, Icon icon, BooleanSupplier on, Runnable run, boolean opensScreen) {
        /** Short, to stand next to the icon. */
        String brief() {
            return switch (name) {
                case "Show shapes" -> "Shapes";
                case "Layer mode" -> "Layers";
                case "Next unfinished layer" -> "Next layer";
                case "Wrong block check" -> "Check";
                case "Beam to next problem" -> "Problems";
                default -> name;
            };
        }
    }

    private static List<Action> actions() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return List.of(
                new Action("Menu", Icon.LIST, null, () -> mc.setScreen(new PoxScreen(null)), true),
                new Action("Planner", Icon.MAP, null, () -> mc.setScreen(new PlannerScreen(null)), true),
                new Action("Live editor", Icon.PLAY, null, () -> { if (mc.world != null) mc.setScreen(new LiveEditorScreen(null)); }, true),
                new Action("Show shapes", Icon.EYE, () -> Settings.showAll, () -> PoxShapes.toggleShown(mc), false),
                new Action("Layer mode", Icon.LAYERS, () -> Settings.layerMode != 0, () -> PoxShapes.toggleLayers(mc), false),
                new Action("Next unfinished layer", Icon.DOWN, null, ShapeManager::jumpToUnfinishedLayer, false),
                new Action("Wrong block check", Icon.SHIELD, () -> Settings.checkWrong, () -> PoxShapes.toggleCheck(mc), false),
                new Action("Focus", Icon.FILTER, () -> Settings.focusMode != 0, () -> PoxShapes.toggleFocus(mc), false),
                new Action("Guide beam", Icon.SUN, () -> Settings.guideBeam, () -> {
                    Settings.guideBeam = !Settings.guideBeam;
                    Stats.toast(Settings.guideBeam ? "Guide beam on" : "Guide beam off");
                    ShapeManager.markDirty();
                }, false),
                new Action("Materials", Icon.CUBE, null, () -> {
                    var s = ShapeManager.selected();
                    if (s != null) mc.setScreen(new MaterialScreen(null, s)); else Stats.toast("Select a shape first");
                }, true),
                new Action("Beam to next problem", Icon.WARN, null, Problems::next, false));
    }

    private final List<Action> list = actions();
    private int hovered = -1;
    private long openedAt;

    public RadialScreen() { super(Text.literal("PoxShapes quick menu")); }

    @Override public boolean shouldPause() { return false; }

    @Override protected void init() { openedAt = System.currentTimeMillis(); }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0x60)); }

    private int radius() { return Math.max(56, Math.min(96, Math.min(width, height) / 3)); }

    private int slotAt(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (dx * dx + dy * dy < 24 * 24) return -1;
        double ang = Math.atan2(dy, dx) + Math.PI / 2;   // 0 = up
        int n = list.size();
        return (int) Math.floorMod(Math.round(ang / (2 * Math.PI) * n), n);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        int cx = width / 2, cy = height / 2, r = radius(), n = list.size();
        int h = slotAt(mx, my);
        if (h != hovered && h >= 0) Sounds.hover();
        hovered = h;
        float t = Settings.animations ? Math.min(1f, (System.currentTimeMillis() - openedAt) / 120f) : 1f;
        for (int i = 0; i < n; i++) {
            Action a = list.get(i);
            double ang = i * 2 * Math.PI / n - Math.PI / 2;
            int x = cx + (int) Math.round(Math.cos(ang) * r * (0.6 + 0.4 * t)), y = cy + (int) Math.round(Math.sin(ang) * r * (0.6 + 0.4 * t));
            boolean hv = i == hovered, on = a.on() != null && a.on().getAsBoolean();
            int s = hv ? 30 : 26;
            Ui.box(c, x - s / 2, y - s / 2, s, s, a(hv ? ROW_HOVER : on ? SELECTED : PANEL), a(hv ? ACCENT : on ? ACCENT : PANEL_BORDER));
            Ui.iconIn(c, a.icon(), x - s / 2, y - s / 2, s, s, hv ? 17 : 15, hv || on ? WHITE : TEXT, on || hv ? ACCENT_LIGHT : ACCENT);
            // its name on the outside: beside it, above or below
            String label = a.brief();
            int lw = Ui.width(label), lx = Math.cos(ang) > 0.3 ? x + s / 2 + 4 : Math.cos(ang) < -0.3 ? x - s / 2 - 4 - lw : x - lw / 2;
            int ly = Math.abs(Math.cos(ang)) > 0.3 ? y - 4 : Math.sin(ang) < 0 ? y - s / 2 - 12 : y + s / 2 + 4;
            c.fill(lx - 2, ly - 2, lx + lw + 2, ly + 9, a(BG, 0xB0));
            Ui.text(c, label, lx, ly, hv ? WHITE : TEXT);
        }
        // centre: name of the hovered action
        int bw = 128, bh = 30;
        Ui.box(c, cx - bw / 2, cy - bh / 2, bw, bh, a(PANEL, 0xE8), a(PANEL_BORDER));
        if (hovered >= 0) {
            Action a = list.get(hovered);
            Ui.textCentered(c, Ui.fit(a.name(), bw - 8), cx, cy - 9, WHITE);
            String st = a.on() == null ? (a.opensScreen() ? "opens" : "do it") : a.on().getAsBoolean() ? "on → off" : "off → on";
            Ui.textCentered(c, st, cx, cy + 3, a.on() != null && a.on().getAsBoolean() ? GOOD : TEXT_DIM);
        } else {
            Ui.textCentered(c, "PoxShapes", cx, cy - 9, WHITE);
            Ui.textCentered(c, "point & let go", cx, cy + 3, TEXT_MUTED);
        }
    }

    private void run() {
        if (hovered < 0) return;
        Action a = list.get(hovered);
        Sounds.click();
        client.setScreen(null);
        a.run().run();
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (PoxShapes.RADIAL.matchesKey(key, scan)) {
            if (hovered >= 0) run();
            // a quick tap without pointing keeps the menu open: choose with a click
            else if (System.currentTimeMillis() - openedAt > 400) client.setScreen(null);
            return true;
        }
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        hovered = slotAt(mx, my);
        if (hovered >= 0) run(); else client.setScreen(null);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { client.setScreen(null); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
