package dev.poxshapes.ui;

import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.Thumbs;
import dev.poxshapes.shape.ShapeType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.List;

import static dev.poxshapes.ui.Theme.*;

/**
 * Welcome window (first time the menu opens, later under Help): three ways to start - build a shape, copy a build,
 * or take the short tour of the menu.
 */
public class WelcomeScreen extends Screen {
    private final Screen parent;
    private static final String[] TITLES = {"Build a shape", "Copy a build", "Show me around"};
    private static final String[] TEXTS = {
            "Circles, domes, roofs, towers. Pick one, set the size, build along the guide.",
            "Mark two corners of something you built and place it again somewhere else.",
            "A one-minute tour of the menu. You can stop it at any time."};
    private static final String[] BUTTONS = {"Start", "Start", "Take the tour"};
    private static final String[] PICS = {"circle", "house", "castletower"};
    private int px, py, pw, ph, tw;
    private int lastHover = -1;

    public WelcomeScreen(Screen parent) {
        super(Text.literal("Welcome to PoxShapes"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void removed() { Thumbs.release(); }
    @Override public void close() { leave(); client.setScreen(parent != null ? parent : new PoxScreen(null)); }

    private void leave() {
        if (!Settings.welcomed) { Settings.welcomed = true; ShapeManager.markDirty(); }
    }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 376);
        tw = (pw - 14 - 2 * 6) / 3;
        ph = 22 + 16 + 148 + 24;
        px = (width - pw) / 2;
        py = Math.max(8, (height - ph) / 2);
    }

    private int[] tile(int i) { return new int[]{px + 7 + i * (tw + 6), py + 40, tw, 142}; }
    private int[] button(int i) { int[] t = tile(i); return new int[]{t[0] + 6, t[1] + t[3] - 22, t[2] - 12, 16}; }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) { c.fill(0, 0, width, height, a(BG, 0x8C)); }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        Ui.box(c, px, py, pw, ph, a(PANEL), a(ACCENT));
        Ui.icon(c, Icon.CUBE, px + 7, py + 5, 13, WHITE, ACCENT);
        Ui.text(c, "Welcome to PoxShapes", px + 24, py + 7, WHITE);
        c.fill(px + 1, py + 21, px + pw - 1, py + 22, a(PANEL_BORDER));
        Ui.text(c, Ui.fit("Building guides for your world. What do you want to do first?", pw - 16), px + 8, py + 28, TEXT);
        int hover = -1;
        for (int i = 0; i < 3; i++) {
            int[] t = tile(i), b = button(i);
            boolean hv = mx >= t[0] && mx < t[0] + t[2] && my >= t[1] && my < t[1] + t[3];
            if (hv) hover = i;
            Ui.box(c, t[0], t[1], t[2], t[3], a(hv ? ROW_HOVER : PANEL_LIGHT), a(hv ? ACCENT : PANEL_BORDER));
            ShapeType st = ShapeType.byIdOrNull(PICS[i]);
            DynTex tex = st == null ? null : Thumbs.get(st);
            if (tex != null && tex.ready()) tex.draw(c, t[0] + (t[2] - 48) / 2, t[1] + 6, 48, 48);
            Ui.text(c, TITLES[i], t[0] + 6, t[1] + 60, WHITE);
            List<String> lines = Ui.wrap(TEXTS[i], t[2] - 12);
            for (int k = 0; k < Math.min(5, lines.size()); k++) Ui.text(c, lines.get(k), t[0] + 6, t[1] + 72 + k * 9, TEXT_DIM);
            boolean main = i == 0;
            Ui.box(c, b[0], b[1], b[2], b[3], a(main ? (hv ? ACCENT_LIGHT : ACCENT) : hv ? ROW_HOVER : PANEL), a(main ? ACCENT : PANEL_BORDER));
            Ui.textCentered(c, BUTTONS[i], b[0] + b[2] / 2, b[1] + 4, WHITE);
        }
        Ui.text(c, "Find this again: Help in the menu.", px + 8, py + ph - 15, TEXT_DIM);
        boolean sk = mx >= px + pw - 50 && mx < px + pw - 8 && my >= py + ph - 20 && my < py + ph - 5;
        if (sk) hover = 3;
        Ui.box(c, px + pw - 50, py + ph - 20, 42, 15, a(sk ? ROW_HOVER : PANEL), a(PANEL_BORDER));
        Ui.textCentered(c, "Skip", px + pw - 29, py + ph - 16, sk ? WHITE : TEXT_DIM);
        if (hover >= 0 && hover != lastHover) Sounds.hover();
        lastHover = hover;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < 3; i++) {
            int[] t = tile(i);
            if (mx >= t[0] && mx < t[0] + t[2] && my >= t[1] && my < t[1] + t[3]) { Sounds.click(); go(i); return true; }
        }
        if (mx >= px + pw - 50 && mx < px + pw - 8 && my >= py + ph - 20 && my < py + ph - 5) { Sounds.click(); close(); return true; }
        return super.mouseClicked(mx, my, button);
    }

    private void go(int i) {
        leave();
        if (i == 0) {
            PoxScreen.openAt(PoxScreen.T_SHAPES, null);
            PoxScreen menu = new PoxScreen(null);
            client.setScreen(Settings.addMode == 1 ? new QuickAddScreen(menu) : ShapePickerScreen.place(menu));
        } else if (i == 1) {
            PoxScreen.openAt(PoxScreen.T_BLUEPRINTS, "Capture a build");
            client.setScreen(new PoxScreen(null));
        } else {
            PoxScreen.startTour();
            client.setScreen(new PoxScreen(null));
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { close(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
