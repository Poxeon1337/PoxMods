package dev.pox.poxhotbar.editor;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;

/** Small drawing helpers. Colours passed here are full ARGB. */
public final class Ui {
    private Ui() {
    }

    public static void rect(DrawContext ctx, int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) {
            return;
        }
        ctx.fill(x, y, x + w, y + h, argb);
    }

    /** Rectangle with the four corner pixels cut off (pixel-art rounding). */
    public static void cutRect(DrawContext ctx, int x, int y, int w, int h, int argb) {
        if (w <= 2 || h <= 2) {
            rect(ctx, x, y, w, h, argb);
            return;
        }
        ctx.fill(x + 1, y, x + w - 1, y + h, argb);
        ctx.fill(x, y + 1, x + 1, y + h - 1, argb);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    public static void fillRounded(DrawContext ctx, int x, int y, int w, int h, int r, int argb) {
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 1) {
            cutRect(ctx, x, y, w, h, argb);
            return;
        }
        int row = 0;
        while (row < h) {
            int inset = insetFor(row, h, r);
            int end = row + 1;
            while (end < h && insetFor(end, h, r) == inset) {
                end++;
            }
            ctx.fill(x + inset, y + row, x + w - inset, y + end, argb);
            row = end;
        }
    }

    private static int insetFor(int row, int h, int r) {
        int dy;
        if (row < r) {
            dy = r - row;
        } else if (row >= h - r) {
            dy = row - (h - r - 1);
        } else {
            return 0;
        }
        double fy = dy - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, (double) r * r - fy * fy)));
    }

    public static void outline(DrawContext ctx, int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) {
            return;
        }
        ctx.fill(x, y, x + w, y + 1, argb);
        ctx.fill(x, y + h - 1, x + w, y + h, argb);
        ctx.fill(x, y + 1, x + 1, y + h - 1, argb);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    public static void hLine(DrawContext ctx, int x1, int x2, int y, int argb) {
        ctx.fill(Math.min(x1, x2), y, Math.max(x1, x2) + 1, y + 1, argb);
    }

    public static void vLine(DrawContext ctx, int x, int y1, int y2, int argb) {
        ctx.fill(x, Math.min(y1, y2), x + 1, Math.max(y1, y2) + 1, argb);
    }

    /** A dark panel with a 1px border. */
    public static void panel(DrawContext ctx, int x, int y, int w, int h, float opacity) {
        cutRect(ctx, x, y, w, h, Theme.argb(Math.max(opacity, 0.85f), Theme.PANEL_BORDER));
        rect(ctx, x + 1, y + 1, w - 2, h - 2, Theme.argb(opacity, Theme.PANEL));
    }

    public static void text(DrawContext ctx, TextRenderer tr, String s, int x, int y, int argb) {
        ctx.drawText(tr, s, x, y, argb, false);
    }

    public static void text(DrawContext ctx, TextRenderer tr, String s, float x, float y, float scale, int argb) {
        if (scale == 1f && x == (int) x && y == (int) y) {
            ctx.drawText(tr, s, (int) x, (int) y, argb, false);
            return;
        }
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(x, y, 0f);
        m.scale(scale, scale, 1f);
        ctx.drawText(tr, s, 0, 0, argb, false);
        m.pop();
    }

    public static void textCentered(DrawContext ctx, TextRenderer tr, String s, float cx, float cy, float scale, int argb) {
        float w = tr.getWidth(s) * scale;
        text(ctx, tr, s, Math.round(cx - w / 2f), Math.round(cy - 4f * scale), scale, argb);
    }

    public static void textRight(DrawContext ctx, TextRenderer tr, String s, int right, int y, int argb) {
        ctx.drawText(tr, s, right - tr.getWidth(s), y, argb, false);
    }

    /** Trims text to a pixel width, adding ".." when it was cut. */
    public static String trim(TextRenderer tr, String s, int maxWidth) {
        if (s == null) {
            return "";
        }
        if (maxWidth <= 0) {
            return "";
        }
        if (tr.getWidth(s) <= maxWidth) {
            return s;
        }
        String dots = "..";
        int avail = maxWidth - tr.getWidth(dots);
        if (avail <= 0) {
            return "";
        }
        return tr.trimToWidth(s, avail) + dots;
    }

    public static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
