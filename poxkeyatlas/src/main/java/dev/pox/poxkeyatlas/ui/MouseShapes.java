package dev.pox.poxkeyatlas.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Pixel mouse designs. Each design is a smooth silhouette plus regions (buttons and shell panels)
 * defined in normalised coordinates: u = -1..1 across the body (left to right), v = 0..1 from front to back.
 * Every region is shrunk by one pixel, so a seam shows between neighbouring parts.
 */
final class MouseShapes {
    private MouseShapes() {
    }

    /** Body proportions in key units; must match the body entry in MouseLayout. */
    static final float BODY_W = 3.3f;
    static final float BODY_H = 5.6f;
    /** Converts u-distances into v-distances so rounded corners are round on screen. */
    private static final float ASPECT = BODY_H / (BODY_W / 2f);

    enum Style {
        CLASSIC("Classic"),
        STRIKER("Striker"),
        ERGO("Ergo"),
        OFFICE("Office"),
        COMPACT("Compact"),
        FACETED("Faceted");

        final String display;

        Style(String display) {
            this.display = display;
        }

        static Style parse(String s) {
            for (Style st : values()) {
                if (st.name().equalsIgnoreCase(s)) {
                    return st;
                }
            }
            return CLASSIC;
        }
    }

    private interface Region {
        boolean test(float u, float v);
    }

    // ------------------------------------------------------------------ silhouettes: (v, half-width) control points

    private static final float[] CLASSIC_SIDE = {0, 1f, 1, 1f};
    private static final float[] STRIKER_SIDE = {0, .72f, .25f, .88f, .45f, .8f, .62f, .88f, .82f, 1f, 1, .9f};
    private static final float[] ERGO_LEFT = {0, .82f, .22f, .97f, .42f, 1f, .58f, .9f, .8f, 1f, 1, .94f};
    private static final float[] ERGO_RIGHT = {0, .8f, .22f, .9f, .45f, .84f, .62f, .78f, .82f, .86f, 1, .8f};
    private static final float[] OFFICE_SIDE = {0, .82f, .35f, .92f, .6f, 1f, .82f, .97f, 1, .9f};
    private static final float[] COMPACT_SIDE = {0, .45f, .14f, .94f, .74f, .94f, .9f, .8f, 1, .5f};
    private static final float[] FACET_LEFT = {0, .5f, .07f, .82f, .14f, .88f, .55f, .88f, .62f, 1f, .76f, 1.04f, .84f, .98f, .95f, .8f, 1, .5f};
    private static final float[] FACET_RIGHT = {0, .5f, .07f, .82f, .14f, .88f, .6f, .88f, .84f, .96f, .95f, .8f, 1, .5f};

    static Mask body(Style style, int x, int y, int w, int h) {
        return switch (style) {
            case CLASSIC -> silhouette(x, y, w, h, CLASSIC_SIDE, CLASSIC_SIDE, true, 0.36f, 0.3f);
            case STRIKER -> silhouette(x, y, w, h, STRIKER_SIDE, STRIKER_SIDE, true, 0.2f, 0.14f);
            case ERGO -> silhouette(x, y, w, h, ERGO_LEFT, ERGO_RIGHT, true, 0.18f, 0.17f);
            case OFFICE -> silhouette(x, y, w, h, OFFICE_SIDE, OFFICE_SIDE, true, 0.17f, 0.18f);
            case COMPACT -> silhouette(x, y, w, h, COMPACT_SIDE, COMPACT_SIDE, false, 0f, 0.06f);
            case FACETED -> silhouette(x, y, w, h, FACET_LEFT, FACET_RIGHT, false, 0f, 0f);
        };
    }

