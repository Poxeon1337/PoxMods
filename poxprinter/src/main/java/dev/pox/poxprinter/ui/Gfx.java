package dev.pox.poxprinter.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Drawing helpers following the Keyscope rules: 1px borders with the 4 corner pixels cut off, text without shadow. */
public final class Gfx {
	private Gfx() {}

	public static TextRenderer font() {
		return MinecraftClient.getInstance().textRenderer;
	}

	public static void fill(DrawContext g, int x, int y, int w, int h, int color) {
		if (w <= 0 || h <= 0) return;
		g.fill(x, y, x + w, y + h, color);
	}

	/** Panel / control shape: filled, 1px border, corner pixels cut. */
	public static void box(DrawContext g, int x, int y, int w, int h, int fill, int border) {
		if (w < 3 || h < 3) {
			fill(g, x, y, w, h, fill);
			return;
		}
		fill(g, x + 1, y + 1, w - 2, h - 2, fill);
		fill(g, x + 1, y, w - 2, 1, border);
		fill(g, x + 1, y + h - 1, w - 2, 1, border);
		fill(g, x, y + 1, 1, h - 2, border);
		fill(g, x + w - 1, y + 1, 1, h - 2, border);
	}

	/** Border only (corner pixels cut). */
	public static void outline(DrawContext g, int x, int y, int w, int h, int border) {
		fill(g, x + 1, y, w - 2, 1, border);
		fill(g, x + 1, y + h - 1, w - 2, 1, border);
		fill(g, x, y + 1, 1, h - 2, border);
		fill(g, x + w - 1, y + 1, 1, h - 2, border);
	}

	/** Square outline including corners (for pixel highlights). */
	public static void rectOutline(DrawContext g, int x, int y, int w, int h, int c) {
		fill(g, x, y, w, 1, c);
		fill(g, x, y + h - 1, w, 1, c);
		fill(g, x, y + 1, 1, h - 2, c);
		fill(g, x + w - 1, y + 1, 1, h - 2, c);
	}

	public static void text(DrawContext g, String s, int x, int y, int color) {
		g.drawText(font(), s, x, y, color, false);
	}

	public static void textCentered(DrawContext g, String s, int cx, int y, int color) {
		g.drawText(font(), s, cx - width(s) / 2, y, color, false);
	}

	public static void textRight(DrawContext g, String s, int rightX, int y, int color) {
		g.drawText(font(), s, rightX - width(s), y, color, false);
	}

	public static int width(String s) {
		return font().getWidth(s);
	}

	/** Cuts the string so it fits into maxWidth, adding "..." if needed. */
	public static String trim(String s, int maxWidth) {
		if (s == null) return "";
		if (width(s) <= maxWidth) return s;
		String dots = "...";
		int dw = width(dots);
		if (maxWidth <= dw) return "";
		return font().trimToWidth(s, maxWidth - dw) + dots;
	}

	/** Section header in CAPS with TEXT_MUTED and an underline. */
	public static void header(DrawContext g, String s, int x, int y, int w) {
		// PoxUI 2026-11: a small sunken name label (as on a plate) instead of a line
		Fx.plateTitle(g, s, x, y - 1);
	}

	/** Draws an icon at the default size ({@link Icon#SIZE}). */
	public static void icon(DrawContext g, Icon icon, int x, int y, int main, int accent) {
		icon(g, icon, x, y, Icon.SIZE, main, accent, Theme.TEXT_MUTED);
	}

	public static void icon(DrawContext g, Icon icon, int x, int y, int size, int main, int accent) {
		icon(g, icon, x, y, size, main, accent, Theme.TEXT_MUTED);
	}

	/** Draws an icon into a size x size square. */
	public static void icon(DrawContext g, Icon icon, int x, int y, int size, int main, int accent, int dim) {
		if (!IconAtlas.draw(g, icon, x, y, size, main, accent, dim)) {
			rectOutline(g, x + 1, y + 1, size - 2, size - 2, main); // fallback if the atlas is missing
		}
	}

	/** Draws an icon centred in the given box. */
	public static void iconCentered(DrawContext g, Icon icon, int bx, int by, int bw, int bh, int size, int main, int accent) {
		icon(g, icon, bx + (bw - size) / 2, by + (bh - size) / 2, size, main, accent, Theme.TEXT_MUTED);
	}

	/** Checkerboard used behind transparent pixels. */
	public static void checker(DrawContext g, int x, int y, int w, int h, int cell) {
		fill(g, x, y, w, h, 0xFF2A2D33);
		for (int yy = 0; yy * cell < h; yy++) {
			for (int xx = (yy & 1); xx * cell < w; xx += 2) {
				int px = x + xx * cell, py = y + yy * cell;
				g.fill(px, py, Math.min(x + w, px + cell), Math.min(y + h, py + cell), 0xFF3A3E46);
			}
		}
	}

	/** Small colour swatch with checkerboard behind transparency. */
	public static void swatch(DrawContext g, int x, int y, int w, int h, int argb) {
		if ((argb >>> 24) < 255) checker(g, x, y, w, h, 3);
		fill(g, x, y, w, h, argb);
	}

	public static void tooltip(DrawContext g, String text, int mx, int my, int screenW, int screenH) {
		tooltip(g, text, mx, my, screenW, screenH, 1f);
	}

	/** Tooltip as a small plate; appear 0..1 fades it in and lifts it 2 px. */
	public static void tooltip(DrawContext g, String text, int mx, int my, int screenW, int screenH, float appear) {
		if (text == null || text.isEmpty()) return;
		String[] lines = text.split("\n");
		int tw = 0;
		for (String l : lines) tw = Math.max(tw, width(l));
		int w = tw + 8, h = lines.length * 10 + 6;
		int x = mx + 10, y = my + 10;
		if (x + w > screenW - 4) x = mx - w - 6;
		if (y + h > screenH - 5) y = screenH - h - 5;
		if (x < 2) x = 2;
		if (y < 2) y = 2;
		appear = Math.max(0, Math.min(1, appear));
		y += Math.round((1 - appear) * 2);
		int a = Math.max(8, (int) (255 * appear));
		box(g, x + 1, y + 2, w, h, Col.withAlpha(Fx.PLATE_EDGE, a), Col.withAlpha(Fx.PLATE_EDGE, a));
		box(g, x, y, w, h, Col.withAlpha(Fx.PLATE, a), Col.withAlpha(Theme.PANEL_BORDER, a));
		for (int i = 0; i < lines.length; i++) text(g, lines[i], x + 4, y + 4 + i * 10, Col.withAlpha(i == 0 ? Theme.TEXT : Theme.TEXT_DIM, Math.max(5, a)));
	}
}
