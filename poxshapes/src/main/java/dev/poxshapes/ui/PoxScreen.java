package dev.poxshapes.ui;

import dev.poxshapes.*;
import dev.poxshapes.creative.Builds;
import dev.poxshapes.creative.Placing;
import dev.poxshapes.creative.WorldWriter;
import dev.poxshapes.shape.Footprint;
import dev.poxshapes.shape.ParamSpec;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.*;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * The PoxShapes menu (PoxUI): title bar, five tabs, scrollable content and a status bar. The world stays
 * visible on the right. Tabs: Shapes (list & add), Edit (the selected shape), Blueprints, Layers, Settings.
 */
public class PoxScreen extends Screen {
    static final int T_SHAPES = 0, T_EDIT = 1, T_BLUEPRINTS = 2, T_LAYERS = 3, T_LIVE = 4, T_PLAN = 5, T_CREATE = 6, T_SETTINGS = 7, T_PATHS = 8, T_HELP = 9;
    private static final String[] TABS = {"Shapes", "Edit", "Blueprints", "Layers", "Live", "Plan", "Create", "Settings", "Paths", "Help"};
    private static final Icon[] TAB_ICONS = {Icon.LIST, Icon.EDIT, Icon.CUBE, Icon.LAYERS, Icon.PLAY, Icon.MAP, Icon.BOLT, Icon.GEAR, Icon.ROUTE, Icon.HELP};
    private static final String[] TAB_TIPS = {
            "All shapes of this world: select, show / hide, add, move and share",
            "Everything about the selected shape: position, size, turn, colour",
            "Saved builds: place, edit in 3D, capture and import",
            "Build layer by layer: pick a layer, see what is still missing",
            "Live 3D editor: fly through the world and place shapes, blueprints and single blocks",
            "Planning: top-down planner, projects with check lists, notes in the world, measurements, zones",
            "Generators: pixel art / map art from pictures, 3D models to blocks, block mixes and gradients, follow the terrain",
            "All options: layer mode, look, wrong blocks, HUD, sounds",
            "Paths, roads, walls, fences, rivers, bridges, railways and tunnels along a line you draw in the world",
            "How do I ...? What the colours mean, all keys"};
    private static int tab = T_SHAPES;

    /** Sidebar entry: group ("" = pinned to the bottom), label, icon, tab, header to jump to, help text. */
    private record Nav(String group, String label, Icon icon, int tab, String jump, String tip) {}
    private static final Nav[] NAVS = {
            new Nav("BUILD", "Shapes", Icon.LIST, T_SHAPES, null, "Add, choose, show or hide shapes"),
            new Nav("BUILD", "Edit shape", Icon.EDIT, T_EDIT, null, "Size, place, look and blocks"),
            new Nav("BUILD", "Build", Icon.LAYERS, T_LAYERS, null, "How to build it, what you still need"),
            new Nav("MAKE", "Blueprints", Icon.FOLDER, T_BLUEPRINTS, null, "Copy a build, place it again"),
            new Nav("MAKE", "Live editor", Icon.BRUSH, T_LIVE, null, "Fly around, place things freely"),
            new Nav("MAKE", "Paths & walls", Icon.ROUTE, T_PATHS, null, "Paths, walls, rivers as a line"),
            new Nav("MAKE", "Generators", Icon.BOLT, T_CREATE, null, "Pixel art, 3D models, mixes"),
            new Nav("PLAN", "Planner", Icon.MAP, T_PLAN, null, "Map, projects, notes, zones"),
            new Nav("", "Settings", Icon.GEAR, T_SETTINGS, null, "The basics first, then all of it"),
            new Nav("", "Help", Icon.HELP, T_HELP, null, "How it works, and all keys"),
    };
    private static int nav = 0;
    private static final int SIDE_W = 100, NAV_H = 14;
    /** Width of the sidebar: with names, or icons only on small windows. */
    private int side;
    private String jumpHeader;
    private static int addTypeIndex = 0;
    /** Which shapes the move buttons affect: 0 all, 1 selected group, 2 selected shape. */
    private static int moveTarget = 0;
    private static int groupIndex = 0;
    private static int blueprintIndex = 0;
    private static String captureName = "";
    private static String shapeFilter = "", settingsQuery = "";
    private static final String[] MOVE_TARGETS = {"All shapes", "Selected group", "Selected shape"};
    private static final double[] SCROLL = new double[TABS.length];
    private static final int TITLE_H = 24, TABS_H = 20, STATUS_H = 16;

    private final Screen parent;
    private final List<W> widgets = new ArrayList<>();
    /** Title bar buttons (not scrolled). */
    private final List<W> fixed = new ArrayList<>();
    /** Action row of the page, pinned above the status bar (does not scroll). */
    private final List<W> pinned = new ArrayList<>();
    private int px, py, pw, ph;       // panel
    private int cx, cy, cw, ch;       // content area
    private int contentH;
    private float tabAnim = -1, tabAnimW;
    private Object lastHover;
    private Shape builtFor;
    private ShapeType builtType;
    private int builtCount = -1;
    private Dropdown openDD;
    private W wheelTarget;
    private TextInput searchBox;
    private String jumpSection;
    // tooltip
    private W tipWidget;
    private long tipSince;
    // "Sure?" popup
    private String popTitle, popRisk;
    private Runnable popAction;
    private Btn popCancel, popOk;

    public PoxScreen(Screen parent) {
        super(Text.literal("PoxShapes"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        bpCacheAt = 0;   // blueprints may have been saved in the editor
        int content = Math.max(300, Math.min(340, (int) (width * 0.42)));
        side = width - 16 >= SIDE_W + content ? SIDE_W : 24;
        pw = Math.min(side + content, width - 16);
        px = 8; py = 8; ph = height - 16;
        cx = px + side + 8; cw = pw - side - 16;
        cy = py + TITLE_H + 6;
        ch = ph - (cy - py) - STATUS_H - 4;
        Widgets.confirmHook = this::ask;
        fixed.clear();
        int bx = px + pw - 6 - 18;
        fixed.add(new Btn("", this::close).icon(Icon.CLOSE).tipped("Close  [Esc]").at(bx, py + 3, 18, 18));
        fixed.add(new Btn("", () -> { History.redo(); rebuild(); }).icon(Icon.REDO).enabled(History::canRedo)
                .tipped("Redo  [Ctrl+Y]").at(bx - 22, py + 3, 18, 18));
        fixed.add(new Btn("", () -> { History.undo(); rebuild(); }).icon(Icon.UNDO).enabled(History::canUndo)
                .tipped("Undo the last change  [Ctrl+Z]").at(bx - 42, py + 3, 18, 18));
        rebuild();
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void tick() {
        super.tick();
        // first time: the welcome window with three ways to start
        if (!Settings.welcomed && client != null && client.currentScreen == this) client.setScreen(new WelcomeScreen(this));
    }

    // ------------------------------------------------------------------ tour
    /** Sidebar entries the tour walks through, with what to say about each. */
    private static final int[] TOUR_NAV = {0, 1, 2, 3, 4, 5, 8};
    private static final String[] TOUR_TEXT = {
            "Every shape of this world is in this list. \"New shape\" adds one where you look.",
            "The selected shape: size, position, look, blocks and extras - as cards, one open at a time.",
            "Choose how to build: everything at once, layer by layer or in small steps. Below it: the blocks you still need.",
            "Copy something you built with two clicks and place it again, or import a schematic.",
            "Fly around and draw guide blocks freely, like in creative mode.",
            "Paths, walls, rivers, bridges: click points on the ground and see the finished way at once.",
            "The basics first. Everything else is behind \"All settings\". Stuck? \"Help\" is right below."};
    /** Step of the tour, -1 = off. */
    private static int tour = -1;

    public static void startTour() { tour = 0; tab = NAVS[TOUR_NAV[0]].tab; nav = TOUR_NAV[0]; }

    private int[] tourBox() {
        int w = pw - side - 16, h = 20 + Ui.wrap(TOUR_TEXT[tour], w - 12).size() * 9 + 24;
        return new int[]{px + side + 8, py + ph - STATUS_H - h - 6, w, h};
    }

    private void tourGo(int step) {
        if (step < 0 || step >= TOUR_NAV.length) { tour = -1; Sounds.click(); return; }
        tour = step;
        Nav n = NAVS[TOUR_NAV[step]];
        nav = TOUR_NAV[step];
        tab = n.tab;
        jumpHeader = n.jump;
        if (n.jump == null) SCROLL[tab] = 0;
        Sounds.click();
        rebuild();
    }

    private void renderTour(DrawContext c, int mx, int my) {
        int[] b = tourBox(), nr = navRect(TOUR_NAV[tour]);
        c.getMatrices().push();
        c.getMatrices().translate(0f, 0f, 300f);
        // frame around the sidebar entry the card talks about
        c.fill(nr[0], nr[1], nr[0] + nr[2], nr[1] + 1, a(ACCENT));
        c.fill(nr[0], nr[1] + nr[3] - 1, nr[0] + nr[2], nr[1] + nr[3], a(ACCENT));
        c.fill(nr[0] + nr[2] - 1, nr[1], nr[0] + nr[2], nr[1] + nr[3], a(ACCENT));
        c.fill(b[0] - 3, b[1] - 3, b[0] + b[2] + 3, b[1] + b[3] + 3, a(BG, 0xC0));
        Ui.box(c, b[0], b[1], b[2], b[3], a(PANEL), a(ACCENT));
        Ui.text(c, "Tour  " + (tour + 1) + " / " + TOUR_NAV.length, b[0] + 6, b[1] + 5, ACCENT_LIGHT);
        Ui.textRight(c, NAVS[TOUR_NAV[tour]].label, b[0] + b[2] - 6, b[1] + 5, WHITE);
        List<String> lines = Ui.wrap(TOUR_TEXT[tour], b[2] - 12);
        for (int i = 0; i < lines.size(); i++) Ui.text(c, lines.get(i), b[0] + 6, b[1] + 18 + i * 9, TEXT);
        int by = b[1] + b[3] - 20;
        boolean last = tour == TOUR_NAV.length - 1;
        boolean hn = mx >= b[0] + 6 && mx < b[0] + 66 && my >= by && my < by + 15, hs = mx >= b[0] + b[2] - 46 && mx < b[0] + b[2] - 6 && my >= by && my < by + 15;
        Ui.box(c, b[0] + 6, by, 60, 15, a(hn ? ACCENT_LIGHT : ACCENT), a(ACCENT));
        Ui.textCentered(c, last ? "Done" : "Next", b[0] + 36, by + 4, WHITE);
        if (!last) {
            Ui.box(c, b[0] + b[2] - 46, by, 40, 15, a(hs ? ROW_HOVER : PANEL_LIGHT), a(PANEL_BORDER));
            Ui.textCentered(c, "Stop", b[0] + b[2] - 26, by + 4, hs ? WHITE : TEXT_DIM);
        }
        c.getMatrices().pop();
    }

    /** @return true when the click was on the tour card */
    private boolean clickTour(double mx, double my) {
        int[] b = tourBox();
        int by = b[1] + b[3] - 20;
        if (mx >= b[0] + 6 && mx < b[0] + 66 && my >= by && my < by + 15) { tourGo(tour + 1); return true; }
        if (mx >= b[0] + b[2] - 46 && mx < b[0] + b[2] - 6 && my >= by && my < by + 15) { tourGo(-1); return true; }
        return mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    @Override
    public void close() {
        blurAll();
        ShapeManager.save();
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public void removed() {
        blurAll();
        if (Widgets.confirmHook != null) Widgets.confirmHook = null;
        BlueprintView.Preview.releaseCache();
        ShapeManager.save();
    }

    // ------------------------------------------------------------------ layout helpers
    private int y;
    /** Settings search: a section header waits until one of its rows matches. */
    private SectionHeader pendingHeader;
    private boolean sectionMatches = true;

    private <T extends W> T add(T w, int height) {
        flushHeader();
        w.at(cx, cy + y, cw, height);
        widgets.add(w);
        y += height + 4;
        return w;
    }

    private void gap(int g) { y += g; }

    private void header(String text) {
        if (y > 0) gap(6);
        add(new Header(text), 12);
    }

    /** Settings section with a reset button for its keys; rows are filtered by the search text. */
    private void section(String name, String... keys) {
        pendingHeader = new SectionHeader(name, keys);
        String q = query();
        sectionMatches = q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q);
    }

    private void endSection() { pendingHeader = null; sectionMatches = true; }

    private void flushHeader() {
        if (pendingHeader == null) return;
        SectionHeader h = pendingHeader;
        pendingHeader = null;
        if (y > 0) gap(6);
        h.at(cx, cy + y, cw, 12);
        widgets.add(h);
        y += 16;
    }

    private String query() { return tab == T_SETTINGS ? settingsQuery.trim().toLowerCase(Locale.ROOT) : ""; }

    private boolean shows(String label, String tip) {
        String q = query();
        if (q.isEmpty() || sectionMatches) return true;
        return label.toLowerCase(Locale.ROOT).contains(q) || (tip != null && tip.toLowerCase(Locale.ROOT).contains(q));
    }

    static double sq(double v) { return v * v; }

    /** A wide button with a small square button on the right. */
    private void rowOf(Btn main, Btn side) {
        flushHeader();
        main.at(cx, cy + y, cw - 22, ROW);
        side.at(cx + cw - 18, cy + y, 18, ROW);
        widgets.add(main);
        widgets.add(side);
        y += ROW + 4;
    }

    /** A wide button with two small square buttons on the right. */
    private void rowOf4(Btn main, Btn a, Btn b, Btn c) {
        flushHeader();
        main.at(cx, cy + y, cw - 66, ROW);
        a.at(cx + cw - 62, cy + y, 18, ROW);
        b.at(cx + cw - 40, cy + y, 18, ROW);
        c.at(cx + cw - 18, cy + y, 18, ROW);
        widgets.add(main);
        widgets.add(a);
        widgets.add(b);
        widgets.add(c);
        y += ROW + 4;
    }

    private void rowOf3(Btn main, Btn a, Btn b) {
        flushHeader();
        main.at(cx, cy + y, cw - 44, ROW);
        a.at(cx + cw - 40, cy + y, 18, ROW);
        b.at(cx + cw - 18, cy + y, 18, ROW);
        widgets.add(main);
        widgets.add(a);
        widgets.add(b);
        y += ROW + 4;
    }

    /** Several buttons in one row. */
    private void buttons(W... bs) {
        flushHeader();
        int n = bs.length, gapW = 4;
        int bw = (cw - gapW * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            int bx = cx + i * (bw + gapW);
            int w = i == n - 1 ? cx + cw - bx : bw;
            bs[i].at(bx, cy + y, w, ROW);
            widgets.add(bs[i]);
        }
        y += ROW + 4;
    }

    /** A row of buttons with relative widths. */
    private void buttonsW(int[] weights, W... bs) {
        flushHeader();
        place(weights, cy + y, bs);
        for (W b : bs) widgets.add(b);
        y += ROW + 4;
    }

    /** The action row of the page: stays above the status bar while the page scrolls. */
    private void pin(int[] weights, W... bs) {
        place(weights, py + ph - STATUS_H - ROW - 4, bs);
        for (W b : bs) pinned.add(b);
    }

    private void place(int[] weights, int top, W... bs) {
        int n = bs.length, gapW = 4, sum = 0, bx = cx;
        for (int w : weights) sum += w;
        for (int i = 0; i < n; i++) {
            int w = i == n - 1 ? cx + cw - bx : (cw - gapW * (n - 1)) * weights[i] / sum;
            bs[i].at(bx, top, w, ROW);
            bx += w + gapW;
        }
    }

    private static Btn btn(java.util.function.Supplier<String> label, Icon icon, String tip, Runnable r) {
        Btn b = new Btn(label, r);
        if (icon != null) b.icon(icon);
        b.tip(tip);
        return b;
    }

    private static Btn btn(String label, Icon icon, String tip, Runnable r) {
        Btn b = new Btn(label, r);
        if (icon != null) b.icon(icon);
        b.tip(tip);
        return b;
    }

    /** A remark, on as many lines as it needs. */
    private void note(String text) { note(text, TEXT_MUTED); }

    private void note(String text, int color) {
        List<String> l = Ui.wrap(text, cw);
        for (int i = 0; i < l.size(); i++) {
            String line = l.get(i);
            add(new Label(() -> line, () -> color), 9);
            if (i < l.size() - 1) y -= 3;
        }
    }

    // setting rows (all save at once)
    private void sw(String label, String tip, BooleanSupplier get, Consumer<Boolean> set) {
        if (!shows(label, tip)) return;
        add(new Toggle(label, get, v -> { set.accept(v); ShapeManager.markDirty(); }).tip(tip), ROW);
    }

    private void sl(String label, String tip, DoubleSupplier get, DoubleConsumer set, double min, double max, double step, Function<Double, String> fmt) {
        if (!shows(label, tip)) return;
        add(new Slider(label, get, v -> { set.accept(v); ShapeManager.markDirty(); }, min, max, step, fmt).tip(tip), ROW - 2);
    }

    private void dd(String label, String tip, String[] options, IntSupplier get, IntConsumer set) {
        if (!shows(label, tip)) return;
        add(new Dropdown(label, () -> options, get, i -> { set.accept(i); ShapeManager.markDirty(); }).tip(tip), ROW);
    }

    private void num(String label, String tip, DoubleSupplier get, DoubleConsumer set) {
        if (!shows(label, tip)) return;
        add(new Num(label, get, v -> { set.accept(v); ShapeManager.markDirty(); }, 1, true).tip(tip), ROW);
    }

    private static String pct(double d) { return Math.round(d * 100) + "%"; }
    private static String two(double d) { return String.format(Locale.ROOT, "%.2f", d); }

    void rebuild() {
        if (pendingJump != null) { jumpHeader = pendingJump; pendingJump = null; }
        if (NAVS[nav].tab != tab) for (int i = 0; i < NAVS.length; i++) if (NAVS[i].tab == tab) { nav = i; break; }
        cardTop = -1;
        blurAll();
        widgets.clear();
        pinned.clear();
        ch = ph - (cy - py) - STATUS_H - 4;
        openDD = null;
        wheelTarget = null;
        searchBox = null;
        pendingHeader = null;
        sectionMatches = true;
        tipWidget = null;
        y = 0;
        Shape s = ShapeManager.selected();
        builtFor = s;
        builtType = s == null ? null : s.type;
        builtCount = ShapeManager.shapes.size();
        switch (tab) {
            case T_SHAPES -> tabShapes(s);
            case T_EDIT -> tabEdit(s);
            case T_BLUEPRINTS -> tabBlueprints(s);
            case T_LAYERS -> tabLayers(s);
            case T_LIVE -> tabLive();
            case T_PLAN -> tabPlan();
            case T_CREATE -> tabCreate(s);
            case T_PATHS -> tabPaths();
            case T_HELP -> tabHelp();
            default -> tabSettings();
        }
        contentH = y;
        if (!pinned.isEmpty()) ch -= ROW + 7;
        if (jumpHeader != null) {
            for (W w : widgets) {
                String t = w instanceof Header h ? h.text : w instanceof FoldHeader fh ? fh.title : null;
                if (t != null && t.startsWith(jumpHeader)) { SCROLL[tab] = w.baseY - cy; break; }
            }
            jumpHeader = null;
        }
        if (jumpSection != null) {
            for (W w : widgets) if (w instanceof SectionHeader h && h.name.equals(jumpSection)) SCROLL[tab] = h.baseY - cy;
            jumpSection = null;
        }
    }

    private void blurAll() {
        for (W w : widgets) w.blur();
    }

    private void showTab(int t) {
        if (tab != t) { tab = t; Sounds.click(); }
        if (NAVS[nav].tab != t) for (int i = 0; i < NAVS.length; i++) if (NAVS[i].tab == t) { nav = i; break; }
        rebuild();
    }

    /** Sidebar click: the page of that entry (scrolled to its part), or the help window. */
    private void showNav(int i) {
        Nav n = NAVS[i];
        Sounds.click();
        boolean same = tab == n.tab;
        nav = i;
        tab = n.tab;
        if (n.jump != null) jumpHeader = n.jump;
        else if (same) SCROLL[tab] = 0;
        rebuild();
    }

    /** Opens the menu on a page from outside (welcome window, keys). */
    /** Opens the page of the selected shape with one of its cards open. */
    public static void openCard(String id) { openCard = id; openAt(T_EDIT, null); }

    public static void openAt(int t, String header) {
        tab = t;
        for (int i = 0; i < NAVS.length; i++) if (NAVS[i].tab == t && java.util.Objects.equals(NAVS[i].jump, header)) { nav = i; break; }
        pendingJump = header;
    }
    private static String pendingJump;

    /** Position of a sidebar entry: x, y, w, h. */
    private int[] navRect(int i) {
        int top = py + TITLE_H + 4, bottomN = 0;
        for (Nav n : NAVS) if (n.group.isEmpty()) bottomN++;
        if (NAVS[i].group.isEmpty()) {
            int k = 0;
            for (int j = 0; j < i; j++) if (NAVS[j].group.isEmpty()) k++;
            return new int[]{px + 1, py + ph - STATUS_H - 4 - (bottomN - k) * NAV_H, side - 1, NAV_H};
        }
        // small windows: less room between the groups first, then no group names, so nothing runs into the entries at the bottom
        int rows = NAVS.length - bottomN, groups = 0;
        String g = null;
        for (Nav n : NAVS) if (!n.group.isEmpty() && !n.group.equals(g)) { g = n.group; groups++; }
        int room = py + ph - STATUS_H - 4 - bottomN * NAV_H - top - rows * NAV_H, name = side > 24 ? 11 : 0, space = 6;
        if (groups * name + (groups - 1) * space > room) space = 1;
        if (groups * name + (groups - 1) * space > room) { name = 0; space = Math.max(0, Math.min(6, room / Math.max(1, groups - 1))); }
        navNames = name > 0;
        int yy = top;
        g = null;
        for (int j = 0; j <= i; j++) {
            if (!NAVS[j].group.equals(g)) { g = NAVS[j].group; yy += (j == 0 ? 0 : space) + name; }
            if (j < i) yy += NAV_H;
        }
        return new int[]{px + 1, yy, side - 1, NAV_H};
    }

    /** The names of the groups are shown (there is room for them). */
    private boolean navNames;

    /** Opens the settings tab at a section. */
    private void openSettings(String section) {
        settingsQuery = "";
        settingsAll = true;
        tab = T_SETTINGS;
        jumpSection = section;
        Sounds.click();
        rebuild();
    }

    // ------------------------------------------------------------------ tab: shapes
    private int[] filtered() {
        String q = shapeFilter.trim().toLowerCase(Locale.ROOT);
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < ShapeManager.shapes.size(); i++) {
            Shape sh = ShapeManager.shapes.get(i);
            if (q.isEmpty() || sh.name.toLowerCase(Locale.ROOT).contains(q) || sh.group.toLowerCase(Locale.ROOT).contains(q)
                    || sh.type.name.toLowerCase(Locale.ROOT).contains(q)) l.add(i);
        }
        return l.stream().mapToInt(Integer::intValue).toArray();
    }

    private void tabShapes(Shape s) {
        header("Shapes in this world (" + ShapeManager.shapes.size() + ")");
        if (ShapeManager.shapes.size() > 4) {
            searchBox = add(new TextInput(() -> shapeFilter, v -> shapeFilter = v, 32).search(Icon.SEARCH, "Filter by name, group or type"), 16);
            searchBox.tip("Type to filter the list  [Ctrl+F]");
        }
        int rows = Math.max(4, Math.min(10, ShapeManager.shapes.size() + 1));
        add(new ListBox(new ListModel() {
            int at(int i) { int[] f = filtered(); return i < f.length ? f[i] : 0; }
            public int size() { return filtered().length; }
            public String name(int i) {
                Shape sh = ShapeManager.shapes.get(at(i));
                return (sh.locked ? "• " : "") + sh.name + (sh.group.isEmpty() ? "" : "  [" + sh.group + "]");
            }
            public String right(int i) {
                Shape sh = ShapeManager.shapes.get(at(i));
                if (!ShapeManager.inThisDim(sh)) return "other dim";
                return sh.rt.generating ? "..." : Ui.num(sh.rt.total);
            }
            public int dot(int i) { return ShapeManager.shapes.get(at(i)).color; }
            public boolean dim(int i) { return !ShapeManager.inThisDim(ShapeManager.shapes.get(at(i))); }
            public boolean selected(int i) { return at(i) == ShapeManager.selected; }
            public boolean visible(int i) { return ShapeManager.shapes.get(at(i)).visible; }
            public void select(int i) { ShapeManager.select(at(i)); }
            public void open(int i) { ShapeManager.select(at(i)); showTab(T_EDIT); }
            public String empty() { return ShapeManager.shapes.isEmpty() ? "No shapes yet - add one below" : "Nothing matches"; }
            public void toggleVisible(int i) {
                Shape sh = ShapeManager.shapes.get(at(i));
                sh.visible = !sh.visible;
                ShapeManager.markDirty();
            }
        }).tip("Click to select, double click to edit, eye to show / hide"), rows * 16 + 2);
        buttonsW(new int[]{3, 2, 2, 2}, btn("New shape", Icon.PLUS, "Choose a shape - it appears where you look", this::newShape).accent(),
                btn("Edit", Icon.EDIT, "Opens the Edit page for the selected shape", () -> showTab(T_EDIT))
                        .enabled(() -> ShapeManager.selected() != null),
                btn("Copy", Icon.COPY, "Makes a copy of the selected shape", () -> {
                    Shape cur = ShapeManager.selected();
                    if (cur != null) { ShapeManager.duplicate(cur); rebuild(); }
                }).enabled(() -> ShapeManager.selected() != null),
                btn("Delete", Icon.TRASH, "Deletes the selected shape (Ctrl+Z brings it back)", () -> {
                    Shape cur = ShapeManager.selected();
                    if (cur != null) { ShapeManager.delete(cur); rebuild(); }
                }).confirm("Delete shape?", "The selected shape will be removed from this world.", "Delete")
                        .enabled(() -> ShapeManager.selected() != null && !ShapeManager.selected().locked));
        add(new Toggle("Show shapes", () -> Settings.showAll, v -> { Settings.showAll = v; ShapeManager.markDirty(); })
                .tip("Master switch for all shapes  [" + PoxShapes.keyName(PoxShapes.TOGGLE) + "]"), ROW);

        if (fold("shapes:add", "Add with a list, blueprints and presets", false)) {
            addRow();
            note("Presets: save a shape with all its settings, use it in every world.");
        buttons(btn("Save selected", Icon.SAVE, "Keeps type, size, look and settings - shows up in the Type list above", () -> {
                    Shape cur = ShapeManager.selected();
                    if (cur != null) { ShapeManager.saveAsPreset(cur); rebuild(); }
                }).enabled(() -> ShapeManager.selected() != null),
                btn("Delete preset", Icon.TRASH, "Deletes the preset chosen in the Type list above", () -> {
                    ShapeManager.deletePreset(presetIndex());
                    addTypeIndex = 0;
                    rebuild();
                }).confirm("Delete preset?", "The preset is removed from all worlds.", "Delete")
                        .enabled(() -> presetIndex() >= 0 && presetIndex() < ShapeManager.presets().size()));
        }

        if (fold("shapes:groups", "Groups", false)) {
        if (ShapeManager.groups().isEmpty()) {
            note("No groups yet - give a shape a group in the Edit tab.");
        } else {
            add(new Dropdown("Group", () -> ShapeManager.groups().toArray(new String[0]),
                    () -> Math.min(groupIndex, Math.max(0, ShapeManager.groups().size() - 1)), i -> groupIndex = i), ROW);
            buttons(btn("Show", Icon.EYE, "Shows all shapes of this group", () -> ShapeManager.setGroupVisible(currentGroup(), true)),
                    btn("Hide", Icon.EYE_OFF, "Hides all shapes of this group", () -> ShapeManager.setGroupVisible(currentGroup(), false)),
                    btn("Only this", Icon.FILTER, "Shows this group and hides all other shapes", () -> {
                        for (Shape sh : ShapeManager.shapes) sh.visible = sh.group.equalsIgnoreCase(currentGroup());
                        ShapeManager.markDirty();
                    }));
        }
        }

        if (fold("shapes:move", "Move shapes", false)) {
        add(new Dropdown("Move", () -> MOVE_TARGETS, () -> moveTarget, i -> moveTarget = i)
                .tip("Which shapes the buttons below move. Locked shapes never move"), ROW);
        buttons(move("X-", -1, 0, 0), move("X+", 1, 0, 0), move("Y-", 0, -1, 0), move("Y+", 0, 1, 0), move("Z-", 0, 0, -1), move("Z+", 0, 0, 1));
        buttons(btn("Bring to me", Icon.USER, "Moves the selected shape to you; the others (see 'Move') keep their offset", () -> {
            Shape cur = ShapeManager.selected();
            ClientPlayerEntity p = client.player;
            if (cur == null || p == null) return;
            int dx = (int) Math.floor(p.getX()) - cur.x, dy = (int) Math.floor(p.getY()) - cur.y, dz = (int) Math.floor(p.getZ()) - cur.z;
            moveAll(dx, dy, dz);
        }).enabled(() -> ShapeManager.selected() != null));
        }

        if (!fold("shapes:share", "Share", false)) return;
        note("Shapes as a short code - send it to a friend.");
        buttons(btn("Copy shape", Icon.COPY, "Copies the selected shape as a code  [Ctrl+C]", () -> ShapeManager.copyToClipboard(false))
                        .enabled(() -> ShapeManager.selected() != null),
                btn("Copy all", Icon.COPY, "Copies all shapes of this world as one code", () -> ShapeManager.copyToClipboard(true))
                        .enabled(() -> !ShapeManager.shapes.isEmpty()),
                btn("Paste", Icon.DOWNLOAD, "Adds shapes from a code in the clipboard, at the same coordinates  [Ctrl+V]",
                        () -> { ShapeManager.pasteFromClipboard(); rebuild(); }));
        buttons(btn("Send to chat", Icon.CHAT, "Posts the selected shape as a code in chat; friends with PoxShapes can import it with one key. Long codes go in several parts.",
                        () -> { Shape cur = ShapeManager.selected(); if (cur != null) ChatCodes.send(Storage.toCode(List.of(cur))); })
                        .enabled(() -> ShapeManager.selected() != null && client.getNetworkHandler() != null && ChatCodes.sending() == 0),
                btn(() -> ChatCodes.pending == null ? "Import from chat" : "Import: " + ChatCodes.pending.what(), Icon.DOWNLOAD,
                        "Adds the last shape or zone code someone posted in chat  [" + PoxShapes.keyName(PoxShapes.IMPORT_CODE) + "]",
                        () -> { ChatCodes.importPending(); rebuild(); }).enabled(() -> ChatCodes.pending != null));
        if (ChatCodes.pending != null) note("Code from " + ChatCodes.pending.from() + ": " + ChatCodes.pending.what());
    }

    // ------------------------------------------------------------------ tab: plan
    private void tabPlan() {
        header("Planner");
        buttons(btn("Top-down planner...", Icon.MAP, "Map of the area with all shapes from above: drag shapes to move them, see zones and notes  ["
                + PoxShapes.keyName(PoxShapes.PLANNER) + "]", () -> client.setScreen(new PlannerScreen(this))));

        header("Projects");
        note("A group of shapes with notes and a to-do list.");
        List<Plan.Project> projs = Plan.projects;
        if (projectIndex >= projs.size()) projectIndex = Math.max(0, projs.size() - 1);
        if (!projs.isEmpty()) {
            add(new Dropdown("Project", () -> projs.stream().map(pr -> pr.name).toArray(String[]::new), () -> projectIndex,
                    i -> { projectIndex = i; rebuild(); }).tip("Choose a project"), ROW);
            Plan.Project pr = projs.get(projectIndex);
            add(new TextInput(() -> pr.name, v -> { Plan.renameProject(pr, v.trim()); rebuild(); }, 32).labeled("Name", "project name")
                    .tip("Renaming also renames the group of its shapes"), ROW);
            add(new TextInput(() -> pr.notes, v -> { pr.notes = v; Plan.changed(); }, 200).labeled("Notes", "e.g. use dark oak + stone")
                    .tip("Free notes for this project"), ROW);
            add(new Info("Shapes", () -> {
                int t = 0, pl = 0;
                for (Shape sh : pr.shapes()) { t += sh.rt.total; pl += sh.rt.placed(); }
                return pr.shapes().size() + (pr.shapes().size() == 1 ? " shape" : " shapes") + "  \u00b7  " + (t == 0 ? "-" : (int) (100.0 * pl / t) + "% placed");
            }, () -> TEXT), 9);
            for (Plan.Item it : new ArrayList<>(pr.checklist))
                add(new Toggle(it.text, () -> it.done, v -> { it.done = v; Plan.changed(); }).tip("Click to tick off"), ROW);
            add(new TextInput(() -> "", v -> { if (!v.isBlank()) { pr.checklist.add(newItem(v.trim())); Plan.changed(); rebuild(); } }, 80)
                    .labeled("+ To do", "type and press Enter").tip("Adds a line to the check list"), ROW);
            buttons(btn("Add selected", Icon.PLUS, "Puts the selected shape into this project", () -> {
                        Shape cur = ShapeManager.selected();
                        if (cur != null) { cur.group = pr.name; ShapeManager.markDirty(); rebuild(); }
                    }).enabled(() -> ShapeManager.selected() != null),
                    btn("Only this", Icon.FILTER, "Shows the shapes of this project and hides all others", () -> {
                        for (Shape sh : ShapeManager.shapes) sh.visible = sh.group.equalsIgnoreCase(pr.name);
                        ShapeManager.markDirty();
                    }),
                    btn("Copy code", Icon.COPY, "Copies all shapes of the project as one code", () -> {
                        client.keyboard.setClipboard(Storage.toCode(pr.shapes()));
                        Stats.toast("Project code copied");
                    }).enabled(() -> !pr.shapes().isEmpty()));
            buttons(btn("Remove done to-dos", Icon.CHECK, "Removes ticked lines", () -> { pr.checklist.removeIf(i -> i.done); Plan.changed(); rebuild(); })
                            .enabled(() -> pr.checklist.stream().anyMatch(i -> i.done)),
                    btn("Delete project", Icon.TRASH, "Deletes the project (the shapes stay)", () -> { Plan.deleteProject(pr); projectIndex = 0; rebuild(); })
                            .confirm("Delete project?", "Notes and check list are deleted. The shapes stay.", "Delete"));
        }
        buttons(btn("New project", Icon.PLUS, "Starts a new project; the selected shape is put into it", () -> {
            Plan.Project np = Plan.newProject("Project");
            Shape cur = ShapeManager.selected();
            if (cur != null && cur.group.isEmpty()) { cur.group = np.name; ShapeManager.markDirty(); }
            projectIndex = Plan.projects.indexOf(np);
            rebuild();
        }));

        section("Notes in the world", "showNotes");
        sw("Show notes & measurements", "Floating notes and kept measurement lines in the world", () -> Settings.showNotes, v -> Settings.showNotes = v);
        if (shows("Add a note", "Floating text at a block")) {
            add(new TextInput(() -> noteText, v -> noteText = v, 80).labeled("Text", "e.g. door goes here").tip("Text of the note"), ROW);
            buttons(btn("Note at crosshair", Icon.TAG, "Puts the note on the block you look at", () -> {
                        if (noteText.isBlank()) { Stats.toast("Type a text first"); return; }
                        int[] b = crosshairBlock();
                        if (b == null) return;
                        Plan.addNote(b[0], b[1] + 1, b[2], noteText.trim(), 0xFDE047);
                        noteText = "";
                        rebuild();
                    }),
                    btn("At my position", Icon.USER, "Puts the note where you stand", () -> {
                        if (noteText.isBlank() || client.player == null) { Stats.toast("Type a text first"); return; }
                        Plan.addNote((int) Math.floor(client.player.getX()), (int) Math.floor(client.player.getY()), (int) Math.floor(client.player.getZ()), noteText.trim(), 0xFDE047);
                        noteText = "";
                        rebuild();
                    }));
            List<Plan.Note> near = new ArrayList<>();
            for (Plan.Note n : Plan.notes) if (n.dim.equals(ShapeManager.currentDim())) near.add(n);
            if (client.player != null) near.sort(java.util.Comparator.comparingDouble(n -> sq(n.x - client.player.getX()) + sq(n.z - client.player.getZ())));
            for (int i = 0; i < Math.min(6, near.size()); i++) {
                Plan.Note n = near.get(i);
                Btn del = new Btn("", () -> { Plan.notes.remove(n); Plan.changed(); rebuild(); });
                del.icon(Icon.TRASH).tip("Delete this note");
                Btn lab = new Btn(Ui.fit(n.text, cw - 70) + "  (" + n.x + " " + n.y + " " + n.z + ")", () -> {});
                lab.tip("Note at " + n.x + " " + n.y + " " + n.z);
                rowOf(lab, del);
            }
        }

        section("Measurements");
        if (shows("Keep measurement", "Keep the A-B measurement as a line in the world")) {
            add(new Info("A \u2192 B", () -> ShapeManager.measure() == null ? "mark two blocks" : ShapeManager.measure(),
                    () -> ShapeManager.measure() == null ? TEXT_MUTED : ACCENT_LIGHT), 9);
            buttons(btn("Keep A \u2192 B", Icon.PIN, "Keeps the current measurement as a line with its length in the world", () -> {
                if (ShapeManager.markA == null || ShapeManager.markB == null) { Stats.toast("Mark A and B first"); return; }
                Plan.keepMeasure(ShapeManager.markA, ShapeManager.markB);
                rebuild();
            }).enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null),
                    btn("Remove all", Icon.TRASH, "Removes all kept measurement lines of this world", () -> { Plan.measures.clear(); Plan.changed(); rebuild(); })
                            .enabled(() -> !Plan.measures.isEmpty()));
            note(Plan.measures.size() + " kept measurement" + (Plan.measures.size() == 1 ? "" : "s"));
        }

        section("Zones for friends", "showZones", "zoneHud");
        sw("Show zones", "Zones as coloured frames in the world and in the planner", () -> Settings.showZones, v -> Settings.showZones = v);
        sw("Zone name in the HUD", "Shows whose zone you are standing in", () -> Settings.zoneHud, v -> Settings.zoneHud = v);
        if (shows("New zone", "Mark A and B, then make a zone (e.g. a plot for a friend)")) {
            add(new TextInput(() -> zoneName, v -> zoneName = v, 32).labeled("Name", "e.g. Bob's farm").tip("Name of the zone"), ROW);
            add(new TextInput(() -> zoneOwner, v -> zoneOwner = v, 24).labeled("For", "player name (optional)").tip("Who the zone belongs to"), ROW);
            buttons(btn("Zone from A \u2192 B", Icon.PLUS, "Makes a zone of the area between mark A and mark B (the height counts too)", () -> {
                if (ShapeManager.markA == null || ShapeManager.markB == null) { Stats.toast("Mark A and B first"); return; }
                String n = zoneName.isBlank() ? "Zone " + (Plan.zones.size() + 1) : zoneName.trim();
                Plan.addZone(n, zoneOwner.trim(), ShapeManager.markA, ShapeManager.markB);
                zoneName = ""; zoneOwner = "";
                rebuild();
            }).enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null));
        }
        if (!Plan.zones.isEmpty() && shows("Zones", "All zones of this world")) {
            for (Plan.Zone z : new ArrayList<>(Plan.zones)) {
                if (!z.dim.equals(ShapeManager.currentDim())) continue;
                Btn lab = new Btn(Ui.fit(z.name + (z.owner.isEmpty() ? "" : " \u00b7 " + z.owner) + "  " + z.size(), cw - 70), () -> {
                    client.keyboard.setClipboard(Plan.zoneCode(z));
                    Stats.toast("Zone code copied");
                });
                lab.tip("Click: copy the zone code  \u00b7  " + z.x0 + " " + z.z0 + " to " + z.x1 + " " + z.z1);
                Btn chat = new Btn("", () -> ChatCodes.send(Plan.zoneCode(z)));
                chat.icon(Icon.CHAT).tip("Post the zone code in chat");
                Btn del = new Btn("", () -> { Plan.zones.remove(z); Plan.changed(); rebuild(); });
                del.icon(Icon.TRASH).tip("Delete this zone");
                rowOf3(lab, chat, del);
            }
        }

    }

    // ------------------------------------------------------------------ tab: create (generators)
    private static int artIndex = 0, artWidth = 64, artMode = 0, artSet = 0;
    private static boolean artDither = true, genBusy;
    private static int mixRamp = 1, mixPattern = 0;
    private static int palIndex = 0, footIndex = 0;

    /** Renames a palette and keeps it on the shapes that use it. */
    private static void renamePalette(Palettes.Pal p, String to) {
        if (to.equals(p.name) || Palettes.get(to) != null) return;
        String from = p.name;
        p.name = to;
        for (Shape sh : ShapeManager.shapes)
            for (var e : sh.mods.mixes.entrySet()) if (e.getValue().equalsIgnoreCase(from)) e.setValue(to);
        Palettes.changed();
        ShapeManager.markDirty();
    }
    private static double mixBlend = 0.5;
    private static boolean mixHide = true;
    private static final List<String> mixBlocks = new ArrayList<>();
    private static final List<Integer> mixWeights = new ArrayList<>();

    public static java.nio.file.Path imagesDir() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("poxshapes").resolve("images");
    }

