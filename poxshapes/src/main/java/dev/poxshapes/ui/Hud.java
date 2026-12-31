package dev.poxshapes.ui;

import dev.poxshapes.Settings;
import dev.poxshapes.Stats;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

import static dev.poxshapes.ui.Theme.*;

/** Block counter panel in Keyscope style. Position: corner presets or freely placed (Settings.hudCorner == 4). */
public final class Hud {
    private Hud() {}

    /** Old fixed width; the panel width now comes from the shared {@link #width()}. */
    public static final int W = 160;
    private static float shownProgress = -1;

    /** What the panel shows. Filled from the live stats or with sample values for the position editor. */
    static final class Data {
        boolean hasShape, generating, layerActive;
        String error, name = "", typeLine = "", part;
        int color, shapes, total, placed, layerLo, layerHi, layerTotal, layerLeft, otherLeft;
        String toast;
        boolean check; int wrong;
        /** A path, wall, river ...: what stands there is not wrong, it is ground to swap or to dig away. */
        boolean route, tool;
        String offset, session, note, hint, fix;
        String place, placeName, turn, focus, rec, extra, zone;
        boolean placeOk;
        int ori, zoneColor;
        /** Blocks still needed per type: {palette index, total, left}; names / blocks for the icons. */
        int[][] mats; String[] matNames; Object[] matBlocks; int matMore;
        /** Task card: the block that comes next (most missing one), how many of it, and whether you carry none. */
        String nextName; Object nextBlock; int nextLeft; boolean nextMissing;
    }

    static Data live() {
        Data d = new Data();
        Shape s = Stats.shape;
        if (Stats.toast != null && System.currentTimeMillis() < Stats.toastUntil) d.toast = Stats.toast;
        if (s == null) return d;
        d.hasShape = true;
        d.name = s.name;
        if (dev.poxshapes.Part.on(s)) d.part = dev.poxshapes.Part.label(s);
        d.color = s.color;
        d.typeLine = s.type.name + "  " + s.rt.sizeX + "×" + s.rt.sizeY + "×" + s.rt.sizeZ;
        d.error = s.rt.error;
        d.generating = s.rt.generating;
        d.shapes = Stats.shownCount;
        d.total = Stats.total;
        d.placed = Stats.placed;
        d.layerActive = Stats.layerActive;
        d.layerLo = Stats.layerLo; d.layerHi = Stats.layerHi;
        d.layerTotal = Stats.layerTotal; d.layerLeft = Stats.layerLeft;
        d.otherLeft = Stats.otherLeft;
        if (Settings.hudOffset) {
            var p = MinecraftClient.getInstance().player;
            if (p != null) {
                int dx = (int) Math.floor(p.getX()) - s.x, dy = (int) Math.floor(p.getY()) - s.y, dz = (int) Math.floor(p.getZ()) - s.z;
                d.offset = "X" + sign(dx) + "  Y" + sign(dy) + "  Z" + sign(dz);
            }
        }
        if (Settings.hudSession) {
            d.session = "+" + Ui.num(Stats.sessionPlaced) + "  \u00b7  " + Stats.eta(d.total - d.placed);
        }
        if (!s.note.isEmpty()) d.note = s.note;
        if (Settings.guideBeam && Stats.guide != null) d.hint = Stats.blockAt(s, Stats.guide);
        d.fix = Stats.misHere;
        if (Settings.placeHints && Stats.placeHint != null) { d.place = Stats.placeHint; d.placeName = Stats.aimName; d.placeOk = Stats.placeOk; }
        d.turn = Stats.turnHere;
        d.tool = Stats.turnTool;
        d.route = !s.route.isEmpty();
        d.extra = Stats.noteHere != null ? "Note: " + Stats.noteHere : Stats.extraHere;
        d.focus = dev.poxshapes.Focus.name();
        var pl = MinecraftClient.getInstance().player;
        if (Settings.zoneHud && pl != null) {
            dev.poxshapes.Plan.Zone z = dev.poxshapes.Plan.zoneAt(pl.getX(), pl.getY(), pl.getZ());
            if (z != null) { d.zone = "Zone: " + z.name + (z.owner.isEmpty() ? "" : " (" + z.owner + ")"); d.zoneColor = z.color; }
        }
        d.ori = Settings.markOrientation ? Stats.orientation : 0;
        if (dev.poxshapes.BuildWatch.recording) d.rec = "REC  " + Ui.num(dev.poxshapes.BuildWatch.recCount) + " blocks";
        d.check = Stats.checkActive;
        d.wrong = Math.max(0, Stats.wrong);
        if (Stats.hudMats != null && s.rt.paletteNames != null) {
            java.util.List<int[]> rows = new java.util.ArrayList<>();
            int more = 0;
            for (int[] r : Stats.hudMats) {
                if (r[2] <= 0) continue;
                if (rows.size() < Settings.hudMaterialsRows) rows.add(r); else more++;
            }
            d.mats = rows.toArray(new int[0][]);
            d.matNames = s.rt.paletteNames;
            d.matBlocks = s.rt.paletteBlocks;
            d.matMore = more;
            for (int[] r : Stats.hudMats) {
                if (r[2] <= 0 || r[0] < 0 || r[0] >= s.rt.paletteNames.length) continue;
                d.nextName = s.rt.paletteNames[r[0]];
                d.nextBlock = s.rt.paletteBlocks != null && r[0] < s.rt.paletteBlocks.length ? s.rt.paletteBlocks[r[0]] : null;
                d.nextLeft = r[2];
                d.nextMissing = !carries(d.nextBlock);
                break;
            }
        }
        return d;
    }

