package dev.poxshapes.ui;

import dev.poxshapes.Palettes;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.render.LiveRender;
import dev.poxshapes.route.Route;
import dev.poxshapes.route.RouteMaker;
import dev.poxshapes.route.RouteStyles;
import dev.poxshapes.route.Routes;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import static dev.poxshapes.ui.Theme.*;
import static dev.poxshapes.ui.Widgets.*;

/**
 * The live editor's Path tool: left click sets points on the ground and pulls points or the line itself, right click on a
 * point or a bridge opens its menu; the box on the left says what it becomes
 * (path, road, wall, fence, river, bridge, railway, tunnel, a row of builds). Everything is shown right away.
 */
final class PathTool {
    private final LiveEditorScreen ed;
    /** Folded out parts of the box (kept while the game runs). */
    private static final Set<String> open = new HashSet<>();
    private static String openRole = "";

    PathTool(LiveEditorScreen ed) { this.ed = ed; }

    // ================================================================== changes with undo
    private String mergeKey;
    private long mergeUntil;

    private void push(Routes.State before) {
        Routes.State after = Routes.state();
        if (before.equals(after)) return;
        LiveEditorScreen.pushUndo(() -> { Routes.restore(before); ed.buildPanel(); }, () -> {
            Routes.restore(after);
            ed.buildPanel();
            return () -> { Routes.restore(before); ed.buildPanel(); };
        });
    }

    private void change(Consumer<Route> c) {
        Routes.State b = Routes.state();
        Routes.edit(c);
        push(b);
    }

    /** Sliders: many small changes in a row are one step to undo. */
    private void slide(String key, Consumer<Route> c) {
        long now = System.currentTimeMillis();
        boolean same = key.equals(mergeKey) && now < mergeUntil;
        Routes.State b = same ? null : Routes.state();
        Routes.drag(c);
        if (!same) {
            Routes.State before = b;
            LiveEditorScreen.pushUndo(() -> { Routes.restore(before); ed.buildPanel(); }, null);
        }
        mergeKey = key;
        mergeUntil = now + 1500;
    }

    // ================================================================== mouse
    /** Pulled point (-1 none), the button that holds it, what undo brings back. */
    private int held = -1, heldButton = -1;
    private Routes.State before;
    /** The line under the cursor (0 = the drawn one, 1 ... = a branch), where a new point would go into it, and the place on it. */
    private int lineNo, lineAt = -1;
    private double lineWhere;
    /** The next click on the line says where a way splits off. */
    private boolean picking;
    private int[] aim;

    boolean dragging() { return held >= 0; }

    /** Every frame: what is under the cursor. */
    void hover(double mx, double my, boolean off) {
        Routes.toolOpen = true;
        Route r = Routes.current();
        if (menuOpen) {          // the menu belongs to one place: that one stays marked
            Routes.hot = menuPoint;
            Routes.hotLine = menuPlace;
            aim = null;
            return;
        }
        if (held >= 0) {
            Routes.hot = held;
            Routes.hotLine = null;
            Route.P now = r.at(held);
            int[] h = ed.groundAt(mx, my, now != null ? now.y : 0);
            LiveRender.target = h;
            LiveRender.targetColor = 0x22D3EE;
            if (h != null && isStart(held)) {        // the place where it splits off runs along the line
                Route.Branch b = r.branches.get(held / Route.LINE - 1);
                RouteMaker.Line on = Routes.result() == null ? null : Routes.result().line(b.on);
                if (on == null) return;
                double at = on.where(on.nearest(h[0], h[2]));
                if (Math.abs(at - b.at) > 0.002) { int no = held / Route.LINE - 1; Routes.drag(x -> x.branches.get(no).at = at); }
            } else if (h != null && now != null) {
                boolean keepHeight = freeHeight(r) && Math.abs(now.y - h[1]) <= 24 && lifted.contains(held);
                if (now.x != h[0] || now.z != h[2] || !keepHeight && now.y != h[1]) {
                    int i = held;
                    Routes.drag(x -> { Route.P q = x.at(i); q.x = h[0]; q.z = h[2]; if (!keepHeight) q.y = h[1]; });
                }
            }
            return;
        }
        Routes.hot = off ? -1 : pointAt(r, mx, my);
        Routes.hotLine = null;
        lineAt = -1;
        aim = null;
        if (off || Routes.hot >= 0) return;
        findLine(r, mx, my, 6);
        if (lineAt >= 0) return;
        List<Route.P> l = r.line(Routes.line);
        aim = ed.groundAt(mx, my, Routes.split != null ? Routes.split.place()[1] : l.isEmpty() ? Double.NaN : l.get(l.size() - 1).y);
        LiveRender.target = aim;
        LiveRender.targetColor = 0x22D3EE;
    }

    /** Points whose height was set with the wheel: pulling them sideways keeps it. */
    private final Set<Integer> lifted = new HashSet<>();

    /** The points' own height matters (bridges, tunnels, "Height follows the points"). */
    private static boolean freeHeight(Route r) {
        RouteStyles.Kind k = r.kind();
        return k == RouteStyles.Kind.BRIDGE || k == RouteStyles.Kind.TUNNEL || RouteStyles.opt("height").fits(k) && r.i("height") == 2;
    }

    /** The first point of a branch: the place where it splits off. */
    private static boolean isStart(int ref) { return ref >= Route.LINE && ref % Route.LINE == 0; }

    private int pointAt(Route r, double mx, double my) {
        int hit = -1;
        double best = 11;
        for (int no = 0; no < r.lines(); no++) for (int i = 0; i < r.line(no).size(); i++) {
            Route.P p = r.line(no).get(i);
            for (double up : new double[]{1.1, 1.7}) {
                double[] s = ed.toScreen(p.x + 0.5, p.y + up, p.z + 0.5);
                if (s == null) continue;
                double d = Math.hypot(s[0] - mx, s[1] - my) + (no > 0 && i == 0 ? 3 : 0);
                if (d < best) { best = d; hit = Route.ref(no, i); }
            }
        }
        return hit;
    }

