package dev.pox.poxkeyatlas.ui;

import net.minecraft.client.gui.DrawContext;

/**
 * A pixel shape stored as one horizontal span per row. Used for non-rectangular keys (mouse buttons,
 * ISO Enter) and for glows that follow a key's real outline.
 */
final class Mask {
    final int top;
    final int[] x0;
    final int[] x1; // exclusive

    Mask(int top, int rows) {
        this.top = top;
        this.x0 = new int[Math.max(0, rows)];
        this.x1 = new int[Math.max(0, rows)];
    }

    int rows() {
        return x0.length;
    }

    int bottom() {
        return top + rows();
    }

    boolean rowEmpty(int i) {
        return x0[i] >= x1[i];
    }

    static Mask rect(int x, int y, int w, int h, boolean cutCorners) {
        Mask m = new Mask(y, h);
        for (int i = 0; i < h; i++) {
            m.x0[i] = x;
            m.x1[i] = x + w;
        }
        if (cutCorners && w > 2 && h > 2) {
            m.x0[0]++;
            m.x1[0]--;
            m.x0[h - 1]++;
            m.x1[h - 1]--;
        }
        return m;
    }

    /** Union of two shapes; assumes they overlap or touch in every shared row. */
    static Mask union(Mask a, Mask b) {
        int top = Math.min(a.top, b.top);
        int bottom = Math.max(a.bottom(), b.bottom());
        Mask m = new Mask(top, bottom - top);
        for (int y = top; y < bottom; y++) {
            int i = y - top;
            int ax0 = a.spanX0(y), ax1 = a.spanX1(y), bx0 = b.spanX0(y), bx1 = b.spanX1(y);
            boolean ae = ax0 >= ax1, be = bx0 >= bx1;
            if (ae && be) {
                m.x0[i] = 0;
                m.x1[i] = 0;
            } else if (ae) {
                m.x0[i] = bx0;
                m.x1[i] = bx1;
            } else if (be) {
                m.x0[i] = ax0;
                m.x1[i] = ax1;
            } else {
                m.x0[i] = Math.min(ax0, bx0);
                m.x1[i] = Math.max(ax1, bx1);
            }
        }
        return m;
    }

    /** A rounded rectangle / pill. */
    static Mask capsule(int x, int y, int w, int h, int r) {
        Mask m = new Mask(y, h);
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        for (int i = 0; i < h; i++) {
            int dy;
            if (i < r) {
                dy = r - i;
            } else if (i >= h - r) {
                dy = i - (h - r - 1);
            } else {
                dy = 0;
            }
            int inset = 0;
            if (dy > 0) {
                double fy = dy - 0.5;
                inset = (int) Math.round(r - Math.sqrt(Math.max(0, (double) r * r - fy * fy)));
            }
            m.x0[i] = x + inset;
            m.x1[i] = x + w - inset;
        }
        return m;
    }

    int spanX0(int y) {
        int i = y - top;
        return i < 0 || i >= rows() ? Integer.MAX_VALUE : x0[i];
    }

    int spanX1(int y) {
        int i = y - top;
        return i < 0 || i >= rows() ? Integer.MIN_VALUE : x1[i];
    }

    boolean contains(double mx, double my) {
        int y = (int) Math.floor(my);
        int i = y - top;
        if (i < 0 || i >= rows()) {
            return false;
        }
        return mx >= x0[i] && mx < x1[i];
    }

    int minX() {
        int v = Integer.MAX_VALUE;
        for (int i = 0; i < rows(); i++) if (!rowEmpty(i)) v = Math.min(v, x0[i]);
        return v == Integer.MAX_VALUE ? 0 : v;
    }

    int maxX() {
        int v = Integer.MIN_VALUE;
        for (int i = 0; i < rows(); i++) if (!rowEmpty(i)) v = Math.max(v, x1[i]);
        return v == Integer.MIN_VALUE ? 0 : v;
    }

    int firstRow() {
        for (int i = 0; i < rows(); i++) if (!rowEmpty(i)) return top + i;
        return top;
    }

    int lastRow() {
        for (int i = rows() - 1; i >= 0; i--) if (!rowEmpty(i)) return top + i + 1;
        return top;
    }

