package dev.poxshapes.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import static dev.poxshapes.ui.Theme.a;

/** Keyscope drawing helpers: 1 px borders with the 4 corner pixels cut off, text without shadow. */
public final class Ui {
    private Ui() {}

    public static TextRenderer font() { return MinecraftClient.getInstance().textRenderer; }

    /** Filled box with 1px border and cut corners. Colours are 0xRRGGBB unless alpha given. */
    public static void box(DrawContext c, int x, int y, int w, int h, int fillArgb, int borderArgb) {
        if (w < 2 || h < 2) return;
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, fillArgb);
        c.fill(x + 1, y, x + w - 1, y + 1, borderArgb);
        c.fill(x + 1, y + h - 1, x + w - 1, y + h, borderArgb);
        c.fill(x, y + 1, x + 1, y + h - 1, borderArgb);
        c.fill(x + w - 1, y + 1, x + w, y + h - 1, borderArgb);
    }

    /** Filled shape with cut corners and no separate border. */
    public static void pill(DrawContext c, int x, int y, int w, int h, int argb) {
        if (w < 2 || h < 2) return;
        c.fill(x + 1, y, x + w - 1, y + h, argb);
        c.fill(x, y + 1, x + 1, y + h - 1, argb);
        c.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    public static int text(DrawContext c, String s, int x, int y, int rgb) {
        return c.drawText(font(), s, x, y, a(rgb), false);
    }

    public static void textCentered(DrawContext c, String s, int cx, int y, int rgb) {
        c.drawText(font(), s, cx - font().getWidth(s) / 2, y, a(rgb), false);
    }

    public static void textRight(DrawContext c, String s, int right, int y, int rgb) {
        c.drawText(font(), s, right - font().getWidth(s), y, a(rgb), false);
    }

    /** The editor in a window of another mod is drawn away from the corner of the screen: clipping does not know that by itself. */
    static int atX, atY;

    static void clip(DrawContext c, int x0, int y0, int x1, int y1) { c.enableScissor(x0 + atX, y0 + atY, x1 + atX, y1 + atY); }

    public static int width(String s) { return font().getWidth(s); }

    /** Cuts text to fit {@code max} pixels, adding "..". */
    public static String fit(String s, int max) {
        if (s == null) return "";
        if (width(s) <= max) return s;
        String dots = "...";
        int dw = width(dots);
        int end = s.length();
        while (end > 0 && width(s.substring(0, end)) + dw > max) end--;
        return s.substring(0, end) + dots;
    }

    /** Section header (PoxUI): CAPS in TEXT_MUTED with a divider line underneath. */
    public static void header(DrawContext c, String s, int x, int y, int w) {
        // PoxUI 2026-11: a small sunken name label (as on a plate) instead of a line
        String t = s.toUpperCase(java.util.Locale.ROOT);
        int lw = width(t) + 8;
        c.fill(x, y - 1, x + lw, y + 10, 0xFF17191D);
        c.fill(x, y - 1, x + lw, y, 0x73000000);
        c.fill(x, y, x + 1, y + 10, 0x73000000);
        text(c, t, x + 4, y + 1, Theme.TEXT_MUTED);
    }

    /** Left mouse button is held (for keys that sink while pressed). */
    public static boolean mouseDown() {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
        return org.lwjgl.glfw.GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }

    /** Draws an icon of the PoxUI library (colours 0xRRGGBB; dim layer in TEXT_MUTED). */
    public static void icon(DrawContext c, Icon icon, int x, int y, int size, int main, int accent) {
        icon(c, icon, x, y, size, main, accent, Theme.TEXT_MUTED);
    }

    public static void icon(DrawContext c, Icon icon, int x, int y, int size, int main, int accent, int dim) {
        if (iconHook != null) { iconHook.draw(c, icon, x, y, size, a(main), a(accent), a(dim)); return; }
        if (!IconAtlas.draw(c, icon, x, y, size, a(main), a(accent), a(dim))) {
            c.fill(x + 1, y + 1, x + size - 1, y + 2, a(main));
            c.fill(x + 1, y + size - 2, x + size - 1, y + size - 1, a(main));
        }
    }

    /** Centres an icon in a box. */
    public static void iconIn(DrawContext c, Icon icon, int bx, int by, int bw, int bh, int size, int main, int accent) {
        icon(c, icon, bx + (bw - size) / 2, by + (bh - size) / 2, size, main, accent);
    }

    /** Test hook: draws icons without the GPU (layout previews). */
    public interface IconHook { void draw(DrawContext c, Icon icon, int x, int y, int size, int main, int accent, int dim); }
    public static IconHook iconHook;

    /** Word-wraps text into lines of at most {@code max} pixels. */
    public static java.util.List<String> wrap(String s, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String para : s.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String t = line.length() == 0 ? word : line + " " + word;
                if (width(t) > max && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(word); }
                else { line.setLength(0); line.append(t); }
            }
            out.add(line.toString());
        }
        return out;
    }

    public static String num(long n) { return String.format(java.util.Locale.US, "%,d", n); }

    public static int lerpColor(int c1, int c2, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((c1 >> 16) & 255) + (((c2 >> 16) & 255) - ((c1 >> 16) & 255)) * t);
        int g = (int) (((c1 >> 8) & 255) + (((c2 >> 8) & 255) - ((c1 >> 8) & 255)) * t);
        int b = (int) ((c1 & 255) + ((c2 & 255) - (c1 & 255)) * t);
        return (r << 16) | (g << 8) | b;
    }

    /** Small icons by name (old call sites): drawn from the PoxUI library into a 9 px square around (x, y). */
    public static void icon(DrawContext c, String name, int x, int y, int rgb) {
        Icon ic = switch (name) {
            case "eye" -> Icon.EYE; case "eye_off" -> Icon.EYE_OFF; case "left" -> Icon.ARROW_RIGHT;
            case "right" -> Icon.ARROW_RIGHT; case "down" -> Icon.DOWN; case "up" -> Icon.UP;
            case "minus" -> Icon.MINUS; case "plus" -> Icon.PLUS; case "warn" -> Icon.WARN; case "swap" -> Icon.SWAP; default -> null;
        };
        if (ic == null) return;
        if (name.equals("left")) {
            c.getMatrices().push();
            c.getMatrices().translate(2 * x + 7, 0, 0);
            c.getMatrices().scale(-1, 1, 1);
            icon(c, ic, x - 1, y - 1, 9, rgb, rgb);
            c.getMatrices().pop();
            return;
        }
        icon(c, ic, x - 1, y - 1, 9, rgb, name.equals("warn") ? Theme.BG : name.equals("eye") ? Theme.ACCENT : rgb);
    }
}