    private void findLine(Route r, double mx, double my, double near) {
        RouteMaker.Result res = Routes.result();
        if (res == null || res.line.size() < 2) return;
        double best = near;
        for (RouteMaker.Line l : res.lines) {
            if (l.no >= r.lines()) continue;
            double[] prev = null;
            for (int i = 0; i < l.points.size(); i++) {
                double[] q = l.points.get(i), s = ed.toScreen(q[0] + 0.5, q[1] + 1.12, q[2] + 0.5);
                if (s != null && prev != null) {
                    double d = LiveEditorScreen.segDist(mx, my, prev[0], prev[1], s[0], s[1]);
                    if (d < best) {
                        best = d;
                        lineNo = l.no;
                        lineWhere = l.where(i);
                        lineAt = Math.min((int) lineWhere + 1, r.line(l.no).size() - (r.ring(l.no) ? 0 : 1));
                        Routes.hotLine = q;
                    }
                }
                prev = s;
            }
        }
    }

    /** Left button: set a point, pull a point or the line. Right button: the menu of a point or a bridge. @return true when the click was used */
    boolean press(int button, double mx, double my) {
        Route r = Routes.current();
        if (button == 1) {
            if (!dev.poxshapes.Settings.liveCreative) return false;      // the right button turns the view: the menu opens when it is let go
            context(mx, my);
            return true;
        }
        if (button != 0) return false;
        hover(mx, my, false);
        if (Routes.shape() != null && Routes.shape().locked) { ed.say("This one is locked", CONFLICT); return true; }
        before = Routes.state();
        boolean onLine = lineAt >= 0 && Routes.hotLine != null;
        if (picking || Screen.hasControlDown() && Routes.split == null) {
            if (Routes.hot < 0 && !onLine) {
                if (picking) { ed.say("Click on the line: there the new way starts", CONFLICT); return true; }
            } else { splitOff(Routes.hot); return true; }
        }
        if (Routes.split != null) { addBranch(onLine); heldButton = button; return true; }
        if (Routes.hot >= 0) { held = Routes.hot; heldButton = button; Sounds.click(); return true; }
        if (onLine && Routes.line > 0 && lineNo != Routes.line) {       // a branch ends on another line
            int no = Routes.line;
            double[] q = Routes.hotLine;
            Routes.edit(x -> x.insert(no, x.line(no).size(), at(q)));
            Routes.line = 0;
            lifted.clear();
            push(before);
            before = null;
            Sounds.layerDone();
            ed.say("Joined");
            ed.buildPanel();
            return true;
        }
        if (onLine) {
            int no = lineNo, at = lineAt;
            double[] q = Routes.hotLine;
            Routes.edit(x -> x.insert(no, at, at(q)));
            lifted.clear();
            held = Route.ref(no, at);
            heldButton = button;
            Sounds.click();
            ed.buildPanel();
            return true;
        }
        if (aim == null) { ed.say("Aim at the ground", CONFLICT); return true; }
        int[] h = aim;
        int no = Routes.line;
        Routes.edit(x -> x.insert(no, x.line(no).size(), new Route.P(h[0], h[1], h[2])));
        held = Route.ref(no, r.line(no).size() - 1);
        heldButton = button;
        Sounds.click();
        if (r.points.size() == 1) ed.say("Now the next point");
        ed.buildPanel();
        return true;
    }

    private static Route.P at(double[] q) { return new Route.P(Math.round(q[0]), Math.round(q[1]), Math.round(q[2])); }

    // ================================================================== ways that split off
    /** What splits off: "path", "wall", "river" ... */
    private static String what() {
        return switch (Routes.current().kind()) { case PATH -> "path"; case ROAD -> "road"; case WALL -> "wall"; case FENCE -> "fence"; case RIVER -> "river"; case BRIDGE -> "bridge"; case RAIL -> "track"; case TUNNEL -> "tunnel"; default -> "row"; };
    }

    /** A new way starts at this point (-1: at the place on the line); the next click says where it goes. */
    private void splitOff(int point) {
        Route r = Routes.current();
        picking = false;
        if (Routes.result() == null) { ed.say("The line needs two points first", CONFLICT); return; }
        if (point >= 0) {
            int no = point / Route.LINE, i = point % Route.LINE;
            Route.P p = r.at(point);
            if (isStart(point)) { Route.Branch b = r.branches.get(no - 1); Routes.split = new Routes.Split(b.on, b.at, new double[]{p.x, p.y, p.z}); }
            else Routes.split = new Routes.Split(no, i, new double[]{p.x, p.y, p.z});
        } else if (Routes.hotLine != null && lineAt >= 0) Routes.split = new Routes.Split(lineNo, lineWhere, Routes.hotLine.clone());
        else return;
        Sounds.click();
        ed.say("Left click: where the new " + what() + " goes");
        ed.buildPanel();
    }

    /** The first click after "Split off": the end of the new way, on the ground or on another line. */
    private void addBranch(boolean onLine) {
        Routes.Split s = Routes.split;
        Route r = Routes.current();
        Route.P end = Routes.hot >= 0 ? new Route.P(r.at(Routes.hot).x, r.at(Routes.hot).y, r.at(Routes.hot).z) : onLine ? at(Routes.hotLine) : aim == null ? null : new Route.P(aim[0], aim[1], aim[2]);
        if (end == null) { ed.say("Aim at the ground", CONFLICT); return; }
        if (Math.hypot(end.x - s.place()[0], end.z - s.place()[2]) < 2) { ed.say("A little further away", CONFLICT); return; }
        boolean joins = Routes.hot >= 0 || onLine;
        Routes.split = null;
        Routes.edit(x -> {
            Route.Branch b = new Route.Branch(s.on(), s.at());
            b.points.add(new Route.P(s.place()[0], s.place()[1], s.place()[2]));
            b.points.add(end);
            x.branches.add(b);
        });
        lifted.clear();
        Sounds.click();
        if (joins) {
            Routes.line = 0;
            push(before);
            before = null;
            ed.say("Joined");
        } else {
            Routes.line = r.branches.size();
            held = Route.ref(Routes.line, 1);
            ed.say("Left click: its next point  \u00b7  Enter: done with it");
        }
        ed.buildPanel();
    }

