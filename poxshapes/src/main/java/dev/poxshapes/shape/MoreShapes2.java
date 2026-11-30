package dev.poxshapes.shape;

import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static dev.poxshapes.shape.MoreShapes.*;
import static dev.poxshapes.shape.ParamSpec.*;
import static dev.poxshapes.shape.ShapeType.radius;

/**
 * Bridges, ships, aircraft, rockets and space shapes. Ships and aircraft point east (bow / nose at +X, centred on
 * Z), rockets stand upright. Most come with real block palettes (switch "Real blocks" off for one colour).
 */
final class MoreShapes2 {
    private MoreShapes2() {}

    static final String BRIDGES = "Bridges", SHIPS = "Ships & aircraft", SPACE = "Rockets & space";

    // ================================================================== helpers
    /** Half width of a hull at u (0 = stern, 1 = bow). {@code fb} bow length, {@code fs} stern rounding (fractions). */
    static double hullHalf(double u, double W, double fb, double fs) {
        double f;
        if (u > 1 - fb) f = Math.sqrt(Math.max(0, 1 - sq((u - (1 - fb)) / fb)));
        else if (u < fs) f = 0.7 + 0.3 * Math.sqrt(Math.max(0, u / fs));
        else f = 1;
        return W / 2 * f;
    }

    /** Hull volume: length L along X, width W, height D; {@code k} = how round the bottom is (0.2 boxy .. 0.7 round). */
    static Inside hull(int L, double W, int D, double fb, double fs, double k) {
        return (x, y, z) -> {
            if (x < 0 || x >= L || y < 0 || y > D) return false;
            double u = x / (double) Math.max(1, L - 1);
            double fd = Math.pow((y + 1.0) / (D + 1.0), k);
            return Math.abs(z) <= hullHalf(u, W, fb, fs) * fd + 0.3;
        };
    }

    /** Hull skin (open at the top) with an optional deck in the top layer; below {@code lowY} the lower colour. */
    static void hullShell(B b, Inside in, int L, double W, int D, boolean deck, int tHull, int tLow, int lowY, int tDeck) {
        int Z = (int) Math.ceil(W / 2) + 1;
        for (int y = 0; y <= D; y++) for (int x = 0; x < L; x++) for (int z = -Z; z <= Z; z++) {
            if (!in.at(x, y, z)) continue;
            boolean edge = !in.at(x + 1, y, z) || !in.at(x - 1, y, z) || !in.at(x, y - 1, z) || !in.at(x, y, z + 1) || !in.at(x, y, z - 1);
            if (edge) b.put(x, y, z, y < lowY ? tLow : tHull);
            else if (deck && y == D) b.put(x, y, z, tDeck);
        }
    }

    /** Half width of the deck of {@link #hull} at x. */
    static double deckHalf(int x, int L, double W, double fb, double fs) {
        return hullHalf(x / (double) Math.max(1, L - 1), W, fb, fs);
    }

    /** A sail across Z at x = mx, from y0 to y1, bulging towards +X. */
    static void sail(B b, int mx, int y0, int y1, double hz, double bulge, int tag) {
        for (int y = y0; y <= y1; y++) for (int z = (int) -Math.round(hz); z <= Math.round(hz); z++) {
            double dx = bulge * (1 - sq(z / (hz + 0.5))) * Math.sin(Math.PI * (y - y0 + 0.5) / (y1 - y0 + 1));
            b.put(mx + (int) Math.round(dx), y, z, tag);
        }
    }

    interface Tag3 { int at(int x, int y, int z); }

    /** Body of revolution along X: radius r(u) for u 0..1 over x0..x1, axis at (cy, cz). */
    static void tubeX(B b, int x0, int x1, double cy, double cz, DoubleUnaryOperator r, boolean hollow, Tag3 tag) {
        for (int x = x0; x <= x1; x++) {
            double u = (x - x0) / (double) Math.max(1, x1 - x0);
            double rr = r.applyAsDouble(u);
            double rp = r.applyAsDouble(Math.max(0, u - 1.0 / Math.max(1, x1 - x0))), rn = r.applyAsDouble(Math.min(1, u + 1.0 / Math.max(1, x1 - x0)));
            if (rr < 0.3) { b.put(x, (int) Math.round(cy), (int) Math.round(cz), tag.at(x, (int) Math.round(cy), (int) Math.round(cz))); continue; }
            int R = (int) Math.ceil(rr) + 1;
            for (int y = (int) Math.floor(cy) - R; y <= (int) Math.ceil(cy) + R; y++)
                for (int z = (int) Math.floor(cz) - R; z <= (int) Math.ceil(cz) + R; z++) {
                    double d = Math.hypot(y - cy, z - cz);
                    if (d > rr + 0.5) continue;
                    // hollow: keep the skin, also where the neighbouring slices are thinner (no holes at tapers)
                    if (hollow && d < rr - 0.6 && d < Math.min(rp, rn) - 0.6 && x != x0 && x != x1) continue;
                    b.put(x, y, z, tag.at(x, y, z));
                }
        }
    }

    /** Upright body of revolution: radius r(u) over y0..y1. */
    static void tubeY(B b, int y0, int y1, double cx, double cz, DoubleUnaryOperator r, boolean hollow, Tag3 tag) {
        for (int y = y0; y <= y1; y++) {
            double u = (y - y0) / (double) Math.max(1, y1 - y0);
            double rr = r.applyAsDouble(u);
            double rp = r.applyAsDouble(Math.max(0, u - 1.0 / Math.max(1, y1 - y0))), rn = r.applyAsDouble(Math.min(1, u + 1.0 / Math.max(1, y1 - y0)));
            if (rr < 0.3) { b.put((int) Math.round(cx), y, (int) Math.round(cz), tag.at((int) Math.round(cx), y, (int) Math.round(cz))); continue; }
            int R = (int) Math.ceil(rr) + 1;
            for (int x = (int) Math.floor(cx) - R; x <= (int) Math.ceil(cx) + R; x++)
                for (int z = (int) Math.floor(cz) - R; z <= (int) Math.ceil(cz) + R; z++) {
                    double d = Math.hypot(x - cx, z - cz);
                    if (d > rr + 0.5) continue;
                    if (hollow && d < rr - 0.6 && d < Math.min(rp, rn) - 0.6 && y != y0 && y != y1) continue;
                    b.put(x, y, z, tag.at(x, y, z));
                }
        }
    }

    /**
     * A wing (flat, one block thick) at height y: root from x = xr (leading edge) with chord c, span s to both
     * sides (or only +Z), leading edge swept back by {@code sweep} per block, tip chord = c * tip.
     */
    static void wing(B b, double xr, double c, double span, double sweep, double tip, int y, double z0, boolean both, int tag) {
        for (int s = 0; s <= (int) Math.round(span); s++) {
            double f = span <= 0 ? 0 : s / span;
            double lead = xr - sweep * s, ch = c * (1 - (1 - tip) * f);
            for (int x = (int) Math.round(lead - ch); x <= (int) Math.round(lead); x++) {
                b.put(x, y, (int) Math.round(z0 + s), tag);
                if (both) b.put(x, y, (int) Math.round(-z0 - s), tag);
            }
        }
    }

    /** Vertical fin in the X-Y plane at z: from x = xr (leading edge at the bottom), chord c, height h. */
    static void fin(B b, double xr, double c, double h, double sweep, double tip, int y0, int z, int tag) {
        for (int s = 0; s <= (int) Math.round(h); s++) {
            double f = h <= 0 ? 0 : s / h;
            double lead = xr - sweep * s, ch = c * (1 - (1 - tip) * f);
            for (int x = (int) Math.round(lead - ch); x <= (int) Math.round(lead); x++) b.put(x, y0 + s, z, tag);
        }
    }

    static void railLine(B b, int x0, int x1, int y, int z, int post, int tPost, int tRail) {
        for (int x = x0; x <= x1; x++) {
            b.put(x, y, z, (x - x0) % post == 0 ? tPost : tRail);
        }
    }

    // ================================================================== shapes
    static void register() {
        bridges();
        ships();
        aircraft();
        space();
    }