    /** Area-weighted centre of the shape (where a label looks centred). */
    float centroidX() {
        double sum = 0, area = 0;
        for (int i = 0; i < rows(); i++) {
            if (rowEmpty(i)) continue;
            int w = x1[i] - x0[i];
            sum += w * (x0[i] + x1[i]) / 2.0;
            area += w;
        }
        return area == 0 ? 0 : (float) (sum / area);
    }

    float centroidY() {
        double sum = 0, area = 0;
        for (int i = 0; i < rows(); i++) {
            if (rowEmpty(i)) continue;
            int w = x1[i] - x0[i];
            sum += w * (top + i + 0.5);
            area += w;
        }
        return area == 0 ? top : (float) (sum / area);
    }

    /** Width of the row at screen y, 0 when outside. */
    int widthAt(int y) {
        int i = y - top;
        return i < 0 || i >= rows() || rowEmpty(i) ? 0 : x1[i] - x0[i];
    }

    Mask offset(int dx, int dy) {
        Mask m = new Mask(top + dy, rows());
        for (int i = 0; i < rows(); i++) {
            m.x0[i] = x0[i] + dx;
            m.x1[i] = x1[i] + dx;
        }
        return m;
    }

    /** Grows the shape by n pixels (diamond-shaped, so corners stay soft). */
    Mask grow(int n) {
        Mask m = new Mask(top - n, rows() + 2 * n);
        for (int i = 0; i < m.rows(); i++) {
            int y = m.top + i;
            int a = Integer.MAX_VALUE, b = Integer.MIN_VALUE;
            for (int dy = -n; dy <= n; dy++) {
                int sx0 = spanX0(y + dy), sx1 = spanX1(y + dy);
                if (sx0 >= sx1) continue;
                int k = n - Math.abs(dy);
                a = Math.min(a, sx0 - k);
                b = Math.max(b, sx1 + k);
            }
            if (a < b) {
                m.x0[i] = a;
                m.x1[i] = b;
            }
        }
        return m;
    }

    /** Shrinks the shape by n pixels. */
    Mask shrink(int n) {
        Mask m = new Mask(top, rows());
        for (int i = 0; i < rows(); i++) {
            int y = top + i;
            int a = Integer.MIN_VALUE, b = Integer.MAX_VALUE;
            boolean ok = true;
            for (int dy = -n; dy <= n && ok; dy++) {
                int sx0 = spanX0(y + dy), sx1 = spanX1(y + dy);
                if (sx0 >= sx1) {
                    ok = false;
                    break;
                }
                int k = n - Math.abs(dy);
                a = Math.max(a, sx0 + k);
                b = Math.min(b, sx1 - k);
            }
            if (ok && a < b) {
                m.x0[i] = a;
                m.x1[i] = b;
            }
        }
        return m;
    }

    /** Rows where this shape and the shape shifted up by d overlap: removes a "depth" band at the bottom. */
    Mask face(int d) {
        Mask m = new Mask(top, rows());
        for (int i = 0; i < rows(); i++) {
            int y = top + i;
            int a = Math.max(spanX0(y), spanX0(y + d));
            int b = Math.min(spanX1(y), spanX1(y + d));
            if (a < b) {
                m.x0[i] = a;
                m.x1[i] = b;
            }
        }
        return m;
    }

    void fill(DrawContext ctx, int argb) {
        int i = 0;
        while (i < rows()) {
            if (rowEmpty(i)) {
                i++;
                continue;
            }
            int j = i + 1;
            while (j < rows() && x0[j] == x0[i] && x1[j] == x1[i]) j++;
            ctx.fill(x0[i], top + i, x1[i], top + j, argb);
            i = j;
        }
    }

    /** Draws only the upper edge of the shape (pixels with nothing directly above them). */
    void fillTopEdge(DrawContext ctx, int argb) {
        for (int i = 0; i < rows(); i++) {
            if (rowEmpty(i)) continue;
            int y = top + i;
            int px0 = spanX0(y - 1), px1 = spanX1(y - 1);
            if (px0 >= px1) {
                ctx.fill(x0[i], y, x1[i], y + 1, argb);
                continue;
            }
            if (x0[i] < px0) ctx.fill(x0[i], y, Math.min(x1[i], px0), y + 1, argb);
            if (x1[i] > px1) ctx.fill(Math.max(x0[i], px1), y, x1[i], y + 1, argb);
        }
    }
}