    /** Esc while something is about to split off. */
    boolean cancel() {
        if (Routes.split == null && !picking) return false;
        Routes.split = null;
        picking = false;
        ed.say("Nothing splits off", TEXT_DIM);
        ed.buildPanel();
        return true;
    }

    // ================================================================== the menu of a point or a bridge
    private final Panel menu = new Panel();
    private boolean menuOpen;
    /** The point it belongs to (-1: only a place on a line) and the place on the line that was clicked. */
    private int menuPoint = -1;
    private double[] menuPlace;
    private int menuX, menuY;

    boolean menuOpen() { return menuOpen; }
    Panel menu() { return menu; }

    void closeMenu() { menuOpen = false; menu.clear(); menuPoint = -1; menuPlace = null; }

    /** Right click: what is there? */
    void context(double mx, double my) {
        closeMenu();
        if (cancel()) return;
        Route r = Routes.current();
        int p = pointAt(r, mx, my);
        double[] place = null;
        lineNo = p < 0 ? 0 : p / Route.LINE;
        if (p < 0) { Routes.hotLine = null; lineAt = -1; findLine(r, mx, my, 16); place = Routes.hotLine; }
        if (p < 0 && place == null) {
            ed.say(r.points.isEmpty() ? "Left click on the ground: the first point" : "Right click the line, a point or a bridge", TEXT_DIM);
            return;
        }
        if (Routes.shape() != null && Routes.shape().locked) { ed.say("This one is locked", CONFLICT); return; }
        menuPoint = p;
        menuPlace = place;
        menuOpen = true;
        menuX = (int) mx; menuY = (int) my;
        Sounds.click();
        buildMenu();
    }

    /** The bridge at (or next to) the menu's place: {first sample, last sample, design}, or null. */
    private int[] bridge() {
        RouteMaker.Result q = Routes.result();
        if (q == null || q.bridges.isEmpty() || q.line.isEmpty()) return null;
        Route r = Routes.current();
        double x, z;
        Route.P mp = r.at(menuPoint);
        if (mp != null) { x = mp.x; z = mp.z; }
        else if (menuPlace != null) { x = menuPlace[0]; z = menuPlace[2]; }
        else return null;
        int[] best = null;
        double least = menuPoint >= 0 ? 14 : 5;
        for (int[] b : q.bridges) {
            if (b[3] != lineNo) continue;
            List<double[]> l = course(b);
            for (int i = b[0] / 2; i <= b[1] / 2 && i < l.size(); i++) {
                double d = Math.hypot(l.get(i)[0] - x, l.get(i)[2] - z);
                if (d < least) { least = d; best = b; }
            }
        }
        // the first one between this point and the next
        RouteMaker.Line l = q.line(lineNo);
        int i = menuPoint % Route.LINE;
        if (best == null && menuPoint >= 0 && l != null && i < l.at.length - 1)
            for (int[] b : q.bridges) if (b[3] == lineNo && b[0] >= l.at[i] && b[0] <= l.at[i + 1]) { best = b; break; }
        return best;
    }

    /** The line a bridge belongs to. */
    private static List<double[]> course(int[] b) { RouteMaker.Line l = Routes.result().line(b[3]); return l == null ? List.of() : l.points; }

    private static double[] middle(int[] b) {
        List<double[]> l = course(b);
        return l.get(Math.max(0, Math.min(l.size() - 1, (b[0] + b[1]) / 4)));
    }

    /** Its own design (0 = like the others + 1 ...), looked up like the generator does. */
    private static int ownDesign(int[] b) {
        Route.Own best = null;
        double least = 20 * 20;
        List<double[]> l = course(b);
        for (Route.Own o : Routes.current().bridges) for (int i = b[0] / 2; i <= b[1] / 2 && i < l.size(); i++) {
            double d = Math.pow(l.get(i)[0] - o.x(), 2) + Math.pow(l.get(i)[2] - o.z(), 2);
            if (d < least) { least = d; best = o; }
        }
        return best == null ? 0 : best.design() + 1;
    }

    private void setDesign(int[] b, int choice) {
        double[] m = middle(b);
        List<double[]> l = new ArrayList<>(course(b));
        change(r -> {
            r.bridges.removeIf(o -> {
                for (int i = b[0] / 2; i <= b[1] / 2 && i < l.size(); i++) if (Math.hypot(l.get(i)[0] - o.x(), l.get(i)[2] - o.z()) < 20) return true;
                return false;
            });
            if (choice > 0) r.bridges.add(new Route.Own((int) Math.round(m[0]), (int) Math.round(m[2]), choice - 1));
        });
    }