    // ------------------------------------------------------------------ bridges
    static void bridges() {
        add("cablestay", "Cable-stayed bridge", "Deck held by straight cables fanning out from tall pylons", BRIDGES,
                new String[]{"minecraft:smooth_stone", "minecraft:light_gray_concrete", "minecraft:iron_bars", "minecraft:stone_brick_wall"}, (b, p) -> {
            int w = p.i("w"), d = p.i("d"), H = p.i("hp"), np = p.i("pylons") + 1, sp = Math.max(2, p.i("sp")), pd = p.i("pd");
            int z0 = -(d / 2), z1 = z0 + d - 1;
            for (int x = -w; x <= w; x++) {
                for (int z = z0; z <= z1; z++) b.put(x, 0, z, 1);
                if (p.b("rail")) { b.put(x, 1, z0, 4); b.put(x, 1, z1, 4); }
            }
            int[] px = np == 1 ? new int[]{0} : new int[]{-w / 2, w / 2};
            int reach = np == 1 ? w : w / 2;
            for (int cx : px) {
                // A-shaped pylon: two legs that meet at the top
                for (int y = -pd; y <= H; y++) {
                    double t = Math.max(0, y) / (double) H;
                    double zz = (z1 + 1.5) * (1 - t * 0.85);
                    b.put(cx, y, (int) Math.round(zz), 2);
                    b.put(cx, y, (int) Math.round(-zz) + (d % 2 == 0 ? -1 : 0), 2);
                    if (y < 0) for (int z = z0; z <= z1; z++) b.put(cx, y, z, 2);
                }
                for (int y = H; y <= H + 2; y++) b.put(cx, y, 0, 2);
                // cables from the upper part of the pylon to both edges of the deck
                for (int dx = sp; dx <= reach; dx += sp) for (int side : new int[]{-1, 1}) {
                    int x = cx + side * dx;
                    if (x < -w || x > w) continue;
                    double ay = H - (H * 0.4) * (1 - dx / (double) reach);
                    for (int z : new int[]{z0, z1}) {
                        double zt = (z1 + 1.5) * (1 - ay / H * 0.85) * Math.signum(z + 0.5);
                        b.line(cx, ay, zt, x, 1, z, 0, 3);
                    }
                }
            }
        }, REAL, integer("w", "Half length", 30, 6, 512, "Half the length of the bridge"), integer("d", "Width", 7, 3, 32, "Width of the deck"),
                integer("hp", "Pylon height", 24, 6, 200, "Height of the pylons above the deck"),
                choice("pylons", "Pylons", 0, "One pylon in the middle or two", "One", "Two"),
                integer("sp", "Cable spacing", 3, 2, 16, "Distance between cables"), integer("pd", "Pylon depth", 8, 0, 128, "How far the pylons go down"),
                bool("rail", "Railings", true, "Walls on both sides of the deck"));

        add("tiedarch", "Tied arch bridge", "Two arches over the deck with hangers holding it", BRIDGES,
                new String[]{"minecraft:smooth_stone", "minecraft:red_concrete", "minecraft:chain", "minecraft:stone_brick_wall"}, (b, p) -> {
            int w = p.i("w"), d = p.i("d"), H = p.i("ha"), sp = Math.max(2, p.i("sp"));
            int z0 = -(d / 2), z1 = z0 + d - 1;
            for (int x = -w; x <= w; x++) for (int z = z0 - 1; z <= z1 + 1; z++) b.put(x, 0, z, 1);
            for (int z : new int[]{z0 - 1, z1 + 1}) {
                double py = 0;
                for (int x = -w; x <= w; x++) {
                    double y = H * (1 - sq(x / (double) w));
                    b.line(x - 1, py, z, x, y, z, 0, 2);
                    py = y;
                    b.put(x, 1, z, 2);
                    if (x % sp == 0 && y > 2) b.line(x, 2, z, x, y - 1, z, 0, 3);
                }
            }
            if (p.b("brace")) for (int x = -w + sp; x <= w - sp; x += sp * 2) {
                double y = H * (1 - sq(x / (double) w));
                if (y < 6) continue;
                for (int z = z0 - 1; z <= z1 + 1; z++) b.put(x, (int) Math.round(y), z, 2);
            }
            for (int x = -w - 2; x <= -w; x++) for (int y = -p.i("pd"); y < 0; y++) for (int z = z0 - 1; z <= z1 + 1; z++) { b.put(x, y, z, 1); b.put(-x, y, z, 1); }
        }, REAL, integer("w", "Half length", 24, 6, 256, "Half the length of the bridge"), integer("d", "Width", 5, 1, 32, "Width of the road"),
                integer("ha", "Arch height", 12, 3, 128, "Height of the arches above the deck"), integer("sp", "Hanger spacing", 3, 2, 16, "Distance between hangers"),
                bool("brace", "Cross braces", true, "Beams between the arches at the top"), integer("pd", "Pier depth", 6, 0, 128, "How far the end piers go down"));

        add("cantilever", "Cantilever bridge", "Deep steel trusses over two piers, like the Forth Bridge", BRIDGES,
                new String[]{"minecraft:smooth_stone", "minecraft:red_nether_bricks", "minecraft:stone_bricks"}, (b, p) -> {
            int w = p.i("w"), d = p.i("d"), H = p.i("ht"), pd = p.i("pd"), step = 4;
            int pier = (int) Math.round(w * 0.5);
            int z0 = -(d / 2), z1 = z0 + d - 1;
            for (int x = -w; x <= w; x++) for (int z = z0; z <= z1; z++) b.put(x, 0, z, 1);
            java.util.function.IntToDoubleFunction top = x -> {
                double a = Math.abs(Math.abs(x) - pier);
                double reach = Math.max(pier, w - pier);
                return Math.max(2, H * (1 - a / reach));
            };
            for (int z : new int[]{z0 - 1, z1 + 1}) {
                for (int x = -w; x <= w; x++) {
                    b.put(x, 0, z, 2);
                    double t0 = top.applyAsDouble(x), t1 = top.applyAsDouble(Math.min(w, x + 1));
                    b.line(x, t0, z, x + (x < w ? 1 : 0), t1, z, 0, 2);
                }
                for (int x = -w; x <= w; x += step) {
                    double t = top.applyAsDouble(x);
                    b.line(x, 0, z, x, t, z, 0, 2);
                    if (x + step <= w) b.line(x, (x / step) % 2 == 0 ? 0 : t, z, x + step, (x / step) % 2 == 0 ? top.applyAsDouble(x + step) : 0, z, 0, 2);
                }
            }
            for (int x = -w; x <= w; x += step * 2) {
                double t = top.applyAsDouble(x);
                if (t > 4) for (int z = z0 - 1; z <= z1 + 1; z++) b.put(x, (int) Math.round(t), z, 2);
            }
            for (int cx : new int[]{-pier, pier}) for (int x = cx - 2; x <= cx + 2; x++) for (int y = -pd; y < 0; y++)
                for (int z = z0 - 2; z <= z1 + 2; z++) b.put(x, y, z, 3);
        }, REAL, integer("w", "Half length", 40, 10, 512, "Half the length of the bridge"), integer("d", "Width", 5, 1, 32, "Width of the deck"),
                integer("ht", "Truss height", 16, 4, 128, "Height of the trusses over the piers"), integer("pd", "Pier depth", 10, 0, 128, "How far the piers go down"));

        add("moonbridge", "Moon bridge", "Japanese garden bridge: a high round arch walkway with railings", BRIDGES,
                new String[]{"minecraft:spruce_planks", "minecraft:red_terracotta", "minecraft:spruce_fence", "minecraft:stripped_spruce_log"}, (b, p) -> {
            int w = p.i("w"), d = p.i("d");
            double hf = p.get("hf");
            int z0 = -(d / 2), z1 = z0 + d - 1;
            double py = 0;
            for (int x = -w; x <= w; x++) {
                double y = Math.sqrt(Math.max(0, w * w - x * x)) * hf;
                int yi = (int) Math.round(y), lo = (int) Math.round(Math.min(y, py));
                for (int yy = Math.min(lo, yi); yy <= yi; yy++) for (int z = z0; z <= z1; z++) b.put(x, yy, z, 1);
                for (int yy = Math.min(lo, yi); yy <= yi; yy++) { b.put(x, yy, z0 - 1, 2); b.put(x, yy, z1 + 1, 2); }
                b.put(x, yi + 1, z0 - 1, x % 3 == 0 ? 4 : 3);
                b.put(x, yi + 1, z1 + 1, x % 3 == 0 ? 4 : 3);
                if (x % 3 == 0) { b.put(x, yi + 2, z0 - 1, 4); b.put(x, yi + 2, z1 + 1, 4); }
                py = y;
            }
        }, REAL, integer("w", "Half length", 9, 3, 128, "Half the length (= radius of the arch)"), integer("d", "Width", 3, 1, 16, "Width of the walkway"),
                num("hf", "Height", 0.8, 0.3, 1.2, 0.05, "Height of the arch compared to its length (1 = half circle)"));

        add("bascule", "Drawbridge", "Bascule bridge: two leaves that can be raised, with towers at the hinges", BRIDGES,
                new String[]{"minecraft:spruce_planks", "minecraft:stone_bricks", "minecraft:chain", "minecraft:dark_oak_planks"}, (b, p) -> {
            int w = p.i("w"), g = p.i("gap"), d = p.i("d"), th = p.i("th");
            double a = Math.toRadians(p.get("open"));
            int z0 = -(d / 2), z1 = z0 + d - 1;
            for (int x = g; x <= w; x++) for (int z = z0; z <= z1; z++) { b.put(x, 0, z, 4); b.put(-x, 0, z, 4); }
            for (int side : new int[]{-1, 1}) {
                // leaf from the hinge at x = side * g towards the middle
                for (int s = 0; s < g; s++) {
                    int x = (int) Math.round(side * (g - Math.cos(a) * s)), y = (int) Math.round(Math.sin(a) * s);
                    for (int z = z0; z <= z1; z++) b.put(x, y, z, 1);
                }
                // towers on both sides of the hinge
                for (int z : new int[]{z0 - 2, z1 + 2}) {
                    for (int y = -4; y <= th; y++) for (int dx = 0; dx <= 2; dx++) for (int dz = -1; dz <= 1; dz++) {
                        boolean wall = dx == 0 || dx == 2 || dz != 0 || y < 0;
                        if (wall) b.put(side * (g + dx), y, z + dz, 2);
                    }
                    for (int dx = -1; dx <= 3; dx++) for (int dz = -2; dz <= 2; dz++)
                        if ((dx + dz) % 2 == 0 || dx == -1 || dx == 3 || Math.abs(dz) == 2) b.put(side * (g + dx), th + 1, z + dz, 2);
                    // chain from the tower to the tip of the leaf
                    double tx = side * (g - Math.cos(a) * (g - 1)), ty = Math.sin(a) * (g - 1);
                    b.line(side * g, th, z, tx, ty + 1, z0 <= z && z <= z1 ? z : (z < z0 ? z0 : z1), 0, 3);
                }
            }
        }, REAL, integer("w", "Half length", 18, 6, 256, "Half the length of the bridge"), integer("gap", "Leaf length", 7, 2, 64, "Length of each moving leaf"),
                integer("d", "Width", 4, 1, 32, "Width of the deck"), integer("th", "Tower height", 9, 3, 64, "Height of the towers"),
                num("open", "Opened", 0, 0, 85, 5, "How far the leaves are raised (degrees)"));

        add("pontoon", "Pontoon bridge", "Floating deck on barrels, gently following the waves", BRIDGES,
                new String[]{"minecraft:oak_planks", "minecraft:barrel", "minecraft:oak_fence", "minecraft:spruce_log"}, (b, p) -> {
            int w = p.i("w"), d = p.i("d"), sp = Math.max(2, p.i("sp"));
            double wave = p.get("wave");
            int z0 = -(d / 2), z1 = z0 + d - 1;
            for (int x = -w; x <= w; x++) {
                int y = (int) Math.round(wave * Math.sin(x * Math.PI / Math.max(4, sp * 2)));
                for (int z = z0; z <= z1; z++) b.put(x, y, z, 1);
                b.put(x, y + 1, z0, 3);
                b.put(x, y + 1, z1, 3);
                if (Math.floorMod(x, sp) == 0) for (int z = z0; z <= z1; z++) { b.put(x, y - 1, z, 2); b.put(x - 1, y - 1, z, 4); }
            }
        }, REAL, integer("w", "Half length", 20, 4, 512, "Half the length of the bridge"), integer("d", "Width", 3, 1, 16, "Width of the deck"),
                integer("sp", "Float spacing", 4, 2, 16, "Distance between the barrel floats"), num("wave", "Waves", 1, 0, 4, 0.5, "How much the deck moves up and down"));
    }

