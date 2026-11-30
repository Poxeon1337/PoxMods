package dev.pox.poxkeyatlas.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Draws pixel-style key caps. Colours are 0xRRGGBB. */
public final class KeyRenderer {
    private KeyRenderer() {
    }

    /**
     * Draws a key. If w2/h2 are positive the key has a second rectangle; when it sits directly
     * below the first one (ISO Enter) both are merged into one shape.
     */
    public static void drawKey(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                               int x2, int y2, int w2, int h2, int fill, int textColor, String legend) {
        int border = Theme.darken(fill, 0.55f);
        int main = Theme.opaque(fill);
        int bottom = Theme.opaque(Theme.darken(fill, 0.28f));
        int top = Theme.opaque(Theme.lighten(fill, 0.14f));
        int depth = Math.max(1, Math.min(3, h / 9));
        boolean extra = w2 > 0 && h2 > 0;
        boolean joined = extra && Math.abs(y2 - (y + h)) <= 1;

        Ui.cutRect(ctx, x, y, w, h, Theme.opaque(border));
        if (extra) {
            Ui.cutRect(ctx, x2, y2, w2, h2, Theme.opaque(border));
        }

        if (joined) {
            // upper part: no bottom depth, runs into the lower part
            Ui.rect(ctx, x + 1, y + 1, w - 2, h - 1, main);
            // restore the bottom edge of the upper part where nothing is below it
            if (x2 > x) {
                Ui.rect(ctx, x, y + h - 1, x2 - x + 1, 1, Theme.opaque(border));
            }
            if (x2 + w2 < x + w) {
                Ui.rect(ctx, x2 + w2 - 1, y + h - 1, (x + w) - (x2 + w2) + 1, 1, Theme.opaque(border));
            }
            Ui.rect(ctx, x2 + 1, y2 - 1, w2 - 2, h2, bottom);
            Ui.rect(ctx, x2 + 1, y2 - 1, w2 - 2, h2 - depth, main);
        } else {
            inner(ctx, x, y, w, h, main, bottom, depth);
            if (extra) {
                inner(ctx, x2, y2, w2, h2, main, bottom, depth);
            }
        }
        Ui.rect(ctx, x + 2, y + 1, w - 4, 1, top);

        if (legend != null && !legend.isEmpty()) {
            float scale = legendScale(tr, legend, w, h - depth);
            if (scale > 0f) {
                String shown = shorten(tr, legend, scale, w - 6);
                Ui.textCentered(ctx, tr, shown, x + w / 2f, y + (h - depth) / 2f + 0.5f, scale, Theme.opaque(textColor));
            }
        }
    }

    /** Drops trailing characters until the legend fits ("PrtSc" -> "Prt" on tiny keys). */
    static String shorten(TextRenderer tr, String legend, float scale, int maxW) {
        String s = legend;
        while (s.length() > 1 && (tr.getWidth(s) - 1) * scale > maxW) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * Largest of the crisp text sizes (1, 3/4, 1/2) that fits the key. Falls back to half size and only
     * gives up (0) when the key is too small to show anything readable.
     */
    static float legendScale(TextRenderer tr, String legend, int w, int h) {
        float tw = Math.max(1, tr.getWidth(legend) - 1);
        float fit = Math.min((w - 6f) / tw, (h - 4f) / 7f); // 3 px side margin, 2 px top/bottom
        if (fit >= 1f) return 1f;
        if (fit >= 0.75f) return 0.75f;
        if (w >= 6 && h >= 6) return 0.5f;
        return 0f;
    }

    private static void inner(DrawContext ctx, int x, int y, int w, int h, int main, int bottom, int depth) {
        Ui.rect(ctx, x + 1, y + 1, w - 2, h - 2, bottom);
        Ui.rect(ctx, x + 1, y + 1, w - 2, h - 2 - depth, main);
    }

    /** Rounded key, used for mouse buttons. */
    public static void drawRoundKey(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, int r,
                                    int fill, int textColor, String legend) {
        int border = Theme.opaque(Theme.darken(fill, 0.55f));
        int main = Theme.opaque(fill);
        int bottom = Theme.opaque(Theme.darken(fill, 0.28f));
        int depth = Math.max(1, Math.min(3, h / 12));
        Ui.fillRounded(ctx, x, y, w, h, r, border);
        Ui.fillRounded(ctx, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), bottom);
        Ui.fillRounded(ctx, x + 1, y + 1, w - 2, h - 2 - depth, Math.max(0, r - 1), main);
        if (legend != null && !legend.isEmpty()) {
            int tw = tr.getWidth(legend);
            float scale = Math.min(1f, Math.min((w - 4f) / Math.max(1, tw), (h - 4f) / 9f));
            if (scale >= 0.45f) {
                Ui.textCentered(ctx, tr, legend, x + w / 2f, y + (h - depth) / 2f, scale, Theme.opaque(textColor));
            }
        }
    }

    /** Key with an arbitrary shape (mouse buttons): border, 3D depth band, top highlight and legend. */
    static void drawMaskKey(DrawContext ctx, TextRenderer tr, Mask shape, int fill, int textColor, String legend,
                            float legendCx, float legendCy, int maxTextW) {
        drawMaskKey(ctx, tr, shape, fill, textColor, legend, legendCx, legendCy, maxTextW, 99);
    }

    static void drawMaskKey(DrawContext ctx, TextRenderer tr, Mask shape, int fill, int textColor, String legend,
                            float legendCx, float legendCy, int maxTextW, int maxTextH) {
        int border = Theme.opaque(Theme.darken(fill, 0.55f));
        int main = Theme.opaque(fill);
        int bottom = Theme.opaque(Theme.darken(fill, 0.28f));
        int top = Theme.opaque(Theme.lighten(fill, 0.16f));
        int h = shape.lastRow() - shape.firstRow();
        int depth = Math.max(1, Math.min(2, h / 14));
        shape.fill(ctx, border);
        Mask inner = shape.shrink(1);
        inner.fill(ctx, bottom);
        Mask face = inner.face(depth);
        face.fill(ctx, main);
        face.fillTopEdge(ctx, top);
        if (legend != null && !legend.isEmpty()) {
            float scale = legendScale(tr, legend, maxTextW, maxTextH);
            if (scale > 0f) {
                String shown = shorten(tr, legend, scale, maxTextW - 6);
                Ui.textCentered(ctx, tr, shown, legendCx, legendCy, scale, Theme.opaque(textColor));
            }
        }
    }

    /** Small key cap with text, used inside lists and tooltips. Returns its width. */
    public static int miniCap(DrawContext ctx, TextRenderer tr, String legend, int right, int y, int fill, int textColor) {
        int w = Math.max(11, tr.getWidth(legend) + 6);
        int x = right - w;
        Ui.cutRect(ctx, x, y, w, 11, Theme.opaque(Theme.darken(fill, 0.5f)));
        Ui.rect(ctx, x + 1, y + 1, w - 2, 9, Theme.opaque(fill));
        ctx.drawText(tr, legend, x + 3, y + 2, Theme.opaque(textColor), false);
        return w;
    }
}