    /**
     * smooth: monotone cubic interpolation (curved flanks) instead of straight segments.
     * capTop / capBottom: height (fraction of h) of the elliptical dome at the front / back; 0 = none.
     */
    private static Mask silhouette(int x, int y, int w, int h, float[] left, float[] right, boolean smooth,
                                   float capTop, float capBottom) {
        Mask m = new Mask(y, h);
        float cx = x + w / 2f, hw = w / 2f;
        for (int i = 0; i < h; i++) {
            float v = (i + 0.5f) / h;
            float cap = 1f;
            if (capTop > 0 && v < capTop) {
                float k = (capTop - v) / capTop;
                cap = (float) Math.sqrt(Math.max(0, 1 - k * k));
            } else if (capBottom > 0 && v > 1 - capBottom) {
                float k = (v - (1 - capBottom)) / capBottom;
                cap = (float) Math.sqrt(Math.max(0, 1 - k * k));
            }
            float l = (smooth ? pchip(left, v) : linear(left, v)) * cap;
            float r = (smooth ? pchip(right, v) : linear(right, v)) * cap;
            m.x0[i] = Math.round(cx - l * hw);
            m.x1[i] = Math.round(cx + r * hw);
        }
        return m;
    }

    private static float linear(float[] p, float v) {
        int k = 0;
        while (k + 3 < p.length && p[k + 2] < v) k += 2;
        float v0 = p[k], u0 = p[k + 1], v1 = p[k + 2], u1 = p[k + 3];
        float t = v1 > v0 ? Math.max(0, Math.min(1, (v - v0) / (v1 - v0))) : 0;
        return u0 + (u1 - u0) * t;
    }

    /** Monotone piecewise cubic (Fritsch-Carlson): smooth curves through the points, no overshoot. */
    private static float pchip(float[] p, float v) {
        int n = p.length / 2;
        if (n < 3) {
            return linear(p, v);
        }
        int k = 0;
        while (k + 1 < n - 1 && p[2 * (k + 1)] < v) k++;
        float x0 = p[2 * k], y0 = p[2 * k + 1], x1 = p[2 * k + 2], y1 = p[2 * k + 3];
        float hgap = x1 - x0;
        if (hgap <= 0) return y0;
        float m0 = slope(p, k, n), m1 = slope(p, k + 1, n);
        float t = Math.max(0, Math.min(1, (v - x0) / hgap));
        float t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * y0 + (t3 - 2 * t2 + t) * hgap * m0 + (-2 * t3 + 3 * t2) * y1 + (t3 - t2) * hgap * m1;
    }

    private static float slope(float[] p, int i, int n) {
        float dPrev = i > 0 ? (p[2 * i + 1] - p[2 * i - 1]) / (p[2 * i] - p[2 * i - 2]) : Float.NaN;
        float dNext = i < n - 1 ? (p[2 * i + 3] - p[2 * i + 1]) / (p[2 * i + 2] - p[2 * i]) : Float.NaN;
        if (Float.isNaN(dPrev)) return dNext;
        if (Float.isNaN(dNext)) return dPrev;
        if (dPrev * dNext <= 0) return 0;
        return 2f / (1f / dPrev + 1f / dNext);
    }

    /** Pixels of the body for which the region test holds, minus a one-pixel seam. */
    private static Mask region(Mask body, int x, int y, int w, int h, Region region) {
        Mask m = new Mask(body.top, body.rows());
        float cx = x + w / 2f, hw = w / 2f;
        for (int i = 0; i < body.rows(); i++) {
            float v = (body.top + i + 0.5f - y) / h;
            int start = Integer.MIN_VALUE, end = Integer.MIN_VALUE;
            for (int px = body.x0[i]; px < body.x1[i]; px++) {
                float u = (px + 0.5f - cx) / hw;
                if (region.test(u, v)) {
                    if (start == Integer.MIN_VALUE) start = px;
                    end = px + 1;
                } else if (start != Integer.MIN_VALUE) {
                    break; // regions are convex per row; keep the first run
                }
            }
            if (start != Integer.MIN_VALUE) {
                m.x0[i] = start;
                m.x1[i] = end;
            }
        }
        return m.shrink(1);
    }

    // ------------------------------------------------------------------ regions per design

    private static boolean side(float u, boolean left, float groove) {
        return left ? u < -groove : u > groove;
    }