    private void buildMenu() {
        Route r = Routes.current();
        if (menuPoint >= 0 && !r.has(menuPoint) || menuPoint < 0 && menuPlace == null || lineNo >= r.lines()) { closeMenu(); return; }
        double keep = menu.scroll;
        menu.clear();
        int w = 204;
        menu.bounds(0, 0, w, 40);
        int[] br = bridge();
        int i = menuPoint, no = lineNo, k0 = Math.max(0, i) % Route.LINE;
        List<Route.P> own = r.line(no);
        boolean start = isStart(i);
        menu.add(new MenuTitle(start ? "Here it splits off" : i >= 0 ? "Point " + (no > 0 ? k0 : k0 + 1) + " of " + (no > 0 ? own.size() - 1 : own.size()) + (no > 0 ? ", branch " + no : "")
                : br != null ? "Bridge" : no > 0 ? "Branch " + no : "The line here"), 12);
        RouteStyles.Kind k = r.kind();
        boolean way = k == RouteStyles.Kind.PATH || k == RouteStyles.Kind.ROAD || k == RouteStyles.Kind.RAIL;
        if (i >= 0) {
            if (RouteStyles.opt("width").fits(k)) menu.add(new Slider("Width here", () -> point(i).w, v -> { if (point(i).w != v) slide("w" + i, x -> x.at(i).w = v); }, 0.2, 4, 0.1,
                    d -> num(d * Routes.current().get("width"))).tip("How wide it is at this point; it changes softly towards the next ones  [mouse wheel on the point]"), 16);
            if (start) { }        // as high as the line
            else if (freeHeight(r)) menu.add(new Num("Height", () -> point(i).y, v -> { lifted.add(i); slide("y" + i, x -> x.at(i).y = Math.round(v)); }, 1, true)
                    .tip("Height of the line at this point  [mouse wheel on the point]"), 16);
            else if (way) menu.add(new Slider("Higher by", () -> point(i).up, v -> { if (point(i).up != (int) v) slide("u" + i, x -> x.at(i).up = (int) v); }, -16, 16, 1,
                    d -> d == 0 ? "on the ground" : (d > 0 ? "+" : "") + Math.round(d)).tip("The way runs higher or lower than the ground here: built up or on a bridge, or dug in"), 16);
            if (!start) menu.add(new Toggle("Sharp corner", () -> point(i).sharp, v -> change(x -> x.at(i).sharp = v)).tip("A corner at this point instead of a curve"), 16);
            if (!start && RouteStyles.opt("gateW").fits(k)) menu.add(new Toggle("Gate", () -> point(i).gate, v -> change(x -> x.at(i).gate = v)).tip("The " + k.label.toLowerCase(Locale.ROOT) + " opens here  [H]"), 16);
            if (way && (k0 < own.size() - 1 || r.ring(no))) menu.add(new Dropdown("To the next", () -> GO, () -> point(i).go, v -> { change(x -> x.at(i).go = v); buildMenu(); })
                    .tip("How it goes on to the next point. Automatic: straight on, with curves where it is too steep, a bridge over water and gaps"), 16);
        }
        if (i < 0 && no > 0 && RouteStyles.opt("width").fits(k)) menu.add(new Slider("Width of this " + what(), () -> own.get(own.size() - 1).w, v -> { if (own.get(own.size() - 1).w != v) slide("bw" + no, x -> { for (Route.P p : x.line(no)) p.w = v; }); }, 0.2, 4, 0.1,
                d -> num(d * Routes.current().get("width"))).tip("How wide the way that splits off is"), 16);
        if (way && br != null) {
            String[] names = new String[RouteStyles.designs().length + 1];
            names[0] = "Like the others";
            System.arraycopy(RouteStyles.designs(), 0, names, 1, names.length - 1);
            menu.add(new Dropdown(i >= 0 ? "Bridge" : "Design", () -> names, () -> { int[] q = bridge(); return q == null ? 0 : ownDesign(q); }, v -> {
                int[] q = bridge();
                if (q != null) setDesign(q, v);
                buildMenu();
            }).tip("The design of this bridge. Now: " + RouteStyles.designs()[br[2]] + " - " + RouteStyles.designTip(br[2])), 16);
            menu.add(new Btn("Blocks of the bridges...", () -> { closeMenu(); open.add(RouteStyles.BRIDGES); ed.showBox(); }).icon(Icon.CUBE).tip("Design and blocks of all bridges of this line, in the box on the left"), 16);
        }
        if (Routes.result() != null) menu.add(new Btn("Split off a " + what(), () -> {
            double[] q = menuPlace;
            closeMenu();
            Routes.hotLine = q;
            splitOff(i);
        }).icon(Icon.ROUTE).tip("Another " + what() + " starts here: then click where it goes  [B]"), 16);
        if (i >= 0) {
            boolean last = k0 == own.size() - 1 && !r.ring(no);
            DangerBtn d = new DangerBtn(start ? "Delete branch" : "Delete", () -> { closeMenu(); remove(i); });
            d.tip(start ? "Takes the whole way away that splits off here" : "Takes this point away  [Delete]");
            menu.row(16, new Btn(last ? "Go on here" : "Point after it", () -> {
                if (last) { closeMenu(); Routes.line = no; ed.say("Left click: the next point"); ed.buildPanel(); return; }
                insertAfter(i);
            }).tip(last ? "The next left click sets another point" : "One more point halfway to the next"), d);
        } else if (menuPlace != null) {
            double[] q = menuPlace;
            int at = lineAt;
            if (at >= 0) menu.add(new Btn("Add a point here", () -> {
                change(x -> x.insert(no, at, at(q)));
                lifted.clear();
                menuPoint = Route.ref(no, at);
                menuPlace = null;
                Sounds.click();
                ed.buildPanel();
                buildMenu();
            }).icon(Icon.PLUS).tip("Then this place can be pulled and changed by itself"), 16);
            if (no > 0) { DangerBtn d = new DangerBtn("Delete branch", () -> { closeMenu(); remove(Route.ref(no, 0)); }); d.tip("Takes this way away, and what splits off from it"); menu.add(d, 16); }
        }
        // beside the place that was clicked, inside the window
        int hgt = Math.min(ed.height - 30, menu.contentH), px = menuX + 14 + w > ed.width - 4 ? menuX - 14 - w : menuX + 14, py = Math.max(4, Math.min(ed.height - 26 - hgt, menuY - 20));
        List<W> all = new ArrayList<>(menu.ws);
        px = Math.max(4, px);
        for (W q : all) q.at(q.x + px, q.baseY + py, q.w, q.h);
        menu.bounds(px, py, w, hgt);
        menu.scroll = keep;
    }