    /** True when the player has this block in the inventory (always in creative mode, or when it cannot be told). */
    private static boolean carries(Object block) {
        var p = MinecraftClient.getInstance().player;
        if (p == null || p.getAbilities().creativeMode || !(block instanceof net.minecraft.block.Block b)) return true;
        net.minecraft.item.Item item = b.asItem();
        if (item == net.minecraft.item.Items.AIR) return true;
        var inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).isOf(item)) return true;
        return false;
    }

    public static final String GUIDE = "poxshapes:guide";

    /** Build guide panel: step, layer, blocks left in the step, bar, keys. */
    static void drawGuide(DrawContext c) {
        int cur = dev.poxshapes.BuildGuide.current, n = dev.poxshapes.BuildGuide.count();
        int size = dev.poxshapes.BuildGuide.size(cur), left = dev.poxshapes.BuildGuide.left(cur);
        dev.poxshapes.core.PoxPanel.Builder p = dev.poxshapes.core.PoxPanel.begin(GUIDE, dev.poxshapes.core.PoxPanel.DEFAULT_WIDTH);
        p.accent(0xFF000000 | GOOD);
        p.header("BUILD GUIDE", n == 0 ? "" : (cur + 1) + " / " + n);
        var s = dev.poxshapes.BuildGuide.shape;
        if (s != null) text(p, "shape", s.name, WHITE);
        if (n == 0) text(p, "wait", "One moment...", TEXT_MUTED);
        else line(p, "step", "Step " + (cur + 1), "Y " + dev.poxshapes.BuildGuide.layerOf(cur), ACCENT_LIGHT);
        if (n > 0) line(p, "left", "Left in this step", left + " / " + size, left == 0 ? GOOD : WHITE);
        float prog = size == 0 ? 0 : (size - left) / (float) size;
        p.custom("bar", 6, (cc, x, y, iw) -> {
            Ui.pill(cc, x, y, iw, 4, a(PANEL_LIGHT));
            int fw = Math.round(iw * Math.max(0, Math.min(1, prog)));
            if (fw >= 2) Ui.pill(cc, x, y, fw, 4, a(GOOD));
        });
        float all = n == 0 ? 0 : (cur + prog) / n;
        line(p, "all", "Whole shape", Math.round(all * 100) + "%", TEXT_DIM);
        text(p, "keys", "Next / back: " + dev.poxshapes.PoxShapes.keyName(dev.poxshapes.PoxShapes.LAYER_UP) + " / "
                + dev.poxshapes.PoxShapes.keyName(dev.poxshapes.PoxShapes.LAYER_DOWN), TEXT_MUTED);
        int h = p.height();
        // under the block counter (same side), so the two do not cover each other or other HUDs
        int[] counter = position(c.getScaledWindowWidth(), c.getScaledWindowHeight(), height(live().hasShape ? live() : sample()));
        int x = counter[0], y = counter[1] + counter[3] + 4;
        if (y + h > c.getScaledWindowHeight() - 4) y = Math.max(4, counter[1] - h - 4);
        p.draw(c, x, y);
    }

    static String sign(int v) { return v > 0 ? "+" + v : Integer.toString(v); }

    static Data sample() {
        Data d = live();
        if (d.hasShape) return d;
        d.hasShape = true;
        d.name = "Example shape";
        d.color = ACCENT;
        d.typeLine = "Sphere  25×25×25";
        d.shapes = 1;
        d.total = 1550; d.placed = 620;
        d.nextName = "Stone Bricks"; d.nextLeft = 24;
        return d;
    }

    public static final String PART = "poxshapes:info";

    /** Rows the player can switch off in "Move HUD". */
    public static void declarePanel() {
        P.declare(GUIDE, "Build guide", P.row("shape", "Shape"), P.row("step", "Step and layer"), P.row("left", "Left in the step"),
                P.row("bar", "Progress bar"), P.row("all", "Whole shape"), P.row("keys", "Keys"));
        P.declare(PART, "Block counter", P.row("type", "Shape type"), P.row("notes", "Hints and notes"),
                P.row("blocks", "Blocks"), P.row("placed", "Placed"), P.row("bar", "Progress bar"), P.row("left", "Left"),
                P.row("stacks", "Left in stacks"), P.row("layer", "Layer"), P.row("others", "Other shapes"),
                P.row("origin", "To origin"), P.row("session", "Session"), P.row("materials", "Needed blocks"),
                P.row("wrong", "Wrong / turned blocks"));
    }

    private static final class P {
        static void declare(String id, String name, dev.poxshapes.core.PoxPanel.RowInfo... rows) { dev.poxshapes.core.PoxPanel.declare(id, name, rows); }
        static dev.poxshapes.core.PoxPanel.RowInfo row(String id, String label) { return dev.poxshapes.core.PoxPanel.row(id, label); }
    }

    static int height(Data d) {
        return build(d).height();
    }

    public static int width() {
        return dev.poxshapes.core.PoxPanel.width(PART, dev.poxshapes.core.PoxPanel.DEFAULT_WIDTH);
    }

    public static float scale() { return Math.max(0.5f, Math.min(2f, Settings.hudScale)); }

    /** Top-left corner on screen (GUI pixels) for a panel of the given unscaled height. */
    public static int[] position(int sw, int sh, int h) {
        float sc = scale();
        int w = Math.round(width() * sc), hh = Math.round(h * sc);
        int x, y;
        switch (Settings.hudCorner) {
            case 1 -> { x = 6; y = 6; }
            case 2 -> { x = sw - w - 6; y = Math.max(6, sh - hh - 50); }
            case 3 -> { x = 6; y = Math.max(6, sh - hh - 50); }
            case 4 -> {
                x = Math.round(Settings.hudFx * Math.max(0, sw - w));
                y = Math.round(Settings.hudFy * Math.max(0, sh - hh));
            }
            default -> { x = sw - w - 6; y = 6; }
        }
        return new int[]{x, y, w, hh};
    }

    public static void render(DrawContext c, RenderTickCounter tick) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Settings.hud || mc.options.hudHidden || mc.world == null) return;
        if (mc.currentScreen instanceof HudEditScreen) return; // the editor draws its own preview
        if (mc.currentScreen == null) {
            dev.poxshapes.core.PoxHud.draw(c, "poxshapes:banner", "Done banner", () -> dev.poxshapes.Celebrate.render(c));
            String adj = dev.poxshapes.Adjust.label();
            if (adj != null) dev.poxshapes.core.PoxHud.draw(c, "poxshapes:adjust", "Adjust label", () -> {
                int w = Ui.width(adj) + 10, x = c.getScaledWindowWidth() / 2 - w / 2, y = c.getScaledWindowHeight() - 72;
                c.fill(x, y, x + w, y + 13, a(BG) & 0xE0FFFFFF);
                c.fill(x, y + 12, x + w, y + 13, a(ACCENT));
                Ui.text(c, adj, x + 5, y + 3, WHITE);
            });
            if (dev.poxshapes.CopyBuild.active()) dev.poxshapes.core.PoxHud.draw(c, "poxshapes:copy", "Copy a build", () -> dev.poxshapes.CopyBuild.render(c));
            if (dev.poxshapes.BuildGuide.active()) dev.poxshapes.core.PoxHud.draw(c, GUIDE, "Build guide", () -> drawGuide(c));
        }
        Data d = live();
        if (!d.hasShape && d.toast == null) return;
        if (mc.currentScreen instanceof PoxScreen && Settings.hudCorner == 1) return; // would overlap the editor
        int h = height(d);
        int[] p = position(c.getScaledWindowWidth(), c.getScaledWindowHeight(), h);
        // through the shared code: with PoxKeyAtlas installed it can be moved there ("Move HUD") like every other HUD
        dev.poxshapes.core.PoxHud.draw(c, "poxshapes:info", "Block counter", () -> draw(c, d, p[0], p[1], h));
    }

    /** Draws the panel for the position editor; returns {x, y, w, h} on screen. */
    public static int[] drawPreview(DrawContext c) {
        Data d = sample();
        int h = height(d);
        int[] p = position(c.getScaledWindowWidth(), c.getScaledWindowHeight(), h);
        draw(c, d, p[0], p[1], h);
        return p;
    }

    public static int previewHeight() { return height(sample()); }

    static void draw(DrawContext c, Data d, int px, int py, int h) {
        float sc = scale();
        c.getMatrices().push();
        c.getMatrices().translate((float) px, (float) py, 0f);
        c.getMatrices().scale(sc, sc, 1f);
        build(d).draw(c, 0, 0);
        c.getMatrices().pop();
    }

    private static void text(dev.poxshapes.core.PoxPanel.Builder p, String row, String s, int rgb) {
        p.custom(row, 10, (c, x, y, iw) -> Ui.text(c, Ui.fit(s, iw), x, y, rgb));
    }

    private static void line(dev.poxshapes.core.PoxPanel.Builder p, String row, String label, String value, int valueColor) {
        p.custom(row, 10, (c, x, y, iw) -> {
            Ui.textRight(c, value, x + iw, y, valueColor);
            Ui.text(c, Ui.fit(label, iw - Ui.width(value) - 4), x, y, TEXT_DIM);
        });
    }

    /** The panel rows. */
    static dev.poxshapes.core.PoxPanel.Builder build(Data d) {
        dev.poxshapes.core.PoxPanel.Builder p = dev.poxshapes.core.PoxPanel.begin(PART, dev.poxshapes.core.PoxPanel.DEFAULT_WIDTH);
        p.accent(0xFF000000 | ACCENT);
        if (d.hasShape && Settings.hudStyle == 0) {
            card(p, d);
        } else if (d.hasShape) {
            p.header("POXSHAPES", d.shapes > 0 ? d.shapes + (d.shapes == 1 ? " shape" : " shapes") : "");
            p.custom(null, 11, (c, x, y, iw) -> {
                c.fill(x, y + 2, x + 4, y + 6, a(d.color));
                Ui.text(c, Ui.fit(d.name, iw - 8), x + 8, y, WHITE);
            });
            text(p, "type", d.typeLine, TEXT_DIM);
            if (d.part != null) line(p, null, "Part", d.part, ACCENT_LIGHT);
            if (d.note != null) text(p, "notes", "\u00bb " + d.note, ACCENT_LIGHT);
            if (d.fix != null) text(p, null, "Should be: " + d.fix, DANGER);
            if (d.hint != null) text(p, "notes", "Next: " + d.hint, GOOD);
            if (d.focus != null) text(p, null, "Focus: " + d.focus, ACCENT_LIGHT);
            if (d.rec != null) p.custom(null, 10, (c, x, y, iw) -> {
                if ((System.currentTimeMillis() / 500) % 2 == 0) c.fill(x, y + 2, x + 5, y + 7, a(DANGER));
                Ui.text(c, d.rec, x + 9, y, DANGER);
            });
            if (d.place != null) {
                text(p, null, "Place: " + (d.placeName == null ? "" : d.placeName), TEXT);
                text(p, null, (d.placeOk ? "\u2713 " : "\u203a ") + d.place, d.placeOk ? GOOD : CONFLICT);
            }
            if (d.turn != null) text(p, null, d.tool ? d.turn : "Turn: " + d.turn, CONFLICT);
            if (d.extra != null) text(p, "notes", "\u2139 " + d.extra, ACCENT_LIGHT);
            if (d.zone != null) text(p, null, d.zone, d.zoneColor);
            p.gap();
            if (d.error != null) {
                p.custom(null, 11, (c, x, y, iw) -> {
                    Ui.icon(c, "warn", x, y + 1, CONFLICT);
                    Ui.text(c, Ui.fit(d.error, iw - 10), x + 10, y, CONFLICT);
                });
            } else if (d.generating) {
                p.custom(null, 11, (c, x, y, iw) -> Ui.text(c, "Generating" + ".".repeat((int) (System.currentTimeMillis() / 300 % 4)), x, y, ACCENT_LIGHT));
            } else {
                int total = d.total, placed = d.placed, left = total - placed;
                line(p, "blocks", "Blocks", Ui.num(total), TEXT);
                int pct = total == 0 ? 0 : (int) Math.floor(placed * 100.0 / total);
                line(p, "placed", "Placed", Ui.num(placed) + "  " + pct + "%", placed >= total && total > 0 ? GOOD : TEXT);
                if (p.shown("bar")) {
                    float target = total == 0 ? 0 : placed / (float) total;
                    if (shownProgress < 0 || !Settings.animations) shownProgress = target;
                    else shownProgress += (target - shownProgress) * 0.15f;
                    float prog = shownProgress;
                    p.custom("bar", 6, (c, x, y, iw) -> {
                        Ui.pill(c, x, y, iw, 4, a(PANEL_LIGHT));
                        int fw = Math.round(iw * Math.max(0, Math.min(1, prog)));
                        if (fw >= 2) Ui.pill(c, x, y, fw, 4, a(GOOD));
                    });
                }
                line(p, "left", "Left", Ui.num(left), left == 0 ? GOOD : WHITE);
                p.custom("stacks", 10, (c, x, y, iw) -> Ui.textRight(c, stacks(left), x + iw, y, TEXT_MUTED));
                if (d.layerActive && p.shown("layer")) {
                    p.gap();
                    String lay = d.layerLo == d.layerHi ? "Layer Y " + d.layerLo : "Layers " + d.layerLo + ".." + d.layerHi;
                    p.custom("layer", 10, (c, x, y, iw) -> {
                        Ui.text(c, lay, x, y, ACCENT_LIGHT);
                        Ui.textRight(c, d.layerTotal == 0 ? "empty" : Ui.num(d.layerLeft) + " left", x + iw, y,
                                d.layerTotal > 0 && d.layerLeft == 0 ? GOOD : TEXT);
                    });
                    p.custom("layer", 10, (c, x, y, iw) -> Ui.textRight(c, stacks(d.layerLeft), x + iw, y, TEXT_MUTED));
                }
                if (d.shapes > 1) line(p, "others", "Other shapes", Ui.num(d.otherLeft) + " left", TEXT_DIM);
                boolean origin = d.offset != null && p.shown("origin"), session = d.session != null && p.shown("session");
                if (origin || session) p.gap();
                if (origin) line(p, "origin", "To origin", d.offset, TEXT_DIM);
                if (session) line(p, "session", "Session", d.session, TEXT_DIM);
                if (d.mats != null && p.shown("materials")) {
                    p.separator();
                    text(p, "materials", Settings.hudMaterialsLayer && Settings.layerMode != 0 ? "Needed (layer)" : "Needed", TEXT_MUTED);
                    if (d.mats.length == 0) text(p, "materials", "Nothing left", GOOD);
                    for (int[] r : d.mats) {
                        p.custom("materials", 11, (c, x, y, iw) -> {
                            int pv = r[0];
                            icon(c, d.matBlocks != null && pv < d.matBlocks.length ? d.matBlocks[pv] : null, x, y - 1);
                            String cnt = Ui.num(r[2]);
                            String st = r[2] >= 64 ? "  " + shortStacks(r[2]) : "";
                            int cw = Ui.width(cnt + st);
                            String nm = d.matNames != null && pv < d.matNames.length && d.matNames[pv] != null ? d.matNames[pv] : "?";
                            int right = x + iw;
                            Ui.text(c, Ui.fit(nm, iw - 12 - cw - 4), x + 11, y, TEXT);
                            Ui.textRight(c, cnt, right - Ui.width(st), y, WHITE);
                            if (!st.isEmpty()) Ui.textRight(c, st, right, y, TEXT_MUTED);
                        });
                    }
                    if (d.matMore > 0) text(p, "materials", "+ " + d.matMore + " more types", TEXT_MUTED);
                }
                boolean wrong = (d.check || d.ori > 0) && p.shown("wrong");
                if (wrong) p.gap();
                if (d.check && wrong) p.custom("wrong", 10, (c, x, y, iw) -> {
                    if (d.wrong > 0) Ui.icon(c, d.route ? "swap" : "warn", x, y + 1, d.route ? ACCENT_LIGHT : DANGER);
                    String v = d.wrong > 0 ? Ui.num(d.wrong) : "none";
                    int lx = d.wrong > 0 ? x + 10 : x;
                    Ui.text(c, Ui.fit(d.route ? "Swap or dig" : "Wrong blocks", x + iw - Ui.width(v) - 4 - lx), lx, y, d.wrong > 0 ? d.route ? ACCENT_LIGHT : DANGER : TEXT_DIM);
                    Ui.textRight(c, v, x + iw, y, d.wrong > 0 ? d.route ? ACCENT_LIGHT : DANGER : GOOD);
                });
                if (d.ori > 0 && wrong) line(p, "wrong", d.route ? "With a tool" : "Turned wrong", Ui.num(d.ori), CONFLICT);
            }
        }
        if (d.toast != null) {
            if (d.hasShape) p.separator();
            for (String l : Ui.wrap(d.toast, width() - 14)) text(p, null, l, GOOD);
        }
        return p;
    }

    /** Task card: the shape, a bar, what comes next - and warnings only when something is wrong. */
    private static void card(dev.poxshapes.core.PoxPanel.Builder p, Data d) {
        int total = d.total, placed = d.placed, left = Math.max(0, total - placed);
        boolean busy = d.error != null || d.generating;
        int pct = total == 0 ? 0 : (int) Math.floor(placed * 100.0 / total);
        p.header("POXSHAPES", busy ? "" : left == 0 && total > 0 ? "done" : pct + "%");
        p.custom(null, 11, (c, x, y, iw) -> {
            c.fill(x, y + 2, x + 4, y + 6, a(d.color));
            Ui.text(c, Ui.fit(d.name, iw - 8), x + 8, y, WHITE);
        });
        if (d.part != null) line(p, null, "Part", d.part, ACCENT_LIGHT);
        if (d.error != null) {
            p.custom(null, 11, (c, x, y, iw) -> {
                Ui.icon(c, "warn", x, y + 1, CONFLICT);
                Ui.text(c, Ui.fit(d.error, iw - 10), x + 10, y, CONFLICT);
            });
            return;
        }
        if (d.generating) {
            p.custom(null, 11, (c, x, y, iw) -> Ui.text(c, "Generating" + ".".repeat((int) (System.currentTimeMillis() / 300 % 4)), x, y, ACCENT_LIGHT));
            return;
        }
        if (p.shown("bar")) {
            float target = total == 0 ? 0 : placed / (float) total;
            if (shownProgress < 0 || !Settings.animations) shownProgress = target;
            else shownProgress += (target - shownProgress) * 0.15f;
            float prog = shownProgress;
            p.custom("bar", 6, (c, x, y, iw) -> {
                Ui.pill(c, x, y, iw, 4, a(PANEL_LIGHT));
                int fw = Math.round(iw * Math.max(0, Math.min(1, prog)));
                if (fw >= 2) Ui.pill(c, x, y, fw, 4, a(GOOD));
            });
        }
        // what comes next
        boolean layer = d.layerActive && d.layerTotal > 0;
        if (left == 0) {
            text(p, null, total > 0 ? "Finished - every block is placed" : "No blocks", GOOD);
        } else if (d.hint != null || d.nextName != null) {
            String name = d.hint != null ? d.hint : d.nextName;
            boolean counted = d.nextName != null && d.nextName.equals(name);
            p.custom("materials", 11, (c, x, y, iw) -> {
                int nx = x + Ui.text(c, "Next", x, y, TEXT_MUTED) + 5;
                if (counted) { icon(c, d.nextBlock, nx, y - 1); nx += 11; }
                String cnt = counted ? Ui.num(d.nextLeft) : "";
                Ui.text(c, Ui.fit(name, x + iw - nx - Ui.width(cnt) - 4), nx, y, WHITE);
                Ui.textRight(c, cnt, x + iw, y, TEXT);
            });
        } else {
            line(p, "left", "Left", Ui.num(layer ? d.layerLeft : left) + (layer ? " in this layer" : left == 1 ? " block" : " blocks"), WHITE);
        }
        if (d.layerActive && left > 0) {
            String lay = d.layerLo == d.layerHi ? "Layer Y " + d.layerLo : "Layers " + d.layerLo + ".." + d.layerHi;
            line(p, "layer", lay, d.layerTotal == 0 ? "empty" : d.layerLeft == 0 ? "done" : Ui.num(d.layerLeft) + " left",
                    d.layerTotal > 0 && d.layerLeft == 0 ? GOOD : TEXT);
        } else if (left > 0 && (d.hint != null || d.nextName != null)) {
            line(p, "left", "Left", Ui.num(left), TEXT);
        }
        // only when you look at a block that needs something
        if (d.fix != null) text(p, null, "Should be: " + d.fix, DANGER);
        if (d.place != null) text(p, null, (d.placeOk ? "\u2713 " : "\u203a ") + d.place, d.placeOk ? GOOD : CONFLICT);
        if (d.turn != null) text(p, null, d.tool ? d.turn : "Turn: " + d.turn, CONFLICT);
        if (d.rec != null) p.custom(null, 10, (c, x, y, iw) -> {
            if ((System.currentTimeMillis() / 500) % 2 == 0) c.fill(x, y + 2, x + 5, y + 7, a(DANGER));
            Ui.text(c, d.rec, x + 9, y, DANGER);
        });
        // warnings: only when something is missing or wrong
        if (left > 0 && d.nextMissing && d.nextName != null) warn(p, "materials", "No " + d.nextName + " with you", CONFLICT);
        if (d.route) {
            if (d.check && d.wrong > 0) line(p, "wrong", "Swap or dig", Ui.num(d.wrong), ACCENT_LIGHT);
            if (d.ori > 0) line(p, "wrong", "With a tool", Ui.num(d.ori), CONFLICT);
            return;
        }
        if (d.check && d.wrong > 0) warn(p, "wrong", Ui.num(d.wrong) + (d.wrong == 1 ? " wrong block" : " wrong blocks"), DANGER);
        if (d.ori > 0) warn(p, "wrong", Ui.num(d.ori) + " turned the wrong way", CONFLICT);
    }

    private static void warn(dev.poxshapes.core.PoxPanel.Builder p, String row, String s, int rgb) {
        p.custom(row, 10, (c, x, y, iw) -> {
            Ui.icon(c, "warn", x, y + 1, rgb);
            Ui.text(c, Ui.fit(s, iw - 10), x + 10, y, rgb);
        });
    }

    private static final java.util.Map<Object, net.minecraft.item.ItemStack> ICONS = new java.util.HashMap<>();

    /** Small (half size) item icon of a block. */
    private static void icon(DrawContext c, Object block, int x, int y) {
        net.minecraft.item.ItemStack st = null;
        if (block instanceof net.minecraft.block.Block b) {
            st = ICONS.computeIfAbsent(b, k -> { try { return new net.minecraft.item.ItemStack(b); } catch (Exception e) { return null; } });
        }
        if (st == null || st.isEmpty()) { c.fill(x + 1, y + 1, x + 8, y + 8, a(TEXT_MUTED)); return; }
        c.getMatrices().push();
        c.getMatrices().translate((float) x, (float) y, 0f);
        c.getMatrices().scale(0.5625f, 0.5625f, 1f);
        c.drawItem(st, 0, 0);
        c.getMatrices().pop();
    }

    /** "3s+12" style stacks for tight rows. */
    static String shortStacks(int n) {
        int st = n / 64, rest = n % 64;
        return rest == 0 ? st + "×64" : st + "×64+" + rest;
    }

    public static String stacks(int n) {
        int st = n / 64, rest = n % 64;
        String s = st > 0 ? st + " × 64" + (rest > 0 ? " + " + rest : "") : rest + "";
        if (n >= 1728) s += String.format(java.util.Locale.US, "  (%.1f SB)", n / 1728.0);
        return s;
    }
}