    /** Cuts a round inner corner (towards the groove, at the button's bottom) out of a button region. */
    private static Region rounded(Region base, boolean left, float groove, float splitAtGroove, float r) {
        float rv = r / ASPECT;
        return (u, v) -> {
            if (!base.test(u, v)) return false;
            float du = left ? u - (-groove - r) : (groove + r) - u; // > 0 inside the corner zone
            float dv = v - (splitAtGroove - rv);
            if (du > 0 && dv > 0) {
                return du * du + (dv * ASPECT) * (dv * ASPECT) <= r * r;
            }
            return true;
        };
    }

    private static float strikerSplit(float u) {
        return 0.43f + 0.05f * Math.abs(u);
    }

    private static float ergoSplit(float u) {
        return 0.48f + 0.04f * u * u;
    }

    private static float compactSplit(float u) {
        return 0.36f + 0.2f * (1f - Math.abs(u));
    }

    private static boolean facetStrip(float u, float v) {
        return Math.abs(u) >= 0.74f && v < 0.74f;
    }

    private static boolean officeChannel(float u, float v) {
        return Math.abs(u) < 0.2f && v < 0.44f - 0.06f * (u / 0.2f) * (u / 0.2f);
    }

    private static float officeGrip(float v) {
        if (v <= 0.55f) return 2f;
        float t = (v - 0.55f) / 0.45f;
        return 0.86f - 0.32f * (float) Math.pow(t, 1.3);
    }

    private static float compactLine(float v) {
        return -0.92f + 0.75f * Math.max(0, v - 0.45f) / 0.55f;
    }

    /** Main buttons (code 0 left, 1 right). */
    private static Region mainButton(Style s, boolean left) {
        return switch (s) {
            case CLASSIC -> rounded((u, v) -> side(u, left, 0.12f) && v < 0.42f, left, 0.12f, 0.42f, 0.28f);
            case STRIKER -> rounded((u, v) -> side(u, left, 0.08f) && v < strikerSplit(u), left, 0.08f, strikerSplit(0.08f), 0.2f);
            case ERGO -> rounded((u, v) -> side(u, left, 0.04f) && v < ergoSplit(u), left, 0.04f, ergoSplit(0.04f), 0.14f);
            case OFFICE -> (u, v) -> side(u, left, 0f) && v < 0.52f - 0.02f * u * u && !officeChannel(u, v);
            case COMPACT -> (u, v) -> side(u, left, 0.07f) && v < compactSplit(u);
            case FACETED -> (u, v) -> side(u, left, 0.08f) && v < 0.6f && Math.abs(u) < 0.74f;
        };
    }

    /** Shell panels of a design (everything that is not a button). */
    private static List<Region> panelRegions(Style s) {
        List<Region> p = new ArrayList<>();
        switch (s) {
            case CLASSIC -> p.add((u, v) -> v >= 0.42f);
            case STRIKER -> {
                p.add((u, v) -> u < -0.08f && v >= strikerSplit(u) && v < 0.5f + 0.3f * Math.abs(u));
                p.add((u, v) -> u > 0.08f && v >= strikerSplit(u) && v < 0.5f + 0.3f * Math.abs(u));
                p.add((u, v) -> v >= 0.5f + 0.3f * Math.abs(u));
            }
            case ERGO -> p.add((u, v) -> v >= ergoSplit(u));
            case OFFICE -> {
                p.add(MouseShapes::officeChannel);
                p.add((u, v) -> v > 0.55f && u < -officeGrip(v));
                p.add((u, v) -> v > 0.55f && u > officeGrip(v));
                p.add((u, v) -> v >= 0.52f - 0.02f * u * u && Math.abs(u) <= officeGrip(v));
            }
            case COMPACT -> {
                p.add((u, v) -> v >= compactSplit(u) && u < compactLine(v));
                p.add((u, v) -> v >= compactSplit(u) && u >= compactLine(v));
            }
            case FACETED -> {
                p.add((u, v) -> u < 0 && facetStrip(u, v));
                p.add((u, v) -> u > 0 && facetStrip(u, v));
                p.add((u, v) -> u < -0.08f && Math.abs(u) < 0.74f && v >= 0.6f && v < 0.66f + 0.12f * u * u);
                p.add((u, v) -> u > 0.08f && Math.abs(u) < 0.74f && v >= 0.6f && v < 0.66f + 0.12f * u * u);
                p.add((u, v) -> !facetStrip(u, v) && v >= 0.66f + 0.12f * u * u && v < 0.77f + 0.12f * u * u);
                p.add((u, v) -> !facetStrip(u, v) && v >= 0.77f + 0.12f * u * u);
            }
        }
        return p;
    }