    // ------------------------------------------------------------------ ships
    static void ships() {
        add("galleon", "Galleon", "Three-masted sailing ship with high castles at both ends", SHIPS,
                new String[]{"minecraft:dark_oak_planks", "minecraft:spruce_planks", "minecraft:white_wool", "minecraft:stripped_dark_oak_log",
                        "minecraft:dark_oak_fence", "minecraft:black_concrete"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(4, L / 6);
            double W = p.get("beam"), fb = 0.28, fs = 0.12;
            Inside in = hull(L, W, D, fb, fs, 0.55);
            hullShell(b, in, L, W, D, true, 1, 6, 2, 2);
            // castles: stern (aft) and forecastle
            int sc = (int) Math.round(L * 0.2), fc0 = (int) Math.round(L * 0.78), fc1 = (int) Math.round(L * 0.9);
            for (int x = 0; x < L; x++) {
                double hw = deckHalf(x, L, W, fb, fs);
                int top = x <= sc ? D + 4 : x >= fc0 && x <= fc1 ? D + 2 : D;
                for (int y = D + 1; y <= top + 1; y++) for (int z = (int) -Math.round(hw); z <= Math.round(hw); z++) {
                    boolean wall = Math.abs(z) >= Math.round(hw) || x == 0 || (x == sc && y <= top) || x == fc0 || x == fc1;
                    if (y == top + 1) { if (Math.abs(z) >= Math.round(hw) || x == 0) b.put(x, y, z, 5); }
                    else if (y == top && top > D) b.put(x, y, z, 2);
                    else if (wall) b.put(x, y, z, 1);
                }
                if (top == D) { int hz = (int) Math.round(hw); b.put(x, D + 1, hz, 5); b.put(x, D + 1, -hz, 5); }
            }
            if (p.b("sails")) {
                double[][] masts = {{0.3, 0.75}, {0.52, 0.95}, {0.72, 0.7}};
                for (double[] m : masts) {
                    int mx = (int) Math.round(L * m[0]), mh = (int) Math.round(L * m[1]);
                    b.line(mx, D, 0, mx, D + mh, 0, 0, 4);
                    double hz = W * 0.75;
                    int s1 = D + 4, s2 = D + mh / 2, s3 = D + (int) (mh * 0.85);
                    b.line(mx, s1, -hz, mx, s1, hz, 0, 4);
                    b.line(mx, s2, -hz * 0.85, mx, s2, hz * 0.85, 0, 4);
                    b.line(mx, s3, -hz * 0.6, mx, s3, hz * 0.6, 0, 4);
                    sail(b, mx + 1, s1 + 1, s2 - 1, hz - 1, 1.5, 3);
                    sail(b, mx + 1, s2 + 1, s3 - 1, hz * 0.85 - 1, 1.2, 3);
                }
                b.line(L - 1, D + 1, 0, L + L * 0.22, D + L * 0.18, 0, 0, 4);
            }
        }, REAL, integer("len", "Length", 40, 16, 256, "Length (bow points east)"), num("beam", "Width", 11, 4, 64, 1, "Widest point"),
                bool("sails", "Masts & sails", true, "Three masts with square sails and a bowsprit"));

        add("longship", "Viking longship", "Long narrow ship with curled bow and stern posts, shields and a striped sail", SHIPS,
                new String[]{"minecraft:spruce_planks", "minecraft:dark_oak_planks", "minecraft:red_wool", "minecraft:white_wool",
                        "minecraft:spruce_log", "minecraft:yellow_wool", "minecraft:blue_wool"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(2, L / 9);
            double W = p.get("beam"), fb = 0.35;
            // symmetric hull: both ends pointed
            Inside in = (x, y, z) -> {
                if (x < 0 || x >= L || y < 0 || y > D) return false;
                double u = x / (double) Math.max(1, L - 1);
                double e = Math.min(u, 1 - u) / fb;
                double f = e >= 1 ? 1 : Math.sqrt(Math.max(0, 1 - sq(1 - e)));
                return Math.abs(z) <= W / 2 * f * Math.pow((y + 1.0) / (D + 1.0), 0.6) + 0.3;
            };
            hullShell(b, in, L, W, D, true, 1, 2, 1, 1);
            // posts at both ends: rise up and outwards, then curl back inwards at the top
            for (int side : new int[]{0, 1}) {
                int dir = side == 0 ? -1 : 1, ex = side == 0 ? 0 : L - 1;
                double r = Math.max(2, D * 1.3);
                double tx = ex + dir * r * 0.9, ty = D + r * 2.2;
                b.line(ex, D, 0, tx, ty, 0, 0, 2);
                double cx = tx - dir * r * 0.55, cy = ty;
                for (int i = 0; i <= 48; i++) {
                    double a = Math.PI * 1.6 * i / 48;
                    double rr = r * 0.55 * (1 - i / 120.0);
                    b.put((int) Math.round(cx + dir * Math.cos(a) * rr), (int) Math.round(cy + Math.sin(a) * rr), 0, 2);
                }
            }
            if (p.b("shields")) for (int x = (int) (L * 0.2); x <= L * 0.8; x += 2) {
                double hw = Math.ceil(W / 2);
                int t = ((x / 2) % 3 == 0) ? 3 : ((x / 2) % 3 == 1) ? 6 : 7;
                b.set(x, D, (int) hw, t); b.set(x, D, (int) -hw, t);
            }
            if (p.b("sail")) {
                int mx = L / 2, mh = (int) Math.round(L * 0.55);
                b.line(mx, 1, 0, mx, D + mh, 0, 0, 5);
                double hz = W * 0.9;
                b.line(mx, D + mh - 1, -hz, mx, D + mh - 1, hz, 0, 5);
                for (int y = D + 3; y <= D + mh - 2; y++) for (int z = (int) -Math.round(hz - 1); z <= Math.round(hz - 1); z++) {
                    double dx = 1.2 * (1 - sq(z / hz)) * Math.sin(Math.PI * (y - D - 3 + 0.5) / (mh - 4));
                    b.put(mx + 1 + (int) Math.round(dx), y, z, Math.floorMod(z, 4) < 2 ? 3 : 4);
                }
            }
        }, REAL, integer("len", "Length", 30, 12, 200, "Length"), num("beam", "Width", 6, 3, 32, 1, "Widest point"),
                bool("shields", "Shields", true, "Coloured shields along the sides"), bool("sail", "Mast & sail", true, "Square striped sail"));

        add("sailboat", "Sailing yacht", "Slim yacht with a tall mast, mainsail and jib", SHIPS,
                new String[]{"minecraft:white_concrete", "minecraft:oak_planks", "minecraft:white_wool", "minecraft:birch_log", "minecraft:blue_concrete"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(2, L / 6);
            double W = p.get("beam"), fb = 0.4, fs = 0.25;
            hullShell(b, hull(L, W, D, fb, fs, 0.45), L, W, D, true, 1, 5, 1, 2);
            for (int y = -2; y < 0; y++) for (int x = L / 3; x <= L / 2; x++) b.put(x, y, 0, 5);   // keel
            int mx = (int) Math.round(L * 0.55), mh = (int) Math.round(L * 1.3);
            b.line(mx, D, 0, mx, D + mh, 0, 0, 4);
            b.line(mx, D + 2, 0, 2, D + 2, 0, 0, 4);                                                   // boom
            if (p.b("sails")) {
                b.tri(new double[]{mx - 1, D + 3, 0}, new double[]{mx - 1, D + mh - 1, 0}, new double[]{3, D + 3, 0}, 0, 3);
                b.tri(new double[]{mx + 1, D + 2, 0}, new double[]{mx + 1, D + mh - 2, 0}, new double[]{L - 2, D + 1, 0}, 0, 3);
            }
        }, REAL, integer("len", "Length", 18, 8, 128, "Length"), num("beam", "Width", 5, 2, 24, 1, "Widest point"),
                bool("sails", "Sails", true, "Mainsail and jib"));

        add("liner", "Ocean liner", "Big passenger ship with decks of cabins and funnels", SHIPS,
                new String[]{"minecraft:black_concrete", "minecraft:red_concrete", "minecraft:white_concrete", "minecraft:orange_concrete",
                        "minecraft:black_terracotta", "minecraft:oak_planks", "minecraft:light_blue_stained_glass"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(5, L / 9), decks = p.i("decks"), nf = p.i("funnels");
            double W = p.get("beam"), fb = 0.22, fs = 0.1;
            hullShell(b, hull(L, W, D, fb, fs, 0.35), L, W, D, true, 1, 2, 2, 6);
            // portholes
            for (int x = 3; x < L - 3; x += 2) for (int s : new int[]{-1, 1}) {
                int z = s * (int) Math.round(deckHalf(x, L, W, fb, fs));
                if (Math.abs(z) > 1) b.set(x, D - 1, z, 7);
            }
            int x0 = (int) Math.round(L * 0.15), x1 = (int) Math.round(L * 0.72);
            for (int k = 0; k < decks; k++) {
                int a = x0 + k * 2, e = x1 - k * 2, y0 = D + 1 + k * 3;
                double hz = W / 2 - 1 - k * 0.5;
                for (int x = a; x <= e; x++) for (int y = y0; y < y0 + 3; y++) for (int z = (int) -Math.round(hz); z <= Math.round(hz); z++) {
                    boolean wall = x == a || x == e || Math.abs(z) == Math.round(hz);
                    boolean roof = y == y0 + 2;
                    if (roof) b.put(x, y, z, 3);
                    else if (wall) b.put(x, y, z, y == y0 + 1 && (x + z) % 2 == 0 ? 7 : 3);
                }
            }
            int top = D + 1 + decks * 3;
            for (int f = 0; f < nf; f++) {
                int fx = (int) Math.round(x0 + (x1 - x0) * (f + 0.7) / (nf + 0.4));
                double fr = Math.max(1, W * 0.13);
                int fh = (int) Math.round(W * 0.8);
                for (int y = top; y < top + fh; y++) b.ring(fx, y, 0, fr, y >= top + fh - 2 ? 5 : 4);
            }
        }, REAL, integer("len", "Length", 64, 24, 400, "Length"), num("beam", "Width", 11, 5, 64, 1, "Widest point"),
                integer("decks", "Cabin decks", 3, 1, 8, "Levels of cabins on top"), integer("funnels", "Funnels", 4, 0, 6, "Number of funnels"));

        add("cargoship", "Container ship", "Cargo ship with stacks of containers and the bridge at the back", SHIPS,
                new String[]{"minecraft:blue_concrete", "minecraft:red_concrete", "minecraft:white_concrete", "minecraft:light_blue_stained_glass",
                        "minecraft:orange_terracotta", "minecraft:green_terracotta", "minecraft:red_terracotta", "minecraft:light_gray_terracotta",
                        "minecraft:yellow_terracotta", "minecraft:blue_terracotta"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(5, L / 10), hs = p.i("stack");
            double W = p.get("beam"), fb = 0.18, fs = 0.06;
            hullShell(b, hull(L, W, D, fb, fs, 0.25), L, W, D, true, 1, 2, 2, 1);
            // bridge house at the stern
            int bh = hs * 3 + 5;
            for (int x = 2; x <= 7; x++) for (int y = D + 1; y <= D + bh; y++) for (int z = (int) -Math.round(W / 2 - 1); z <= Math.round(W / 2 - 1); z++) {
                boolean wall = x == 2 || x == 7 || Math.abs(z) == Math.round(W / 2 - 1) || y == D + bh;
                if (wall) b.put(x, y, z, y == D + bh - 1 && x == 7 ? 4 : 3);
            }
            Random r = new Random(p.i("seed") * 7919L);
            int hz = (int) Math.floor(W / 2) - 1;
            for (int cx = 9; cx + 5 < L * 0.86; cx += 7) {
                for (int cz = -hz; cz + 2 <= hz; cz += 3) {
                    int n = 1 + r.nextInt(Math.max(1, hs));
                    for (int k = 0; k < n; k++) {
                        int t = 5 + r.nextInt(6);
                        for (int x = cx; x < cx + 6; x++) for (int y = D + 1 + k * 3; y < D + 4 + k * 3; y++) for (int z = cz; z < cz + 2; z++) b.put(x, y, z, t);
                    }
                }
            }
        }, REAL, integer("len", "Length", 70, 24, 400, "Length"), num("beam", "Width", 12, 6, 64, 1, "Widest point"),
                integer("stack", "Stack height", 3, 1, 8, "Highest container stack"), SEED);

        add("warship", "Battleship", "Grey warship with gun turrets, superstructure and a mast", SHIPS,
                new String[]{"minecraft:gray_concrete", "minecraft:light_gray_concrete", "minecraft:polished_deepslate", "minecraft:light_blue_stained_glass",
                        "minecraft:spruce_planks"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(4, L / 11);
            double W = p.get("beam"), fb = 0.3, fs = 0.1;
            hullShell(b, hull(L, W, D, fb, fs, 0.4), L, W, D, true, 1, 3, 1, 5);
            int s0 = (int) Math.round(L * 0.38), s1 = (int) Math.round(L * 0.62);
            for (int lvl = 0; lvl < 3; lvl++) {
                int a = s0 + lvl * 2, e = s1 - lvl * 3, y0 = D + 1 + lvl * 3;
                double hz = W / 2 - 1.5 - lvl;
                for (int x = a; x <= e; x++) for (int y = y0; y < y0 + 3; y++) for (int z = (int) -Math.round(hz); z <= Math.round(hz); z++) {
                    boolean wall = x == a || x == e || Math.abs(z) == Math.round(hz) || y == y0 + 2;
                    if (wall) b.put(x, y, z, lvl == 2 && y == y0 + 1 && x == e ? 4 : 2);
                }
            }
            int mx = (s0 + s1) / 2, mt = D + 10 + (int) (L * 0.15);
            b.line(mx, D + 9, 0, mx, mt, 0, 0, 3);
            b.line(mx, mt - 3, -3, mx, mt - 3, 3, 0, 3);
            b.ring(s0 + 4, D + 10, 0, 1.2, 3);
            int nt = p.i("turrets");
            double[] pos = {0.78, 0.68, 0.22, 0.12};
            for (int t = 0; t < Math.min(nt, 4); t++) {
                int tx = (int) Math.round(L * pos[t]);
                int raise = (t == 1 || t == 2) ? 2 : 0;
                double tr = Math.max(2, W * 0.22);
                for (int y = D + 1 + raise; y <= D + 2 + raise; y++) b.disc(tx, y, 0, tr, 2);
                if (raise > 0) for (int y = D + 1; y < D + 1 + raise; y++) b.ring(tx, y, 0, tr - 0.5, 2);
                int dir = tx > L / 2 ? 1 : -1;
                int bl = (int) Math.round(W * 0.9);
                for (int z : new int[]{-1, 1}) b.line(tx + dir * tr, D + 2 + raise, z, tx + dir * (tr + bl), D + 2.6 + raise, z, 0, 3);
            }
        }, REAL, integer("len", "Length", 60, 24, 400, "Length"), num("beam", "Width", 10, 5, 64, 1, "Widest point"),
                integer("turrets", "Gun turrets", 4, 0, 4, "Number of gun turrets"));

        add("carrier", "Aircraft carrier", "Long flat flight deck with an angled runway and the island on the side", SHIPS,
                new String[]{"minecraft:gray_concrete", "minecraft:polished_deepslate", "minecraft:white_concrete", "minecraft:light_gray_concrete",
                        "minecraft:light_blue_stained_glass", "minecraft:yellow_concrete"}, (b, p) -> {
            int L = p.i("len"), D = Math.max(5, L / 12);
            double W = p.get("beam"), fb = 0.25, fs = 0.05;
            hullShell(b, hull(L, W, D, fb, fs, 0.35), L, W, D, false, 1, 1, 0, 1);
            // flight deck: wider than the hull, a bit to port, plus an angled part
            int fy = D + 2;
            double dw = W * 0.85;
            for (int x = 1; x < L + 2; x++) {
                double u = x / (double) L;
                double hw = u > 0.85 ? dw * Math.max(0.35, (1.05 - u) / 0.2) : dw;
                double off = u < 0.55 && u > 0.1 ? -(0.55 - Math.abs(u - 0.3)) * W * 0.4 : 0;
                for (int z = (int) Math.round(-hw + off); z <= Math.round(hw * 0.75); z++) b.put(x, fy, z, 2);
                for (int y = D + 1; y < fy; y++) for (int z = (int) Math.round(-hw * 0.4); z <= Math.round(hw * 0.4); z++) b.put(x, y, z, 1);
            }
            for (int x = 3; x < L - 2; x += 3) b.set(x, fy, (int) Math.round(-W * 0.05), 3);
            for (int i = 0; i < L * 0.5; i += 2) b.set((int) Math.round(L * 0.08 + i), fy, (int) Math.round(-i * 0.18 - 2), 6);
            // island
            int ix0 = (int) Math.round(L * 0.55), ix1 = ix0 + Math.max(5, L / 10), iz = (int) Math.round(dw * 0.75) - 2, ih = Math.max(8, L / 8);
            for (int x = ix0; x <= ix1; x++) for (int y = fy + 1; y <= fy + ih; y++) for (int z = iz; z <= iz + 2; z++) {
                boolean wall = x == ix0 || x == ix1 || z == iz || z == iz + 2 || y == fy + ih;
                if (wall) b.put(x, y, z, y == fy + ih - 1 ? 5 : 4);
            }
            b.line((ix0 + ix1) / 2.0, fy + ih, iz + 1, (ix0 + ix1) / 2.0, fy + ih + 6, iz + 1, 0, 4);
        }, REAL, integer("len", "Length", 90, 30, 500, "Length"), num("beam", "Width", 12, 6, 64, 1, "Width of the hull"));

        add("submarine", "Submarine", "Cigar-shaped hull with a sail (tower), fins and a propeller", SHIPS,
                new String[]{"minecraft:black_concrete", "minecraft:gray_concrete", "minecraft:polished_deepslate", "minecraft:light_blue_stained_glass"}, (b, p) -> {
            int L = p.i("len");
            double R = p.get("r");
            double cy = R + 1;
            tubeX(b, 0, L - 1, cy, 0, u -> {
                if (u > 0.82) return R * Math.sqrt(Math.max(0, 1 - sq((u - 0.82) / 0.18)));
                if (u < 0.3) return R * Math.max(0.15, Math.pow(u / 0.3, 0.6));
                return R;
            }, true, (x, y, z) -> y < cy - R * 0.3 ? 2 : 1);
            int sx = (int) Math.round(L * 0.62), sl = Math.max(4, L / 7), sh = (int) Math.round(R * 1.4 + 2);
            for (int x = sx; x < sx + sl; x++) for (int y = (int) Math.round(cy + R); y <= cy + R + sh; y++) for (int z = -1; z <= 1; z++) {
                double f = (x - sx) / (double) sl;
                if (y > cy + R + sh * (0.6 + 0.4 * f) && f < 0.5) continue;
                b.put(x, y, z, y == (int) Math.round(cy + R + sh) - 1 && x == sx + sl - 1 ? 4 : 1);
            }
            for (int z : new int[]{-1, 1}) b.line(sx + sl / 2.0, cy + R + sh * 0.6, z * 2, sx + sl / 2.0, cy + R + sh * 0.6, z * (R * 0.6 + 2), 0, 1);
            int fl = Math.max(2, (int) (R * 1.2));
            for (int x = 1; x < 1 + fl; x++) {
                b.line(x, cy, -R * 0.15, x, cy, -R * 0.2 - (fl - x + 2), 0, 1);
                b.line(x, cy, R * 0.15, x, cy, R * 0.2 + (fl - x + 2), 0, 1);
                b.line(x, cy, 0, x, cy + R * 0.2 + (fl - x + 2), 0, 0, 1);
                b.line(x, cy, 0, x, cy - R * 0.2 - (fl - x + 2), 0, 0, 1);
            }
            for (int a = 0; a < 5; a++) {
                double an = Math.PI * 2 * a / 5;
                b.line(-1, cy, 0, -1, cy + Math.sin(an) * R * 0.8, Math.cos(an) * R * 0.8, 0, 3);
            }
        }, REAL, integer("len", "Length", 40, 12, 300, "Length"), radius("r", "Radius", 3, 24));
    }