    private static String[] imgCache = new String[0];
    private static long imgCacheAt;

    // ---- 3D models (Generators page)
    public static java.nio.file.Path modelsDir() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("poxshapes").resolve("models");
    }

    private static String[] modelCache = new String[0];
    private static long modelCacheAt;
    private static int modelIndex = 0, modelSet = 5, modelColorMode = 0;
    private static double modelScale = 1;
    private static boolean modelHollow = true;
    /** The model read last (file and its change time), so the size line and the preview do not read it again. */
    private static String modelKey;
    private static dev.poxshapes.shape.ModelImport.Model modelLoaded;
    private static String modelError;

    static String[] modelFiles() {
        long now = System.currentTimeMillis();
        if (now - modelCacheAt > 3000) {
            modelCache = dev.poxshapes.shape.ModelImport.list(modelsDir()).toArray(new String[0]);
            modelCacheAt = now;
        }
        return modelCache;
    }

    private static String modelFile() {
        String[] f = modelFiles();
        return f.length == 0 ? null : f[Math.min(modelIndex, f.length - 1)];
    }

    /** The chosen model, read once per file version. Null when it cannot be read ({@link #modelError} says why). */
    private static synchronized dev.poxshapes.shape.ModelImport.Model model(String file) {
        if (file == null) return null;
        java.nio.file.Path p = modelsDir().resolve(file);
        String key;
        try { key = file + "@" + java.nio.file.Files.getLastModifiedTime(p).toMillis(); } catch (Exception e) { key = file; }
        if (!key.equals(modelKey)) {
            modelKey = key;
            modelLoaded = null;
            modelError = null;
            try { modelLoaded = dev.poxshapes.shape.ModelImport.load(p); }
            catch (Exception e) { modelError = e.getMessage() == null ? "cannot read this file" : e.getMessage(); }
        }
        return modelLoaded;
    }

    private static dev.poxshapes.shape.Blueprint modelBlueprint(String file, String name) throws Exception {
        var m = model(file);
        if (m == null) throw new Exception(modelError == null ? "no model" : modelError);
        return dev.poxshapes.shape.ModelImport.blueprint(m, name, modelScale, Generators.modelBlocks(modelSet), Generators.modelColors(modelSet), modelHollow, modelColorMode);
    }

    static String[] imageFiles() {
        long now = System.currentTimeMillis();
        if (now - imgCacheAt > 3000) {
            List<String> l = new ArrayList<>();
            try (var st = java.nio.file.Files.list(imagesDir())) {
                st.forEach(p -> {
                    String n = p.getFileName().toString(), low = n.toLowerCase(Locale.ROOT);
                    if (low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".gif") || low.endsWith(".bmp")) l.add(n);
                });
            } catch (Exception ignored) {}
            l.sort(String.CASE_INSENSITIVE_ORDER);
            imgCache = l.toArray(new String[0]);
            imgCacheAt = now;
        }
        return imgCache;
    }

    private static dev.poxshapes.shape.Blueprint artFrom(String file, String name) throws Exception {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(imagesDir().resolve(file).toFile());
        if (img == null) throw new Exception("not a picture");
        return Generators.imageArt(img, name, artWidth, artMode, artSet, artDither);
    }

    private static String artName(String file) {
        int dot = file.lastIndexOf('.');
        return (dot > 0 ? file.substring(0, dot) : file) + (artMode >= 2 ? " map art" : " pixel art");
    }

    /** Ground height at x, z: {@code onTop} = first free block above the ground, else the ground block itself. */
    private static int ground(int x, int z, boolean onTop) {
        var w = MinecraftClient.getInstance().world;
        if (w == null || !w.isChunkLoaded(x >> 4, z >> 4)) return Integer.MIN_VALUE;
        int y = w.getTopY(net.minecraft.world.Heightmap.Type.values()[5], x, z);
        return onTop ? y : y - 1;
    }

    private void runGen(String what, java.util.function.Supplier<Runnable> job) {
        if (genBusy) return;
        genBusy = true;
        Stats.toast(what + "...");
        Thread t = new Thread(() -> {
            Runnable done;
            try { done = job.get(); }
            catch (Throwable e) { done = () -> Stats.toast("Failed: " + e.getMessage()); }
            final Runnable d = done;
            MinecraftClient.getInstance().execute(() -> {
                genBusy = false;
                if (d != null) d.run();
                bpCacheAt = 0;
                if (MinecraftClient.getInstance().currentScreen instanceof PoxScreen ps) ps.rebuild();
            });
        }, "PoxShapes generator");
        t.setDaemon(true);
        t.start();
    }

    static String keyOrHint(net.minecraft.client.option.KeyBinding k) {
        String n = PoxShapes.keyName(k);
        return n == null || n.isBlank() || n.equals("-") || n.equals("not set") ? "not set (Options > Controls)" : n;
    }

    private static String pickId(net.minecraft.block.BlockState st) {
        return net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString();
    }

    // ------------------------------------------------------------------ page: paths, walls, rivers
    private static final Icon[] KIND_ICONS = {Icon.ROUTE, Icon.ROAD, Icon.WALL, Icon.FENCE, Icon.WAVE, Icon.BRIDGE, Icon.RAILS, Icon.TUNNEL, Icon.ROW};

    private void tabPaths() {
        header("Draw a line");
        for (String l : Ui.wrap("Choose what it becomes, then left click points on the ground and pull them until it fits. Right click the line to split off another way, or to change a point or a bridge.", cw)) note(l);
        var kinds = dev.poxshapes.route.RouteStyles.Kind.values();
        for (int i = 0; i < kinds.length; i += 3) {
            W[] row = new W[3];
            for (int k = 0; k < 3; k++) {
                var kind = kinds[i + k];
                row[k] = btn(kind.label, KIND_ICONS[kind.ordinal()], kind.tip + ". Opens the live editor with the Path tool", () -> {
                    if (client.world == null) return;
                    LiveEditorScreen.openPathTool(this, null, dev.poxshapes.route.RouteStyles.of(kind).get(0).id());
                });
            }
            buttons(row);
        }
        List<Shape> here = dev.poxshapes.route.Routes.here();
        header("In this world (" + here.size() + ")");
        if (here.isEmpty()) note("Nothing drawn yet.");
        for (Shape l : here) {
            var r = dev.poxshapes.route.Route.read(l.route);
            if (r == null) continue;
            Btn main = btn(() -> l.name + "   " + r.style().name(), KIND_ICONS[r.kind().ordinal()], "Change this line in the live editor", () -> LiveEditorScreen.openPathTool(this, l, null));
            rowOf3(main, btn("", l.visible ? Icon.EYE : Icon.EYE_OFF, l.visible ? "Hide it" : "Show it", () -> { l.visible = !l.visible; ShapeManager.markDirty(); rebuild(); }),
                    btn("", Icon.TRASH, "Takes the line and its blocks away", () -> { ShapeManager.delete(l); rebuild(); })
                            .confirm("Delete " + l.name + "?", "The line and its guide blocks go. Built blocks stay.", "Delete").enabled(() -> !l.locked));
        }
        if (!here.isEmpty()) for (String t : Ui.wrap("Materials, layers and the build guide work for them like for every shape.", cw)) note(t);
        header("While walking");
        note("Set points where you look, without the editor:");
        add(new Info("Key \"Add a path point\"", () -> keyOrHint(PoxShapes.PATH_POINT), () -> TEXT), 9);
        header("Colours in the world");
        add(new Info("Blue outline", () -> "swap this block", () -> ACCENT_LIGHT), 9);
        add(new Info("Yellow outline", () -> "use a tool (shovel, axe)", () -> CONFLICT), 9);
        add(new Info("Red", () -> "dig it away", () -> DANGER), 9);
    }

    private void tabCreate(Shape s) {
        // ---- pixel art / map art
        header("Pixel art & map art");
        note("Put pictures (png, jpg) into config/poxshapes/images.");
        String[] files = imageFiles();
        if (files.length == 0) note("No pictures there yet.");
        else {
            add(new Dropdown("Picture", PoxScreen::imageFiles, () -> Math.min(artIndex, Math.max(0, imageFiles().length - 1)), i -> artIndex = i)
                    .tip("Pictures in config/poxshapes/images"), ROW);
            add(new Num("Width", () -> artWidth, v -> artWidth = (int) Math.max(4, Math.min(1024, Math.round(v))), 8, true)
                    .tip("Blocks across; the height follows the picture. One map = 128"), ROW);
            add(new Dropdown("Kind", () -> Generators.ART_MODES, () -> artMode, i -> { artMode = i; rebuild(); })
                    .tip("Standing wall or lying flat. Map art uses the colours a map shows; the staircase gives 3 shades per block (heights change)"), ROW);
            add(new Dropdown("Blocks", () -> Generators.ART_SETS, () -> artSet, i -> artSet = i).tip("Which blocks may be used"), ROW);
            add(new Toggle("Dithering", () -> artDither, v -> artDither = v).tip("Mixes blocks to show colour shades that no block has (looks better from far)"), ROW);
            add(new BlueprintView.Preview("art", () -> {
                String[] f = imageFiles();
                if (f.length == 0) return null;
                String file = f[Math.min(artIndex, f.length - 1)];
                return file + "|" + artWidth + "|" + artMode + "|" + artSet + "|" + artDither;
            }, k -> {
                try { return artFrom(k.substring(0, k.indexOf('|')), "preview"); }
                catch (Exception e) { throw new RuntimeException(e.getMessage()); }
            }, null, "No picture", "Drag to turn")
                    .tip("Preview of the result"), 130);
        }
        buttons(btn("Make & place", Icon.PLAY, "Makes a blueprint from the picture and places it where you stand", () -> {
                    String[] f = imageFiles();
                    if (f.length == 0 || client.player == null) return;
                    String file = f[Math.min(artIndex, f.length - 1)];
                    String name = Generators.freeName(artName(file));
                    int px = (int) Math.floor(client.player.getX()), py = (int) Math.floor(client.player.getY()), pz = (int) Math.floor(client.player.getZ());
                    runGen("Making " + name, () -> {
                        try {
                            var bp = artFrom(file, name);
                            return () -> {
                                Shape sh = Generators.place(bp, px, artMode == 0 ? py : py - 1, pz - (artMode == 0 ? 2 : 0));
                                if (sh != null) Stats.toast(name + ": " + Ui.num(bp.size()) + " blocks");
                            };
                        } catch (Exception e) { throw new RuntimeException(e.getMessage()); }
                    });
                }).accent().enabled(() -> !genBusy && imageFiles().length > 0),
                btn("Folder", Icon.FOLDER, "Opens config/poxshapes/images", () -> {
                    try {
                        java.nio.file.Files.createDirectories(imagesDir());
                        net.minecraft.util.Util.getOperatingSystem().open(imagesDir().toFile());
                    } catch (Exception e) { Stats.toast("Could not open the folder"); }
                }),
                btn("Refresh", Icon.RESET, "Look for new pictures", () -> { imgCacheAt = 0; rebuild(); }));

        // ---- 3D model -> blocks
        header("3D model to blocks");
        note("Put models into config/poxshapes/models:");
        note("Blockbench (.bbmodel), or .geo.json / .json with its .png");
        if (modelFiles().length == 0) note("No models there yet.");
        else {
            add(new Dropdown("Model", PoxScreen::modelFiles, () -> Math.min(modelIndex, Math.max(0, modelFiles().length - 1)), i -> { modelIndex = i; rebuild(); })
                    .tip("Models in config/poxshapes/models. Boxes are read with their textures, turns and bones; free meshes are left out"), ROW);
            add(new Num("Blocks per pixel", () -> modelScale, v -> modelScale = Math.max(0.25, Math.min(8, Math.round(v * 4) / 4.0)), 0.25, false)
                    .tip("1 = every pixel of the model is one block. 2 = twice as big, the texture shows better. Below 1 = smaller and rougher"), ROW);
            add(new Dropdown("Blocks", () -> Generators.MODEL_SETS, () -> modelSet, i -> modelSet = i)
                    .tip("Which blocks may be used. \"Many blocks\" adds copper, prismarine, wood, stone and more: the colours fit best"), ROW);
            add(new Dropdown("Colours", () -> dev.poxshapes.shape.ModelImport.COLOR_MODES, () -> modelColorMode, i -> modelColorMode = i)
                    .tip("Clean: shades of one colour become one block, so areas are calm and eyes or marks stand out - best for small builds. "
                            + "Exact: every pixel gets its nearest block (keeps light and dark, looks busier)"), ROW);
            add(new Toggle("Hollow", () -> modelHollow, v -> modelHollow = v).tip("Leaves out the blocks inside that nobody can see (far fewer blocks)"), ROW);
            add(new Info("Size", () -> {
                var m = model(modelFile());
                if (m == null) return modelError == null ? "-" : modelError;
                int[] d = dev.poxshapes.shape.ModelImport.blocks(m, modelScale);
                return "up to " + d[0] + " \u00d7 " + d[1] + " \u00d7 " + d[2] + "  \u00b7  " + m.boxes() + (m.boxes() == 1 ? " box" : " boxes");
            }, () -> model(modelFile()) == null ? CONFLICT : TEXT), 11);
            var loaded = model(modelFile());
            if (loaded != null && loaded.note != null) for (String l : Ui.wrap("Note: " + loaded.note, cw)) add(new Label(() -> l, () -> CONFLICT), 10);
            add(new BlueprintView.Preview("model", () -> {
                String file = modelFile();
                return file == null ? null : file + "|" + modelKey + "|" + modelScale + "|" + modelSet + "|" + modelHollow + "|" + modelColorMode;
            }, k -> {
                try { return modelBlueprint(k.substring(0, k.indexOf('|')), "preview"); }
                catch (Exception e) { throw new RuntimeException(e.getMessage()); }
            }, null, "No model", "Drag to turn")
                    .tip("Preview of the result"), 130);
        }
        buttons(btn("Make & place", Icon.PLAY, "Makes a blueprint from the model, saves it and places it in front of you", () -> {
                    String file = modelFile();
                    if (file == null || client.player == null) return;
                    String name = Generators.freeName(dev.poxshapes.shape.ModelImport.nameOf(file));
                    int[] at = ShapeManager.crosshairBlock();
                    int px = at != null ? at[0] : (int) Math.floor(client.player.getX()), py = at != null ? at[1] + 1 : (int) Math.floor(client.player.getY()),
                            pz = at != null ? at[2] : (int) Math.floor(client.player.getZ());
                    runGen("Making " + name, () -> {
                        try {
                            var bp = modelBlueprint(file, name);
                            return () -> {
                                Shape sh = Generators.place(bp, px, py, pz);
                                if (sh != null) Stats.toast(name + ": " + Ui.num(bp.size()) + " blocks, " + bp.palette.length + " kinds - saved as a blueprint");
                            };
                        } catch (Exception e) { throw new RuntimeException(e.getMessage()); }
                    });
                }).accent().enabled(() -> !genBusy && model(modelFile()) != null),
                btn("Folder", Icon.FOLDER, "Opens config/poxshapes/models", () -> {
                    try {
                        java.nio.file.Files.createDirectories(modelsDir());
                        net.minecraft.util.Util.getOperatingSystem().open(modelsDir().toFile());
                    } catch (Exception e) { Stats.toast("Could not open the folder"); }
                }),
                btn("Refresh", Icon.RESET, "Look for new models", () -> { modelCacheAt = 0; modelKey = null; rebuild(); }));

        // ---- block mix / gradient
        header("Block mix & gradient");
        if (s == null) note("Select a shape first - its blocks get the new mix.");
        else {
            note("Gives the blocks of \"" + Ui.fit(s.name, cw - 160) + "\" a mix of blocks.");
            String[] ramps = new String[Generators.RAMPS.size() + 1];
            ramps[0] = "My blocks";
            for (int i = 0; i < Generators.RAMPS.size(); i++) ramps[i + 1] = Generators.RAMPS.get(i).name();
            add(new Dropdown("Blocks", () -> ramps, () -> mixRamp, i -> { mixRamp = i; rebuild(); })
                    .tip("Ready-made block sets that fit together, or your own list"), ROW);
            if (mixRamp == 0) {
                for (int i = 0; i < mixBlocks.size(); i++) {
                    final int k = i;
                    add(new Num(Ui.fit(shortId(mixBlocks.get(i)), 90), () -> mixWeights.get(k), v -> mixWeights.set(k, (int) Math.max(0, Math.min(100, Math.round(v)))), 5, true)
                            .tip("How often this block is used (random mix and patches)"), ROW);
                }
                buttons(btn("Add block...", Icon.PLUS, "Adds a block to the mix", () -> client.setScreen(new BlockPickerScreen(this, st -> {
                            if (mixBlocks.size() < 8) { mixBlocks.add(pickId(st)); mixWeights.add(10); }
                        }))).enabled(() -> mixBlocks.size() < 8),
                        btn("Clear", Icon.TRASH, "Removes all blocks from the list", () -> { mixBlocks.clear(); mixWeights.clear(); rebuild(); })
                                .enabled(() -> !mixBlocks.isEmpty()));
            } else {
                note(String.join(", ", java.util.Arrays.stream(Generators.RAMPS.get(mixRamp - 1).blocks()).map(PoxScreen::shortId).toArray(String[]::new)));
            }
            add(new Dropdown("Pattern", () -> Generators.MIX_PATTERNS, () -> mixPattern, i -> mixPattern = i)
                    .tip("Random mix: every block random. Patches: blotches. Gradients: from the first to the last block"), ROW);
            add(new Slider("Blend", () -> mixBlend, v -> mixBlend = v, 0, 1, 0.05, PoxScreen::pct).tip("How soft the borders of a gradient are"), ROW - 2);
            add(new Toggle("Hide the original", () -> mixHide, v -> mixHide = v).tip("Hides the shape the mix was made from"), ROW);
            buttons(btn("Make mixed copy", Icon.PLAY, "Makes a blueprint with the mix at the same place", () -> {
                List<String> blocks;
                int[] w;
                if (mixRamp == 0) {
                    blocks = new ArrayList<>(mixBlocks);
                    w = mixWeights.stream().mapToInt(Integer::intValue).toArray();
                } else {
                    blocks = java.util.Arrays.asList(Generators.RAMPS.get(mixRamp - 1).blocks());
                    w = new int[blocks.size()];
                    java.util.Arrays.fill(w, 1);
                }
                if (blocks.isEmpty()) { Stats.toast("Add some blocks first"); return; }
                var rt = s.rt;
                if (rt.vox == null || rt.vox.size == 0) { Stats.toast("The shape has no blocks yet"); return; }
                String name = Generators.freeName(s.name + " mix");
                var bp = Generators.mix(rt.vox, rt.ox, rt.oy, rt.oz, name, blocks, w, mixPattern, mixBlend, System.nanoTime(), ShapeManager::colorOf);
                Shape sh = Generators.place(bp, rt.ox, Generators.lastY, rt.oz);
                if (sh != null) {
                    sh.group = s.group;
                    if (mixHide) s.visible = false;
                    Stats.toast(name + " made");
                }
                rebuild();
            }).accent().enabled(() -> mixRamp > 0 || !mixBlocks.isEmpty()));
        }

        // ---- own palettes
        header("Your block palettes");
        note("Make a palette once, then give it to any shape: Edit tab > Extras > Block palettes.");
        List<Palettes.Pal> own = Palettes.own();
        if (palIndex >= own.size()) palIndex = own.size() - 1;
        if (!own.isEmpty()) {
            add(new Dropdown("Palette", () -> Palettes.own().stream().map(p -> p.name).toArray(String[]::new), () -> Math.max(0, palIndex),
                    i -> { palIndex = i; rebuild(); }).tip("The palette to edit"), ROW);
            Palettes.Pal p = own.get(Math.max(0, palIndex));
            add(new TextInput(() -> p.name, v -> { if (!v.isBlank()) { renamePalette(p, v.trim()); } }, 32).labeled("Name", "palette name")
                    .tip("Shapes using this palette keep it after renaming"), ROW);
            add(new Dropdown("Pattern", () -> Palettes.PATTERNS, () -> p.pattern, i -> { p.pattern = i; Palettes.changed(); })
                    .tip("Random mix: every block random. Patches: blotches. The others: from the first block to the last"), ROW);
            for (int i = 0; i < p.blocks.size(); i++) {
                final int k = i;
                Btn del = (Btn) new Btn("", () -> { p.blocks.remove(k); p.weights.remove(k); Palettes.changed(); rebuild(); }).icon(Icon.CLOSE).tip("Remove this block");
                flushHeader();
                Num num = new Num(Ui.fit(shortId(p.blocks.get(i)).replace('_', ' '), 100), () -> p.weights.get(k),
                        v -> { p.weights.set(k, (int) Math.max(0, Math.min(100, Math.round(v)))); Palettes.changed(); }, 5, true);
                num.tip("How often this block is used (random mix and patches)");
                num.at(cx, cy + y, cw - 22, ROW);
                del.at(cx + cw - 18, cy + y, 18, ROW);
                widgets.add(num);
                widgets.add(del);
                y += ROW + 4;
            }
            buttons(btn("Add block...", Icon.PLUS, "Adds a block to this palette", () -> client.setScreen(new BlockPickerScreen(this, st -> {
                        if (p.blocks.size() < 12) { p.blocks.add(pickId(st)); p.weights.add(10); Palettes.changed(); }
                    }))).enabled(() -> p.blocks.size() < 12),
                    btn("Delete", Icon.TRASH, "Deletes this palette (shapes using it go back to their own blocks)", () -> {
                        Palettes.remove(p);
                        palIndex = Math.max(0, palIndex - 1);
                        rebuild();
                    }).confirm("Delete palette?", "Shapes that use it go back to their normal blocks.", "Delete"));
            add(new Info("Blocks", p::summary, () -> TEXT_DIM), 9);
        }
        buttons(btn("New palette", Icon.PLUS, "An empty palette - add blocks with \"Add block...\"", () -> {
                    Palettes.add(new Palettes.Pal(Palettes.freeName("My palette")));
                    palIndex = Palettes.own().size() - 1;
                    rebuild();
                }),
                btn("From the mix above", Icon.COPY, "Saves the blocks chosen under \"Block mix & gradient\" as a palette", () -> {
                    Palettes.Pal np = new Palettes.Pal(Palettes.freeName(mixRamp == 0 ? "My mix" : Generators.RAMPS.get(mixRamp - 1).name()));
                    if (mixRamp == 0) { np.blocks.addAll(mixBlocks); np.weights.addAll(mixWeights); }
                    else for (String b : Generators.RAMPS.get(mixRamp - 1).blocks()) { np.blocks.add(b); np.weights.add(10); }
                    np.pattern = Math.min(Palettes.PATTERNS.length - 1, mixPattern);
                    if (np.blocks.isEmpty()) { Stats.toast("Add some blocks to the mix first"); return; }
                    Palettes.add(np);
                    palIndex = Palettes.own().size() - 1;
                    Stats.toast("Saved palette " + np.name);
                    rebuild();
                }));

        // ---- follow terrain
        header("Follow the terrain");
        if (s == null) note("Select a shape first.");
        else {
            note("Moves each column up or down onto the ground.");
            note("Great for flat shapes, text and paths on hills.");
            buttons(btn("Lay on the ground", Icon.DOWN, "Makes a copy of the selected shape that follows the ground", () -> {
                var rt = s.rt;
                if (rt.vox == null || rt.vox.size == 0) { Stats.toast("The shape has no blocks yet"); return; }
                String name = Generators.freeName(s.name + " on ground");
                String fallback = rt.palette != null && rt.palette.length > 0 ? rt.palette[0] : "minecraft:stone";
                var bp = Generators.drape(rt.vox, rt.ox, rt.oy, rt.oz, name, rt.palette, rt.paletteColors, fallback, s.color & 0xFFFFFF,
                        (x, z) -> ground(x, z, true));
                Shape sh = Generators.place(bp, rt.ox, Generators.lastY, rt.oz);
                if (sh != null) { sh.group = s.group; s.visible = false; Stats.toast(name + " made (the original is hidden)"); }
                rebuild();
            }).accent());
        }
    }

    // ------------------------------------------------------------------ tab: edit
    private void tabEdit(Shape s) {
        if (s == null) {
            header("No shape selected");
            note("Select a shape on the Shapes page, or add one:");
            buttons(btn("New shape", Icon.PLUS, "Choose a shape - it appears where you look", this::newShape).accent());
            return;
        }
        add(new TextInput(() -> s.name, v -> { s.name = v; ShapeManager.markDirty(); }, 40).labeled("Name", "shape name")
                .tip("Click to rename"), ROW);
        if (s.locked) {
            add(new Label(() -> "This shape is locked. Unlock it to edit.", () -> CONFLICT), 9);
            add(new Toggle("Locked", () -> s.locked, v -> { s.locked = v; ShapeManager.markDirty(); rebuild(); })
                    .tip("Protects the shape: no editing, moving or deleting until unlocked"), ROW);
            add(new Toggle("Visible", () -> s.visible, v -> { s.visible = v; ShapeManager.markDirty(); }), ROW);
            header("Info");
            add(new Info("Type", () -> s.type.name, () -> TEXT), 9);
            add(new Info("Origin", () -> s.x + " / " + s.y + " / " + s.z, () -> TEXT), 9);
            add(new Info("Size", () -> s.rt.sizeX + " × " + s.rt.sizeY + " × " + s.rt.sizeZ + "   " + Ui.num(s.rt.total) + " blocks", () -> TEXT), 9);
            return;
        }
        if (!s.route.isEmpty()) buttons(btn("Change the line", Icon.ROUTE, "Points, width, style and blocks of this path, wall or river - with the Path tool of the live editor",
                () -> LiveEditorScreen.openPathTool(this, s, null)).accent().enabled(() -> ShapeManager.inThisDim(s)));
        // type with its picture; the grid button opens the gallery to change it
        flushHeader();
        ShapeHead sh = new ShapeHead(s);
        sh.at(cx, cy + y, cw - 22, 26);
        Btn other = (Btn) new Btn("", () -> client.setScreen(new ShapePickerScreen(this, ti -> changeType(s, ti)))).icon(Icon.GRID)
                .tip("Other type: choose with pictures");
        other.at(cx + cw - 18, cy + y + 4, 18, ROW);
        widgets.add(sh);
        widgets.add(other);
        y += 30;
        gap(2);

        // cards: a summary each, one open at a time
        if (card("size", Icon.CUBE, "Size & shape", () -> s.rt.generating ? "..." : s.rt.sizeX + " × " + s.rt.sizeY + " × " + s.rt.sizeZ)) {
            if (s.type.id.equals("blueprint")) {
                add(new Dropdown("Blueprint", PoxScreen::bpNames, () -> Math.max(0, java.util.Arrays.asList(bpNames()).indexOf(dev.poxshapes.shape.Blueprint.base(s.blueprint))), i -> {
                    String[] n = bpNames();
                    if (i >= 0 && i < n.length) { s.blueprint = n[i]; ShapeManager.changed(s, true); }
                }).tip("Which saved blueprint this shape shows"), ROW);
            }
            if (s.type.id.equals("footroof")) {
                add(new Info("Floor plan", () -> {
                    Footprint f = Footprint.decode(s.foot);
                    return f == null ? "rectangle (Width × Depth)" : f.w + " × " + f.d + ", " + Ui.num(f.count()) + " blocks";
                }, () -> s.foot.isEmpty() ? TEXT_DIM : GOOD), 9);
                buttons(btn("From the blocks", Icon.SELECT, "Look at the top of a wall and click: the roof takes the floor plan of the walls "
                                + "(all blocks connected to it in that layer, with the inside) and sits on top", () -> { ShapeManager.footFromCrosshair(s); rebuild(); }).accent(),
                        btn("Rectangle", Icon.RECT, "No floor plan: a rectangle of Width × Depth", () -> { s.foot = ""; ShapeManager.changed(s, true); rebuild(); })
                                .enabled(() -> !s.foot.isEmpty()));
                List<Shape> others = new ArrayList<>();
                for (Shape o : ShapeManager.shapes) if (o != s && ShapeManager.inThisDim(o) && o.rt.total > 0) others.add(o);
                if (!others.isEmpty()) {
                    if (footIndex >= others.size()) footIndex = 0;
                    flushHeader();
                    Dropdown dd = new Dropdown("From shape", () -> others.stream().map(o -> o.name).toArray(String[]::new), () -> footIndex, i -> footIndex = i);
                    dd.tip("Another shape (e.g. walls, a house): the roof gets its floor plan and sits on top of it");
                    dd.at(cx, cy + y, cw - 22, ROW);
                    Btn go = (Btn) new Btn("", () -> { ShapeManager.footFromShape(s, others.get(footIndex)); rebuild(); }).icon(Icon.CHECK).tip("Take this shape's floor plan");
                    go.at(cx + cw - 18, cy + y, 18, ROW);
                    widgets.add(dd);
                    widgets.add(go);
                    y += ROW + 4;
                }
            }
            if (s.type.id.equals("text")) {
                add(new TextInput(() -> s.text, v -> { s.text = v.isEmpty() ? " " : v; ShapeManager.changed(s, true); }, 64).labeled("Text", "type text")
                        .tip("Letters A-Z, numbers and . , ! ? - : + / ( ) = & #"), ROW);
            }
            if (!s.type.params.isEmpty()) {
                // size right away, so you see what a change does
                add(new Info("Size", () -> sizeText(s), () -> s.rt.error != null ? CONFLICT : farAway(s) ? CONFLICT : ACCENT_LIGHT)
                        .tip("Width x height x depth, blocks and stacks of 64. Orange: bigger than your render distance"), 9);
                // what most people want first, the rarely used ones behind "More"
                List<ParamSpec> main = new ArrayList<>(), rare = new ArrayList<>();
                for (ParamSpec p : s.type.params) (p.rare() ? rare : main).add(p);
                if (main.size() <= 8) for (ParamSpec p : main) paramRow(s, p);
                else {
                    // many properties: in sections that fold away. Size first, then the order the type gives its sections
                    java.util.LinkedHashMap<String, List<ParamSpec>> groups = new java.util.LinkedHashMap<>();
                    for (ParamSpec p : main) groups.computeIfAbsent(p.sectionName(), k -> new ArrayList<>()).add(p);
                    List<String> order = new ArrayList<>(groups.keySet());
                    order.sort(java.util.Comparator.comparingInt(k -> k.equals("Size") ? -1 : groups.get(k).get(0).sectionOrder));
                    int shown = 0;
                    for (String g : order) {
                        List<ParamSpec> l = groups.get(g);
                        if (!fold("prop:" + s.type.id + ":" + g, g, shown == 0 || shown + l.size() <= 7 || changed(s, l))) { shown = Math.max(shown, 1); continue; }
                        shown += l.size();
                        for (ParamSpec p : l) paramRow(s, p);
                    }
                }
                if (!rare.isEmpty() && fold("prop:more", "More (" + rare.size() + ")", changed(s, rare))) for (ParamSpec p : rare) paramRow(s, p);
                buttons(btn("Reset", Icon.RESET, "Back to the default values of this type", () -> { s.resetParams(); ShapeManager.changed(s, true); }),
                        btn("Copy", Icon.COPY, "Remembers all properties and extras of this shape  [" + PoxShapes.keyName(PoxShapes.COPY_PROPS) + "]",
                                () -> ShapeManager.copyProps(s)),
                        btn("Paste", Icon.DOWNLOAD, "Gives this shape the remembered properties (same type: all of them, other type: the ones it has too)  ["
                                + PoxShapes.keyName(PoxShapes.PASTE_PROPS) + "]", () -> { ShapeManager.pasteProps(s); rebuild(); })
                                .enabled(() -> ShapeManager.propsClip != null));
            }

        }
        if (!dev.poxshapes.LiveEdit.isLive(s) && card("part", Icon.SELECT, "Build a part", () -> Part.on(s) ? Part.label(s) : "everything")) partCard(s);
        if (card("pos", Icon.PIN, "Position", () -> s.x + " / " + s.y + " / " + s.z + (s.turn > 0 || dev.poxshapes.shape.Blueprint.slanted(s.blueprint) ? "  ·  " + (s.turn * 90 + (dev.poxshapes.shape.Blueprint.slanted(s.blueprint) ? 45 : 0)) + "°" : ""))) {
            buttons(btn("My position", Icon.USER, "Set the origin to the block you stand in", () -> {
                        ClientPlayerEntity p = client.player;
                        if (p == null) return;
                        setOrigin(s, (int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ()));
                    }),
                    btn("Crosshair", Icon.SELECT, "Set the origin to the block you looked at", () -> {
                        HitResult hit = client.crosshairTarget;
                        if (hit instanceof BlockHitResult bhr && client.world != null && !client.world.getBlockState(bhr.getBlockPos()).isAir()) {
                            BlockPos b = bhr.getBlockPos();
                            setOrigin(s, b.getX(), b.getY(), b.getZ());
                        } else Stats.toast("Look at a block first");
                    }));
            add(new Num("X", () -> s.x, v -> setOrigin(s, (int) Math.round(v), s.y, s.z), 1, true).tip("Shift = 10 blocks"), ROW);
            add(new Num("Y", () -> s.y, v -> setOrigin(s, s.x, (int) Math.round(v), s.z), 1, true).tip("Shift = 10 blocks"), ROW);
            add(new Num("Z", () -> s.z, v -> setOrigin(s, s.x, s.y, (int) Math.round(v)), 1, true).tip("Shift = 10 blocks"), ROW);
            buttons(btn("Drop to ground", Icon.DOWN, "Moves the origin down onto the ground (or up out of it)", () -> ShapeManager.dropToGround(s)),
                    btn("Copy coords", Icon.COPY, "Copies the origin as \"x y z\" to the clipboard", () -> ShapeManager.copyCoords(s)));

            header("Fit between two blocks");
            note("Look at a block and click A, then B.");
            Btn ma = new Btn(() -> ShapeManager.markLabel(true), () -> ShapeManager.mark(true));
            ma.tip("Look at a block and click: first edge (e.g. one side of a wall)  [" + PoxShapes.keyName(PoxShapes.MARK_A) + "]");
            Btn mb = new Btn(() -> ShapeManager.markLabel(false), () -> ShapeManager.mark(false));
            mb.tip("Look at a block and click: opposite edge  [" + PoxShapes.keyName(PoxShapes.MARK_B) + "]");
            buttons(ma, mb, btn("Fit", Icon.MOVE, "Centres the shape between A and B and sizes it to touch both. Line: from A to B", () -> {
                if (ShapeManager.markA == null || ShapeManager.markB == null) { Stats.toast("Mark two blocks first (look at them)"); return; }
                ShapeManager.fitBetween(s, ShapeManager.markA, ShapeManager.markB);
                rebuild();
            }).accent().enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null));
            add(new Info("Distance A → B", () -> ShapeManager.measure() == null ? "mark two blocks" : ShapeManager.measure(),
                    () -> ShapeManager.measure() == null ? TEXT_MUTED : ACCENT_LIGHT), 9);
            buttons(btn("Clear marks", Icon.CLOSE, "Removes both marks", ShapeManager::clearMarks)
                    .enabled(() -> ShapeManager.markA != null || ShapeManager.markB != null));

            header("Repeat");
            add(new Num("Copies", () -> s.rep, v -> { s.rep = (int) Math.max(1, Math.min(64, Math.round(v))); ShapeManager.changed(s, true); }, 1, true)
                    .tip("Repeat the shape, e.g. a row of pillars, lanterns or houses (1 = off)"), ROW);
            if (s.rep > 1) {
                add(new Num("Step X", () -> s.repX, v -> { s.repX = (int) Math.round(v); ShapeManager.changed(s, true); }, 1, true).tip("Blocks between the copies (east)"), ROW);
                add(new Num("Step Y", () -> s.repY, v -> { s.repY = (int) Math.round(v); ShapeManager.changed(s, true); }, 1, true).tip("Blocks between the copies (up)"), ROW);
                add(new Num("Step Z", () -> s.repZ, v -> { s.repZ = (int) Math.round(v); ShapeManager.changed(s, true); }, 1, true).tip("Blocks between the copies (south)"), ROW);
            }

            header("Snap & align");
            add(new Num("Grid", () -> Settings.snapGrid, v -> { Settings.snapGrid = (int) Math.max(1, Math.min(256, Math.round(v))); ShapeManager.markDirty(); }, 1, true)
                    .tip("Grid size for snapping (16 = chunk borders)"), ROW);
            buttons(btn("Snap to grid", Icon.GRID, "Moves the origin to the nearest grid point (Y stays)", () -> {
                        int g = Math.max(1, Settings.snapGrid);
                        setOrigin(s, Math.round(s.x / (float) g) * g, s.y, Math.round(s.z / (float) g) * g);
                    }),
                    btn("Snap all moves", Icon.PIN, "Moving with the buttons / arrows jumps by the grid size", () -> { Settings.snapMoves = !Settings.snapMoves; ShapeManager.markDirty(); })
                            .active(() -> Settings.snapMoves));
            List<Shape> others = new ArrayList<>();
            for (Shape o : ShapeManager.shapes) if (o != s && ShapeManager.inThisDim(o)) others.add(o);
            if (!others.isEmpty()) {
                if (alignIndex >= others.size()) alignIndex = 0;
                add(new Dropdown("Align with", () -> others.stream().map(o -> o.name).toArray(String[]::new), () -> alignIndex, i -> alignIndex = i)
                        .tip("Another shape to line this one up with"), ROW);
                buttons(btn("Same X", null, "Same east-west position as the other shape's origin", () -> setOrigin(s, others.get(alignIndex).x, s.y, s.z)),
                        btn("Same Y", null, "Same height", () -> setOrigin(s, s.x, others.get(alignIndex).y, s.z)),
                        btn("Same Z", null, "Same north-south position", () -> setOrigin(s, s.x, s.y, others.get(alignIndex).z)));
                buttons(btn("Next to it (east)", Icon.ARROW_RIGHT, "Puts this shape right next to the other one, touching its east side", () -> {
                    Shape o = others.get(alignIndex);
                    if (o.rt.total == 0 || s.rt.total == 0) return;
                    int dx = (o.rt.maxX + 1) - s.rt.minX;
                    setOrigin(s, s.x + dx, o.y, o.z);
                }), btn("On top", Icon.UP, "Puts this shape on top of the other one", () -> {
                    Shape o = others.get(alignIndex);
                    if (o.rt.total == 0 || s.rt.total == 0) return;
                    setOrigin(s, o.x, s.y + (o.rt.maxY + 1) - s.rt.minY, o.z);
                }));
            }

            header("Turn & mirror");
            buttons(btn("Turn 90°", Icon.RESET, "Turns the shape clockwise around its origin", () -> { s.turn = (s.turn + 1) & 3; ShapeManager.changed(s, true); }),
                    ((Btn) new Btn("Mirror X", () -> { s.mirrorX = !s.mirrorX; ShapeManager.changed(s, true); })
                            .icon(Icon.MIRROR_X).active(() -> s.mirrorX).tip("Flips east and west")),
                    ((Btn) new Btn("Mirror Z", () -> { s.mirrorZ = !s.mirrorZ; ShapeManager.changed(s, true); })
                            .icon(Icon.MIRROR_Y).active(() -> s.mirrorZ).tip("Flips north and south")));
            if (s.type.id.equals("blueprint") && s.route.isEmpty() && !dev.poxshapes.LiveEdit.isLive(s))
                add(((Btn) new Btn("45° further", () -> { ShapeManager.slant(s); rebuild(); }).icon(Icon.RESET).active(() -> dev.poxshapes.shape.Blueprint.slanted(s.blueprint)))
                        .tipped("Stands diagonally: walls, roofs and stairs are worked out again on the slanted grid. Click again: straight"), 18);
            add(new Info("Now", () -> (s.turn * 90 + (dev.poxshapes.shape.Blueprint.slanted(s.blueprint) ? 45 : 0)) + "°" + (s.mirrorX ? ", mirrored X" : "") + (s.mirrorZ ? ", mirrored Z" : ""), () -> TEXT_DIM), 9);

        }
        if (card("look", Icon.EYE, "Look & details", () -> (s.visible ? "visible" : "hidden") + (s.group.isEmpty() ? "" : "  ·  " + s.group))) {
            header("Colour");
            add(new Swatches(Theme.CATEGORY, () -> s.color, c -> { s.color = c; ShapeManager.changed(s, false); }), 14);
            add(new Slider("Red", () -> (s.color >> 16) & 255, v -> setRgb(s, 16, v), 0, 255, 1, d -> "" + d.intValue()), ROW - 2);
            add(new Slider("Green", () -> (s.color >> 8) & 255, v -> setRgb(s, 8, v), 0, 255, 1, d -> "" + d.intValue()), ROW - 2);
            add(new Slider("Blue", () -> s.color & 255, v -> setRgb(s, 0, v), 0, 255, 1, d -> "" + d.intValue()), ROW - 2);
            add(new Slider("Opacity", () -> s.alpha, v -> { s.alpha = (float) v; ShapeManager.changed(s, false); }, 0.05, 1, 0.05,
                    PoxScreen::pct).tip("How strong the cubes of this shape are drawn"), ROW - 2);
            buttons(btn("Colour & cube settings...", Icon.SLIDERS, "Cube size, height gradient, see through blocks... (Settings)", () -> openSettings("Cubes")));
            header("Details");
            add(new TextInput(() -> s.group, v -> { s.group = v; ShapeManager.markDirty(); }, 24).labeled("Group", "none")
                    .tip("Put shapes in a group to show, hide or move them together"), ROW);
            add(new TextInput(() -> s.note, v -> { s.note = v; ShapeManager.markDirty(); }, 60).labeled("Note", "e.g. deepslate tiles")
                    .tip("A short note, shown in the HUD under the shape name"), ROW);
            add(new Toggle("Visible", () -> s.visible, v -> { s.visible = v; ShapeManager.markDirty(); }).tip("Show or hide this shape"), ROW);
            add(new Toggle("Locked", () -> s.locked, v -> { s.locked = v; ShapeManager.markDirty(); rebuild(); })
                    .tip("Protects the shape: no editing, moving or deleting until unlocked"), ROW);

            if (s.rt.palette != null) buttons(btn("Materials & swaps...", Icon.LIST, "Material list; right click a block there to swap it for another one in this shape",
                    () -> client.setScreen(new MaterialScreen(this, s))));
        }
        if (card("blocks", Icon.PICKER, "Blocks", () -> blocksSummary(s))) {
            blocksCard(s);
        }
        if (card("extras", Icon.BOLT, "Extras", () -> extrasSummary(s))) {
            extras(s);
        }
        if (card("progress", Icon.LAYERS, "Progress", () -> Ui.num(s.rt.placed()) + " of " + Ui.num(s.rt.total) + " placed")) {
            int[] det = dev.poxshapes.Details.count(s);
            if (det[1] > 0) add(new Info("Signs, frames, stands", () -> { int[] q = dev.poxshapes.Details.count(s); return q[0] + " of " + q[1] + " there"; }, () -> TEXT_DIM), 9);
            add(new Info("Size", () -> s.rt.generating ? "..." : s.rt.sizeX + " × " + s.rt.sizeY + " × " + s.rt.sizeZ
                    + "   " + Ui.num(s.rt.total) + " blocks", () -> s.rt.error != null ? CONFLICT : TEXT), 9);
            add(new Info("Placed", () -> Ui.num(s.rt.placed()) + " of " + Ui.num(s.rt.total)
                    + (s.rt.total > 0 ? "  (" + (int) (100.0 * s.rt.placed() / s.rt.total) + "%)" : ""),
                    () -> s.rt.total > 0 && s.rt.placed() >= s.rt.total ? GOOD : TEXT), 9);
            add(new Info("Wrong blocks", () -> s == Stats.shape && Stats.wrong >= 0 ? (Stats.wrong == 0 ? "none" : Ui.num(Stats.wrong))
                    : !Settings.checkWrong ? "check is off (Settings)" : "-",
                    () -> s == Stats.shape && Stats.wrong > 0 ? DANGER : s == Stats.shape && Stats.wrong == 0 ? GOOD : TEXT_MUTED), 9);
            if (!s.removed.isEmpty()) {
                add(new Info("Removed blocks", () -> Ui.num(s.removed.size()) + " (kept empty)", () -> CONFLICT), 9);
                buttons(btn("Restore removed blocks", Icon.RESET, "Puts back all guide blocks you removed in the live editor",
                        () -> { s.removed.clear(); ShapeManager.changed(s, true); rebuild(); }));
            }

            buttons(btn("Check list...", Icon.SHIELD, "Missing, wrong, turned and extra blocks of this shape, nearest first", () -> client.setScreen(new CheckScreen(this, s))),
                    btn("Time-lapse...", Icon.PLAY, "Shows how it grows, with a camera ride - only on your screen, also in Survival", () -> TimelapseScreen.open(this, s)));

            header("Progress");
            add(new Info("Building time", () -> duration(s.buildMs), () -> TEXT), 9);
            add(new Info("Placed by you", () -> Ui.num(s.placedMine), () -> TEXT), 9);
            add(new Info("Speed", () -> {
                double h = s.buildMs / 3_600_000.0;
                return h < 0.02 ? "-" : Ui.num(Math.round(s.placedMine / h)) + " blocks / hour";
            }, () -> TEXT_DIM), 9);
            add(new Info("Time left", () -> {
                double h = s.buildMs / 3_600_000.0;
                int left = s.rt.total - s.rt.placed();
                if (left <= 0) return "done";
                if (h < 0.02 || s.placedMine <= 0) return "-";
                return "~" + duration((long) (left / (s.placedMine / h) * 3_600_000));
            }, () -> TEXT_DIM), 9);
            add(new DayBars(s).tip("Blocks you placed per day (last 14 days)"), 34);

        }
        if (WorldWriter.creative()) {
            if (card("real", Icon.BOLT, "Real blocks", () -> WorldWriter.busy() ? WorldWriter.running() + "  " + WorldWriter.progress() + " %" : WorldWriter.why() != null ? WorldWriter.why() : "Creative: build it right away")) realCard(s);
        }
        endCard();
        Btn now = btn("Build it now", Icon.BOLT, "Creative: sets all its blocks for real" + (PoxShapes.PLACE_REAL.isUnbound() ? "" : "  [" + PoxShapes.keyName(PoxShapes.PLACE_REAL) + "]"),
                () -> { Placing.shape(s, Builds.hand()); rebuild(); });
        now.enabled(WorldWriter::allowed);
        Btn move = btn("Move here", Icon.SELECT, "Puts the shape on the block you looked at (or where you stand)", () -> {
                    int[] b = ShapeManager.crosshairBlock();
                    ClientPlayerEntity p = client.player;
                    if (b != null) setOrigin(s, b[0], b[1] + 1, b[2]);
                    else if (p != null) setOrigin(s, (int) Math.floor(p.getX()), (int) Math.floor(p.getY()), (int) Math.floor(p.getZ()));
                    rebuild();
                });
        boolean cr = WorldWriter.creative();       // one button more: the others only have their icon then
        Btn turn = btn(cr ? "" : "Turn", Icon.RESET, "Turns the shape 90° clockwise around its origin", () -> { s.turn = (s.turn + 1) & 3; ShapeManager.changed(s, true); }),
                copy = btn(cr ? "" : "Copy", Icon.COPY, "Makes a copy of this shape", () -> { ShapeManager.duplicate(s); rebuild(); }),
                del = btn(cr ? "" : "Delete", Icon.TRASH, "Deletes this shape (Ctrl+Z brings it back)", () -> { ShapeManager.delete(s); rebuild(); })
                        .confirm("Delete shape?", "The selected shape will be removed from this world.", "Delete");
        if (cr) pin(new int[]{10, 9, 3, 3, 3}, now.accent(), move, turn, copy, del);
        else pin(new int[]{3, 2, 2, 2}, move.accent(), turn, copy, del);
    }

    /** One property of a shape. */
    private void paramRow(Shape s, ParamSpec p) {
        W w;
        switch (p.kind) {
            case BOOL -> w = new Toggle(p.label, () -> s.get(p.key) >= 0.5, v -> { s.set(p.key, v ? 1 : 0); ShapeManager.changed(s, true); });
            case ENUM -> w = new Dropdown(p.label, () -> p.options, () -> (int) s.get(p.key), i -> { s.set(p.key, i); ShapeManager.changed(s, true); });
            default -> w = new Num(p.label, () -> s.get(p.key), v -> {
                double old = s.get(p.key);
                s.set(p.key, v);
                if (s.get(p.key) != old) ShapeManager.changed(s, true);
            }, p.step, p.kind == ParamSpec.Kind.INT);
        }
        w.tip(p.hint);
        add(w, ROW);
    }

    /** One of these properties is not what the type starts with. */
    private static boolean changed(Shape s, List<ParamSpec> l) {
        for (ParamSpec p : l) if (Math.abs(s.get(p.key) - p.def) > 1e-6) return true;
        return false;
    }

    /** Creative: how the shape is set as real blocks. */
    private void realCard(Shape s) {
        if (WorldWriter.why() != null) note(WorldWriter.why() + ".");
        if (Builds.needsBlock(s)) add(new Info("Made of", () -> {
            var b = Builds.hand();
            return b == null ? "hold a block in your main hand" : b.getBlock().getName().getString();
        }, () -> Builds.hand() == null ? CONFLICT : TEXT), 9);
        dd("Blocks in the way", PLACE_MODE_TIP, Settings.PLACE_MODES, () -> Settings.placeMode, i -> Settings.placeMode = i);
        placeGrow();
        sw("Take the guide away", "The guide goes once its blocks are set (undo brings it back)", () -> Settings.placeTakeGuide, v -> Settings.placeTakeGuide = v);
        buttons(btn("Undo", Icon.UNDO, "Takes the last real blocks back" + (PoxShapes.UNDO_REAL.isUnbound() ? "" : "  [" + PoxShapes.keyName(PoxShapes.UNDO_REAL) + "]"),
                        () -> { Placing.undo(); rebuild(); }).enabled(() -> WorldWriter.last() != null),
                btn("Stop", Icon.STOP, "Stops what is being set; what stands already stays", WorldWriter::cancel).enabled(WorldWriter::busy),
                btn("More...", Icon.SLIDERS, "All settings for real blocks", () -> openSettings("Real blocks")));
    }

    private void placeGrow() {
        if (WorldWriter.way() == WorldWriter.Way.COMMANDS) sl("Commands per second", PLACE_RATE_TIP, () -> Settings.placeRate, v -> Settings.placeRate = (int) Math.round(v), 5, 200, 5, d -> Integer.toString(d.intValue()));
        else sl("Grows in", "0 = all at once. Else the build grows from the bottom up over so many seconds (nice for videos)", () -> Settings.placeGrow,
                v -> Settings.placeGrow = (float) v, 0, 120, 1, d -> d < 0.5 ? "at once" : Math.round(d) + " s");
    }

    private static final String PLACE_MODE_TIP = "Replace: blocks of the build take the place of others, the rest stays. Clear: the whole space of the build is emptied first. "
            + "Only free: nothing that stands there is touched";
    private static final String PLACE_RATE_TIP = "Servers only: how fast /fill and /setblock are sent. Without operator rights always about one per second, so the server does not take it for spam";

    /** The folder with the saved blueprints, in the computer's own file window. */
    static void openBlueprintFolder() {
        try {
            java.nio.file.Files.createDirectories(dev.poxshapes.shape.Blueprint.dir);
            net.minecraft.util.Util.getOperatingSystem().open(dev.poxshapes.shape.Blueprint.dir.toFile());
        } catch (Exception e) { Stats.toast("Could not open the folder"); }
    }

    /** Creative: the blueprint as real blocks where you look. */
    static void buildNow(String name) { Placing.blueprintHere(name); }

    // ------------------------------------------------------------------ cards (Edit page)
    /** The open card of the Edit page ("" = all closed). */
    private static String openCard = "size";
    private int cardTop = -1, cardIndex;

    /** Adds a card header. @return true when the card is open (its rows should be added; they sit in a frame) */
    private boolean card(String id, Icon icon, String title, Supplier<String> summary) {
        endCard();
        boolean open = id.equals(openCard);
        int top = y;
        add(new CardHeader(icon, title, summary, open, () -> { openCard = open ? "" : id; rebuild(); }), 18);
        y -= 2;
        if (open) {
            cardTop = top;
            cardIndex = widgets.size() - 1;
            cx += 6;
            cw -= 12;
            y += 4;
        }
        return open;
    }

    /** Closes the frame of the open card. */
    private void endCard() {
        if (cardTop < 0) return;
        cx -= 6;
        cw += 12;
        CardFrame fr = new CardFrame();
        fr.at(cx, cy + cardTop, cw, y - cardTop + 2);
        widgets.add(cardIndex, fr);
        y += 8;
        cardTop = -1;
    }

    private static final class CardFrame extends W {
        @Override public void render(DrawContext c, int mx, int my, boolean hover) { Ui.box(c, x, y, w, h, a(0x1A1C21), a(ACCENT)); }
        @Override public boolean over(double mx, double my) { return false; }
    }

    private static final class CardHeader extends W {
        final Icon icon; final String title; final Supplier<String> summary; final boolean open; final Runnable toggle;
        CardHeader(Icon icon, String title, Supplier<String> summary, boolean open, Runnable toggle) {
            this.icon = icon; this.title = title; this.summary = summary; this.open = open; this.toggle = toggle;
            tip = open ? "Click to close" : "Click to open";
        }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.box(c, x, y, w, h, a(hover ? ROW_HOVER : PANEL_LIGHT), a(open ? ACCENT : hover ? ACCENT : PANEL_BORDER));
            Ui.icon(c, icon, x + 6, y + 4, 10, open ? ACCENT_LIGHT : TEXT_DIM, open ? ACCENT_LIGHT : TEXT_DIM);
            Ui.text(c, title, x + 21, y + 5, WHITE);
            Ui.icon(c, open ? Icon.ARROW_DOWN : Icon.ARROW_RIGHT, x + w - 14, y + 5, 8, TEXT_DIM, TEXT_DIM);
            String sum = Ui.fit(summary.get(), w - 44 - Ui.width(title));
            Ui.textRight(c, sum, x + w - 19, y + 5, TEXT_DIM);
        }
        @Override public boolean click(double mx, double my, int b) { Sounds.click(); toggle.run(); return true; }
    }

    /** Type of the shape: its picture, name and what it is. */
    private static final class ShapeHead extends W {
        final Shape s;
        ShapeHead(Shape s) { this.s = s; tip = "The grid button on the right changes the type"; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.box(c, x, y, 26, 26, a(INPUT_BG), a(PANEL_BORDER));
            DynTex tex = dev.poxshapes.Thumbs.get(s.type);
            if (s.blueprint != null && !s.blueprint.isEmpty()) Ui.icon(c, Icon.CUBE, x + 5, y + 5, 16, TEXT, ACCENT);     // no picture of its own
            else if (tex != null && tex.ready()) tex.draw(c, x + 1, y + 1, 24, 24);
            Ui.text(c, Ui.fit(s.type.name, w - 34), x + 32, y + 4, WHITE);
            Ui.text(c, Ui.fit(s.type.description, w - 34), x + 32, y + 15, TEXT_DIM);
        }
    }

    /** "New shape": the gallery with pictures, or the search field (Settings > Basics). */
    private void newShape() {
        client.setScreen(Settings.addMode == 1 ? new QuickAddScreen(this) : ShapePickerScreen.place(this));
    }

    // ------------------------------------------------------------------ folding sections
    /** Open / closed state of folding sections (id -> open), for this game session. */
    private static final java.util.Map<String, Boolean> FOLDS = new java.util.HashMap<>();

    /** Adds a folding section header. @return true when the section is open (its rows should be added) */
    private boolean fold(String id, String title, boolean openByDefault) {
        boolean open = FOLDS.getOrDefault(id, openByDefault);
        if (y > 0) gap(4);
        add(new FoldHeader(title, () -> FOLDS.getOrDefault(id, openByDefault), () -> {
            FOLDS.put(id, !FOLDS.getOrDefault(id, openByDefault));
            Sounds.click();
            rebuild();
        }), 12);
        return open;
    }

    private static final class FoldHeader extends W {
        final String title; final BooleanSupplier open; final Runnable toggle;
        FoldHeader(String title, BooleanSupplier open, Runnable toggle) { this.title = title; this.open = open; this.toggle = toggle; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            boolean o = open.getAsBoolean();
            Ui.icon(c, o ? Icon.ARROW_DOWN : Icon.ARROW_RIGHT, x, y + 1, 9, hover ? WHITE : TEXT_DIM, hover ? WHITE : TEXT_DIM);
            boolean ask = title.startsWith("...");       // a question on the help page, written like one
            String t = ask ? title : title.toUpperCase(Locale.ROOT);
            Ui.text(c, t, x + 12, y + 2, hover ? WHITE : ask ? TEXT : TEXT_MUTED);
            if (!ask) c.fill(x + 12 + Ui.width(t) + 4, y + 6, x + w, y + 7, 0xFF000000 | PANEL_BORDER);
        }
        @Override public boolean click(double mx, double my, int b) { toggle.run(); return true; }
        FoldHeader quiet() { tip = null; return this; }
        { tip = "Click to open or fold away"; }
    }

    static String sizeText(Shape s) {
        if (s.rt.generating && s.rt.total == 0) return "...";
        if (s.rt.error != null) return s.rt.error;
        int n = s.rt.total;
        return s.rt.sizeX + " × " + s.rt.sizeY + " × " + s.rt.sizeZ + "  ·  " + Ui.num(n) + " blocks" + (n < 64 ? "" : "  ·  " + Ui.num((n + 63) / 64) + " stacks");
    }

    /** The shape is wider than the render distance: part of it cannot be seen from one spot. */
    static boolean farAway(Shape s) {
        int rd = MinecraftClient.getInstance().options.getClampedViewDistance() * 16;
        return Math.max(s.rt.sizeX, s.rt.sizeZ) > 2 * rd;
    }

    // ------------------------------------------------------------------ extras of a shape
    private void extras(Shape s) {
        var m = s.mods;
        add(new Info("Active", () -> extrasSummary(s), () -> s.mods.any() ? ACCENT_LIGHT : TEXT_MUTED), 9);

        if (fold("ex:cut", "Cut-out", m.cut)) {
            add(new Toggle("Cut-out", () -> s.mods.cut, v -> {
                s.mods.cut = v;
                if (v && s.color != DANGER) { s.mods.cutColor = s.color; s.color = DANGER; }
                else if (!v && s.color == DANGER) s.color = s.mods.cutColor;
                ShapeManager.changed(s, true);
                rebuild();
            }).tip("This shape is not built: it takes its blocks out of every shape it overlaps - doors, windows, arches, tunnels. "
                    + "Blocks inside it are shown as blocks to clear"), ROW);
            if (s.mods.cut) note("Move or resize it like any shape - the others follow.");
        }
        if (s.mods.cut) return;

        if (fold("ex:found", "Foundation", m.found > 0)) {
            add(new Dropdown("Foundation", () -> new String[]{"Off", "Filled to the ground", "Pillars to the ground"}, () -> s.mods.found,
                    i -> { s.mods.found = i; ShapeManager.changed(s, true); rebuild(); })
                    .tip("Plans blocks under the shape down to the ground: houses on a slope, bridges, platforms. Any block counts"), ROW);
            if (s.mods.found == 2) add(new Num("Pillar spacing", () -> s.mods.foundStep,
                    v -> { s.mods.foundStep = (int) Math.max(1, Math.min(32, Math.round(v))); ShapeManager.changed(s, true); }, 1, true)
                    .tip("Blocks between two pillars (the corners always get one)"), ROW);
            if (s.mods.found > 0) buttons(btn("Measure the ground again", Icon.RESET, "After digging or filling: plans the foundation for the ground as it is now",
                    () -> { s.rt.voxKey = null; ShapeManager.rebuild(s); }));
        }

        if (fold("ex:weather", "Weathering & ruins", m.weather > 0)) {
            add(new Slider("Weathering", () -> s.mods.weather, v -> { s.mods.weather = (int) Math.round(v); ShapeManager.changed(s, true); },
                    0, 100, 5, d -> d.intValue() == 0 ? "Off" : d.intValue() + "%")
                    .tip("Missing blocks (more near the top) and worn blocks: an old wall, a ruin. The bottom row stays"), ROW - 2);
            if (s.mods.weather > 0) {
                add(new Toggle("Worn blocks", () -> s.mods.weatherWorn, v -> { s.mods.weatherWorn = v; ShapeManager.changed(s, true); })
                        .tip("Cracked / mossy variants (stone bricks, cobblestone, deepslate ...). The check counts the plain block too"), ROW);
                buttons(btn("New pattern", Icon.NOISE, "Another random pattern of missing blocks", () -> {
                    s.mods.weatherSeed = (int) (System.nanoTime() & 0xFFFF) + 1;
                    ShapeManager.changed(s, true);
                }));
            }
        }

        if (fold("ex:facade", "Facade details", m.facade())) {
            note("For walls, towers and houses: windows, pillars, bands, battlements.");
            add(new Num("Windows every", () -> s.mods.winStep,
                    v -> { s.mods.winStep = (int) Math.max(0, Math.min(32, Math.round(v))); ShapeManager.changed(s, true); rebuild(); }, 1, true)
                    .tip("A window every N blocks along the walls (0 = no windows)"), ROW);
            if (s.mods.winStep > 0) {
                add(new Num("Window width", () -> s.mods.winW, v -> { s.mods.winW = (int) Math.max(1, Math.min(8, Math.round(v))); ShapeManager.changed(s, true); }, 1, true), ROW);
                add(new Num("Window height", () -> s.mods.winH, v -> { s.mods.winH = (int) Math.max(1, Math.min(8, Math.round(v))); ShapeManager.changed(s, true); }, 1, true), ROW);
            }
            add(new Num("Storey height", () -> s.mods.floorH, v -> { s.mods.floorH = (int) Math.max(2, Math.min(16, Math.round(v))); ShapeManager.changed(s, true); }, 1, true)
                    .tip("Windows and bands repeat every N blocks up"), ROW);
            add(new Dropdown("Pillars", () -> new String[]{"Off", "Corners", "Corners + between windows"}, () -> s.mods.pillars,
                    i -> { s.mods.pillars = i; ShapeManager.changed(s, true); rebuild(); }).tip("Pillars at the corners of straight walls"), ROW);
            add(new Toggle("Floor bands", () -> s.mods.bands, v -> { s.mods.bands = v; ShapeManager.changed(s, true); rebuild(); })
                    .tip("A ring of another block at every storey"), ROW);
            add(new Toggle("Battlements", () -> s.mods.battlements, v -> { s.mods.battlements = v; ShapeManager.changed(s, true); })
                    .tip("Every other block on top of the walls"), ROW);
            if (s.mods.winStep > 0) blockRow("Window block", () -> s.mods.glass, v -> s.mods.glass = v, s);
            if (s.mods.pillars > 0) blockRow("Pillar block", () -> s.mods.pillar, v -> s.mods.pillar = v, s);
            if (s.mods.bands) blockRow("Band block", () -> s.mods.band, v -> s.mods.band = v, s);
        }

    }

    private void blockRow(String label, Supplier<String> get, Consumer<String> set, Shape s) {
        add(new Btn(() -> label + ":  " + shortId(get.get()).replace('_', ' '), () -> client.setScreen(new BlockPickerScreen(this, st -> {
            set.accept(net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString());
            ShapeManager.changed(s, true);
        }))).icon(Icon.PICKER).tip("Click to choose the block"), ROW);
    }

    /** Block types of a shape that can get a palette ("*" = all blocks of a one-colour shape). */
    static List<String> paletteSlots(Shape s) {
        List<String> l = new ArrayList<>();
        String[] src = null;
        if (s.type.palette != null) src = s.type.palette.apply(s.snapshot());
        else if (s.type.id.equals("blueprint")) { var b = dev.poxshapes.shape.Blueprint.get(s.blueprint); if (b != null) src = b.palette; }
        if (src == null) { l.add("*"); return l; }
        for (String st : src) {
            int br = st.indexOf('[');
            String id = br < 0 ? st : st.substring(0, br);
            if (id.equals("minecraft:air") || l.contains(id)) continue;
            l.add(id);
            if (l.size() >= 24) break;
        }
        return l;
    }

    // ------------------------------------------------------------------ Blocks card: the blocks a shape is built of
    /** "colours only", "Stone Bricks", "3 blocks", "Castle palette", "2 swapped" ... */
    public static String blocksSummary(Shape s) {
        List<String> slots = paletteSlots(s);
        if (s.mods.mixes.isEmpty()) return slots.size() == 1 && slots.get(0).equals("*") ? "colour only" : "the shape's own";
        if (slots.size() == 1) {
            String v = s.mods.mixes.get(slots.get(0));
            if (v == null) return "the shape's own";
            if (!Palettes.isInline(v)) return v;
            Palettes.Pal p = Palettes.parseInline(v);
            return p.blocks.size() == 1 ? shortId(p.blocks.get(0)).replace('_', ' ') : p.blocks.size() + " blocks";
        }
        return s.mods.mixes.size() + " of " + slots.size() + " changed";
    }

    /** Pick the blocks of a shape right here: one block, a mix of blocks with shares and a pattern, or a saved palette. */
    /** Only a part of the shape for now: the rest is hidden and does not count. */
    private void partCard(Shape s) {
        note("Shows only the part you build now. The rest is hidden and does not count: not in the material list, the layers or the progress. The blueprint stays whole.");
        int[] f = Part.full(s);
        if (f == null) { add(new Info("Size", () -> "...", () -> TEXT_DIM), 9); return; }
        add(new Dropdown("Show", () -> Part.NAMES, () -> Part.choice(s), i -> { Part.choose(s, i); rebuild(); }).tip("A half, or your own range below"), ROW);
        range(s, 1, "From layer", "To layer", "The lowest layer you build now. 1 = the bottom", "The highest layer you build now");
        buttons(btn("Next part", Icon.ARROW_RIGHT, "The piece after this one, just as big: from the lower to the upper half, from layers 1-20 to 21-40 ...", () -> { Part.next(s); rebuild(); }).enabled(() -> Part.canStep(s)),
                btn("Up to my height", Icon.PIN, "Shows it up to the layer you stand in", () -> {
                    if (client.player == null) return;
                    Part.toHere(s, client.player.getBlockPos().getY());
                    rebuild();
                }));
        if (fold("part:sides", "Sides", false)) {
            range(s, 0, "West: from", "East: to", "Counted from the west side", "Counted from the west side");
            range(s, 2, "North: from", "South: to", "Counted from the north side", "Counted from the north side");
        }
        add(new Info("Blocks", () -> s.rt.generating ? "..." : Ui.num(s.rt.total) + (Part.on(s) ? " of " + Ui.num(s.rt.fullCount) : ""), () -> TEXT), 9);
        if (Part.on(s)) buttons(btn("Show everything", Icon.EYE, "Back to the whole shape", () -> { Part.set(s, null); rebuild(); }));
    }

    /** Two sliders for one direction of the chosen part (1 = the first layer). */
    private void range(Shape s, int a, String from, String to, String tipFrom, String tipTo) {
        int[] f = Part.full(s);
        int n = f[a + 3] - f[a] + 1;
        if (n < 2) return;
        for (int end = 0; end < 2; end++) {
            int k = end == 0 ? a : a + 3, o = end == 0 ? a + 3 : a;
            boolean low = end == 0;
            add(new Slider(low ? from : to, () -> {
                int[] b = Part.box(s), g = Part.full(s);
                return b == null || g == null ? low ? 1 : n : b[k] - g[a] + 1;
            }, v -> {
                int[] b = Part.box(s), g = Part.full(s);
                if (g == null) return;
                if (b == null) b = g.clone();
                int want = g[a] + (int) Math.round(v) - 1;
                if (b[k] == want) return;
                b[k] = want;
                if (low ? b[o] < want : b[o] > want) b[o] = want;
                Part.set(s, b);
            }, 1, n, 1, d -> Math.round(d) + " / " + n).tip(low ? tipFrom : tipTo), ROW - 2);
        }
    }

    private void blocksCard(Shape s) {
        List<String> slots = paletteSlots(s);
        boolean one = slots.size() == 1 && slots.get(0).equals("*");
        note(one ? "Pick the block (or blocks) this shape is built of. Without, it is shown in its colour."
                : "Every block of the shape can be built of other blocks: pick one, a mix or a palette.");
        String[] names = Palettes.names();
        String[] opts = new String[names.length + 2];
        opts[0] = "None";
        opts[1] = "Picked here";
        System.arraycopy(names, 0, opts, 2, names.length);
        for (String slot : slots) {
            String label = slot.equals("*") ? "All blocks" : shortId(slot).replace('_', ' ');
            if (!one) header(Ui.fit(label, cw - 10));
            String cur = s.mods.mixes.get(slot);
            Palettes.Pal own = Palettes.isInline(cur) ? Palettes.parseInline(cur) : null;
            add(new Dropdown("Built of", () -> opts, () -> {
                String c = s.mods.mixes.get(slot);
                if (c == null) return 0;
                if (Palettes.isInline(c)) return 1;
                for (int i = 0; i < names.length; i++) if (names[i].equalsIgnoreCase(c)) return i + 2;
                return 0;
            }, i -> {
                if (i <= 0) s.mods.mixes.remove(slot);
                else if (i == 1) { if (!Palettes.isInline(s.mods.mixes.get(slot))) { pickBlock(s, slot, false); return; } }
                else s.mods.mixes.put(slot, names[i - 2]);
                ShapeManager.changed(s, true);
                rebuild();
            }).tip("None: " + (one ? "colour only" : "the shape's own block") + ".  Picked here: blocks you choose below.  Or one of your palettes (Create tab)"), ROW);
            if (own != null) {
                for (int i = 0; i < own.blocks.size(); i++) {
                    final int k = i;
                    String bn = shortId(own.blocks.get(i)).replace('_', ' ');
                    add(new Num(Ui.fit(bn, 110), () -> Palettes.parseInline(s.mods.mixes.getOrDefault(slot, "=0;")).weights.get(Math.min(k, Palettes.parseInline(s.mods.mixes.getOrDefault(slot, "=0;")).weights.size() - 1)),
                            v -> {
                                Palettes.Pal p = Palettes.parseInline(s.mods.mixes.get(slot));
                                if (k >= p.weights.size()) return;
                                p.weights.set(k, (int) Math.max(0, Math.min(100, Math.round(v))));
                                String in = Palettes.inline(p);
                                if (in == null) s.mods.mixes.remove(slot); else s.mods.mixes.put(slot, in);
                                ShapeManager.changed(s, true);
                                if (p.weights.get(k) == 0) rebuild();
                            }, 1, true).tip(own.blocks.size() == 1 ? "0 takes the block out" : "Share of this block in the mix (0 takes it out)"), ROW);
                }
                if (own.blocks.size() > 1)
                    add(new Dropdown("Pattern", () -> Palettes.PATTERNS, () -> Palettes.parseInline(s.mods.mixes.getOrDefault(slot, "=0;")).pattern, i -> {
                        Palettes.Pal p = Palettes.parseInline(s.mods.mixes.get(slot));
                        p.pattern = i;
                        s.mods.mixes.put(slot, Palettes.inline(p));
                        ShapeManager.changed(s, true);
                    }).tip("How the blocks are spread: at random, in patches or as a gradient"), ROW);
            }
            buttons(btn(own == null ? "Pick block..." : "Change to one block...", Icon.PICKER, "Choose the block from all blocks", () -> pickBlock(s, slot, false)),
                    btn("Add block...", Icon.PLUS, "Add another block to the mix", () -> pickBlock(s, slot, true)));
            if (own != null && own.blocks.size() > 1)
                buttons(btn("Save as palette", Icon.SAVE, "Keep this mix as one of your palettes, to give it to other shapes too", () -> {
                    Palettes.Pal p = Palettes.parseInline(s.mods.mixes.get(slot)).copy(Palettes.freeName("Shape blocks"));
                    p.builtIn = false;
                    Palettes.add(p);
                    s.mods.mixes.put(slot, p.name);
                    ShapeManager.changed(s, true);
                    dev.poxshapes.Stats.toast("Saved as \"" + p.name + "\"");
                    rebuild();
                }));
        }
    }

    /** Opens the block picker for a slot: the block replaces the choice, or joins the mix. */
    private void pickBlock(Shape s, String slot, boolean add) {
        client.setScreen(new BlockPickerScreen(this, st -> {
            String id = net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString();
            String cur = s.mods.mixes.get(slot);
            Palettes.Pal p = add && Palettes.isInline(cur) ? Palettes.parseInline(cur) : add && cur != null && Palettes.get(cur) != null
                    ? Palettes.get(cur).copy("Own blocks") : new Palettes.Pal("Own blocks");
            int at = p.blocks.indexOf(id);
            if (at >= 0) p.weights.set(at, Math.max(1, p.weights.get(at)));
            else { p.blocks.add(id); p.weights.add(p.blocks.size() == 1 ? 1 : p.weights.isEmpty() ? 1 : Math.max(1, p.weights.get(0))); }
            s.mods.mixes.put(slot, Palettes.inline(p));
            ShapeManager.changed(s, true);
        }));
    }

    static String extrasSummary(Shape s) {
        var m = s.mods;
        List<String> l = new ArrayList<>();
        if (m.cut) l.add("cut-out");
        if (m.found > 0) l.add("foundation");
        if (m.weather > 0) l.add("weathering " + m.weather + "%");
        if (m.facade()) l.add("facade");
        return l.isEmpty() ? "none" : String.join(", ", l);
    }

    private int[] crosshairBlock() {
        HitResult hit = client.crosshairTarget;
        if (hit instanceof BlockHitResult bhr && client.world != null && !client.world.getBlockState(bhr.getBlockPos()).isAir()) {
            BlockPos b = bhr.getBlockPos();
            Stats.toast("Marked " + b.getX() + " / " + b.getY() + " / " + b.getZ());
            return new int[]{b.getX(), b.getY(), b.getZ()};
        }
        Stats.toast("Look at a block first");
        return null;
    }

    private void setOrigin(Shape s, int x, int y, int z) {
        if (s.locked) { Stats.toast("Shape is locked"); return; }
        if (s.x == x && s.y == y && s.z == z) return;
        s.x = x; s.y = y; s.z = z;
        s.dim = ShapeManager.currentDim();
        ShapeManager.changed(s, true);
    }

    private void setRgb(Shape s, int shift, double v) {
        int c = (int) Math.max(0, Math.min(255, Math.round(v)));
        s.color = (s.color & ~(255 << shift)) | (c << shift);
        ShapeManager.changed(s, false);
    }

    /**
     * Grouped picker: category headers followed by their shape types, then "Your presets".
     * {@code map[i]} = type index (>= 0), preset index encoded as -(p + 2), or -1 for a header.
     */
    /** Type dropdown with a button for the picture picker next to it. */
    private void typeRow(W dd, Runnable browse) {
        flushHeader();
        dd.at(cx, cy + y, cw - 22, ROW);
        Btn b = (Btn) new Btn("", browse).icon(Icon.GRID).tip("Choose with pictures: all shapes by category, recent ones first");
        b.at(cx + cw - 18, cy + y, 18, ROW);
        widgets.add(dd);
        widgets.add(b);
        y += ROW + 4;
    }

    private void changeType(Shape s, int ti) {
        if (ti < 0 || ti >= ShapeType.ALL.size()) return;
        ShapeType old = s.type;
        s.type = ShapeType.ALL.get(ti);
        ShapePickerScreen.used(s.type);
        if (s.name.startsWith(old.name)) s.name = s.type.name + s.name.substring(old.name.length());
        ShapeManager.changed(s, true);
        rebuild();
    }

    private static final class Picker {
        final String[] names; final int[] map;
        Picker(boolean presets) {
            List<String> n = new ArrayList<>();
            List<Integer> m = new ArrayList<>();
            String cur = null;
            List<ShapeType> rec = ShapePickerScreen.recent();
            if (!rec.isEmpty()) {
                n.add(Dropdown.HEADER + "Recent"); m.add(-1);
                for (ShapeType t : rec) { n.add(t.name); m.add(ShapeType.indexOf(t)); }
            }
            for (int i = 0; i < ShapeType.ALL.size(); i++) {
                ShapeType t = ShapeType.ALL.get(i);
                if (presets && t.id.equals("blueprint")) {
                    // in the "add" list, show the saved blueprints themselves
                    String[] bps = bpNames();
                    if (bps.length == 0) continue;
                    if (!t.category.equals(cur)) { cur = t.category; n.add(Dropdown.HEADER + cur); m.add(-1); }
                    for (int k = 0; k < bps.length; k++) { n.add(bps[k]); m.add(-(1000 + k)); }
                    continue;
                }
                if (!t.category.equals(cur)) { cur = t.category; n.add(Dropdown.HEADER + cur); m.add(-1); }
                n.add(t.name); m.add(i);
            }
            if (presets && !ShapeManager.presets().isEmpty()) {
                n.add(Dropdown.HEADER + "Your presets"); m.add(-1);
                for (int p = 0; p < ShapeManager.presets().size(); p++) { n.add(ShapeManager.presets().get(p).name); m.add(-(p + 2)); }
            }
            names = n.toArray(new String[0]);
            map = m.stream().mapToInt(Integer::intValue).toArray();
        }
        int indexOfType(int typeIndex) { for (int i = 0; i < map.length; i++) if (map[i] == typeIndex) return i; return -1; }
        int indexOfPreset(int p) { for (int i = 0; i < map.length; i++) if (map[i] == -(p + 2)) return i; return -1; }
        int indexOfBlueprint(int k) { for (int i = 0; i < map.length; i++) if (map[i] == -(1000 + k)) return i; return -1; }
    }

    private static int presetIndex() { return addTypeIndex - ShapeType.ALL.size(); }

    /** Chosen saved blueprint in the add list, or -1. */
    private static int addBlueprint = -1;

    private static int addPickerIndex(Picker pk) {
        if (addBlueprint >= 0) return pk.indexOfBlueprint(addBlueprint);
        return presetIndex() >= 0 ? pk.indexOfPreset(presetIndex()) : pk.indexOfType(addTypeIndex);
    }

    private void addRow() {
        if (addTypeIndex >= ShapeType.ALL.size() + ShapeManager.presets().size()) addTypeIndex = 0;
        if (addBlueprint >= bpNames().length) addBlueprint = -1;
        // the plain "Blueprint" type is not in the add list (the saved blueprints are): pick a real entry
        if (addBlueprint < 0 && presetIndex() < 0 && ShapeType.ALL.get(addTypeIndex).id.equals("blueprint")) {
            if (bpNames().length > 0) addBlueprint = 0;
            else for (int i = 0; i < ShapeType.ALL.size(); i++) if (!ShapeType.ALL.get(i).id.equals("blueprint")) { addTypeIndex = i; break; }
        }
        typeRow(new Dropdown("Type", () -> new Picker(true).names, () -> addPickerIndex(new Picker(true)), i -> {
            int v = new Picker(true).map[i];
            addBlueprint = -1;
            if (v <= -1000) addBlueprint = -v - 1000;
            else if (v >= 0) { addTypeIndex = v; ShapePickerScreen.used(ShapeType.ALL.get(v)); }
            else if (v <= -2) addTypeIndex = ShapeType.ALL.size() + (-v - 2);
        }).tip("Shape type (sorted by category), one of your blueprints or a saved preset"),
                () -> client.setScreen(new ShapePickerScreen(this, ti -> { addBlueprint = -1; addTypeIndex = ti; rebuild(); })));
        add(new Label(() -> addBlueprint >= 0 ? "Your blueprint" : presetIndex() >= 0 && presetIndex() < ShapeManager.presets().size()
                ? "Your preset: " + ShapeManager.presets().get(presetIndex()).type.name
                : ShapeType.ALL.get(Math.min(addTypeIndex, ShapeType.ALL.size() - 1)).description, () -> TEXT_MUTED), 9);
        buttons(btn("Add at my position", Icon.PLUS, "Adds the shape where you stand and opens it in the Edit tab", () -> {
            String[] bps = bpNames();
            if (addBlueprint >= 0 && addBlueprint < bps.length) ShapeManager.placeBlueprintAhead(bps[addBlueprint]);
            else if (presetIndex() >= 0) ShapeManager.addPreset(presetIndex());
            else ShapeManager.add(ShapeType.ALL.get(addTypeIndex));
            tab = T_EDIT;
            rebuild();
        }).accent());
    }

    // ------------------------------------------------------------------ tab: blueprints
    private void tabBlueprints(Shape s) {
        header("Saved blueprints (" + bpNames().length + ")");
        Btn copy = btn("Copy a build...", Icon.SELECT, "Click two opposite corners of something that stands in the world: it becomes a blueprint you can place again", CopyBuild::start);
        copy.enabled(() -> client != null && client.world != null);
        buttons(bpNames().length == 0 ? copy.accent() : copy,
                btn("Library...", Icon.LIST, "All blueprints with pictures, search, folders, tags, favourites, export and older versions",
                        () -> client.setScreen(new LibraryScreen(this))),
                btn("Folder", Icon.FOLDER, "Opens the folder with your blueprint files (config/poxshapes/blueprints): copy files in, they show up here", PoxScreen::openBlueprintFolder));
        if (bpNames().length == 0) {
            note("None yet. Copy something you built, or import a schematic below.");
        } else {
            add(new Dropdown("Blueprint", PoxScreen::bpNames, () -> Math.min(blueprintIndex, bpNames().length - 1), i -> blueprintIndex = i)
                    .tip("Your saved blueprints (files in config/poxshapes/blueprints)"), ROW);
            buttons(btn("Place it", Icon.DOWNLOAD, "Shows the blueprint as cubes where you look, in front of you", () -> {
                        String[] n = bpNames();
                        if (n.length == 0) return;
                        Shape p = ShapeManager.placeBlueprintAhead(n[Math.min(blueprintIndex, n.length - 1)]);
                        if (p == null) return;
                        close();
                        ShapeManager.sayPlaced(p);
                    }).accent(),
                    btn("Edit in 3D", Icon.CUBE, "Opens the editor: add, delete, move and repaint blocks", this::openEditor),
                    btn("Time-lapse", Icon.PLAY, "Shows how it grows, with a camera ride - only on your screen, also in Survival", () -> {
                        String[] n = bpNames();
                        if (n.length > 0) TimelapseScreen.open(this, n[Math.min(blueprintIndex, n.length - 1)]);
                    }));
            add(new BlueprintView.Preview(() -> { String[] n = bpNames(); return n.length == 0 ? null : n[Math.min(blueprintIndex, n.length - 1)]; },
                    this::openEditor).tip("Drag to turn, click then scroll to zoom, double click to edit"), Math.max(90, Math.min(150, ch - 70)));
            if (WorldWriter.creative()) buttons(btn("Build it now", Icon.BOLT, "Creative: sets the blueprint with real blocks, on the block you looked at (else where you stand)", () -> {
                        String[] n = bpNames();
                        if (n.length > 0) buildNow(n[Math.min(blueprintIndex, n.length - 1)]);
                    }).enabled(WorldWriter::allowed),
                    btn("Undo", Icon.UNDO, "Takes the last real blocks back", Placing::undo).enabled(() -> WorldWriter.last() != null));
            add(new Info("Size", () -> { var b = selectedBp(); return b == null ? "-" : b.sizeX + " × " + b.sizeY + " × " + b.sizeZ; }, () -> TEXT), 9);
            add(new Info("Blocks", () -> { var b = selectedBp(); return b == null ? "-" : Ui.num(b.size()) + "  (" + Hud.stacks(b.size()) + ")"; }, () -> TEXT), 9);
            add(new Info("Block types", () -> { var b = selectedBp(); return b == null ? "-" : Integer.toString(b.palette.length); }, () -> TEXT), 9);
            add(new Info("Placed in this world", () -> {
                String[] n = bpNames();
                if (n.length == 0) return "-";
                String nm = n[Math.min(blueprintIndex, n.length - 1)];
                int c = 0;
                for (Shape sh : ShapeManager.shapes) if (sh.type.id.equals("blueprint") && dev.poxshapes.shape.Blueprint.base(sh.blueprint).equalsIgnoreCase(nm)) c++;
                return c + "×";
            }, () -> TEXT_DIM), 9);
            buttons(btn("Delete blueprint", Icon.TRASH, "Deletes the blueprint file", () -> {
                String[] n = bpNames();
                if (n.length == 0) return;
                dev.poxshapes.shape.Blueprint.delete(n[Math.min(blueprintIndex, n.length - 1)]);
                blueprintIndex = 0;
                bpCacheAt = 0;
                rebuild();
            }).confirm("Delete blueprint?", "The blueprint file is deleted. Shapes using it stop showing.", "Delete"));
        }

        if (!fold("bp:marks", "Area between the marks A and B", false)) { importPart(); return; }
        note("Look at a block and click Mark A, at the opposite corner Mark B (or give both a key).");
        Btn ma = new Btn(() -> ShapeManager.markLabel(true), () -> ShapeManager.mark(true));
        ma.tip("Look at one corner of the build and click  [" + PoxShapes.keyName(PoxShapes.MARK_A) + "]");
        Btn mb = new Btn(() -> ShapeManager.markLabel(false), () -> ShapeManager.mark(false));
        mb.tip("Look at the opposite corner and click  [" + PoxShapes.keyName(PoxShapes.MARK_B) + "]");
        buttons(ma, mb, btn("Clear", Icon.CLOSE, "Removes both marks (A and B)", ShapeManager::clearMarks)
                .enabled(() -> ShapeManager.markA != null || ShapeManager.markB != null));
        add(new Info("Area", () -> ShapeManager.measure() == null ? "-" : ShapeManager.measure(),
                () -> ShapeManager.measure() == null ? TEXT_MUTED : ACCENT_LIGHT), 9);
        add(new TextInput(() -> captureName, v -> captureName = v, 32).labeled("Name", "e.g. Windmill")
                .tip("Name of the new blueprint (same name = overwrite)"), ROW);
        add(new Toggle("Include plants & water", () -> Settings.capturePlants, v -> { Settings.capturePlants = v; ShapeManager.markDirty(); })
                .tip("Also save flowers, grass, carpets, snow and fluids (also used for imports)"), ROW);
        buttons(new Btn(() -> ShapeManager.capturing() ? "Capturing " + ShapeManager.captureProgress() + "%" : "Capture area",
                () -> ShapeManager.startCapture(captureName, Settings.capturePlants)).icon(Icon.SAVE)
                .accent().enabled(() -> !ShapeManager.capturing() && ShapeManager.markA != null && ShapeManager.markB != null));
        buttons(btn("Count blocks in area...", Icon.SEARCH, "Counts every block type between A and B (without saving a blueprint)", () -> {
            if (Analysis.start()) client.setScreen(new AnalyzeScreen(this));
        }).enabled(() -> ShapeManager.markA != null && ShapeManager.markB != null && !Analysis.running));

        importPart();
    }

    private void importPart() {
        header("Import a schematic");
        note("Litematica .litematic, WorldEdit .schem, structure .nbt");
        String[] files = importFiles();
        if (files.length == 0) {
            add(new Label(() -> "Put files into .minecraft/schematics", () -> TEXT_DIM), 9);
        } else {
            add(new Dropdown("File", PoxScreen::importFiles, () -> Math.min(importIndex, Math.max(0, importFiles().length - 1)), i -> importIndex = i)
                    .tip("Schematics in .minecraft/schematics (Litematica's folder) and its sub folders"), ROW);
            add(new BlueprintView.Preview("import", () -> {
                String[] f = importFiles();
                if (f.length == 0) return null;
                java.nio.file.Path p = schematicsDir().resolve(f[Math.min(importIndex, f.length - 1)]);
                long t = 0;
                try { t = java.nio.file.Files.getLastModifiedTime(p).toMillis(); } catch (Exception ignored) {}
                return p + "@" + t;
            }, k -> {
                try {
                    java.nio.file.Path p = java.nio.file.Path.of(k.substring(0, k.lastIndexOf('@')));
                    return dev.poxshapes.shape.SchematicImport.read(p, "preview", PoxScreen::mapColor, Settings.capturePlants);
                } catch (Exception e) { throw new RuntimeException(e.getMessage()); }
            }, this::importSelected, "No file", "Drag to turn · double click to import")
                    .tip("Preview of the file: drag to turn, click then scroll to zoom, double click imports it"), 130);
        }
        buttons(new Btn(() -> importing ? "Importing..." : "Import", this::importSelected).icon(Icon.DOWNLOAD).accent()
                        .enabled(() -> !importing && importFiles().length > 0)
                        .tipped("Turns the schematic into a blueprint (water only with \"Include plants & water\")"),
                btn("Folder", Icon.FOLDER, "Opens .minecraft/schematics", () -> {
                    try {
                        java.nio.file.Files.createDirectories(schematicsDir());
                        net.minecraft.util.Util.getOperatingSystem().open(schematicsDir().toFile());
                    } catch (Exception e) { Stats.toast("Could not open the folder"); }
                }),
                btn("Refresh", Icon.RESET, "Look for new files", () -> { importCacheAt = 0; rebuild(); }));

        buttons(btn("Blueprint display settings...", Icon.SLIDERS, "Mini blocks, block colours, exact check... (Settings)", () -> openSettings("Blueprints")));
    }

    // ------------------------------------------------------------------ tab: live editor
    private void tabLive() {
        header("Live 3D editor");
        note("Fly through the world with a free camera and place shapes, blueprints and single guide blocks. You see where they go before you click.");
        if (WorldWriter.creative()) note("In Creative the same tools also change the real world: Plan / World at the top of the editor.");
        buttons(btn("Open live editor", Icon.PLAY, "Starts the free camera with the editor menu  [" + PoxShapes.keyName(PoxShapes.LIVE) + "]", this::openLive)
                .accent().enabled(() -> client != null && client.world != null));

        header("Edits in this world");
        add(new Info("Added guide blocks", () -> Ui.num(LiveEdit.counts()[0]), () -> TEXT), 9);
        add(new Info("Keep-empty spots", () -> Ui.num(LiveEdit.counts()[1]), () -> TEXT), 9);
        buttons(btn("Show / hide live blocks", Icon.EYE, "Shows or hides the blocks you added in the live editor", () -> {
                    Shape l = LiveEdit.liveShape();
                    if (l != null) { l.visible = !l.visible; ShapeManager.markDirty(); }
                }).enabled(() -> LiveEdit.liveShape() != null),
                btn("Clear all", Icon.TRASH, "Removes every live edit of this world (added blocks and keep-empty spots)", () -> {
                    LiveEdit.clearAll();
                    rebuild();
                    Stats.toast("Live edits cleared");
                }).confirm("Clear all live edits?", "All guide blocks you added and all keep-empty spots of this world are removed.", "Clear")
                        .enabled(() -> { int[] c = LiveEdit.counts(); return c[0] + c[1] > 0; }));

        section("Camera", "liveSpeed", "liveFast", "liveMcSens", "liveLook", "liveInvertY", "liveHideHud", "liveCreative", "liveBrush", "liveBrushMode", "liveHoldPaint", "brushDoes", "liveAir", "liveAirDist");
        sl("Flight speed", "Blocks per second (Ctrl + mouse wheel in the editor changes it too)", () -> Settings.liveSpeed,
                v -> Settings.liveSpeed = (float) v, 2, 60, 1, d -> Math.round(d) + " b/s");
        sl("Fast (Ctrl)", "How much faster you fly while holding Ctrl", () -> Settings.liveFast, v -> Settings.liveFast = (float) v, 1, 8, 0.5,
                d -> String.format(Locale.ROOT, "%.1fx", d));
        if (shows("Minecraft's mouse sensitivity", "Turn exactly as fast as in the game (Options > Controls > Mouse Settings), invert Y too"))
            add(new Toggle("Minecraft's mouse sensitivity", () -> Settings.liveMcSens, v -> { Settings.liveMcSens = v; ShapeManager.markDirty(); rebuild(); })
                    .tip("Turn exactly as fast as in the game (Options > Controls > Mouse Settings), invert Y too. Off: own slider"), ROW);
        if (!Settings.liveMcSens || !query().isEmpty())
            sl("Look sensitivity", "Own sensitivity for the live editor (when Minecraft's is not used)", () -> Settings.liveLook,
                    v -> Settings.liveLook = (float) v, 0.1, 4, 0.05, PoxScreen::pct);
        sw("Invert mouse Y", "Dragging up looks down", () -> Settings.liveInvertY, v -> Settings.liveInvertY = v);
        sw("Hide game HUD", "Hides hotbar, crosshair and chat while the editor is open", () -> Settings.liveHideHud, v -> Settings.liveHideHud = v);
        sw("Creative controls", "The mouse turns the view like in the game, aim with the crosshair, right click places, left click removes. "
                + "Alt shows the cursor (hold it, or tap it to keep it)", () -> Settings.liveCreative, v -> Settings.liveCreative = v);
        num("Brush size", "Size of the area one click places or removes ([ and ] in the editor)", () -> Settings.liveBrush,
                v -> Settings.liveBrush = (int) Math.max(1, Math.min(Surface.MAX_SIZE, Math.round(v))));
        dd("Brush shape", "Square: the whole area. Surface: only where the clicked surface goes on (like Building Gadgets)", Surface.MODES,
                () -> Settings.liveBrushMode, i -> Settings.liveBrushMode = i);
        sw("Hold to paint", "Off: every click places / removes once. On: hold the button and turn to paint lines and areas",
                () -> Settings.liveHoldPaint, v -> Settings.liveHoldPaint = v);

        dd("Brush places", "In front of the clicked face, the clicked blocks one further (extrude), or instead of the clicked block", Settings.BRUSH_DOES,
                () -> Settings.brushDoes, i -> Settings.brushDoes = i);
        sw("Place in the air", "Blocks, shapes and blueprints can be placed in the air when nothing is nearer", () -> Settings.liveAir, v -> Settings.liveAir = v);
        num("Distance in the air", "How far away from you (blocks)", () -> Settings.liveAirDist, v -> Settings.liveAirDist = (int) Math.max(2, Math.min(64, Math.round(v))));

        section("Pointer", "liveReach", "liveOutline", "livePreview");
        sl("Reach", "How far away the mouse can pick blocks", () -> Settings.liveReach, v -> Settings.liveReach = (int) Math.round(v), 16, 256, 8,
                d -> d.intValue() + " blocks");
        sw("Outline under the mouse", "White frame around the block the mouse points at", () -> Settings.liveOutline, v -> Settings.liveOutline = v);
        sw("Preview before placing", "Shows a shape or blueprint as green cubes before you click", () -> Settings.livePreview, v -> Settings.livePreview = v);
        endSection();

        section("Mirror helper", "mirrorOn", "mirrorAxis", "mirrorRadial");
        sw("Mirror helper", "Every block you place by hand appears mirrored as a guide block (in the live edits)",
                () -> Settings.mirrorOn, v -> Settings.mirrorOn = v);
        dd("Mirror plane", "Which plane mirrors: east-west, north-south, both (4 copies) or radial: copies turned around the centre", Settings.MIRROR_AXES,
                () -> Settings.mirrorAxis, i -> { Settings.mirrorAxis = i; rebuild(); });
        if (Settings.mirrorAxis == 3)
            add(new Num("Copies", () -> Settings.mirrorRadial, v -> { Settings.mirrorRadial = (int) Math.max(2, Math.min(12, Math.round(v))); ShapeManager.markDirty(); }, 1, true)
                    .tip("How many times the block appears around the centre (4 = every quarter turn, 8 = every eighth)"), ROW);
        if (shows("Mirror centre", "Where the mirror plane is")) {
            add(new Num("Centre X", () -> Settings.mirrorX, v -> { Settings.mirrorX = Math.round(v * 2) / 2.0; ShapeManager.markDirty(); }, 0.5, false)
                    .tip("x.5 = through the middle of a block, x.0 = between two blocks"), ROW);
            add(new Num("Centre Z", () -> Settings.mirrorZ, v -> { Settings.mirrorZ = Math.round(v * 2) / 2.0; ShapeManager.markDirty(); }, 0.5, false)
                    .tip("z.5 = through the middle of a block, z.0 = between two blocks"), ROW);
            buttons(btn("At my position", Icon.USER, "Mirror through the block you stand on", () -> {
                        if (client.player == null) return;
                        Settings.mirrorX = Math.floor(client.player.getX()) + 0.5;
                        Settings.mirrorZ = Math.floor(client.player.getZ()) + 0.5;
                        ShapeManager.markDirty();
                    }),
                    btn("At marks A-B", Icon.MOVE, "Mirror through the middle between mark A and B", () -> {
                        if (ShapeManager.markA == null || ShapeManager.markB == null) { Stats.toast("Mark two blocks first"); return; }
                        Settings.mirrorX = (ShapeManager.markA[0] + ShapeManager.markB[0] + 1) / 2.0;
                        Settings.mirrorZ = (ShapeManager.markA[2] + ShapeManager.markB[2] + 1) / 2.0;
                        ShapeManager.markDirty();
                    }));
        }

        section("Record a build");
        if (shows("Record", "Everything you build while recording becomes a blueprint")) {
            note("Everything you place by hand while recording");
            note("becomes a blueprint (breaking takes it out again).");
            add(new TextInput(() -> recName, v -> recName = v, 32).labeled("Name", "e.g. Fountain").tip("Name of the new blueprint"), ROW);
            if (!BuildWatch.recording) {
                buttons(btn("Start recording", Icon.PLAY, "Start: build normally, then press Stop", () -> { BuildWatch.startRecording(recName); rebuild(); }).accent());
            } else {
                add(new Info("Recorded", () -> Ui.num(BuildWatch.recCount) + " blocks", () -> DANGER), 9);
                buttons(btn("Stop & save", Icon.SAVE, "Saves the recorded blocks as a blueprint", () -> { BuildWatch.stopRecording(); bpCacheAt = 0; rebuild(); }).accent(),
                        btn("Cancel", Icon.CLOSE, "Throws the recording away", () -> { BuildWatch.cancelRecording(); rebuild(); }));
            }
        }
        endSection();

        header("Controls");
        keyInfo("Fly", "W A S D");
        keyInfo("Up / down", "Space / Shift");
        keyInfo("Fly fast", "Ctrl");
        keyInfo("Look around", "Mouse (creative controls) / right drag");
        keyInfo("Cursor for the panel", "Alt (hold, or tap to keep)");
        keyInfo("Place / remove", "Right click / left click");
        keyInfo("Brush size / shape", "[ ]  ·  Square or Surface (panel)");
        keyInfo("Paint a wall or floor", "Hold the button and turn (\"Hold to paint\" on)");
        keyInfo("Fill a box", "Shift+click two corners");
        keyInfo("Hotbar block", "1-9 / mouse wheel");
        keyInfo("Flight speed", "Ctrl + mouse wheel");
        keyInfo("Tools", "F Place  X Remove  Q Pick  G Shape  B Blueprint");
        keyInfo("", "V Edit  C Area  P Path  T Terrain  (Tab: next)");
        keyInfo("Plan / real blocks", "O  (Creative)");
        keyInfo("Turn block / shape / blueprint", "R  (Shift: block upside down, blueprint 45°)");
        keyInfo("Area: copy, cut, paste", "Ctrl+C / X / V,  Del takes away");
        keyInfo("Pick block into the hotbar", "Middle mouse");
        keyInfo("Undo", "Ctrl+Z");
        keyInfo("Leave", "Esc");
    }

    private static String recName = "";
    private static int alignIndex = 0, projectIndex = 0;
    private static String noteText = "", measureLabel = "", zoneName = "", zoneOwner = "", profileName = "";

    private static Plan.Item newItem(String t) { return new Plan.Item(t, false); }

    static String duration(long ms) {
        long m = ms / 60_000;
        if (m < 60) return m + " min";
        return (m / 60) + " h " + (m % 60) + " min";
    }

    /** Small bar chart: blocks placed per day, last 14 days. */
    private static final class DayBars extends W {
        final Shape s;
        DayBars(Shape s) { this.s = s; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            int today = (int) java.time.LocalDate.now().toEpochDay();
            int n = 14, gap = 2, bw = Math.max(3, (w - (n - 1) * gap) / n);
            int maxV = 1;
            for (int d = 0; d < n; d++) maxV = Math.max(maxV, s.days.getOrDefault(today - (n - 1 - d), 0));
            int base = y + h - 9;
            c.fill(x, base, x + w, base + 1, a(PANEL_BORDER));
            for (int d = 0; d < n; d++) {
                int v = s.days.getOrDefault(today - (n - 1 - d), 0);
                int bh = v == 0 ? 0 : Math.max(1, Math.round((h - 12) * v / (float) maxV));
                int bx = x + d * (bw + gap);
                boolean hv = hover && mx >= bx && mx < bx + bw;
                if (bh > 0) c.fill(bx, base - bh, bx + bw, base, a(d == n - 1 ? GOOD : hv ? ACCENT_LIGHT : ACCENT));
                if (hv) Ui.textRight(c, (d == n - 1 ? "today" : (n - 1 - d) + " d ago") + ": " + Ui.num(v), x + w, y, WHITE);
            }
            Ui.text(c, "14 days", x, base + 2, TEXT_MUTED);
            Ui.textRight(c, "today", x + w, base + 2, TEXT_MUTED);
        }
    }

    static String shortId(String id) { return id.startsWith("minecraft:") ? id.substring(10) : id; }

    private static int importIndex = 0;
    private static volatile boolean importing;
    private static String[] importCache = new String[0];
    private static long importCacheAt;

    static java.nio.file.Path schematicsDir() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toAbsolutePath().getParent().resolve("schematics");
    }

    static String[] importFiles() {
        long now = System.currentTimeMillis();
        if (now - importCacheAt > 3000) {
            importCache = dev.poxshapes.shape.SchematicImport.list(schematicsDir()).toArray(new String[0]);
            importCacheAt = now;
        }
        return importCache;
    }

    private void importSelected() {
        String[] f = importFiles();
        if (f.length == 0 || importing) return;
        String file = f[Math.min(importIndex, f.length - 1)];
        java.nio.file.Path path = schematicsDir().resolve(file);
        String base = dev.poxshapes.shape.SchematicImport.nameOf(file);
        String name = base;
        java.util.List<String> have = dev.poxshapes.shape.Blueprint.names();
        for (int n = 2; containsIgnoreCase(have, name); n++) name = base + " (" + n + ")";
        final String nm = name;
        final boolean fluids = Settings.capturePlants;
        importing = true;
        Stats.toast("Importing " + base + "...");
        Thread t = new Thread(() -> {
            String msg;
            try {
                var b = dev.poxshapes.shape.SchematicImport.read(path, nm, PoxScreen::mapColor, fluids);
                dev.poxshapes.shape.Blueprint.save(b);
                msg = "Imported \"" + nm + "\": " + Ui.num(b.size()) + " blocks";
                int rep = dev.poxshapes.shape.SchematicImport.replaced.size(), unk = dev.poxshapes.shape.SchematicImport.unknown.size();
                if (rep > 0) msg += ", " + rep + " newer block types replaced";
                if (unk > 0) msg += ", " + unk + " unknown block types";
                if (rep + unk > 0) PoxShapes.LOG.info("PoxShapes import " + nm + ": replaced " + dev.poxshapes.shape.SchematicImport.replaced
                        + ", unknown " + dev.poxshapes.shape.SchematicImport.unknown);
            } catch (Throwable e) {
                msg = "Import failed: " + e.getMessage();
            }
            final String m = msg;
            MinecraftClient.getInstance().execute(() -> {
                importing = false;
                Stats.toast(m);
                bpCacheAt = 0;
                String[] n = bpNames();
                for (int i = 0; i < n.length; i++) if (n[i].equalsIgnoreCase(nm)) blueprintIndex = i;
                if (MinecraftClient.getInstance().currentScreen instanceof PoxScreen ps) ps.rebuild();
            });
        }, "PoxShapes import");
        t.setDaemon(true);
        t.start();
    }

    static int mapColor(String state) {
        var bs = dev.poxshapes.render.BlockStates.parse(state);
        try { return bs == null ? 0 : bs.getMapColor(null, null).color; } catch (Exception e) { return 0; }
    }

    private static boolean containsIgnoreCase(java.util.List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return true;
        return false;
    }

    private void openLive() {
        if (client == null || client.world == null) return;
        blurAll();
        client.setScreen(new LiveEditorScreen(parent));
    }

    private void openEditor() {
        var b = selectedBp();
        if (b == null) return;
        blurAll();
        client.setScreen(new BlueprintEditorScreen(this, b));
    }

    private static dev.poxshapes.shape.Blueprint selectedBp() {
        String[] n = bpNames();
        if (n.length == 0) return null;
        return dev.poxshapes.shape.Blueprint.get(n[Math.min(blueprintIndex, n.length - 1)]);
    }

    // ------------------------------------------------------------------ tab: layers
    /** How the shape is shown while building: 0 everything, 1 layer by layer, 2 small steps (the build guide). */
    private static int buildMode() { return BuildGuide.active() ? 2 : Settings.layerMode != 0 ? 1 : 0; }

    private void setBuildMode(int m) {
        if (m != 2 && BuildGuide.active()) BuildGuide.stop();
        if (m == 0) Settings.layerMode = 0;
        else if (m == 1) {
            if (ShapeManager.selected() != null) ShapeManager.jumpToUnfinishedLayer();
            if (Settings.layerMode == 0) Settings.layerMode = 1;
        } else BuildGuide.start(ShapeManager.selected());
        ShapeManager.markDirty();
        rebuild();
    }

    private void tabLayers(Shape s) {
        if (Settings.buildPage == 0) {
            // choose how to build: three tiles that say what they do
            header("How do you want to build?");
            add(new ModeTile(0, "See everything", "The whole shape at once. Good for small shapes.", () -> buildMode() == 0, () -> setBuildMode(0)), 40);
            add(new ModeTile(1, "Layer by layer", "Only one layer is shown. Finish it, then go up.", () -> buildMode() == 1, () -> setBuildMode(1)), 40);
            add(new ModeTile(2, "Small steps", "About " + Settings.guideSize + " blocks at a time, the nearest first. Moves on by itself.",
                    () -> buildMode() == 2, () -> setBuildMode(2)), 40);
            if (s != null) { header(s.name); add(new ProgressBox(s), 34); }
        } else {
            // build hub: progress first, one big button, then what to show
            if (s != null) add(new ProgressBox(s), 34);
            buttons(btn("Show me the next missing block", Icon.PIN, "A beam to the nearest mistake, or to the nearest missing block  ["
                    + PoxShapes.keyName(PoxShapes.NEXT_PROBLEM) + "]", () -> { Problems.next(); close(); }).accent().enabled(() -> ShapeManager.selected() != null));
            header("What to show");
            buttons(btn("Everything", null, "The whole shape at once", () -> setBuildMode(0)).active(() -> buildMode() == 0),
                    btn("One layer", null, "Only one layer; finish it, then go up", () -> setBuildMode(1)).active(() -> buildMode() == 1),
                    btn("Small steps", null, "About " + Settings.guideSize + " blocks at a time, moves on by itself", () -> setBuildMode(2)).active(() -> buildMode() == 2));
        }
        // what belongs to the way of building in use
        int mode = buildMode();
        if (mode == 1) {
            add(new Dropdown("Layer", () -> new String[]{"Follows me", "Fixed layer"}, () -> Settings.layerMode == 2 ? 1 : 0, i -> {
                Settings.layerMode = i + 1;
                if (Settings.layerMode == 2 && client.player != null) Settings.fixedLayer = (int) Math.floor(client.player.getY());
                ShapeManager.markDirty();
                rebuild();
            }).tip("Follows me: the layer at your feet. Fixed layer: one Y level  [" + PoxShapes.keyName(PoxShapes.LAYER_TOGGLE) + "]"), ROW);
            if (Settings.layerMode == 2) {
                add(new Num("Layer Y", () -> Settings.fixedLayer, v -> { Settings.fixedLayer = (int) Math.round(v); ShapeManager.markDirty(); }, 1, true)
                        .tip("The shown layer  [" + PoxShapes.keyName(PoxShapes.LAYER_UP) + " / " + PoxShapes.keyName(PoxShapes.LAYER_DOWN) + "]"), ROW);
            }
            buttons(btn("Next unfinished layer", Icon.PLAY, "Lowest layer of the shape that still has missing blocks  [" + PoxShapes.keyName(PoxShapes.LAYER_NEXT) + "]",
                    () -> { ShapeManager.jumpToUnfinishedLayer(); rebuild(); }).enabled(() -> ShapeManager.selected() != null));
        } else if (mode == 2) {
            add(new Info("Guiding", () -> BuildGuide.shape == null ? "-" : BuildGuide.shape.name + "  ·  step " + (BuildGuide.current + 1) + " / " + BuildGuide.count(),
                    () -> GOOD), 9);
            buttons(btn("Back", Icon.UNDO, "Previous step  [" + PoxShapes.keyName(PoxShapes.LAYER_DOWN) + "]", () -> { BuildGuide.step(-1); rebuild(); }),
                    btn("Next", Icon.REDO, "Next step  [" + PoxShapes.keyName(PoxShapes.LAYER_UP) + "]", () -> { BuildGuide.step(1); rebuild(); }));
            add(new Num("Blocks per step", () -> Settings.guideSize, v -> {
                Settings.guideSize = (int) Math.max(8, Math.min(512, Math.round(v)));
                ShapeManager.markDirty();
                if (BuildGuide.active()) BuildGuide.start(BuildGuide.shape);
            }, 8, true).tip("About how many blocks one step has (8 - 512)"), ROW);
        }
        if (s != null) {
            buttons(btn("Materials", Icon.CUBE, "What is still needed, what you carry, what is in your chests  [" + PoxShapes.keyName(PoxShapes.MATERIALS) + "]",
                            () -> { if (s.rt.palette != null) client.setScreen(new MaterialScreen(this, s)); else { jumpHeader = "Materials"; rebuild(); } }),
                    btn(() -> Stats.mismatch + Stats.orientation > 0 && Stats.shape == s ? "Mistakes: " + (Stats.mismatch + Stats.orientation) : "Check for mistakes",
                            Icon.SEARCH, "Missing, wrong, turned and extra blocks, nearest first", () -> client.setScreen(new CheckScreen(this, s))));
            note(PoxShapes.keyName(PoxShapes.LAYER_UP) + " / " + PoxShapes.keyName(PoxShapes.LAYER_DOWN) + ": next / previous layer or step   ·   "
                    + PoxShapes.keyName(PoxShapes.LAYER_NEXT) + ": next unfinished");
        }
        if (s == null) {
            header("Layers");
            note("Select a shape to see its layers.");
            buttons(btn("Layer mode settings...", Icon.SLIDERS, "Layers below / above, ghost layers, placeable blocks only, auto next layer", () -> openSettings("Layer mode")));
            return;
        }
        if (!fold("build:layers", "Layer list", false)) { materialsPart(s); return; }
        add(new Info("Blocks left", () -> Ui.num(s.rt.total - s.rt.placed()) + " of " + Ui.num(s.rt.total), () -> TEXT), 9);
        add(new Info("In stacks", () -> Hud.stacks(s.rt.total - s.rt.placed()), () -> TEXT_DIM), 9);
        add(new Info("Layers done", () -> {
            int[][] d = Stats.layers(s);
            int done = 0;
            for (int[] r : d) if (r[2] == 0) done++;
            return done + " of " + d.length;
        }, () -> TEXT_DIM), 9);
        gap(2);
        int mats = s.type.id.equals("blueprint") ? Math.min(12, Stats.materials(s).length) : 0;
        int listH = Math.max(90, ch - y - 22 - (mats > 0 ? 0 : 0) - 4);
        listH = Math.min(listH, 14 * 22 + 2);
        LayerList list = new LayerList(() -> Stats.layers(s), () -> Settings.layerMode == 2 ? Settings.fixedLayer : Integer.MIN_VALUE, ly -> {
            Settings.layerMode = 2;
            Settings.fixedLayer = ly;
            ShapeManager.markDirty();
        });
        list.tip("Click a layer to show only that layer (top layer first)");
        add(list, listH);
        if (Settings.layerMode == 2) list.reveal(Settings.fixedLayer);
        buttons(btn("Layer mode settings...", Icon.SLIDERS, "Layers below / above, ghost layers, placeable blocks only, auto next layer", () -> openSettings("Layer mode")));
        materialsPart(s);
    }

    /** Materials of the selected shape (the "Materials" button jumps here). */
    private void materialsPart(Shape s) {
        if (s.rt.palette == null) {
            header("Materials");
            add(new Info("Any block", () -> Ui.num(s.rt.total - s.rt.placed()) + " left  (" + Hud.stacks(s.rt.total - s.rt.placed()) + ")", () -> TEXT), 9);
            note("This shape has no fixed blocks - build it from whatever you like.");
            return;
        }
        int[][] all = Stats.materials(s);
        header("Materials (" + all.length + ")");
        int shown = 0;
        for (int[] m : all) {
            if (shown++ >= 12) { note("... and " + (all.length - 12) + " more"); break; }
            final int idx = m[0];
            Object blk = s.rt.paletteBlocks != null && idx < s.rt.paletteBlocks.length ? s.rt.paletteBlocks[idx] : null;
            add(new MatRow(s.rt.paletteNames != null && idx < s.rt.paletteNames.length ? s.rt.paletteNames[idx] : "?", () -> {
                int[][] cur = Stats.materials(s);
                for (int[] r : cur) if (r[0] == idx) return r[2] == 0 ? "done" : Ui.num(r[2]) + " left  (" + Hud.stacks(r[2]) + ")";
                return "-";
            }, blk).tip("Click: show only this block type (focus). Click again: show all"), 12);
        }
        buttons(btn("Material list...", Icon.LIST, "What is still needed, what you carry, what is in your chests, shopping list  ["
                + PoxShapes.keyName(PoxShapes.MATERIALS) + "]", () -> client.setScreen(new MaterialScreen(this, s))));
    }

    private Btn move(String label, int dx, int dy, int dz) {
        Btn b = new Btn(label, () -> {
            int m = Settings.snapMoves ? Math.max(1, Settings.snapGrid) : Screen.hasShiftDown() ? 10 : 1;
            moveAll(dx * m, dy * m, dz * m);
        });
        b.tip("Moves one block (Shift = 10 blocks)");
        return b;
    }

    private static String[] bpCache = new String[0];
    public static long bpCacheAt;

    /** Saved blueprint names (re-read at most every 2 s). */
    static String[] bpNames() {
        long now = System.currentTimeMillis();
        if (now - bpCacheAt > 2000) { bpCache = dev.poxshapes.shape.Blueprint.names().stream().filter(n -> !n.startsWith("~")).toArray(String[]::new); bpCacheAt = now; }
        return bpCache;
    }

    private static String currentGroup() {
        List<String> g = ShapeManager.groups();
        if (g.isEmpty()) return "";
        return g.get(Math.min(groupIndex, g.size() - 1));
    }

    private void moveAll(int dx, int dy, int dz) {
        if (dx == 0 && dy == 0 && dz == 0) return;
        String dim = ShapeManager.currentDim();
        Shape sel = ShapeManager.selected();
        String grp = sel != null ? sel.group : "";
        int moved = 0, locked = 0;
        for (Shape sh : ShapeManager.shapes) {
            if (!sh.dim.equals(dim)) continue;
            if (moveTarget == 1 && (grp.isEmpty() ? sh != sel : !sh.group.equalsIgnoreCase(grp))) continue;
            if (moveTarget == 2 && sh != sel) continue;
            if (sh.locked) { locked++; continue; }
            moved++;
            sh.x += dx; sh.y += dy; sh.z += dz;
            ShapeManager.changed(sh, true);
        }
        if (locked > 0) Stats.toast(locked + (locked == 1 ? " locked shape" : " locked shapes") + " not moved");
    }

    // ------------------------------------------------------------------ tab: settings
    private void tabSettings() {
        searchBox = add(new TextInput(() -> settingsQuery, v -> { settingsQuery = v; rebuildKeepFocus(); }, 32)
                .search(Icon.SEARCH, "Search settings"), 16);
        searchBox.tip("Type to find a setting  [Ctrl+F]");
        boolean all = settingsAll || !query().isEmpty();
        buttons(((Btn) new Btn("Basics", () -> { settingsAll = false; settingsQuery = ""; SCROLL[T_SETTINGS] = 0; rebuild(); }).icon(Icon.STAR)
                        .tip("The few settings most players change")).active(() -> !settingsAll && query().isEmpty()),
                ((Btn) new Btn("All settings", () -> { settingsAll = true; SCROLL[T_SETTINGS] = 0; rebuild(); }).icon(Icon.SLIDERS)
                        .tip("Every setting, in groups. The search field above finds them by name")).active(() -> settingsAll || !query().isEmpty()));
        if (!all) { settingsBasics(); return; }
        int before = widgets.size();

        section("Overlays", "gridChunks", "gridMap", "gridRegion", "gridRange", "lightOverlay", "lightRange", "lightAll", "lightNumbers", "lightHere");
        sw("Chunk borders", "Blue lines on the ground at chunk borders (16 blocks)", () -> Settings.gridChunks, v -> Settings.gridChunks = v);
        sw("Map borders", "Green lines where a map item (zoom 0, 128 blocks) ends - for map art", () -> Settings.gridMap, v -> Settings.gridMap = v);
        sw("Region borders", "Orange lines at region file borders (512 blocks)", () -> Settings.gridRegion, v -> Settings.gridRegion = v);
        num("Grid range", "How far the ground lines reach (blocks)", () -> Settings.gridRange, v -> Settings.gridRange = (int) Math.max(8, Math.min(128, Math.round(v))));
        String lightOwner = dev.poxshapes.api.PoxShapesApi.lightOverlayOwner();
        if (lightOwner != null) {
            if (shows("Light level overlay", lightOwner)) note("Light level overlay: " + lightOwner + " draws it (installed).");
        } else {
            sw("Light level overlay", "Coloured squares on the floor. Red: light 0, mobs can spawn (darker: also no sky light). Orange to yellow: 1-7. Green to cyan: 8-15", () -> Settings.lightOverlay, v -> Settings.lightOverlay = v);
            sw("All light levels", "Every floor block with its colour, not only the spawn spots", () -> Settings.lightAll, v -> Settings.lightAll = v);
            sw("Light numbers", "The light level as a number on blocks you can see nearby", () -> Settings.lightNumbers, v -> Settings.lightNumbers = v);
            sw("Light here", "Small box with the light level where you stand", () -> Settings.lightHere, v -> Settings.lightHere = v);
            num("Light range", "How far the light overlay reaches (blocks)", () -> Settings.lightRange, v -> Settings.lightRange = (int) Math.max(4, Math.min(32, Math.round(v))));
        }

        section("Real blocks", "realBlocks", "placeMode", "placeTakeGuide", "placeGrow", "placeJoin", "placeReact", "placeKeepChests", "placeRate");
        sw("Real blocks in Creative", "Buttons and live editor tools that set real blocks while you are in Creative. In your own worlds directly, on servers only where you may use /setblock",
                () -> Settings.realBlocks, v -> { Settings.realBlocks = v; rebuild(); });
        dd("Blocks in the way", PLACE_MODE_TIP, Settings.PLACE_MODES, () -> Settings.placeMode, i -> Settings.placeMode = i);
        sw("Take the guide away", "The guide goes once its blocks are set (undo brings it back)", () -> Settings.placeTakeGuide, v -> Settings.placeTakeGuide = v);
        sl("Grows in", "0 = all at once. Else a build grows from the bottom up over so many seconds (own worlds)", () -> Settings.placeGrow,
                v -> Settings.placeGrow = (float) v, 0, 120, 1, d -> d < 0.5 ? "at once" : Math.round(d) + " s");
        sw("Fences and walls join up", "Fences, walls, panes and stairs next to new blocks connect to them", () -> Settings.placeJoin, v -> Settings.placeJoin = v);
        sw("Blocks react", "Off: nothing happens by itself. On: water flows, sand falls, torches without a wall drop (that is not taken back by undo)",
                () -> Settings.placeReact, v -> Settings.placeReact = v);
        sw("Servers: leave chests alone", "On servers undo could not bring back what is in a chest, so chests, barrels, furnaces ... are not replaced",
                () -> Settings.placeKeepChests, v -> Settings.placeKeepChests = v);
        sl("Servers: commands per second", PLACE_RATE_TIP + ". Other operators may see them in their chat", () -> Settings.placeRate, v -> Settings.placeRate = (int) Math.round(v), 5, 200, 5, d -> Integer.toString(d.intValue()));

        section("Performance", "perfMode");
        sw("Performance mode", "For slow computers: render distance at most 64, no mini blocks, no cube animations, slower block checks",
                () -> Settings.perfMode, v -> { Settings.perfMode = v; ShapeManager.markAllMeshesDirty(); });

        section("Sharing", "chatCodes");
        sw("Notice codes in chat", "When someone posts a shape or zone code in chat, you can import it with one key", () -> Settings.chatCodes, v -> Settings.chatCodes = v);

        section("Layer mode", "layersBelow", "layersAbove", "layerCatchUp", "ghostLayer", "ghostAbove", "autoNextLayer", "autoLayerDelay", "guideBeam", "guideMode");
        num("Layers below", "Extra layers shown below the current one", () -> Settings.layersBelow,
                v -> Settings.layersBelow = (int) Math.max(0, Math.min(64, Math.round(v))));
        num("Layers above", "Extra layers shown above the current one", () -> Settings.layersAbove,
                v -> Settings.layersAbove = (int) Math.max(0, Math.min(64, Math.round(v))));
        sw("Placeable blocks only", "Hanging parts show once a block they touch is placed; parts with only air around show in their own layer",
                () -> Settings.layerCatchUp, v -> { Settings.layerCatchUp = v; ShapeManager.markAllMeshesDirty(); });
        sw("Ghost layer below", "Shows the layer below see-through", () -> Settings.ghostLayer, v -> Settings.ghostLayer = v);
        sw("Ghost layer above", "Shows the layer above see-through", () -> Settings.ghostAbove, v -> Settings.ghostAbove = v);
        sw("Auto next layer", "When the shown layer is finished, jump to the next unfinished one", () -> Settings.autoNextLayer, v -> Settings.autoNextLayer = v);
        sl("Delay", "How long to wait before moving to the next layer", () -> Settings.autoLayerDelay, v -> Settings.autoLayerDelay = (float) v, 0, 3, 0.05,
                d -> d < 0.05 ? "instant" : String.format(Locale.ROOT, "%.2f s", d));
        sw("Guide beam", "A light beam over a missing block (in the visible layers)", () -> Settings.guideBeam, v -> Settings.guideBeam = v);
        dd("Beam target", "Where I look: the missing cube closest to your crosshair. Nearest: closest to you", Settings.GUIDE_MODES,
                () -> Settings.guideMode, i -> Settings.guideMode = i);

        section("Building help", "focusMode", "focusHide", "placeHints", "markOrientation", "scaffoldHints", "hideInner", "surfaceMode", "surfaceSize");
        if (shows("Focus on one block type", "Show one block type clearly")) {
            add(new Dropdown("Focus", () -> Settings.FOCUS_MODES, () -> Settings.focusMode, i -> { Settings.focusMode = i; ShapeManager.markDirty(); rebuild(); })
                    .tip("Show one block type clearly and dim the others. Block in hand: follows what you hold. Key: "
                            + PoxShapes.keyName(PoxShapes.FOCUS)), ROW);
            if (Settings.focusMode == 2) {
                buttons(btn(Settings.focusBlock.isEmpty() ? "Choose block..." : (Focus.chosen() > 1 ? "Blocks: " + Focus.chosen() : "Block: " + shortId(Settings.focusBlock)), Icon.SEARCH,
                        "Pick the block type to focus on", () -> client.setScreen(new BlockPickerScreen(this, st -> {
                            Settings.focusBlock = net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString();
                            ShapeManager.markDirty();
                        }))));
            }
        }
        sw("Hide the other blocks", "Focus: hide the other block types instead of dimming them", () -> Settings.focusHide, v -> Settings.focusHide = v);
        sw("Placing hints", "HUD: which way to look or which side to click for stairs, logs, furnaces ...", () -> Settings.placeHints, v -> Settings.placeHints = v);
        sw("Mark blocks turned wrong", "Right block, but facing the wrong way: orange box", () -> Settings.markOrientation, v -> Settings.markOrientation = v);
        sw("Scaffolding hints", "Layer mode: yellow boxes show where a helper block lets you build a hanging part; orange = take it away again",
                () -> Settings.scaffoldHints, v -> Settings.scaffoldHints = v);
        sw("Hide blocks inside the build", "Blocks surrounded by the build on all sides show once a block next to them is placed",
                () -> Settings.hideInner, v -> Settings.hideInner = v);

        if (shows("Surface guide", "Key: guide blocks on the whole surface you look at (like Building Gadgets)")) {
            note("Surface guide key: " + keyOrHint(PoxShapes.SURFACE) + "  (Ctrl + key: undo)");
            add(new Dropdown("Surface area", () -> Surface.MODES, () -> Settings.surfaceMode, k -> { Settings.surfaceMode = k; ShapeManager.markDirty(); })
                    .tip("Square: the whole area in front of the face. Surface: only where the surface goes on"), ROW);
            add(new Num("Surface size", () -> Settings.surfaceSize, v -> { Settings.surfaceSize = (int) Math.max(1, Math.min(Surface.MAX_SIZE, Math.round(v))); ShapeManager.markDirty(); }, 2, true)
                    .tip("Side length of the area (1 - 64)"), ROW);
        }
        section("Materials & chests", "autoRefill", "refillGuides", "refillEarly", "refillGuard", "chestMemory", "chestHighlight");
        sw("Refill the hand", "When a stack of blocks in your hand runs out, the next one of the same block is taken from the inventory",
                () -> Settings.autoRefill, v -> Settings.autoRefill = v);
        sw("Refill only for guides", "Only blocks that a guide near you needs are refilled. Off: every block you build with",
                () -> Settings.refillGuides, v -> Settings.refillGuides = v);
        sw("Refill early", "While you place blocks and only 4 are left in the hand, a fuller stack of the same block is swapped in from the inventory, so the hand never runs empty (no double slab when clicking fast)",
                () -> Settings.refillEarly, v -> Settings.refillEarly = v);
        sw("No double slabs after refill", "Right after a refill of slabs, snow layers, candles ...: a click that would put the new one onto the last one (double slab) does nothing for 1.5 seconds",
                () -> Settings.refillGuard, v -> Settings.refillGuard = v);
        if (Chests.FROM_POXINVENTORY) {
            if (shows("Remember chests", "PoxInventory")) { note("Chest contents come from PoxInventory's storage memory."); note(Chests.size() + " containers known in this world."); }
        } else sw("Remember chests", "Remembers what is in chests, barrels and shulker boxes you open (per world)", () -> Settings.chestMemory, v -> Settings.chestMemory = v);
        sw("Highlight chests", "Green outline around remembered chests that hold blocks you still need (or the focused block)",
                () -> Settings.chestHighlight, v -> Settings.chestHighlight = v);
        if (!Chests.FROM_POXINVENTORY && shows("Forget chests", "Forget all remembered chests of this world")) {
            buttons(btn("Forget chests (" + Chests.size() + ")", Icon.TRASH, "Forget all remembered chest contents of this world", () -> { Chests.forgetAll(); rebuild(); })
                    .confirm("Forget all chests?", "The remembered contents of all chests in this world are deleted.", "Forget"));
        }

        section("Cubes", "cubeSize", "cubeStyle", "shading", "markOverlap", "layerStripes", "depthTest", "hidePlaced", "replaceableEmpty", "colorMode", "gradientTop", "renderDistance", "renderStage");
        sl("Cube size", "1.0 = full blocks", () -> Settings.cubeSize, v -> Settings.cubeSize = (float) v, 0.1, 1, 0.05, PoxScreen::two);
        sw("Face shading", "Darker sides for a 3D look", () -> Settings.shading, v -> Settings.shading = v);
        dd("Cube look", "Solid + edges: cubes like real blocks - the front ones cover the ones behind, each with a frame, so you see "
                + "where each shape is. See-through: transparent cubes. Edges only: just the frames", Settings.CUBE_STYLES, () -> Settings.cubeStyle, i -> { Settings.cubeStyle = i; ShapeManager.markAllMeshesDirty(); });
        sw("Show overlaps", "Blocks that two shapes share are drawn white - easy to see whether shapes line up", () -> Settings.markOverlap,
                v -> { Settings.markOverlap = v; ShapeManager.markAllMeshesDirty(); });
        sw("Layer stripes", "Every other layer a bit darker - makes counting layers easy", () -> Settings.layerStripes, v -> Settings.layerStripes = v);
        sw("See through blocks", "Show cubes even behind other blocks", () -> !Settings.depthTest, v -> Settings.depthTest = !v);
        sw("Hide placed blocks", "A cube disappears once a block is in it", () -> Settings.hidePlaced, v -> Settings.hidePlaced = v);
        sw("Plants, carpets & fluids count", "On: flowers, grass, carpets, snow, vines and fluids hide the cube like a placed block",
                () -> !Settings.replaceableEmpty, v -> Settings.replaceableEmpty = !v);
        if (shows("Colouring", "Height gradient: colour runs from the shape colour (bottom) to the top colour")) {
            add(new Dropdown("Colouring", () -> Settings.COLOR_MODES, () -> Settings.colorMode, i -> { Settings.colorMode = i; ShapeManager.markDirty(); rebuild(); })
                    .tip("Height gradient: colour runs from the shape colour (bottom) to the top colour"), ROW);
            if (Settings.colorMode == 1) {
                add(new Label(() -> "Top colour", () -> TEXT_DIM), 9);
                add(new Swatches(Theme.CATEGORY, () -> Settings.gradientTop, c -> { Settings.gradientTop = c; ShapeManager.markDirty(); }), 14);
            }
        }
        sl("Render distance", "Cubes farther away are not drawn", () -> Settings.renderDistance, v -> Settings.renderDistance = (int) v, 16, 512, 16, d -> d.intValue() + " blocks");
        dd("Draw stage", "Try another stage if cubes show through solid blocks (e.g. with other render mods)", Settings.RENDER_STAGES,
                () -> Settings.renderStage, i -> Settings.renderStage = i);

        section("Blueprints", "blueprintMini", "miniAlpha", "blueprintColors", "blueprintExact", "markMismatch", "capturePlants");
        sw("Mini blocks", "Show each block as a small textured block (size = Cube size)", () -> Settings.blueprintMini, v -> Settings.blueprintMini = v);
        sl("Mini block opacity", "100% = solid like real blocks", () -> Settings.miniAlpha, v -> Settings.miniAlpha = (float) v, 0.1, 1, 0.05, PoxScreen::pct);
        sw("Block colours", "Blueprint cubes take the colour of their block (like on a map)", () -> Settings.blueprintColors, v -> Settings.blueprintColors = v);
        sw("Exact block check", "A blueprint cube only disappears when the right block is placed", () -> Settings.blueprintExact, v -> Settings.blueprintExact = v);
        sw("Mark wrong blocks red", "Blocks of the wrong type and blocks right next to a blueprint where nothing belongs get a red box",
                () -> Settings.markMismatch, v -> { Settings.markMismatch = v; ShapeManager.rebuildAll(); });
        sw("Include plants & water", "Capture and import also keep flowers, grass, carpets, snow and fluids", () -> Settings.capturePlants, v -> Settings.capturePlants = v);

        section("Signs, frames and stands", "captureDetails", "showExtras", "fillSigns", "placeDetails");
        sw("Take them along", "Blueprints you save from the world keep the text of signs, item frames, armour stands, paintings, banner patterns, heads and pots",
                () -> Settings.captureDetails, v -> Settings.captureDetails = v);
        sw("Show what is missing", "A guide shows every sign text, item frame, armour stand and painting where it belongs, until it is there", () -> Settings.showExtras, v -> Settings.showExtras = v);
        sw("Signs write themselves", "You place a sign the plan has a text for: the text already stands in the window, Done writes it", () -> Settings.fillSigns, v -> Settings.fillSigns = v);
        sw("With real blocks", "Creative: they are set together with the real blocks of a blueprint (undo takes them away again)", () -> Settings.placeDetails, v -> Settings.placeDetails = v);

        section("Wrong blocks", "checkWrong", "checkRange", "checkSide", "wrongThroughWalls", "wrongSound");
        sw("Check for wrong blocks", "Marks blocks in red that stand next to a shape where nothing belongs  [" + PoxShapes.keyName(PoxShapes.CHECK_TOGGLE) + "]",
                () -> Settings.checkWrong, v -> { Settings.checkWrong = v; ShapeManager.rebuildAll(); });
        dd("Check range", "How far next to the shape blocks are checked", Settings.CHECK_RANGES, () -> Settings.checkRange - 1, i -> {
            Settings.checkRange = i + 1;
            if (Settings.checkWrong) ShapeManager.rebuildAll();
        });
        dd("Side", "Hollow shapes: check outside, inside (e.g. under a dome) or both", Settings.CHECK_SIDES, () -> Settings.checkSide, i -> Settings.checkSide = i);
        sw("Show through walls", "Red boxes stay visible behind other blocks, so you can find them", () -> Settings.wrongThroughWalls, v -> Settings.wrongThroughWalls = v);
        sw("Warning sound", "Low tone when you place a block where none belongs", () -> Settings.wrongSound, v -> Settings.wrongSound = v);

        section("View helpers", "cutMode", "cutOffset", "showAxes", "originColor", "originAlpha", "originSize");
        dd("Cut view", "Hides one side of the shapes so you can look inside (e.g. a big dome)", Settings.CUT_MODES, () -> Settings.cutMode, i -> Settings.cutMode = i);
        num("Cut position", "Where the cut is, in blocks from the origin", () -> Settings.cutOffset,
                v -> Settings.cutOffset = (int) Math.max(-512, Math.min(512, Math.round(v))));
        sw("Centre lines", "Centre lines of the selected shape, plus the vertical centre lines of the other round shapes (green = exactly the same centre). Always on with the live editor Edit tool", () -> Settings.showAxes, v -> Settings.showAxes = v);
        if (shows("Origin marker colour", "Colour of the small cube at the origin")) {
            add(new Label(() -> "Origin marker", () -> TEXT_DIM), 9);
            add(new Swatches(Theme.CATEGORY, () -> Settings.originColor, c -> { Settings.originColor = c; ShapeManager.markDirty(); }), 14);
        }
        sl("Origin opacity", "How strong the origin marker is drawn", () -> Settings.originAlpha, v -> Settings.originAlpha = (float) v, 0.05, 1, 0.05, PoxScreen::pct);
        sl("Origin size", "Size of the origin marker", () -> Settings.originSize, v -> Settings.originSize = (float) v, 0.1, 1, 0.05, PoxScreen::two);

        section("HUD", "hud", "hudStyle", "hudMaterials", "hudMaterialsLayer", "hudMaterialsRows", "hudSession", "hudOffset", "hudCorner");
        sw("Show block counter", "The small panel with blocks left, layer and progress", () -> Settings.hud, v -> Settings.hud = v);
        dd("Block counter shows", HUD_STYLE_TIP, Settings.HUD_STYLES, () -> Settings.hudStyle, i -> Settings.hudStyle = i);
        sw("Blocks needed per type", "Lists how many blocks of each type are still missing (blueprints, trees)", () -> Settings.hudMaterials, v -> Settings.hudMaterials = v);
        sw("... only shown layers", "In layer mode: count only the layers you see", () -> Settings.hudMaterialsLayer, v -> Settings.hudMaterialsLayer = v);
        num("Block types shown", "How many rows the list shows at most", () -> Settings.hudMaterialsRows,
                v -> Settings.hudMaterialsRows = (int) Math.max(1, Math.min(20, Math.round(v))));
        sw("Session progress", "Blocks you placed since joining and the estimated time left", () -> Settings.hudSession, v -> Settings.hudSession = v);
        sw("Offset to origin", "Where you stand relative to the shape's origin, e.g. X+12 Y-3 Z+5", () -> Settings.hudOffset, v -> Settings.hudOffset = v);
        if (dev.poxshapes.core.PoxHud.editorAvailable()) {
            if (shows("Position", "Move the HUD with PoxKeyAtlas")) {
                note("Position and size: PoxKeyAtlas \"Move HUD\" (all HUDs in one place).");
                buttons(btn("Move HUD...", Icon.MOVE, "Opens PoxKeyAtlas's HUD editor: drag, scroll to resize, right click to reset",
                        () -> dev.poxshapes.core.PoxHud.openEditor(this)));
            }
        } else if (shows("Position", "Pick a corner, or 'Custom' to place it freely")) {
            add(new Dropdown("Position", () -> Settings.HUD_CORNERS, () -> Settings.hudCorner, i -> {
                if (i == 4) { client.setScreen(new HudEditScreen(this)); return; }
                Settings.hudCorner = i;
                ShapeManager.markDirty();
            }).tip("Pick a corner, or 'Custom' to place it freely"), ROW);
            buttons(btn("Move / resize HUD...", Icon.MOVE, "Drag the HUD anywhere on the screen and change its size", () -> client.setScreen(new HudEditScreen(this))));
        }

        section("Sound", "sounds", "hoverSounds", "completionSounds", "doneBanner", "volume");
        sw("Sounds", "Click sounds in the menus and editor", () -> Settings.sounds, v -> Settings.sounds = v);
        sw("Hover ticks", "Quiet tick when the mouse moves over a control", () -> Settings.hoverSounds, v -> Settings.hoverSounds = v);
        sw("Completion sounds", "Chime when a layer or shape is finished", () -> Settings.completionSounds, v -> Settings.completionSounds = v);
        sw("Done banner", "\"LAYER DONE\" / \"STEP DONE\" banner in the middle of the screen, sparkles for a finished shape",
                () -> Settings.doneBanner, v -> Settings.doneBanner = v);
        sl("Volume", "Loudness of all PoxShapes sounds", () -> Settings.volume, v -> Settings.volume = (float) v, 0, 1, 0.05, PoxScreen::pct);

        section("Animations", "cubeAnim", "animPlace", "animRemove", "animLayer", "animStyle", "animSpeed", "animations");
        sw("Cube animations", "Master switch for all cube animations", () -> Settings.cubeAnim, v -> Settings.cubeAnim = v);
        sw("... when a block is placed", "The cube flies out when you place a block into it. Off by default: many quick animations can cause motion sickness",
                () -> Settings.animPlace, v -> Settings.animPlace = v);
        sw("... when a block is broken", "The cube comes back with an animation when a block is removed", () -> Settings.animRemove, v -> Settings.animRemove = v);
        sw("... when the layer changes", "Cubes fade between layers in layer mode", () -> Settings.animLayer, v -> Settings.animLayer = v);
        dd("Style", "How cubes appear and disappear", Settings.ANIM_STYLES, () -> Settings.animStyle, i -> Settings.animStyle = i);
        sl("Speed", "Higher = faster", () -> Settings.animSpeed, v -> Settings.animSpeed = (float) v, 0.25, 3, 0.25, d -> String.format(Locale.ROOT, "%.2fx", d));
        sw("Menu animations", "Pulsing origin, smooth bars and tabs", () -> Settings.animations, v -> Settings.animations = v);

        section("Interface", "tooltips", "confirmDanger", "addMode", "buildPage");
        dd("New shape opens", ADD_MODE_TIP, Settings.ADD_MODES, () -> Settings.addMode, i -> Settings.addMode = i);
        dd("Build page", BUILD_PAGE_TIP, Settings.BUILD_PAGES, () -> Settings.buildPage, i -> { Settings.buildPage = i; });
        sw("Tooltips", "Explanations like this one when the mouse rests on a control", () -> Settings.tooltips, v -> Settings.tooltips = v);
        sw("Ask before deleting", "Shows a \"Sure?\" popup before shapes, presets or blueprints are deleted", () -> Settings.confirmDanger, v -> Settings.confirmDanger = v);

        section("Keys");
        keyInfo("Open this menu", PoxShapes.keyName(PoxShapes.OPEN));
        keyInfo("Live 3D editor", PoxShapes.keyName(PoxShapes.LIVE));
        keyInfo("Show / hide shapes", PoxShapes.keyName(PoxShapes.TOGGLE));
        keyInfo("Layer mode on / off", PoxShapes.keyName(PoxShapes.LAYER_TOGGLE));
        keyInfo("Layer up / down", PoxShapes.keyName(PoxShapes.LAYER_UP) + " / " + PoxShapes.keyName(PoxShapes.LAYER_DOWN));
        keyInfo("Next unfinished layer", PoxShapes.keyName(PoxShapes.LAYER_NEXT));
        keyInfo("Mark A / B", PoxShapes.keyName(PoxShapes.MARK_A) + " / " + PoxShapes.keyName(PoxShapes.MARK_B));
        keyInfo("Wrong block check", PoxShapes.keyName(PoxShapes.CHECK_TOGGLE));
        keyInfo("Adjust shape (hold)", PoxShapes.keyName(PoxShapes.ADJUST) + " + wheel / arrows");
        keyInfo("Copy / paste properties", PoxShapes.keyName(PoxShapes.COPY_PROPS) + " / " + PoxShapes.keyName(PoxShapes.PASTE_PROPS));
        keyInfo("Guide: next / back", PoxShapes.keyName(PoxShapes.STEP_NEXT) + " / " + PoxShapes.keyName(PoxShapes.STEP_PREV));
        keyInfo("Time-lapse", PoxShapes.keyName(PoxShapes.TIMELAPSE));
        keyInfo("Build the shape now / undo", PoxShapes.keyName(PoxShapes.PLACE_REAL) + " / " + PoxShapes.keyName(PoxShapes.UNDO_REAL));
        keyInfo("Pick a guide block", "Middle mouse");
        keyInfo("In the menu", "Tab, 1-6, Ctrl+Z/Y/C/V/F");
        if (shows("Change keys", "Options > Controls > Key Binds > PoxShapes")) note("Change keys in Options > Controls > Key Binds > PoxShapes");
        endSection();

        if (widgets.size() == before) {
            gap(4);
            add(new Label(() -> "No setting matches \"" + settingsQuery.trim() + "\"", () -> TEXT_MUTED), 9);
        } else if (query().isEmpty()) {
            profilesPart();
            header("Reset");
            buttons(btn("Reset all settings", Icon.RESET, "Puts every option on this page back to its default", () -> {
                Settings.reset();
                ShapeManager.markDirty();
                ShapeManager.rebuildAll();
                ShapeManager.markAllMeshesDirty();
                rebuild();
                Stats.toast("All settings reset");
            }).confirm("Reset all settings?", "Every option goes back to its default. Your shapes stay.", "Reset"));
        }
    }

    private static boolean settingsAll;
    private static final String HUD_STYLE_TIP = "Task card: the shape, a bar and the block that comes next. Full list: every number at once "
            + "(blocks left, layer, materials, session)";
    private static final String ADD_MODE_TIP = "Gallery: all shapes as pictures, one click places the shape where you look. "
            + "Search field: type a name and sizes, e.g. \"circle 21\", Enter places it";
    private static final String BUILD_PAGE_TIP = "Choose how to build: three big tiles (everything, layer by layer, step by step). "
            + "Build hub: progress, the next missing block and all controls on one page";

    /** Settings > Basics: the few settings most players change. Everything else is under "All settings". */
    private void settingsBasics() {
        header("Seeing the guide");
        sw("Show shapes", "Shows or hides all shapes in the world  [" + PoxShapes.keyName(PoxShapes.TOGGLE) + "]", () -> Settings.showAll, v -> Settings.showAll = v);
        dd("Cube look", "Solid + edges: cubes like real blocks. See-through: transparent cubes. Edges only: just the frames",
                Settings.CUBE_STYLES, () -> Settings.cubeStyle, i -> { Settings.cubeStyle = i; ShapeManager.markAllMeshesDirty(); });
        sw("Performance mode", "For slow computers: render distance at most 64, no mini blocks, no cube animations, slower block checks",
                () -> Settings.perfMode, v -> { Settings.perfMode = v; ShapeManager.markAllMeshesDirty(); });

        header("While building");
        sw("Block counter", "The small panel on the HUD with the progress of the shape you build", () -> Settings.hud, v -> Settings.hud = v);
        dd("Block counter shows", HUD_STYLE_TIP, Settings.HUD_STYLES, () -> Settings.hudStyle, i -> Settings.hudStyle = i);
        sw("Mark wrong blocks red", "Blocks of the wrong type and blocks right next to a blueprint where nothing belongs get a red box",
                () -> Settings.markMismatch, v -> { Settings.markMismatch = v; ShapeManager.rebuildAll(); });
        sw("Placing hints", "HUD: which way to look or which side to click for stairs, logs, furnaces ...", () -> Settings.placeHints, v -> Settings.placeHints = v);
        sw("Done banner", "\"LAYER DONE\" / \"STEP DONE\" banner in the middle of the screen, sparkles for a finished shape",
                () -> Settings.doneBanner, v -> Settings.doneBanner = v);

        header("Menu");
        dd("New shape opens", ADD_MODE_TIP, Settings.ADD_MODES, () -> Settings.addMode, i -> Settings.addMode = i);
        dd("Build page", BUILD_PAGE_TIP, Settings.BUILD_PAGES, () -> Settings.buildPage, i -> Settings.buildPage = i);
        sw("Tooltips", "Explanations like this one when the mouse rests on a control", () -> Settings.tooltips, v -> Settings.tooltips = v);
        sw("Sounds", "Click sounds in the menus and editor", () -> Settings.sounds, v -> Settings.sounds = v);
        sw("Ask before deleting", "Shows a \"Sure?\" popup before shapes, presets or blueprints are deleted", () -> Settings.confirmDanger, v -> Settings.confirmDanger = v);
        gap(2);
        buttons(btn("All settings", Icon.SLIDERS, "Every setting, in groups, with a search field", () -> { settingsAll = true; SCROLL[T_SETTINGS] = 0; rebuild(); }),
                btn("Keys", Icon.KEYBOARD, "The keys of PoxShapes", () -> { tab = T_HELP; pendingJump = "Keys"; Sounds.click(); rebuild(); }));
        profilesPart();
    }

    /** Settings profiles (at the very bottom of the Settings page). */
    private void profilesPart() {
        section("Profiles");
        if (shows("Settings profiles", "Save all settings under a name and switch between them")) {
            note(Profiles.current == null ? "Save your settings as a profile, or pick a ready-made one." : "Loaded: " + Profiles.current);
            List<Btn> bl = new ArrayList<>();
            for (Profiles.Builtin b : Profiles.BUILTIN) {
                Btn bt = new Btn(b.name(), () -> { Profiles.apply(b); rebuild(); });
                bt.active(() -> b.name().equals(Profiles.current)).tip(b.desc() + "  (replaces all settings)");
                bl.add(bt);
            }
            buttons(bl.subList(0, 3).toArray(new Btn[0]));
            buttons(bl.subList(3, bl.size()).toArray(new Btn[0]));
            add(new TextInput(() -> profileName, v -> profileName = v, 32).labeled("Name", "e.g. Building").tip("Name for a new profile"), ROW);
            buttons(btn("Save as profile", Icon.SAVE, "Saves all current settings under this name", () -> {
                if (Profiles.save(profileName.isBlank() ? "My profile" : profileName)) { profileName = ""; rebuild(); }
            }));
            for (String n : Profiles.saved()) {
                Btn lab = new Btn(n, () -> { Profiles.load(n); rebuild(); });
                lab.active(() -> n.equals(Profiles.current)).tip("Load this profile (replaces all settings)");
                lab.icon(Icon.USER);
                Btn del = new Btn("", () -> { Profiles.delete(n); rebuild(); });
                del.icon(Icon.TRASH).tip("Delete this profile");
                del.confirm("Delete profile?", "The profile \"" + n + "\" is deleted. Your current settings stay.", "Delete");
                rowOf(lab, del);
            }
        }
        endSection();
    }

    // ------------------------------------------------------------------ tab: help
    private void tabHelp() {
        buttons(btn("Welcome window", Icon.CUBE, "Three ways to start", () -> client.setScreen(new WelcomeScreen(this))),
                btn("Short tour", Icon.PLAY, "Walks through the menu, one minute", () -> { startTour(); rebuild(); }));
        header("How do I ...");
        String adj = PoxShapes.keyName(PoxShapes.ADJUST);
        answer("build a circle, dome or roof?", "Shapes > New shape, then click a picture. The shape appears where you look. Hold " + adj
                + ": the mouse wheel changes its size, the arrow keys move it.", "New shape...", Icon.PLUS, this::newShape);
        answer("copy something I built?", "Blueprints > Copy a build. Click one corner at the bottom and the opposite one at the top, give it a name. "
                + "After that you can place it as often as you like.", "Copy a build...", Icon.SELECT, CopyBuild::start);
        answer("place a blueprint exactly?", "Blueprints > Place it puts it in front of you; hold " + adj + " and use the arrow keys to move it. "
                + "In the live editor (tool Blueprint) you see it before you click.", "Live editor...", Icon.BRUSH, this::openLive);
        answer("see only one layer?", "Build > Layer by layer. " + PoxShapes.keyName(PoxShapes.LAYER_UP) + " and " + PoxShapes.keyName(PoxShapes.LAYER_DOWN) + " go up and down.", null, null, null);
        answer("build a big blueprint in parts?", "Edit shape > Build a part, or \"Part\" in the material list. The rest is hidden and its blocks are not counted; it stays one blueprint, "
                + "\"Next part\" goes on with the other half.", null, null, null);
        answer("draw a path, a wall or a bridge?", "Paths & walls, then left click sets points on the ground and pulls them. Right click on the line splits off another way or changes a point or a bridge. "
                + "On steep mountains the way winds up by itself.", null, null, null);
        answer("use a file from the internet?", "Put .litematic, .schem or .nbt files into .minecraft/schematics, then Blueprints > Import a schematic. "
                + ".pxbp files go into the blueprint folder.", null, null, null);
        answer("hide the guides for a while?", "Shapes > Show shapes, or the eye in the quick menu.", null, null, null);
        answer("take something back?", "Ctrl+Z, in this menu and in the live editor.", null, null, null);
        header("What the colours mean");
        add(new Info("Blue cubes", () -> "blocks to place", () -> ACCENT_LIGHT), 9);
        add(new Info("Red", () -> "wrong block, or it has to go", () -> DANGER), 9);
        add(new Info("Orange", () -> "right block, turned wrong", () -> CONFLICT), 9);
        add(new Info("White frame", () -> "two shapes share this block", () -> WHITE), 9);
        header("Keys");
        record K(String label, net.minecraft.client.option.KeyBinding key) {}
        List<K> all = List.of(new K("This menu", PoxShapes.OPEN), new K("Quick menu (hold)", PoxShapes.RADIAL), new K("Size and move (hold)", PoxShapes.ADJUST),
                new K("Layer or step up", PoxShapes.LAYER_UP), new K("Layer or step down", PoxShapes.LAYER_DOWN), new K("Next unfinished layer", PoxShapes.LAYER_NEXT),
                new K("Live editor", PoxShapes.LIVE), new K("Show / hide shapes", PoxShapes.TOGGLE), new K("Layer mode on / off", PoxShapes.LAYER_TOGGLE),
                new K("Material list", PoxShapes.MATERIALS), new K("Beam to the next problem", PoxShapes.NEXT_PROBLEM), new K("Focus on one block", PoxShapes.FOCUS),
                new K("Wrong block check", PoxShapes.CHECK_TOGGLE), new K("Top-down planner", PoxShapes.PLANNER), new K("Surface guide", PoxShapes.SURFACE),
                new K("Path point", PoxShapes.PATH_POINT), new K("Light levels", PoxShapes.LIGHT), new K("Mark A", PoxShapes.MARK_A), new K("Mark B", PoxShapes.MARK_B),
                new K("Copy properties", PoxShapes.COPY_PROPS), new K("Paste properties", PoxShapes.PASTE_PROPS), new K("Guide: next step", PoxShapes.STEP_NEXT),
                new K("Guide: step back", PoxShapes.STEP_PREV), new K("Take a code from the chat", PoxShapes.IMPORT_CODE), new K("Time-lapse", PoxShapes.TIMELAPSE),
                new K("Creative: build it now", PoxShapes.PLACE_REAL), new K("Creative: undo it", PoxShapes.UNDO_REAL));
        for (K k : all) if (!k.key.isUnbound()) add(new Info(k.label, () -> PoxShapes.keyName(k.key), () -> ACCENT_LIGHT), 9);
        add(new Info("Pick a guide block", () -> "Middle mouse", () -> ACCENT_LIGHT), 9);
        buttons(btn("Change keys...", Icon.KEYBOARD, "Minecraft's list of all keys (PoxShapes has its own part in it)",
                () -> client.setScreen(new net.minecraft.client.gui.screen.option.KeybindsScreen(this, client.options))));
        if (fold("help:unbound", "Without a key", false)) for (K k : all) if (k.key.isUnbound()) add(new Info(k.label, () -> "not set", () -> TEXT_MUTED), 9);
    }

    /** A question that opens its answer, with a button that goes there. */
    private void answer(String question, String text, String button, Icon icon, Runnable go) {
        boolean open = fold("help:" + question, "... " + question, false);
        if (widgets.get(widgets.size() - 1) instanceof FoldHeader f) f.quiet();
        if (!open) return;
        note(text, TEXT);
        if (button != null) buttons(btn(button, icon, null, go).accent());
    }

    private void keyInfo(String label, String key) {
        if (!shows(label, key)) return;
        add(new Info(label, () -> key, () -> ACCENT_LIGHT), 9);
    }

    /** Rebuild while the search field keeps typing. */
    private void rebuildKeepFocus() {
        TextInput old = searchBox;
        String buf = old == null ? "" : old.buf;
        boolean typing = old != null && old.editing;
        if (old != null) old.editing = false;   // don't commit through blurAll
        rebuild();
        if (typing && searchBox != null) { searchBox.editing = true; searchBox.buf = buf; }
    }

    /** A way of building: small picture, name, one sentence, "Use" / "In use". */
    private static final class ModeTile extends W {
        final int kind; final String title, text; final BooleanSupplier on; final Runnable use;
        ModeTile(int kind, String title, String text, BooleanSupplier on, Runnable use) { this.kind = kind; this.title = title; this.text = text; this.on = on; this.use = use; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            boolean act = on.getAsBoolean();
            Ui.box(c, x, y, w, h - 2, a(act ? PANEL_LIGHT : hover ? ROW_HOVER : PANEL), a(act ? ACCENT : PANEL_BORDER));
            // picture: 7 x 4 cubes, the shown ones in colour
            int gx = x + 6, gy = y + 6;
            Ui.box(c, gx - 2, gy - 2, 7 * 5 + 3, 4 * 5 + 3 + 2, a(INPUT_BG), a(PANEL_BORDER));
            for (int r = 0; r < 4; r++) for (int q = 0; q < 7; q++) {
                int col = kind == 0 ? ACCENT : kind == 1 ? (r == 2 ? ACCENT : 0x2A3550) : (r == 3 && q < 3 ? GOOD : r == 3 && q < 6 ? ACCENT : 0x2A3550);
                c.fill(gx + q * 5, gy + 1 + r * 5, gx + q * 5 + 4, gy + 1 + r * 5 + 4, a(col));
            }
            int tx = x + 50, bw = act ? 50 : 30, textW = w - 50 - bw - 10;
            Ui.text(c, title, tx, y + 5, WHITE);
            List<String> lines = Ui.wrap(text, textW);
            for (int i = 0; i < Math.min(2, lines.size()); i++) Ui.text(c, lines.get(i), tx, y + 16 + i * 9, TEXT_DIM);
            int bx = x + w - bw - 5, by = y + (h - 2 - 14) / 2;
            if (act) {
                Ui.box(c, bx, by, bw, 14, a(0x0F3D2E), a(GOOD));
                Ui.icon(c, Icon.CHECK, bx + 3, by + 2, 9, WHITE, WHITE);
                Ui.text(c, "In use", bx + 14, by + 3, WHITE);
            } else {
                Ui.box(c, bx, by, bw, 14, a(hover ? ROW_HOVER : PANEL_LIGHT), a(hover ? ACCENT : PANEL_BORDER));
                Ui.textCentered(c, "Use", bx + bw / 2, by + 3, hover ? WHITE : TEXT);
            }
        }
        @Override public boolean click(double mx, double my, int b) { Sounds.click(); use.run(); return true; }
    }

    /** Progress of a shape: big number, "of N blocks", layers done, bar. */
    private static final class ProgressBox extends W {
        final Shape s;
        ProgressBox(Shape s) { this.s = s; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.box(c, x, y, w, h - 2, a(INPUT_BG), a(PANEL_BORDER));
            int placed = s.rt.placed(), total = Math.max(1, s.rt.total);
            String big = Ui.num(placed);
            c.getMatrices().push();
            c.getMatrices().translate(x + 6, y + 5, 0);
            c.getMatrices().scale(2f, 2f, 1f);
            Ui.text(c, big, 0, 0, WHITE);
            c.getMatrices().pop();
            Ui.text(c, "of " + Ui.num(s.rt.total) + " blocks", x + 10 + Ui.width(big) * 2, y + 12, TEXT_DIM);
            int[][] d = Stats.layers(s);
            int done = 0;
            for (int[] r : d) if (r[2] == 0) done++;
            Ui.textRight(c, done + " of " + d.length + " layers", x + w - 6, y + 5, TEXT_DIM);
            Ui.textRight(c, (int) (100.0 * placed / total) + "%", x + w - 6, y + 15, placed >= total ? GOOD : ACCENT_LIGHT);
            int bw = w - 12;
            c.fill(x + 6, y + h - 9, x + 6 + bw, y + h - 5, a(PANEL_LIGHT));
            int fw = Math.round(bw * Math.min(1f, placed / (float) total));
            if (fw > 0) c.fill(x + 6, y + h - 9, x + 6 + fw, y + h - 5, a(GOOD));
        }
    }

    /** Material row: click focuses on that block type. */
    private static final class MatRow extends W {
        final String name; final Supplier<String> value; final Object block;
        MatRow(String name, Supplier<String> value, Object block) { this.name = name; this.value = value; this.block = block; }
        boolean isFocus() {
            return block instanceof net.minecraft.block.Block b && Focus.has(b);
        }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            boolean f = isFocus();
            if (f) c.fill(x - 3, y, x + w + 3, y + h, a(SELECTED));
            else if (hover) c.fill(x - 3, y, x + w + 3, y + h, a(ROW_HOVER));
            Ui.icon(c, Icon.FILTER, x, y + 1, 10, f ? WHITE : TEXT_MUTED, f ? ACCENT : TEXT_MUTED);
            String v = value.get();
            Ui.text(c, Ui.fit(name, w - 16 - Ui.width(v) - 6), x + 14, y + 2, hover || f ? WHITE : TEXT);
            Ui.textRight(c, v, x + w, y + 2, "done".equals(v) ? GOOD : TEXT_DIM);
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my) || !(block instanceof net.minecraft.block.Block bl)) return false;
            Focus.choose(isFocus() ? null : bl);
            Sounds.click();
            return true;
        }
    }

    /** CAPS header of a settings section; the reset icon appears when a value differs from the default. */
    private final class SectionHeader extends W {
        final String name; final String[] keys;
        SectionHeader(String name, String[] keys) { this.name = name; this.keys = keys; }
        boolean canReset() { return keys.length > 0 && !Settings.isDefault(keys); }
        boolean overReset(double mx, double my) { return canReset() && mx >= x + w - 12 && mx < x + w && my >= y - 2 && my < y + 11; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.header(c, name, x, y + 1, w);
            if (canReset()) {
                boolean hv = overReset(mx, my);
                Ui.icon(c, Icon.RESET, x + w - 10, y, 9, hv ? WHITE : TEXT_DIM, hv ? WHITE : TEXT_DIM);
            }
        }
        @Override public boolean click(double mx, double my, int b) {
            if (!overReset(mx, my)) return false;
            Settings.reset(keys);
            ShapeManager.markDirty();
            ShapeManager.rebuildAll();
            ShapeManager.markAllMeshesDirty();
            Sounds.click();
            Stats.toast(name + ": back to defaults");
            rebuild();
            return true;
        }
        @Override public Object hoverId(double mx, double my) { return overReset(mx, my) ? this : null; }
        { tip = null; }
    }

    // ------------------------------------------------------------------ "Sure?" popup
    private void ask(String title, String risk, String actionLabel, Runnable action) {
        popTitle = title;
        popRisk = risk;
        popAction = action;
        popCancel = new Btn("Cancel", this::closePopup);
        popOk = new Btn(actionLabel, () -> { Runnable r = popAction; closePopup(); r.run(); rebuild(); });
        popOk.danger();
    }

    private void closePopup() { popTitle = null; popAction = null; }

    private boolean popupOpen() { return popTitle != null; }

    private void renderPopup(DrawContext c, int mx, int my) {
        c.getMatrices().push();
        c.getMatrices().translate(0f, 0f, 300f);
        c.fill(0, 0, width, height, a(BG, 0x90));
        int w = Math.min(pw - 24, 230);
        List<String> lines = Ui.wrap(popRisk, w - 16);
        int h = 18 + 8 + lines.size() * 10 + 6 + ROW + 8;
        int x = px + (pw - w) / 2, y = py + Math.max(40, (ph - h) / 2);
        Ui.box(c, x, y, w, h, a(PANEL), a(DANGER));
        Ui.icon(c, Icon.WARN, x + 6, y + 4, 11, DANGER, PANEL);
        Ui.text(c, Ui.fit(popTitle, w - 30), x + 21, y + 6, WHITE);
        c.fill(x + 1, y + 18, x + w - 1, y + 19, a(PANEL_BORDER));
        for (int i = 0; i < lines.size(); i++) Ui.text(c, lines.get(i), x + 8, y + 26 + i * 10, CONFLICT);
        int by = y + h - ROW - 8, bw = (w - 16 - 4) / 2;
        popCancel.at(x + 8, by, bw, ROW);
        popOk.at(x + 8 + bw + 4, by, w - 16 - bw - 4, ROW);
        popCancel.render(c, mx, my, popCancel.over(mx, my));
        popOk.render(c, mx, my, popOk.over(mx, my));
        c.getMatrices().pop();
    }

    // ------------------------------------------------------------------ rendering
    /** Tab x positions and widths; inactive tabs drop their label when space is short. Returns {x, w, showLabel} per tab. */
    private int[] tabLayout() {
        int n = TABS.length, gapW = 2, avail = pw - 12 - (n - 1) * gapW;
        int[] full = new int[n], small = new int[n];
        int sumFull = 0;
        for (int i = 0; i < n; i++) { full[i] = Ui.width(TABS[i]) + 11 + 4 + 12; small[i] = 26; sumFull += full[i]; }
        boolean[] label = new boolean[n];
        int[] nat = new int[n];
        int sum = 0;
        for (int i = 0; i < n; i++) {
            label[i] = sumFull <= avail || i == tab;
            nat[i] = label[i] ? full[i] : small[i];
            sum += nat[i];
        }
        int[] out = new int[3 * n];
        int x = px + 6;
        for (int i = 0; i < n; i++) {
            int w = i == n - 1 ? px + pw - 6 - x : Math.round(nat[i] * avail / (float) sum);
            out[3 * i] = x; out[3 * i + 1] = w; out[3 * i + 2] = label[i] ? 1 : 0;
            x += w + gapW;
        }
        return out;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // keep the world visible on the right
    }

    /** Moves the widgets to their scrolled position (no matrix tricks, so clipping stays exact). */
    private void place() {
        double maxScroll = Math.max(0, contentH - ch);
        SCROLL[tab] = Math.max(0, Math.min(maxScroll, SCROLL[tab]));
        int sc = (int) SCROLL[tab];
        for (W w : widgets) w.y = w.baseY - sc;
    }

    private boolean inContent(double mx, double my) {
        return mx >= px + side && mx < px + pw && my >= cy && my < cy + ch;
    }

    private void closeDropdown() {
        if (openDD != null) openDD.open = false;
        openDD = null;
    }

    private void disarm() {
        for (W w : widgets) w.armed = false;
        wheelTarget = null;
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        Shape s = ShapeManager.selected();
        if (s != builtFor || (s != null && s.type != builtType) || builtCount != ShapeManager.shapes.size()) rebuild();
        place();
        Dropdown.viewTop = 4;
        Dropdown.viewBottom = height - 4;
        boolean pop = popupOpen();
        int fmx = pop ? -1000 : mx, fmy = pop ? -1000 : my;   // nothing below the popup reacts

        // panel
        Ui.box(c, px, py, pw, ph, a(PANEL, 0xF4), a(PANEL_BORDER));

        // title bar
        c.fill(px + 1, py, px + pw - 1, py + 1, a(ACCENT));
        c.fill(px + 1, py + TITLE_H - 1, px + pw - 1, py + TITLE_H, a(PANEL_BORDER));
        Ui.icon(c, Icon.CUBE, px + 7, py + (TITLE_H - 13) / 2, 13, WHITE, ACCENT);
        Ui.text(c, "PoxShapes", px + 24, py + 8, WHITE);
        Ui.text(c, "building guides", px + 24 + Ui.width("PoxShapes") + 8, py + 8, TEXT_DIM);

        boolean overlayHover = openDD != null && openDD.overOverlay(fmx, fmy);
        Object hover = null;
        W hovered = null;
        for (W w : fixed) {
            boolean hv = !overlayHover && w.over(fmx, fmy);
            if (hv) { hovered = w; hover = w; }
            w.render(c, fmx, fmy, hv);
        }
        if (!pinned.isEmpty()) c.fill(px + side + 1, py + ph - STATUS_H - ROW - 8, px + pw - 1, py + ph - STATUS_H - ROW - 7, a(PANEL_BORDER));
        for (W w : pinned) {
            boolean hv = !overlayHover && !pop && w.over(fmx, fmy);
            if (hv) { hovered = w; hover = w; }
            w.render(c, fmx, fmy, hv);
        }

        // sidebar: groups with named entries (icons only on small windows)
        int navHover = -1;
        c.fill(px + side, py + TITLE_H, px + side + 1, py + ph - STATUS_H, a(PANEL_BORDER));
        String grp = null;
        for (int i = 0; i < NAVS.length; i++) {
            Nav n = NAVS[i];
            int[] nr = navRect(i);
            if (!n.group.isEmpty() && !n.group.equals(grp)) {
                grp = n.group;
                if (navNames) Ui.text(c, grp, nr[0] + 7, nr[1] - 10, TEXT_MUTED);
                else if (i > 0) c.fill(nr[0] + 4, nr[1] - 4, nr[0] + nr[2] - 4, nr[1] - 3, a(PANEL_BORDER));
            }
            boolean hv = !overlayHover && fmx >= nr[0] && fmx < nr[0] + nr[2] && fmy >= nr[1] && fmy < nr[1] + nr[3];
            if (hv) { hover = "nav" + i; navHover = i; }
            boolean act = i == nav;
            if (act || hv) c.fill(nr[0], nr[1], nr[0] + nr[2], nr[1] + nr[3], a(act ? SELECTED : ROW_HOVER));
            if (act) c.fill(nr[0], nr[1], nr[0] + 2, nr[1] + nr[3], a(ACCENT));
            int col = act ? WHITE : hv ? TEXT : TEXT_DIM;
            if (side > 24) {
                Ui.icon(c, n.icon, nr[0] + 7, nr[1] + 2, 10, col, act ? ACCENT_LIGHT : col);
                Ui.text(c, Ui.fit(n.label, nr[2] - 24), nr[0] + 21, nr[1] + 3, col);
            } else Ui.iconIn(c, n.icon, nr[0], nr[1], nr[2], nr[3], 10, col, act ? ACCENT_LIGHT : col);
        }

        // content
        boolean inC = inContent(fmx, fmy) && !overlayHover;
        c.enableScissor(px + side + 1, cy, px + pw - 1, cy + ch);
        for (W w : widgets) {
            if (w.y + w.h < cy - 4 || w.y > cy + ch + 4) continue;
            boolean hv = inC && w.over(fmx, fmy);
            if (hv) { hovered = w; Object id = w.hoverId(fmx, fmy); if (id != null) hover = id; }
            w.render(c, fmx, fmy, hv);
        }
        c.disableScissor();

        // scrollbar (2 px)
        double maxScroll = Math.max(0, contentH - ch);
        if (maxScroll > 0) {
            int th = Math.max(10, (int) (ch * (ch / (double) contentH)));
            int tyy = cy + (int) ((ch - th) * (SCROLL[tab] / maxScroll));
            c.fill(px + pw - 4, tyy, px + pw - 2, tyy + th, a(LINE_A));
        }

        // status bar
        int sy = py + ph - STATUS_H;
        c.fill(px + 1, sy, px + pw - 1, sy + 1, a(PANEL_BORDER));
        boolean toast = Stats.toast != null && System.currentTimeMillis() < Stats.toastUntil;
        String right = hovered instanceof Num || hovered instanceof Slider ? "Click, then scroll to fine-tune" : ShapeManager.shapes.size() + (ShapeManager.shapes.size() == 1 ? " shape" : " shapes");
        int rw = Ui.width(right);
        Ui.textRight(c, right, px + pw - 8, sy + 5, TEXT_MUTED);
        if (navHover >= 0 && !toast) {
            // what the entry under the mouse is for
            Ui.text(c, Ui.fit(NAVS[navHover].label + ": " + NAVS[navHover].tip, pw - 24 - rw), px + 8, sy + 5, ACCENT_LIGHT);
        } else if (toast) {
            Ui.icon(c, Icon.CHECK, px + 7, sy + 3, 10, GOOD, GOOD);
            Ui.text(c, Ui.fit(Stats.toast, pw - 32 - rw), px + 20, sy + 5, GOOD);
        } else if (s != null) {
            Ui.pill(c, px + 8, sy + 5, 6, 6, a(s.visible ? s.color : TEXT_MUTED));
            String st = s.name + "  " + Ui.num(s.rt.placed()) + " / " + Ui.num(s.rt.total);
            Ui.text(c, Ui.fit(st, pw - 36 - rw), px + 18, sy + 5, TEXT_DIM);
        } else {
            Ui.text(c, "No shape selected", px + 8, sy + 5, TEXT_MUTED);
        }

        // open dropdown list on top of everything
        if (openDD != null && openDD.open) {
            c.getMatrices().push();
            c.getMatrices().translate(0f, 0f, 200f);
            openDD.renderOverlay(c, mx, my);
            c.getMatrices().pop();
            if (overlayHover) { int r = openDD.rowAt(my); hover = r < 0 ? null : "dd" + r; hovered = null; }
        } else openDD = null;

        // tooltip after 450 ms
        if (hovered != tipWidget) { tipWidget = hovered; tipSince = System.currentTimeMillis(); }
        String tipText = hovered == null ? null : hovered.tip;
        if (hovered == null) {
            if (side <= 24 && navHover >= 0) tipText = NAVS[navHover].label + "\n" + NAVS[navHover].tip;
            if (tipText != null && tipWidget == null && !String.valueOf(hover).equals(String.valueOf(lastHover))) tipSince = System.currentTimeMillis();
        }
        if (Settings.tooltips && tipText != null && !pop && (openDD == null || !openDD.open) && System.currentTimeMillis() - tipSince >= 450) {
            drawTooltip(c, tipText, mx, my);
        }

        if (tour >= 0 && !pop) renderTour(c, mx, my);
        if (pop) renderPopup(c, mx, my);
        else if (hover != null && !hover.equals(lastHover)) Sounds.hover();
        lastHover = hover;
    }

    private void drawTooltip(DrawContext c, String text, int mx, int my) {
        List<String> lines = Ui.wrap(text, 190);
        int tw = 0;
        for (String l : lines) tw = Math.max(tw, Ui.width(l));
        int w = tw + 8, h = lines.size() * 10 + 6;
        int x = mx + 10, y = my + 12;
        if (x + w > width - 2) x = mx - w - 4;
        if (y + h > height - 2) y = my - h - 4;
        x = Math.max(2, x); y = Math.max(2, y);
        c.getMatrices().push();
        c.getMatrices().translate(0f, 0f, 250f);
        Ui.box(c, x, y, w, h, a(PANEL), a(PANEL_BORDER));
        for (int i = 0; i < lines.size(); i++) Ui.text(c, lines.get(i), x + 4, y + 4 + i * 10, i == 0 ? TEXT : TEXT_DIM);
        c.getMatrices().pop();
    }

    // ------------------------------------------------------------------ input
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        place();
        tipSince = System.currentTimeMillis() + 100000;   // no tooltip right after a click
        if (popupOpen()) {
            if (popOk.over(mx, my)) popOk.click(mx, my, button);
            else if (popCancel.over(mx, my)) popCancel.click(mx, my, button);
            return true;
        }
        // an open dropdown takes the click
        if (openDD != null && openDD.open) {
            Dropdown dd = openDD;
            if (dd.overOverlay(mx, my)) dd.clickOverlay(mx, my);
            else if (!(dd.over(mx, my) && dd.click(mx, my, button))) dd.open = false;
            if (!dd.open) openDD = null;
            return true;
        }
        if (tour >= 0 && clickTour(mx, my)) return true;
        for (W w : fixed) if (w.over(mx, my) && w.click(mx, my, button)) return true;
        for (W w : pinned) if (w.over(mx, my) && w.click(mx, my, button)) return true;
        for (int i = 0; i < NAVS.length; i++) {
            int[] nr = navRect(i);
            if (mx >= nr[0] && mx < nr[0] + nr[2] && my >= nr[1] && my < nr[1] + nr[3]) { showNav(i); return true; }
        }
        boolean inC = inContent(mx, my);
        W handled = null;
        for (W w : new ArrayList<>(widgets)) {
            if (inC && handled == null && w.over(mx, my)) {
                if (w.click(mx, my, button)) handled = w;
            } else if (w.focused() && !w.over(mx, my)) {
                w.blur();
            }
        }
        disarm();
        if (handled != null) {
            if (handled instanceof Dropdown dd && dd.open) openDD = dd;
            if (handled instanceof Num || handled instanceof Slider || handled instanceof BlueprintView.Preview) { handled.armed = true; wheelTarget = handled; }
            return true;
        }
        return mx >= px && mx < px + pw && my >= py && my < py + ph;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (popupOpen()) return true;
        place();
        for (W w : widgets) w.drag(mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        for (W w : widgets) w.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmount, double vAmount) {
        if (popupOpen()) return true;
        place();
        if (openDD != null && openDD.open) { openDD.scrollOverlay(vAmount); return true; }
        if (!inContent(mx, my)) return false;
        // the wheel only changes a value after that control was clicked
        if (wheelTarget != null && wheelTarget.over(mx, my) && wheelTarget.scroll(mx, my, vAmount)) return true;
        for (W w : widgets) if ((w instanceof ListBox || w instanceof LayerList) && w.over(mx, my) && w.scroll(mx, my, vAmount)) return true;
        disarm();
        SCROLL[tab] -= vAmount * 14;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (popupOpen()) {
            if (key == 256) { closePopup(); Sounds.click(); }
            else if (key == 257 || key == 335) popOk.click(popOk.x + 1, popOk.y + 1, 0);
            return true;
        }
        if (key == 256 && openDD != null) { closeDropdown(); return true; }
        for (W w : widgets) if (w.focused() && w.key(key, mods)) return true;
        if (key == 256) { close(); return true; }
        if (Screen.hasControlDown()) {
            if (key == 70 && searchBox != null) { searchBox.focus(); return true; }                                     // Ctrl+F
            if (key == 90 && Screen.hasShiftDown() || key == 89) { History.redo(); Sounds.click(); rebuild(); return true; } // Ctrl+Shift+Z / Ctrl+Y
            if (key == 90) { History.undo(); Sounds.click(); rebuild(); return true; }                                    // Ctrl+Z
            if (key == 67) { ShapeManager.copyToClipboard(false); Sounds.click(); return true; }                          // Ctrl+C
            if (key == 86) { ShapeManager.pasteFromClipboard(); Sounds.click(); rebuild(); return true; }                 // Ctrl+V
        }
        if (PoxShapes.OPEN.matchesKey(key, scan)) { close(); return true; }
        if (key >= 49 && key < 58 && mods == 0) { showTab(key - 49); return true; }                         // 1-9
        if (key == 258) { // tab key cycles tabs
            showTab(Math.floorMod(tab + (Screen.hasShiftDown() ? -1 : 1), TABS.length));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (popupOpen()) return true;
        for (W w : widgets) if (w.focused() && w.chr(chr)) return true;
        return super.charTyped(chr, mods);
    }
}