    static List<Mask> panels(Style style, Mask body, int x, int y, int w, int h) {
        List<Mask> out = new ArrayList<>();
        for (Region r : panelRegions(style)) {
            out.add(region(body, x, y, w, h, r));
        }
        return out;
    }

    // ------------------------------------------------------------------ buttons

    /** Where the side buttons start, as a fraction of the body height. */
    private static float sideStart(Style s) {
        return switch (s) {
            case CLASSIC -> 0.46f;
            case STRIKER -> 0.52f;
            case ERGO -> 0.53f;
            case OFFICE -> 0.57f;
            case COMPACT -> 0.46f;
            case FACETED -> 0.4f;
        };
    }

    /**
     * Shape of a mouse button.
     * Codes: 0 left, 1 right, 2 wheel, 3 back (side, lower), 4 forward (side, upper),
     * 5 extra button below the wheel, 6/7 buttons on the right flank.
     */
    static Mask button(Style style, int code, Mask body, int bx, int by, int bw, int bh, float u) {
        int cx = bx + bw / 2;
        int wheelW = Math.max(7, Math.round((style == Style.OFFICE ? 0.44f : 0.38f) * u));
        if ((bw - wheelW) % 2 != 0) wheelW++;
        int wheelTop = by + Math.round(bh * (style == Style.OFFICE ? 0.07f : 0.09f));
        int wheelH = Math.max(5, Math.round(bh * 0.17f));
        int wheelR = style == Style.OFFICE || style == Style.FACETED ? 1 : wheelW / 2;
        int sideW = Math.max(3, Math.round(0.26f * u));
        int sideTop = by + Math.round(bh * sideStart(style));
        int sideH = Math.round(bh * 0.1f);
        int sideGap = Math.round(bh * 0.115f);
        return switch (code) {
            case 0 -> region(body, bx, by, bw, bh, mainButton(style, true));
            case 1 -> region(body, bx, by, bw, bh, mainButton(style, false));
            case 2 -> Mask.capsule(cx - wheelW / 2, wheelTop, wheelW, wheelH, wheelR);
            case 5 -> Mask.capsule(cx - wheelW / 2, wheelTop + wheelH + Math.max(2, Math.round(bh * 0.03f)), wheelW,
                    Math.max(7, Math.round(bh * 0.065f)), Math.min(wheelR, 3));
            case 4 -> sideButton(body, sideTop, sideH, sideW, true);
            case 3 -> sideButton(body, sideTop + sideGap, sideH, sideW, true);
            case 6 -> sideButton(body, sideTop, sideH, sideW, false);
            case 7 -> sideButton(body, sideTop + sideGap, sideH, sideW, false);
            default -> Mask.rect(bx, by, 1, 1, false);
        };
    }

    /** Thin pill set flush into the flank, following the body's edge. */
    private static Mask sideButton(Mask body, int y, int h, int width, boolean leftFlank) {
        h = Math.max(4, h);
        Mask m = new Mask(y, h);
        int r = Math.max(1, width / 2);
        for (int i = 0; i < h; i++) {
            int row = y + i;
            int edge = leftFlank ? body.spanX0(row) : body.spanX1(row);
            if (edge == Integer.MAX_VALUE || edge == Integer.MIN_VALUE) continue;
            int a = leftFlank ? edge + 1 : edge - 1 - width;
            int b = leftFlank ? edge + 1 + width : edge - 1;
            int dy = i < r ? r - i : (i >= h - r ? i - (h - r - 1) : 0);
            if (dy > 0) {
                double fy = dy - 0.5;
                int cut = (int) Math.round(r - Math.sqrt(Math.max(0, (double) r * r - fy * fy)));
                a += cut;
                b -= cut;
            }
            if (a < b) {
                m.x0[i] = a;
                m.x1[i] = b;
            }
        }
        return m;
    }
}