    // ------------------------------------------------------------------ aircraft
    static void aircraft() {
        add("airliner", "Airliner", "Passenger jet with swept wings, engines and a tall tail", SHIPS,
                new String[]{"minecraft:white_concrete", "minecraft:light_gray_concrete", "minecraft:blue_concrete", "minecraft:light_blue_stained_glass",
                        "minecraft:gray_concrete", "minecraft:black_concrete"}, (b, p) -> {
            int L = p.i("len");
            double R = p.get("r"), span = p.get("span");
            double cy = R + 2;
            tubeX(b, 0, L - 1, cy, 0, u -> {
                if (u > 0.9) return R * Math.sqrt(Math.max(0.02, 1 - sq((u - 0.9) / 0.1)));
                if (u < 0.25) return R * Math.max(0.25, 0.25 + 0.75 * Math.sqrt(u / 0.25));
                return R;
            }, true, (x, y, z) -> {
                if (x > L * 0.94 && y >= cy + R * 0.2 && x < L - 1) return 4;
                if (y >= cy - R * 0.1 && y <= cy + R * 0.35 && Math.abs(z) >= R - 0.6 && x % 2 == 0 && x > 3 && x < L * 0.9) return 4;
                return y < cy - R * 0.35 ? 2 : 1;
            });
            int wy = (int) Math.round(cy - R * 0.5);
            double root = L * 0.25;
            wing(b, L * 0.6, root, span, 0.55, 0.3, wy, R * 0.6, true, 2);
            // engines under the wings
            for (int s : new int[]{-1, 1}) {
                double ez = s * (R + span * 0.35), ex = L * 0.6 - 0.55 * span * 0.35 + 3;
                tubeX(b, (int) Math.round(ex - L * 0.12), (int) Math.round(ex), wy - R * 0.45 - 1, ez, u -> Math.max(0.8, R * 0.42), true, (x, y, z) -> 5);
            }
            wing(b, L * 0.12, L * 0.11, span * 0.3, 0.6, 0.4, (int) Math.round(cy), R * 0.5, true, 2);
            fin(b, L * 0.17, L * 0.15, R * 2.6, 0.75, 0.4, (int) Math.round(cy + R), 0, 3);
            if (p.b("gear")) for (int[] g : new int[][]{{(int) (L * 0.85), 0}, {(int) (L * 0.5), -2}, {(int) (L * 0.5), 2}}) {
                b.line(g[0], cy - R, g[1], g[0], 0, g[1], 0, 5);
                b.put(g[0], 0, g[1], 6);
            }
        }, REAL, integer("len", "Length", 40, 12, 300, "Length (nose points east)"), radius("r", "Body radius", 2.5, 16),
                num("span", "Wing span", 18, 4, 200, 1, "Length of one wing"), bool("gear", "Landing gear", true, "Wheels under the plane"));

        add("propplane", "Propeller plane", "Small plane with a propeller, straight wings (or two, as a biplane) and wheels", SHIPS,
                new String[]{"minecraft:red_concrete", "minecraft:white_concrete", "minecraft:light_blue_stained_glass", "minecraft:gray_concrete",
                        "minecraft:black_concrete", "minecraft:oak_fence"}, (b, p) -> {
            int L = p.i("len");
            double R = Math.max(1, L * 0.09), span = p.get("span");
            double cy = R + 3;
            tubeX(b, 0, L - 2, cy, 0, u -> u > 0.85 ? R * (0.75 + 0.25 * (1 - (u - 0.85) / 0.15)) : u < 0.35 ? R * Math.max(0.2, u / 0.35) : R, true,
                    (x, y, z) -> y > cy + R * 0.4 && x > L * 0.55 && x < L * 0.75 ? 3 : (x % 6 < 3 && x < L * 0.5) ? 2 : 1);
            int wy = (int) Math.round(cy - R * 0.4);
            double ch = Math.max(3, L * 0.18), wx = L * 0.72;
            wing(b, wx, ch, span, 0, 0.75, wy, R, true, 1);
            if (p.b("biplane")) {
                int uy = (int) Math.round(cy + R + 2);
                wing(b, wx + 1, ch, span, 0, 0.75, uy, 0, true, 1);
                for (int s : new int[]{-1, 1}) for (double f : new double[]{0.45, 0.95}) {
                    double z = s * span * f;
                    b.line(wx - ch / 2, wy, z, wx - ch / 2 + 1, uy, z, 0, 6);
                }
            }
            wing(b, 3, Math.max(2, L * 0.12), span * 0.32, 0, 0.6, (int) Math.round(cy), 0, true, 1);
            fin(b, 3.5, Math.max(2, L * 0.14), R * 2 + 1, 0.4, 0.5, (int) Math.round(cy), 0, 1);
            int px = L - 1;
            b.put(px, (int) Math.round(cy), 0, 4);
            int pr = (int) Math.round(R * 1.8 + 1);
            b.line(px + 1, cy - pr, 0, px + 1, cy + pr, 0, 0, 5);
            b.line(px + 1, cy, -pr, px + 1, cy, pr, 0, 5);
            for (int z : new int[]{-2, 2}) { b.line(wx - 1, wy, z, wx - 1, 1, z, 0, 4); b.put((int) wx - 1, 0, z, 5); }
        }, REAL, integer("len", "Length", 20, 8, 160, "Length (nose points east)"), num("span", "Wing span", 11, 3, 120, 1, "Length of one wing"),
                bool("biplane", "Biplane", false, "Second wing on top with struts"));

        add("fighterjet", "Fighter jet", "Fast jet with delta wings, twin fins and a glass cockpit", SHIPS,
                new String[]{"minecraft:light_gray_concrete", "minecraft:gray_concrete", "minecraft:light_blue_stained_glass", "minecraft:black_concrete",
                        "minecraft:orange_concrete"}, (b, p) -> {
            int L = p.i("len");
            double R = Math.max(1, L * 0.07), cy = R + 2;
            tubeX(b, 0, L - 1, cy, 0, u -> u > 0.6 ? R * Math.max(0.05, Math.pow((1 - u) / 0.4, 0.8)) : R, true,
                    (x, y, z) -> y < cy - R * 0.3 ? 2 : 1);
            tubeX(b, (int) Math.round(L * 0.6), (int) Math.round(L * 0.8), cy + R * 0.8, 0, u -> R * 0.7 * Math.sin(Math.PI * Math.max(0.1, u)), false, (x, y, z) -> 3);
            int wy = (int) Math.round(cy);
            double span = L * 0.42;
            wing(b, L * 0.62, L * 0.5, span, 1.1, 0.12, wy, R * 0.8, true, 2);
            wing(b, L * 0.14, L * 0.14, span * 0.35, 0.8, 0.3, wy, R * 0.8, true, 2);
            for (int z : new int[]{-1, 1}) fin(b, L * 0.25, L * 0.18, R * 2.5, 0.8, 0.35, (int) Math.round(cy + R * 0.6), (int) Math.round(z * R * 0.8), 2);
            for (int y = (int) Math.round(cy - R * 0.5); y <= cy + R * 0.5; y++) for (int z = (int) -Math.round(R * 0.5); z <= R * 0.5; z++) b.set(0, y, z, 5);
        }, REAL, integer("len", "Length", 30, 10, 200, "Length (nose points east)"));

        add("helicopter", "Helicopter", "Rounded cabin, tail boom with tail rotor, main rotor blades and skids", SHIPS,
                new String[]{"minecraft:yellow_concrete", "minecraft:light_blue_stained_glass", "minecraft:gray_concrete", "minecraft:black_concrete"}, (b, p) -> {
            int L = p.i("len");
            double R = Math.max(2, L * 0.17), cy = R + 2;
            int cl = (int) Math.round(L * 0.45);
            tubeX(b, L - cl, L - 1, cy, 0, u -> R * Math.sqrt(Math.max(0.05, Math.sin(Math.PI * (0.15 + 0.85 * u)))), true,
                    (x, y, z) -> x > L - cl * 0.45 && y > cy - R * 0.2 ? 2 : 1);
            tubeX(b, 0, L - cl, cy + R * 0.3, 0, u -> Math.max(0.6, R * (0.2 + 0.25 * u)), true, (x, y, z) -> 1);
            fin(b, 2, 3, R * 1.4, 0.3, 0.6, (int) Math.round(cy + R * 0.3), 0, 1);
            int tr = (int) Math.round(R * 0.9);
            b.line(1, cy + R * 0.3 + R * 0.7 - tr, 1, 1, cy + R * 0.3 + R * 0.7 + tr, 1, 0, 4);
            b.line(1 - tr, cy + R * 0.3 + R * 0.7, 1, 1 + tr, cy + R * 0.3 + R * 0.7, 1, 0, 4);
            int mx = L - cl / 2, ty = (int) Math.round(cy + R + 1);
            b.line(mx, cy + R - 1, 0, mx, ty + 1, 0, 0, 3);
            double blade = p.get("rotor");
            int nb = p.i("blades");
            for (int k = 0; k < nb; k++) {
                double a = Math.PI * 2 * k / nb + 0.3;
                b.line(mx, ty + 1, 0, mx + Math.cos(a) * blade, ty + 1, Math.sin(a) * blade, 0, 4);
            }
            for (int z : new int[]{-1, 1}) {
                int sz = (int) Math.round(z * R * 0.8);
                b.line(L - cl - 1, 0, sz, L - 1, 0, sz, 0, 3);
                b.line(L - cl * 0.75, 0, sz, L - cl * 0.75, cy - R * 0.7, sz * 0.8, 0, 3);
                b.line(L - cl * 0.25, 0, sz, L - cl * 0.25, cy - R * 0.7, sz * 0.8, 0, 3);
            }
        }, REAL, integer("len", "Length", 22, 10, 160, "Length (nose points east)"), num("rotor", "Rotor length", 12, 3, 100, 1, "Length of a rotor blade"),
                integer("blades", "Blades", 4, 2, 6, "Number of rotor blades"));

        add("hotairballoon", "Hot air balloon", "Striped envelope with ropes and a basket", SHIPS,
                new String[]{"minecraft:red_wool", "minecraft:yellow_wool", "minecraft:blue_wool", "minecraft:white_wool", "minecraft:oak_fence",
                        "minecraft:spruce_planks"}, (b, p) -> {
            double R = p.get("r");
            int ns = p.i("stripes");
            int by = 0, gap = (int) Math.round(R * 0.7) + 2, y0 = by + 2 + gap;
            int H = (int) Math.round(R * 2.4);
            int[] cols = {1, 2, p.b("tri") ? 3 : 1, 4};
            tubeY(b, y0, y0 + H, 0, 0, u -> {
                if (u > 0.55) return R * Math.sqrt(Math.max(0, 1 - sq((u - 0.55) / 0.45)));
                return R * (0.3 + 0.7 * Math.sin(Math.PI / 2 * u / 0.55));
            }, true, (x, y, z) -> {
                double a = Math.atan2(z, x) + Math.PI;
                int s = (int) (a / (Math.PI * 2) * ns * 2) % 2;
                return s == 0 ? cols[0] : cols[1];
            });
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) { b.put(x, by, z, 6); if (Math.abs(x) == 1 || Math.abs(z) == 1) b.put(x, by + 1, z, 5); }
            double rr = R * 0.3;
            for (int[] c : new int[][]{{-1, -1}, {-1, 1}, {1, -1}, {1, 1}}) b.line(c[0], by + 2, c[1], c[0] * rr * 0.7, y0, c[1] * rr * 0.7, 0, 5);
        }, REAL, radius("r", "Radius", 7, 48), integer("stripes", "Stripes", 6, 2, 16, "Number of stripe pairs"),
                bool("tri", "Third colour", false, "Use blue instead of red"));
    }

    // ------------------------------------------------------------------ rockets & space
    static void space() {
        add("saturn", "Moon rocket", "Big multi-stage rocket with black and white roll pattern, engines and escape tower", SPACE,
                new String[]{"minecraft:white_concrete", "minecraft:black_concrete", "minecraft:light_gray_concrete", "minecraft:gray_concrete",
                        "minecraft:polished_deepslate"}, (b, p) -> {
            double R = p.get("r");
            int H = p.i("h");
            int h1 = (int) Math.round(H * 0.35), h2 = (int) Math.round(H * 0.28), h3 = (int) Math.round(H * 0.16), hc = (int) Math.round(H * 0.08);
            int y = 3;
            // engine bells
            int ne = p.i("engines") + 1;
            for (int k = 0; k < ne; k++) {
                double a = Math.PI * 2 * k / Math.max(1, ne) + Math.PI / 4;
                double ex = ne == 1 ? 0 : Math.cos(a) * R * 0.55, ez = ne == 1 ? 0 : Math.sin(a) * R * 0.55;
                tubeY(b, 0, 2, ex, ez, u -> Math.max(0.6, R * 0.28 * (1.4 - u * 0.6)), true, (x, yy, z) -> 5);
            }
            if (ne == 5) tubeY(b, 0, 2, 0, 0, u -> Math.max(0.6, R * 0.28 * (1.4 - u * 0.6)), true, (x, yy, z) -> 5);
            Tag3 roll = (x, yy, z) -> {
                double a = Math.atan2(z, x) + Math.PI;
                int q = (int) (a / (Math.PI / 2)) % 4;
                boolean band = (yy - 3) % Math.max(4, h1 / 3) < 2;
                return (q % 2 == 0) ^ band ? 1 : 2;
            };
            tubeY(b, y, y + h1, 0, 0, u -> R, true, roll);
            if (p.b("fins")) for (int k = 0; k < 4; k++) {
                double a = Math.PI / 4 + Math.PI / 2 * k;
                for (int yy = y; yy < y + 4; yy++) b.line(Math.cos(a) * R, yy, Math.sin(a) * R, Math.cos(a) * (R + 2.5 - (yy - y) * 0.5), yy, Math.sin(a) * (R + 2.5 - (yy - y) * 0.5), 0, 2);
            }
            y += h1 + 1;
            tubeY(b, y, y + 1, 0, 0, u -> R, true, (x, yy, z) -> 3);
            y += 2;
            final int y2 = y;
            tubeY(b, y, y + h2, 0, 0, u -> R, true, (x, yy, z) -> yy > y2 + h2 - 2 ? 2 : 1);
            y += h2 + 1;
            double r3 = R * 0.68;
            tubeY(b, y, y + 2, 0, 0, u -> R - (R - r3) * u, true, (x, yy, z) -> 1);
            y += 3;
            final int y3 = y;
            tubeY(b, y, y + h3, 0, 0, u -> r3, true, (x, yy, z) -> yy < y3 + 3 ? 2 : 1);
            y += h3 + 1;
            double rc = r3 * 0.8;
            tubeY(b, y, y + hc, 0, 0, u -> rc * (1 - u * 0.75), true, (x, yy, z) -> 3);
            y += hc + 1;
            if (p.b("tower")) {
                b.line(0, y, 0, 0, y + hc * 1.6, 0, 0, 4);
                for (int[] c : new int[][]{{-1, -1}, {1, 1}, {-1, 1}, {1, -1}}) b.line(c[0] * rc * 0.3, y - 1, c[1] * rc * 0.3, 0, y + hc * 0.7, 0, 0, 4);
            }
        }, REAL, radius("r", "Radius", 4, 32), integer("h", "Height", 60, 20, 400, "Total height"),
                choice("engines", "Engines", 4, "Number of engine bells at the bottom", "1", "2", "3", "4", "5"),
                bool("fins", "Fins", true, "Four fins at the bottom"), bool("tower", "Escape tower", true, "Thin tower on the capsule"));

        add("shuttle", "Space shuttle", "Orbiter with delta wings on a big orange tank with two boosters", SPACE,
                new String[]{"minecraft:orange_terracotta", "minecraft:white_concrete", "minecraft:black_concrete", "minecraft:light_gray_concrete",
                        "minecraft:gray_concrete"}, (b, p) -> {
            double R = p.get("r");
            int H = p.i("h");
            int base = 3;
            // external tank
            tubeY(b, base, base + H, 0, 0, u -> u > 0.82 ? R * Math.sqrt(Math.max(0.02, 1 - sq((u - 0.82) / 0.18))) : R, true, (x, y, z) -> 1);
            // boosters
            double rb = Math.max(1, R * 0.4);
            int hb = (int) Math.round(H * 0.88);
            for (int s : new int[]{-1, 1}) {
                double bx = s * (R + rb + 0.5);
                tubeY(b, 0, base - 1, bx, 0, u -> rb * (1.2 - u * 0.3), true, (x, y, z) -> 5);
                tubeY(b, base, base + hb, bx, 0, u -> u > 0.88 ? rb * Math.sqrt(Math.max(0.02, 1 - sq((u - 0.88) / 0.12))) : rb, true, (x, y, z) -> 2);
            }
            // orbiter on the front (−Z side), nose up
            double ro = Math.max(1.2, R * 0.6), oz = -(R + ro + 0.5);
            int o0 = base + (int) Math.round(H * 0.12), o1 = base + (int) Math.round(H * 0.72);
            tubeY(b, o0, o1, 0, oz, u -> u > 0.82 ? ro * Math.sqrt(Math.max(0.03, 1 - sq((u - 0.82) / 0.18))) : ro, true,
                    (x, y, z) -> z > oz + ro * 0.3 || y > o1 - 2 ? 3 : 2);
            int ol = o1 - o0;
            // delta wings spread along X at the lower part of the orbiter
            for (int y = o0; y < o0 + ol * 0.55; y++) {
                double f = (y - o0) / (ol * 0.55);
                double span = (ro + ol * 0.32) * (1 - f) + ro * f;
                b.line(-span, y, oz, span, y, oz, 0, y % 2 == 0 ? 2 : 2);
            }
            // tail fin pointing away from the tank
            for (int y = o0; y < o0 + ol * 0.25; y++) {
                double f = (y - o0) / (ol * 0.25);
                b.line(0, y, oz - ro, 0, y, oz - ro - (ol * 0.22) * (1 - f * 0.6), 0, 2);
            }
            for (int k = 0; k < 3; k++) tubeY(b, o0 - 2, o0 - 1, (k - 1) * ro * 0.6, oz, u -> 0.7, false, (x, y, z) -> 5);
        }, REAL, radius("r", "Tank radius", 4, 24), integer("h", "Height", 44, 16, 300, "Height of the tank"));

        add("missile", "Missile", "Slim missile with a pointed nose, small middle fins and tail fins", SPACE,
                new String[]{"minecraft:white_concrete", "minecraft:red_concrete", "minecraft:gray_concrete", "minecraft:black_concrete"}, (b, p) -> {
            double R = p.get("r");
            int H = p.i("h");
            boolean lying = p.b("lying");
            int nose = (int) Math.round(R * 4);
            if (!lying) {
                tubeY(b, 0, H, 0, 0, u -> R, true, (x, y, z) -> y < 2 ? 4 : (y > H * 0.7 && y < H * 0.75) ? 2 : 1);
                tubeY(b, H + 1, H + nose, 0, 0, u -> R * Math.pow(1 - u, 0.7), true, (x, y, z) -> 2);
            } else {
                tubeX(b, 0, H, R + 1, 0, u -> R, true, (x, y, z) -> x < 2 ? 4 : (x > H * 0.7 && x < H * 0.75) ? 2 : 1);
                tubeX(b, H + 1, H + nose, R + 1, 0, u -> R * Math.pow(1 - u, 0.7), true, (x, y, z) -> 2);
            }
            for (int k = 0; k < 4; k++) {
                double a = Math.PI / 4 + Math.PI / 2 * k;
                for (int s = 0; s < Math.max(3, H / 6); s++) {
                    double out = (Math.max(3, H / 6) - s) * 0.6 + 1;
                    for (int[] sec : new int[][]{{s, 3}, {(int) (H * 0.55) + s, 2}}) {
                        double o = sec[1] == 3 ? out * 1.4 : out * 0.6;
                        if (!lying) b.line(Math.cos(a) * R, sec[0], Math.sin(a) * R, Math.cos(a) * (R + o), sec[0], Math.sin(a) * (R + o), 0, sec[1] == 3 ? 2 : 3);
                        else b.line(sec[0], R + 1 + Math.cos(a) * R, Math.sin(a) * R, sec[0], R + 1 + Math.cos(a) * (R + o), Math.sin(a) * (R + o), 0, sec[1] == 3 ? 2 : 3);
                    }
                }
            }
        }, REAL, radius("r", "Radius", 2, 16), integer("h", "Body length", 26, 6, 300, "Length of the body"),
                bool("lying", "Lying", false, "Lying along X instead of standing"));

        add("retrorocket", "Retro rocket", "Classic 1950s rocket: round body, portholes and three long swept fins", SPACE,
                new String[]{"minecraft:red_concrete", "minecraft:white_concrete", "minecraft:light_blue_stained_glass", "minecraft:gray_concrete",
                        "minecraft:yellow_concrete"}, (b, p) -> {
            double R = p.get("r");
            int H = (int) Math.round(R * 6);
            int y0 = (int) Math.round(R * 1.2);
            tubeY(b, y0, y0 + H, 0, 0, u -> R * Math.max(0.05, Math.pow(Math.sin(Math.PI * Math.min(1, 0.12 + u)), 0.9) * (u < 0.1 ? 0.85 + u * 1.5 : 1)), true,
                    (x, y, z) -> y > y0 + H * 0.82 ? 1 : 1);
            int py = y0 + (int) Math.round(H * 0.55);
            for (int k = 0; k < p.i("windows"); k++) {
                double a = Math.PI * 2 * k / p.i("windows");
                double rr = R * Math.pow(Math.sin(Math.PI * Math.min(1, 0.12 + 0.55)), 0.9);
                b.set((int) Math.round(Math.cos(a) * rr), py, (int) Math.round(Math.sin(a) * rr), 3);
            }
            for (int k = 0; k < 3; k++) {
                double a = Math.PI * 2 * k / 3;
                for (int s = 0; s <= H * 0.45; s++) {
                    double f = s / (H * 0.45);
                    double out = R * (1.6 - f * 1.2);
                    double yb = y0 + s - R * 1.2 * (1 - f);
                    b.line(Math.cos(a) * R * 0.6, y0 + s, Math.sin(a) * R * 0.6, Math.cos(a) * (R * 0.6 + out), yb, Math.sin(a) * (R * 0.6 + out), 0, 1);
                }
            }
            tubeY(b, y0 - 2, y0 - 1, 0, 0, u -> R * 0.4, true, (x, y, z) -> 4);
            b.ring(0, y0 + (int) Math.round(H * 0.3), 0, R * Math.pow(Math.sin(Math.PI * 0.42), 0.9) + 0.01, 2);
        }, REAL, radius("r", "Radius", 4, 24), integer("windows", "Portholes", 4, 0, 12, "Round windows around the body"));

        add("firework", "Firework rocket", "Giant firework rocket on a stick", SPACE,
                new String[]{"minecraft:red_concrete", "minecraft:white_concrete", "minecraft:yellow_concrete", "minecraft:oak_fence", "minecraft:gray_concrete"}, (b, p) -> {
            double R = p.get("r");
            int H = (int) Math.round(R * 4), stick = (int) Math.round(R * 5);
            b.line(0, 0, 0, 0, stick, 0, 0, 4);
            int y0 = stick;
            tubeY(b, y0, y0 + H, 0, 0, u -> R, false, (x, y, z) -> (y - y0) % 4 < 2 ? 1 : 2);
            tubeY(b, y0 + H + 1, y0 + H + (int) Math.round(R * 1.6), 0, 0, u -> R * (1 - u), false, (x, y, z) -> 3);
            b.line(0, y0 - 1, 0, 0, y0 - 3, 0, 0, 5);
        }, REAL, radius("r", "Radius", 3, 24));

        add("ufo", "Flying saucer", "Disc-shaped UFO with a glass dome and a ring of lights", SPACE,
                new String[]{"minecraft:light_gray_concrete", "minecraft:light_blue_stained_glass", "minecraft:sea_lantern", "minecraft:gray_concrete"}, (b, p) -> {
            double R = p.get("r");
            int th = Math.max(2, (int) Math.round(R * 0.35));
            int legs = p.b("legs") ? (int) Math.round(R * 0.3) + 1 : 0;
            int cy = legs + th;
            for (int y = -th; y <= th; y++) {
                double f = 1 - Math.abs(y) / (double) (th + 1);
                double rr = R * Math.sqrt(f);
                b.ring(0, cy + y, 0, rr, y == 0 ? 3 : 1);
                if (y == -th || y == th) b.disc(0, cy + y, 0, rr, 4);
            }
            double rd = R * 0.38;
            tubeY(b, cy + th + 1, cy + th + 1 + (int) Math.round(rd), 0, 0, u -> rd * Math.sqrt(Math.max(0.05, 1 - u * u)), true, (x, y, z) -> 2);
            if (legs > 0) for (int k = 0; k < 3; k++) {
                double a = Math.PI * 2 * k / 3;
                b.line(Math.cos(a) * R * 0.4, cy - th, Math.sin(a) * R * 0.4, Math.cos(a) * R * 0.6, 0, Math.sin(a) * R * 0.6, 0, 4);
            }
        }, REAL, radius("r", "Radius", 9, 64), bool("legs", "Landing legs", true, "Three legs below"));

        add("spacestation", "Space station", "Wheel-shaped station: ring, hub, spokes and solar panels", SPACE,
                new String[]{"minecraft:white_concrete", "minecraft:light_gray_concrete", "minecraft:blue_stained_glass", "minecraft:gray_concrete",
                        "minecraft:light_blue_stained_glass"}, (b, p) -> {
            double R = p.get("r"), tr = Math.max(1, p.get("tube"));
            int ns = p.i("spokes");
            int cy = (int) Math.ceil(tr) + 1;
            int n = (int) Math.ceil(R * 8);
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                double cx = Math.cos(a) * R, cz = Math.sin(a) * R;
                for (int y = (int) -Math.ceil(tr) - 1; y <= tr + 1; y++) for (double rr = -tr - 1; rr <= tr + 1; rr += 0.5) {
                    double d = Math.hypot(y, rr);
                    if (d <= tr + 0.5 && d > tr - 0.6) b.put((int) Math.round(cx + Math.cos(a) * rr), cy + y, (int) Math.round(cz + Math.sin(a) * rr),
                            Math.abs(y) <= 0 && rr > tr - 1 ? 5 : 1);
                }
            }
            tubeY(b, cy - (int) Math.round(tr * 2), cy + (int) Math.round(tr * 2), 0, 0, u -> tr * 1.3, true, (x, y, z) -> 2);
            for (int k = 0; k < ns; k++) {
                double a = Math.PI * 2 * k / ns;
                b.line(Math.cos(a) * tr * 1.3, cy, Math.sin(a) * tr * 1.3, Math.cos(a) * (R - tr), cy, Math.sin(a) * (R - tr), Math.max(0, tr * 0.35 - 0.5), 4);
            }
            if (p.b("solar")) {
                int top = cy + (int) Math.round(tr * 2) + 1, mast = (int) Math.round(R * 0.5);
                b.line(0, top, 0, 0, top + mast, 0, 0, 4);
                for (int s : new int[]{-1, 1}) for (int x = 1; x <= R * 0.8; x++) for (int z = (int) -Math.round(tr * 1.5); z <= tr * 1.5; z++)
                    b.put(s * (x + 1), top + mast, z, 3);
            }
        }, REAL, radius("r", "Ring radius", 16, 128), num("tube", "Tube radius", 2, 1, 16, 0.5, "Thickness of the ring"),
                integer("spokes", "Spokes", 4, 2, 12, "Spokes between hub and ring"), bool("solar", "Solar panels", true, "Mast with solar panels on top"));

        add("launchtower", "Launch pad", "Concrete pad with a flame trench, a lattice service tower and an arm", SPACE,
                new String[]{"minecraft:light_gray_concrete", "minecraft:red_concrete", "minecraft:gray_concrete", "minecraft:iron_bars"}, (b, p) -> {
            int s = p.i("pad"), H = p.i("h");
            for (int x = -s; x <= s; x++) for (int z = -s; z <= s; z++) {
                boolean trench = Math.abs(z) <= 2 && Math.abs(x) <= s - 2;
                if (!trench) b.put(x, 0, z, 1);
                else b.put(x, -3, z, 3);
            }
            int tx = s - 4, t0 = 2;
            for (int y = 1; y <= H; y++) for (int dx = 0; dx <= 3; dx++) for (int dz = 0; dz <= 3; dz++) {
                boolean corner = (dx == 0 || dx == 3) && (dz == 0 || dz == 3);
                boolean brace = (y % 4 == 0) && (dx == 0 || dx == 3 || dz == 0 || dz == 3);
                boolean diag = (dx == 0 || dx == 3) && ((y % 4) == dz || (y % 4) == 3 - dz);
                if (corner || brace || diag) b.put(tx + dx, y, -t0 + dz - 1, 2);
            }
            for (int k = 1; k <= 3; k++) {
                int ay = (int) Math.round(H * (0.35 + 0.22 * k));
                b.line(tx, ay, 0, 2, ay, 0, 0, 2);
                b.line(tx, ay - 1, 1, 2, ay - 1, 1, 0, 4);
            }
            b.line(tx + 1.5, H, -1.5, tx + 1.5, H + 4, -1.5, 0, 3);
        }, REAL, integer("pad", "Pad size", 14, 6, 128, "Half the size of the pad"), integer("h", "Tower height", 40, 8, 300, "Height of the service tower"));
    }
}