    private static final String[] GO = {"Automatic", "As drawn", "Winding", "Bridge"};

    private static Route.P point(int i) {
        Route.P p = Routes.current().at(i);
        return p != null ? p : new Route.P(0, 0, 0);
    }

    private static String num(double v) { return Math.abs(v - Math.rint(v)) < 0.05 ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v); }

    private void insertAfter(int ref) {
        Route r = Routes.current();
        int no = ref / Route.LINE, i = ref % Route.LINE;
        List<Route.P> own = r.line(no);
        RouteMaker.Line q = Routes.result() == null ? null : Routes.result().line(no);
        int next = (i + 1) % own.size();
        Route.P a = own.get(i), b = own.get(next);
        double x = (a.x + b.x) / 2, y = (a.y + b.y) / 2, z = (a.z + b.z) / 2;
        if (q != null && next > 0 && next < q.at.length) {      // on the line, not beside its curve
            double[] l = q.points.get(Math.min(q.points.size() - 1, (q.at[i] + q.at[next]) / 4));
            x = l[0]; y = l[1]; z = l[2];
        }
        Route.P n = new Route.P(Math.round(x), Math.round(y), Math.round(z));
        change(t -> t.insert(no, i + 1, n));
        lifted.clear();
        menuPoint = ref + 1;
        Sounds.click();
        ed.buildPanel();
        buildMenu();
    }

    /** Title with a cross to close it. */
    private final class MenuTitle extends W {
        private final String text;
        MenuTitle(String text) { this.text = text; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.text(c, text, x, y + 2, WHITE);
            boolean on = hover && mx >= x + w - 14;
            Ui.icon(c, Icon.CLOSE, x + w - 10, y + 1, 9, on ? WHITE : TEXT_DIM, on ? WHITE : TEXT_DIM);
            c.fill(x, y + h, x + w, y + h + 1, a(PANEL_BORDER));
        }
        @Override public boolean click(double mx, double my, int b) { if (mx >= x + w - 14) { Sounds.click(); closeMenu(); } return true; }
    }

    boolean release(int button) {
        if (held < 0 || button != heldButton) return false;
        held = -1;
        heldButton = -1;
        Routes.apply();
        if (before != null) push(before);
        before = null;
        ed.buildPanel();
        return true;
    }

    private void remove(int i) {
        Route now = Routes.current();
        if (!now.has(i)) return;
        int were = now.branches.size();
        change(r -> r.remove(i));
        if (Routes.current().branches.size() != were) { Routes.line = 0; ed.say("Branch deleted  (Ctrl+Z brings it back)", CONFLICT); }
        lifted.clear();
        Routes.hot = -1;
        Sounds.danger();
        ed.buildPanel();
    }

    boolean wheel(double v) {
        int d = v > 0 ? 1 : -1;
        Route r = Routes.current();
        if (r.has(Routes.hot)) {
            int i = Routes.hot;
            Route.P p = r.at(i);
            if (freeHeight(r) && !isStart(i) && !Screen.hasShiftDown()) {
                lifted.add(i);
                slide("y" + i, x -> x.at(i).y += d);
                ed.say("Height " + (int) p.y, TEXT_DIM);
            } else {
                slide("w" + i, x -> x.at(i).w = Math.max(0.2, Math.min(4, Math.round((x.at(i).w + d * 0.1) * 10) / 10.0)));
                ed.say("Here " + Math.round(p.w * 100) + " % wide", TEXT_DIM);
            }
            return true;
        }
        RouteStyles.Opt o = RouteStyles.opt("width");
        if (!o.fits(r.kind())) return true;
        slide("width", x -> x.set("width", Math.max(o.min(), Math.min(o.max(), x.get("width") + d))));
        ed.say("Width " + r.i("width"), TEXT_DIM);
        return true;
    }

    /** @return true when the key was used */
    boolean key(int key, char c) {
        if (key == 261) { if (!cancel()) remove(Routes.hot >= 0 ? Routes.hot : Route.ref(Routes.line, Routes.current().line(Routes.line).size() - 1)); return true; }     // Delete
        if (key == 257 || key == 335) {                                                                                  // Enter
            if (cancel()) return true;
            if (Routes.line > 0) {
                Routes.line = 0;
                ed.say("Branch done  \u00b7  Enter again: new line");
                Sounds.layerDone();
                ed.buildPanel();
            } else fresh();
            return true;
        }
        if (c == 'b' && (Routes.hot >= 0 || Routes.hotLine != null && lineAt >= 0)) { splitOff(Routes.hot); return true; }
        if (c == 'h' && Routes.hot >= 0 && RouteStyles.opt("gateW").fits(Routes.current().kind())) {
            int i = Routes.hot;
            if (isStart(i)) return true;
            change(r -> r.at(i).gate = !r.at(i).gate);
            ed.say(point(i).gate ? "It opens here" : "Closed here");
            Sounds.click();
            return true;
        }
        return false;
    }

    /** Done with this line: the next click starts another one. */
    private void fresh() {
        closeMenu();
        picking = false;
        Routes.begin();
        lifted.clear();
        held = -1;
        ed.say("New line: set its first point");
        Sounds.layerDone();
        ed.buildPanel();
    }

    void close() {
        closeMenu();
        if (held >= 0) { held = -1; Routes.apply(); }
        picking = false;
        Routes.split = null;
        Routes.toolOpen = false;
        Routes.hot = -1;
        Routes.hotLine = null;
        Routes.flush();
    }

    String hint(boolean lookMode) {
        if (menuOpen) return "Click beside the menu or press Esc to close it";
        Route r = Routes.current();
        if (picking) return "Left click on the line: there the new " + what() + " starts  \u00b7  Esc: leave it";
        if (Routes.split != null) return Routes.hot >= 0 || Routes.hotLine != null ? "Left click: it ends on this line" : "Left click: where the new " + what() + " goes, also onto a line  \u00b7  Esc: leave it";
        if (isStart(Routes.hot)) return "Hold left and move: along the line  \u00b7  Right click: change it  \u00b7  Delete: takes the branch away";
        if (Routes.hot >= 0) return "Hold left and move: pull the point  \u00b7  Right click: change it  \u00b7  " + (freeHeight(r) ? "Wheel: height, with Shift: width" : "Wheel: width here") + "  \u00b7  Delete: take it away";
        if (Routes.hotLine != null) return "Hold left and move: pull the line here  \u00b7  Right click: split off, new point, bridge  \u00b7  B: split off here";
        if (Routes.line > 0) return "Left click: next point of the branch, also onto a line  \u00b7  Enter: done with it  \u00b7  Wheel: width";
        return "Left click: " + (r.points.isEmpty() ? "first point" : "next point") + "  \u00b7  Right click a point: change it  \u00b7  Wheel: width  \u00b7  Enter: new line  \u00b7  " + (lookMode ? "Alt: cursor" : "Esc: done");
    }

    // ================================================================== the box
    void section(Panel p) {
        Route r = Routes.current();
        List<Shape> all = Routes.here();
        // which line
        p.add(new Dropdown("", () -> {
            List<String> l = new ArrayList<>();
            l.add("+ New line");
            for (Shape s : Routes.here()) l.add(s.name);
            return l.toArray(new String[0]);
        }, () -> Routes.shape() == null ? 0 : Routes.here().indexOf(Routes.shape()) + 1, i -> {
            List<Shape> l = Routes.here();
            lifted.clear();
            if (i <= 0 || i > l.size()) fresh(); else { Routes.open(l.get(i - 1)); ed.buildPanel(); }
        }).tip(all.isEmpty() ? "Your lines in this world will be listed here" : "Your paths, walls and rivers in this world: choose one to change it"), 16);
        if (ed.tools != null) p.add(new Btn("Set", ed.tools::setLine).accent().enabled(() -> Routes.shape() != null).tip("Makes the line real blocks here"), 18);
        String[] kinds = new String[RouteStyles.Kind.values().length];
        for (int i = 0; i < kinds.length; i++) kinds[i] = RouteStyles.Kind.values()[i].label;
        p.add(new Dropdown("Kind", () -> kinds, () -> Routes.current().kind().ordinal(), i -> {
            change(x -> x.setStyle(RouteStyles.of(RouteStyles.Kind.values()[i]).get(0).id()));
            ed.buildPanel();
        }).tip(r.kind().tip + " - the line stays when you change it"), 16);
        List<RouteStyles.Style> styles = RouteStyles.of(r.kind());
        if (styles.size() > 1) p.add(new Dropdown("", () -> styles.stream().map(RouteStyles.Style::name).toArray(String[]::new),
                () -> styles.indexOf(Routes.current().style()), i -> { change(x -> x.setStyle(styles.get(i).id())); ed.buildPanel(); })
                .tip("Style: blocks and form that fit together. Everything can be changed below"), 16);
        if (r.kind() == RouteStyles.Kind.ROW) {
            String[] names = PoxScreen.bpNames();
            if (names.length == 0) p.label(() -> "No blueprints saved yet", () -> TEXT_MUTED);
            else p.add(new Dropdown("Build", PoxScreen::bpNames, () -> java.util.Arrays.asList(PoxScreen.bpNames()).indexOf(Routes.current().build), i -> {
                change(x -> x.build = PoxScreen.bpNames()[i]);
                ed.buildPanel();
            }).tip("The saved blueprint that is put along the line"), 16);
        }
        p.label(() -> {
            Route x = Routes.current();
            RouteMaker.Result q = Routes.result();
            if (x.points.isEmpty()) return "No points yet";
            if (q == null) return "1 point - set the next one";
            return Math.round(q.length) + " long  \u00b7  " + Ui.num(q.placed) + " blocks";
        }, () -> Routes.result() == null ? TEXT_MUTED : TEXT);
        p.label(() -> {
            RouteMaker.Result q = Routes.result();
            return q == null ? "" : q.dug > 0 ? Ui.num(q.dug) + " blocks to dig away" : "Nothing to dig away";
        }, () -> TEXT_DIM);
        if (!r.branches.isEmpty()) p.label(() -> { int c = Routes.current().branches.size(); return c == 0 ? "" : c == 1 ? "1 branch" : c + " branches"; }, () -> TEXT_DIM);
        RouteMaker.Result now = Routes.result();
        if (now != null && now.steep >= 0.1) p.label(() -> {
            RouteMaker.Result q = Routes.result();
            return q == null || q.steep < 0.1 ? "" : "Steepest: 1 up in " + num(1 / q.steep);
        }, () -> Routes.result() != null && Routes.result().steep > 0.8 ? CONFLICT : TEXT_DIM);
        if (r.old && (r.kind() == RouteStyles.Kind.PATH || r.kind() == RouteStyles.Kind.ROAD || r.kind() == RouteStyles.Kind.RAIL))
            p.add(new Btn("New slopes and bridges", () -> { change(x -> x.old = false); Sounds.click(); ed.buildPanel(); }).accent()
                    .tip("This line was drawn in an older version and stays as it was. Click: it winds up steep slopes by itself and gets the new bridges (Ctrl+Z takes it back)"), 16);
        for (RouteStyles.Opt o : RouteStyles.opts(r.kind())) if (o.group().isEmpty()) option(p, o);
        for (String g : RouteStyles.groups(r.kind())) {
            fold(p, g);
            if (!open.contains(g)) continue;
            for (RouteStyles.Opt o : RouteStyles.opts(r.kind())) if (o.group().equals(g)) option(p, o);
            if (g.equals(RouteStyles.LINE)) lineButtons(p);
            blocks(p, r, g);
        }
        if (!r.kind().roles.isEmpty()) {
            fold(p, "Blocks");
            if (open.contains("Blocks")) blocks(p, r, "");
        }
        p.gap(2);
        p.add(new Btn("Split off a " + what() + "...", () -> { if (cancel()) return; picking = true; Sounds.click(); ed.say("Click on the line: there the new " + what() + " starts"); })
                .icon(Icon.ROUTE).enabled(() -> Routes.result() != null).tip("A " + what() + " that starts on this line and belongs to it: click where it starts, then where it goes. Also with a right click on the line, or Ctrl + click"), 16);
        p.row(16, new Btn("New line", this::fresh).accent().enabled(() -> !Routes.current().points.isEmpty()).tip("Finish this one and start the next, with the same look  [Enter]"),
                new Btn("Other mix", () -> { change(x -> x.seed = System.nanoTime() & 0xFFFFFF); Sounds.click(); }).tip("Spreads blocks, plants and bends another way"));
        if (ed.tools == null && dev.poxshapes.creative.WorldWriter.creative()) p.add(new Btn("Build it now", () -> {
            Shape sh = Routes.shape();
            if (sh == null) return;
            var e = dev.poxshapes.creative.Placing.shape(sh, null);
            if (e == null) return;
            ed.pushEdit(e);
            lifted.clear();
            ed.say(sh.name + "...  (Ctrl+Z undoes it)");
            ed.buildPanel();
        }).enabled(() -> Routes.shape() != null && dev.poxshapes.creative.WorldWriter.allowed()).tip("Creative: real blocks right away; also digs what is in the way"), 16);
        if (!r.points.isEmpty()) {
            DangerBtn d = new DangerBtn("Delete", () -> {
                Routes.State b = Routes.state();
                Routes.delete();
                push(b);
                lifted.clear();
                ed.say("Deleted  (Ctrl+Z brings it back)", CONFLICT);
                ed.buildPanel();
            });
            d.tip("Takes this line and its blocks away");
            p.add(d, 16);
        }
    }

    private void lineButtons(Panel p) {
        p.add(new Toggle("Closed ring", () -> Routes.current().closed, v -> { change(x -> x.closed = v); ed.buildPanel(); })
                .tip("The line goes on from the last point to the first: round walls, moats, race tracks"), 16);
        p.row(16, new Btn("Turn round", () -> { change(Route::turn); Sounds.click(); }).tip("The other way: from the last point to the first"),
                new Btn("Read ground", () -> { Routes.measureAgain(); ed.say("Ground read again"); }).tip("After building or digging by hand: takes the ground as it is now"));
    }

    private void option(Panel p, RouteStyles.Opt o) {
        Route r = Routes.current();
        if (hidden(r, o.key())) return;
        String k = o.key();
        switch (o.type()) {
            case BOOL -> p.add(new Toggle(o.label(), () -> Routes.current().on(k), v -> { change(x -> x.set(k, v ? 1 : 0)); ed.buildPanel(); }).tip(o.tip()), 16);
            case ENUM -> p.add(new Dropdown(o.label(), o::options, () -> Routes.current().i(k), i -> { change(x -> x.set(k, i)); ed.buildPanel(); }).tip(o.tip()), 16);
            default -> {
                boolean pct = o.type() == RouteStyles.Type.PCT;
                boolean off = !pct && o.min() == 0 && (o.label().contains("every") || k.equals("edge"));
                p.add(new Slider(o.label(), () -> Routes.current().get(k), v -> { if (Routes.current().get(k) != v) slide(k, x -> x.set(k, v)); }, o.min(), o.max(), pct ? 0.05 : 1,
                        d -> pct ? Math.round(d * 100) + " %" : off && d < 0.5 ? "none" : Long.toString(Math.round(d))).tip(o.tip()), 16);
            }
        }
    }

    /** Options that do nothing with the ones chosen now stay out of the way. */
    private static boolean hidden(Route r, String k) {
        return switch (k) {
            case "climb" -> !r.on("uphill");
            case "bridge", "bridgeOf" -> r.kind() != RouteStyles.Kind.BRIDGE ? !r.on("over") || k.equals("bridgeOf") && r.i("bridge") == 1 && r.bridges.isEmpty() : k.equals("bridgeOf") && r.i("bridge") == 1;
            case "piers", "under", "railing", "channel", "covered" -> r.i("bridge") != 1;
            case "shoulder" -> false;
            case "smooth" -> RouteStyles.opt("height").fits(r.kind()) && r.i("height") != 1 && r.kind() != RouteStyles.Kind.RAIL;
            case "edgeUp", "edgeCover" -> r.i("edge") == 0;
            case "decoW" -> r.get("deco") <= 0;
            case "lightSide", "lamp" -> r.i("lights") == 0;
            case "out" -> r.i("crest") != 2;
            case "postUp" -> r.i("post") == 0;
            case "towerR", "towerUp", "towerForm", "towerRoof" -> r.i("towers") == 0 && !r.on("towerAt");
            case "off" -> r.i("side") == 0;
            case "banks", "stony" -> r.on("lined");
            default -> false;
        };
    }

    // ------------------------------------------------------------------ blocks of the roles
    private static String shortName(String id) {
        int c = id.indexOf(':');
        return id.substring(c + 1).replace('_', ' ');
    }

    private void blocks(Panel p, Route r, String group) {
        for (RouteStyles.Role role : r.kind().roles) {
            if (!RouteStyles.groupOf(r.kind(), role.key()).equals(group)) continue;
            if (group.equals(RouteStyles.BRIDGES) && (!r.on("over") || !BASIC.contains(role.key()) && r.i("bridge") == 1 && r.bridges.isEmpty())) continue;
            String m = Routes.mix(role.key());
            if (m == null && !r.blocks.containsKey(role.key())) { if (r.style().blocks().get(role.key()) == null && !optional(role.key())) continue; }
            boolean on = openRole.equals(role.key());
            boolean own = r.blocks.containsKey(role.key());
            Palettes.Pal pal = Palettes.get(m);
            p.add(new RoleRow(role.label(), pal == null ? role.key().equals("wall") ? "goes with the way" : "none" : names(pal), own, on, () -> { openRole = on ? "" : role.key(); Sounds.click(); ed.buildPanel(); })
                    .tip(on ? "Click to fold it away" : "Click to change the blocks" + (own ? " (your own choice)" : " (from the style)")), 16);
            if (!on) continue;
            String[] pals = Palettes.names();
            String[] opts = new String[pals.length + 2];
            opts[0] = group.equals(RouteStyles.BRIDGES) ? "As \"Made of\" says" : "From the style";
            opts[1] = "Picked here";
            System.arraycopy(pals, 0, opts, 2, pals.length);
            p.add(new Dropdown("", () -> opts, () -> {
                String c = Routes.current().blocks.get(role.key());
                if (c == null) return 0;
                if (Palettes.isInline(c)) return 1;
                for (int i = 0; i < pals.length; i++) if (pals[i].equalsIgnoreCase(c)) return i + 2;
                return 0;
            }, i -> {
                if (i == 1 && pal == null) { ed.pickBlock(st -> set(role.key(), one(st))); return; }
                change(x -> { if (i == 0) x.blocks.remove(role.key()); else if (i == 1) x.blocks.put(role.key(), Palettes.inline(pal)); else x.blocks.put(role.key(), pals[i - 2]); });
                ed.buildPanel();
            }).tip("The style's blocks, blocks you pick, or one of your palettes"), 16);
            if (pal != null) for (int i = 0; i < pal.blocks.size() && i < 12; i++) {
                int k = i;
                p.add(new Slider(Ui.fit(shortName(pal.blocks.get(i)), 100), () -> weight(role.key(), k), v -> {
                    Palettes.Pal q = Palettes.get(Routes.mix(role.key()));
                    if (q == null || k >= q.weights.size() || q.weights.get(k) == (int) v) return;
                    Palettes.Pal c = q.copy("x");
                    c.weights.set(k, (int) v);
                    String in = Palettes.inlineAll(c);
                    slide("mix" + role.key() + k, x -> x.blocks.put(role.key(), in));
                }, 0, 20, 1, d -> d < 0.5 ? "off" : Long.toString(Math.round(d))).tip("Share of this block, 0 = not used"), 14);
            }
            p.row(16, new Btn("One block...", () -> ed.pickBlock(st -> set(role.key(), one(st)))).tip("Only this block"),
                    new Btn("Add block...", () -> ed.pickBlock(st -> {
                        Palettes.Pal q = Palettes.get(Routes.mix(role.key()));
                        Palettes.Pal c = q == null ? new Palettes.Pal("x") : q.copy("x");
                        c.blocks.add(LiveEditorScreen.idOf(st));
                        c.weights.add(5);
                        set(role.key(), Palettes.inline(c));
                    })).tip("One more block in the mix"));
        }
    }

    private static final Set<String> BASIC = Set.of("deck", "rail");

    /** Roles a style may leave out but the player can fill. */
    private static boolean optional(String role) { return role.equals("wall") || role.equals("cap") || role.equals("top") || role.equals("post"); }

    private void set(String role, String mix) { change(x -> x.blocks.put(role, mix)); ed.buildPanel(); }

    private static String one(net.minecraft.block.BlockState st) { return "=0;" + LiveEditorScreen.idOf(st) + "*10"; }

    private static double weight(String role, int k) {
        Palettes.Pal q = Palettes.get(Routes.mix(role));
        return q == null || k >= q.weights.size() ? 0 : q.weights.get(k);
    }

    private static String names(Palettes.Pal p) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < p.blocks.size(); i++) {
            if (p.weights.get(i) <= 0) continue;
            if (b.length() > 0) b.append(", ");
            b.append(p.blocks.get(i).endsWith(":air") ? "nothing" : shortName(p.blocks.get(i)));
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ rows of their own
    private void fold(Panel p, String title) {
        p.gap(1);
        W w = new W() {
            @Override public void render(DrawContext c, int mx, int my, boolean hover) {
                boolean o = open.contains(title);
                String t = title.toUpperCase(Locale.ROOT);
                Ui.icon(c, o ? Icon.ARROW_DOWN : Icon.ARROW_RIGHT, x, y + 1, 9, hover ? WHITE : TEXT_DIM, hover ? WHITE : TEXT_DIM);
                Ui.text(c, t, x + 12, y + 2, hover ? TEXT : TEXT_MUTED);
                c.fill(x + 12 + Ui.width(t) + 4, y + 6, x + w, y + 7, a(PANEL_BORDER));
            }
            @Override public boolean click(double mx, double my, int b) {
                if (!open.remove(title)) open.add(title);
                Sounds.click();
                ed.buildPanel();
                return true;
            }
        };
        p.add(w.tip("Click to open or fold away"), 12);
    }

    /** "Surface   gravel, andesite, stone": a click opens it. */
    private static final class RoleRow extends W {
        private final String label, value; private final boolean own, on; private final Runnable click;
        RoleRow(String label, String value, boolean own, boolean on, Runnable click) { this.label = label; this.value = value; this.own = own; this.on = on; this.click = click; }
        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            Ui.box(c, x, y, w, h, a(on ? SELECTED : hover ? ROW_HOVER : PANEL_LIGHT), a(on ? ACCENT : PANEL_BORDER));
            int lw = Math.min(Ui.width(label), w / 2);
            Ui.text(c, Ui.fit(label, lw), x + 5, y + 4, on || hover ? WHITE : TEXT);
            Ui.textRight(c, Ui.fit(value, w - lw - 18), x + w - 5, y + 4, own ? ACCENT_LIGHT : TEXT_DIM);
        }
        @Override public boolean click(double mx, double my, int b) { click.run(); return true; }
    }
}
