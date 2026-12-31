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
 * The live editor's Path tool: click points on the ground, pull points or the line itself, choose what it becomes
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
    /** A new point would go into the line before this index. */
    private int lineAt = -1;
    private int[] aim;

    boolean dragging() { return held >= 0; }

    /** Every frame: what is under the cursor. */
    void hover(double mx, double my, boolean off) {
        Routes.toolOpen = true;
        Route r = Routes.current();
        if (held >= 0) {
            Routes.hot = held;
            Routes.hotLine = null;
            int[] h = ed.groundAt(mx, my, held < r.points.size() ? r.points.get(held).y : 0);
            LiveRender.target = h;
            LiveRender.targetColor = 0x22D3EE;
            if (h != null && held < r.points.size()) {
                Route.P p = r.points.get(held);
                boolean keepHeight = freeHeight(r) && Math.abs(p.y - h[1]) <= 24 && lifted.contains(held);
                if (p.x != h[0] || p.z != h[2] || !keepHeight && p.y != h[1]) {
                    int i = held;
                    Routes.drag(x -> { Route.P q = x.points.get(i); q.x = h[0]; q.z = h[2]; if (!keepHeight) q.y = h[1]; });
                }
            }
            return;
        }
        Routes.hot = off ? -1 : pointAt(r, mx, my);
        Routes.hotLine = null;
        lineAt = -1;
        aim = null;
        if (off || Routes.hot >= 0) return;
        findLine(r, mx, my);
        if (lineAt >= 0) return;
        aim = ed.groundAt(mx, my, r.points.isEmpty() ? Double.NaN : r.points.get(r.points.size() - 1).y);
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

    private int pointAt(Route r, double mx, double my) {
        int hit = -1;
        double best = 11;
        for (int i = 0; i < r.points.size(); i++) {
            Route.P p = r.points.get(i);
            for (double up : new double[]{1.1, 1.7}) {
                double[] s = ed.toScreen(p.x + 0.5, p.y + up, p.z + 0.5);
                if (s == null) continue;
                double d = Math.hypot(s[0] - mx, s[1] - my);
                if (d < best) { best = d; hit = i; }
            }
        }
        return hit;
    }

    private void findLine(Route r, double mx, double my) {
        RouteMaker.Result res = Routes.result();
        if (res == null || res.line.size() < 2) return;
        double best = 6;
        int at = -1;
        double[] prev = null;
        for (int i = 0; i < res.line.size(); i++) {
            double[] q = res.line.get(i), s = ed.toScreen(q[0] + 0.5, q[1] + 1.12, q[2] + 0.5);
            if (s != null && prev != null) {
                double d = LiveEditorScreen.segDist(mx, my, prev[0], prev[1], s[0], s[1]);
                if (d < best) { best = d; at = i; }
            }
            prev = s;
        }
        if (at < 0) return;
        double[] q = res.line.get(at);
        // the points in the order of the line: between which two is it?
        double bestD = 1e18;
        int seg = 0, count = r.points.size(), segs = r.closed && count >= 3 ? count : count - 1, cursor = 0;
        int[] idx = new int[count];
        for (int p = 0; p < count; p++) {
            bestD = 1e18;
            int from = cursor;
            for (int i = from; i < res.line.size(); i++) {
                double[] l = res.line.get(i);
                double d = Math.hypot(l[0] - r.points.get(p).x, l[2] - r.points.get(p).z);
                if (d < bestD) { bestD = d; cursor = i; }
                if (d > bestD + 40) break;
            }
            idx[p] = cursor;
        }
        for (int s = 0; s < segs; s++) if (at >= idx[s]) seg = s;
        lineAt = seg + 1;
        Routes.hotLine = q;
    }

    /** @return true when the click was used */
    boolean press(int button, double mx, double my) {
        Route r = Routes.current();
        boolean creative = dev.poxshapes.Settings.liveCreative;
        int use = creative ? 1 : 0;
        hover(mx, my, false);
        if (creative && button == 0) {         // left button removes, like everywhere in the editor
            if (Routes.hot >= 0) remove(Routes.hot);
            else ed.say(r.points.isEmpty() ? "Right click on the ground: the first point" : "Aim at a point to take it away", TEXT_DIM);
            return true;
        }
        if (button != use) return false;
        if (Routes.shape() != null && Routes.shape().locked) { ed.say("This one is locked", CONFLICT); return true; }
        before = Routes.state();
        if (Routes.hot >= 0) { held = Routes.hot; heldButton = button; Sounds.click(); return true; }
        if (lineAt >= 0 && Routes.hotLine != null) {
            int at = lineAt;
            double[] q = Routes.hotLine;
            Routes.edit(x -> x.points.add(Math.min(at, x.points.size()), new Route.P(Math.round(q[0]), Math.round(q[1]), Math.round(q[2]))));
            lifted.clear();
            held = at;
            heldButton = button;
            Sounds.click();
            ed.buildPanel();
            return true;
        }
        if (aim == null) { ed.say("Aim at the ground", CONFLICT); return true; }
        int[] h = aim;
        Routes.edit(x -> x.points.add(new Route.P(h[0], h[1], h[2])));
        held = r.points.size() - 1;
        heldButton = button;
        Sounds.click();
        if (r.points.size() == 1) ed.say("Now the next point");
        ed.buildPanel();
        return true;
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
        if (i < 0 || i >= Routes.current().points.size()) return;
        change(r -> r.points.remove(i));
        lifted.clear();
        Routes.hot = -1;
        Sounds.danger();
        ed.buildPanel();
    }

    boolean wheel(double v) {
        int d = v > 0 ? 1 : -1;
        Route r = Routes.current();
        if (Routes.hot >= 0 && Routes.hot < r.points.size()) {
            int i = Routes.hot;
            if (freeHeight(r) && !Screen.hasShiftDown()) {
                lifted.add(i);
                slide("y" + i, x -> x.points.get(i).y += d);
                ed.say("Point " + (i + 1) + ": height " + (int) r.points.get(i).y, TEXT_DIM);
            } else {
                slide("w" + i, x -> x.points.get(i).w = Math.max(0.2, Math.min(4, Math.round((x.points.get(i).w + d * 0.1) * 10) / 10.0)));
                ed.say("Point " + (i + 1) + ": " + Math.round(r.points.get(i).w * 100) + " % wide", TEXT_DIM);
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
        if (key == 261) { remove(Routes.hot >= 0 ? Routes.hot : Routes.current().points.size() - 1); return true; }     // Delete
        if (key == 257 || key == 335) { fresh(); return true; }                                                          // Enter
        if (c == 'h' && Routes.hot >= 0 && RouteStyles.opt("gateW").fits(Routes.current().kind())) {
            int i = Routes.hot;
            change(r -> r.points.get(i).gate = !r.points.get(i).gate);
            ed.say(Routes.current().points.get(i).gate ? "Gate at point " + (i + 1) : "No gate at point " + (i + 1));
            Sounds.click();
            return true;
        }
        return false;
    }

    /** Done with this line: the next click starts another one. */
    private void fresh() {
        Routes.begin();
        lifted.clear();
        held = -1;
        ed.say("New line: click the first point");
        Sounds.layerDone();
        ed.buildPanel();
    }

    void close() {
        if (held >= 0) { held = -1; Routes.apply(); }
        Routes.toolOpen = false;
        Routes.hot = -1;
        Routes.hotLine = null;
        Routes.flush();
    }

    String hint(boolean lookMode) {
        boolean cr = dev.poxshapes.Settings.liveCreative;
        String use = cr ? "Right click" : "Left click", hold = cr ? "Hold right" : "Hold left";
        if (Routes.hot >= 0) {
            Route r = Routes.current();
            return hold + " and move: pull the point  \u00b7  " + (freeHeight(r) ? "Wheel: height  \u00b7  Shift + wheel: width" : "Wheel: width here")
                    + (RouteStyles.opt("gateW").fits(r.kind()) ? "  \u00b7  H: gate" : "") + "  \u00b7  " + (cr ? "Left click" : "Delete") + ": take it away";
        }
        if (Routes.hotLine != null) return hold + " and move: pull the line here";
        return use + ": next point  \u00b7  Pull a point or the line to bend it  \u00b7  Wheel: width  \u00b7  Enter: new line  \u00b7  " + (lookMode ? "Alt: cursor" : "Esc: done");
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
            if (x.points.isEmpty()) return "Click the first point on the ground";
            if (q == null) return "1 point - click the next one";
            return Math.round(q.length) + " long  \u00b7  " + Ui.num(q.placed) + " blocks";
        }, () -> Routes.result() == null ? TEXT_MUTED : TEXT);
        p.label(() -> {
            RouteMaker.Result q = Routes.result();
            return q == null ? "" : q.dug > 0 ? Ui.num(q.dug) + " blocks to dig away" : "Nothing to dig away";
        }, () -> TEXT_DIM);
        for (RouteStyles.Opt o : RouteStyles.opts(r.kind())) if (o.group().isEmpty()) option(p, o);
        for (String g : RouteStyles.groups(r.kind())) {
            fold(p, g);
            if (!open.contains(g)) continue;
            for (RouteStyles.Opt o : RouteStyles.opts(r.kind())) if (o.group().equals(g)) option(p, o);
            if (g.equals(RouteStyles.LINE)) lineButtons(p);
        }
        if (!r.kind().roles.isEmpty()) {
            fold(p, "Blocks");
            if (open.contains("Blocks")) blocks(p, r);
        }
        p.gap(2);
        p.row(16, new Btn("New line", this::fresh).accent().enabled(() -> !Routes.current().points.isEmpty()).tip("Finish this one and start the next, with the same look  [Enter]"),
                new Btn("Other mix", () -> { change(x -> x.seed = System.nanoTime() & 0xFFFFFF); Sounds.click(); }).tip("Spreads blocks, plants and bends another way"));
        if (dev.poxshapes.creative.WorldWriter.creative()) p.add(new Btn("Build it now", () -> {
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
        p.row(16, new Btn("Turn round", () -> { change(x -> java.util.Collections.reverse(x.points)); Sounds.click(); }).tip("The other way: from the last point to the first"),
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
            case "smooth", "shoulder" -> RouteStyles.opt("height").fits(r.kind()) && r.i("height") != 1 && r.kind() != RouteStyles.Kind.RAIL;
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

    private void blocks(Panel p, Route r) {
        for (RouteStyles.Role role : r.kind().roles) {
            String m = r.mix(role.key());
            if (m == null && !r.blocks.containsKey(role.key())) { if (r.style().blocks().get(role.key()) == null && !optional(role.key())) continue; }
            boolean on = openRole.equals(role.key());
            boolean own = r.blocks.containsKey(role.key());
            Palettes.Pal pal = Palettes.get(m);
            p.add(new RoleRow(role.label(), pal == null ? "none" : names(pal), own, on, () -> { openRole = on ? "" : role.key(); Sounds.click(); ed.buildPanel(); })
                    .tip(on ? "Click to fold it away" : "Click to change the blocks" + (own ? " (your own choice)" : " (from the style)")), 16);
            if (!on) continue;
            String[] pals = Palettes.names();
            String[] opts = new String[pals.length + 2];
            opts[0] = "From the style";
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
                    Palettes.Pal q = Palettes.get(Routes.current().mix(role.key()));
                    if (q == null || k >= q.weights.size() || q.weights.get(k) == (int) v) return;
                    Palettes.Pal c = q.copy("x");
                    c.weights.set(k, (int) v);
                    String in = Palettes.inlineAll(c);
                    slide("mix" + role.key() + k, x -> x.blocks.put(role.key(), in));
                }, 0, 20, 1, d -> d < 0.5 ? "off" : Long.toString(Math.round(d))).tip("Share of this block, 0 = not used"), 14);
            }
            p.row(16, new Btn("One block...", () -> ed.pickBlock(st -> set(role.key(), one(st)))).tip("Only this block"),
                    new Btn("Add block...", () -> ed.pickBlock(st -> {
                        Palettes.Pal q = Palettes.get(Routes.current().mix(role.key()));
                        Palettes.Pal c = q == null ? new Palettes.Pal("x") : q.copy("x");
                        c.blocks.add(LiveEditorScreen.idOf(st));
                        c.weights.add(5);
                        set(role.key(), Palettes.inline(c));
                    })).tip("One more block in the mix"));
        }
    }

    /** Roles a style may leave out but the player can fill. */
    private static boolean optional(String role) { return role.equals("cap") || role.equals("top") || role.equals("post"); }

    private void set(String role, String mix) { change(x -> x.blocks.put(role, mix)); ed.buildPanel(); }

    private static String one(net.minecraft.block.BlockState st) { return "=0;" + LiveEditorScreen.idOf(st) + "*10"; }

    private static double weight(String role, int k) {
        Palettes.Pal q = Palettes.get(Routes.current().mix(role));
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
