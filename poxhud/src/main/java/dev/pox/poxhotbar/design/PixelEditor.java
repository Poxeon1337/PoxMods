package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.gui.DrawContext;

/**
 * 16 x 16 pixel editor of the own heart (one state at a time): pencil, fill, eraser and colour picker, optional
 * mirror (left half to right half). Calls {@link #onChange} after each stroke.
 */
public class PixelEditor extends Comp {
	public enum Tool { PENCIL, FILL, ERASER, PICKER }

	public int[][] states;
	public int state;
	public Tool tool = Tool.PENCIL;
	public boolean mirror = true, grid = true;
	public int colour = 0xFFE0284F;
	public Runnable onChange, onPick;
	private boolean painting;

	public PixelEditor(int[][] states) {
		this.states = states;
	}

	int cell() {
		return Math.max(2, Math.min(w, h) / Art.PIX);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		int c = cell(), s = c * Art.PIX;
		int ox = x + (w - s) / 2, oy = y + (h - s) / 2;
		Gfx.fill(g, ox - 1, oy - 1, s + 2, s + 2, Theme.PANEL_BORDER);
		int[] px = states[state];
		for (int yy = 0; yy < Art.PIX; yy++)
			for (int xx = 0; xx < Art.PIX; xx++) {
				int v = px[yy * Art.PIX + xx];
				int bg = ((xx + yy) & 1) == 0 ? 0xFF101114 : 0xFF15171B;
				Gfx.fill(g, ox + xx * c, oy + yy * c, c, c, bg);
				if (Col.a(v) > 0) Gfx.fill(g, ox + xx * c, oy + yy * c, c, c, v);
			}
		if (grid && c >= 6) {
			for (int k = 1; k < Art.PIX; k++) {
				Gfx.fill(g, ox + k * c, oy, 1, s, 0x22FFFFFF);
				Gfx.fill(g, ox, oy + k * c, s, 1, 0x22FFFFFF);
			}
		}
		if (mirror) for (int yy = 0; yy < s; yy += 4) Gfx.fill(g, ox + s / 2, oy + yy, 1, 2, Theme.ACCENT);
		int hx = (mx - ox) / c, hy = (my - oy) / c;
		if (mx >= ox && my >= oy && hx < Art.PIX && hy < Art.PIX) Gfx.outline(g, ox + hx * c, oy + hy * c, c, c, Theme.WHITE);
	}

	private int[] cellAt(double mx, double my) {
		int c = cell(), s = c * Art.PIX;
		int ox = x + (w - s) / 2, oy = y + (h - s) / 2;
		if (mx < ox || my < oy) return null;
		int hx = (int) ((mx - ox) / c), hy = (int) ((my - oy) / c);
		if (hx >= Art.PIX || hy >= Art.PIX) return null;
		return new int[] {hx, hy};
	}

	@Override
	public boolean click(double mx, double my, int button) {
		int[] p = cellAt(mx, my);
		if (p == null) return false;
		if (button == 1 || tool == Tool.PICKER) {
			colour = states[state][p[1] * Art.PIX + p[0]];
			if (Col.a(colour) == 0) colour = 0xFFFFFFFF;
			if (onPick != null) onPick.run();
			return true;
		}
		if (tool == Tool.FILL) {
			fill(p[0], p[1], colour);
			if (onChange != null) onChange.run();
			return true;
		}
		painting = true;
		paint(p[0], p[1]);
		return true;
	}

	@Override
	public void drag(double mx, double my, int button, double dx, double dy) {
		if (!painting) return;
		int[] p = cellAt(mx, my);
		if (p != null) paint(p[0], p[1]);
	}

	@Override
	public void release(double mx, double my, int button) {
		if (painting && onChange != null) onChange.run();
		painting = false;
	}

	private void paint(int x0, int y0) {
		int v = tool == Tool.ERASER ? 0 : colour;
		set(x0, y0, v);
		if (mirror) set(Art.PIX - 1 - x0, y0, v);
	}

	private void set(int xx, int yy, int v) {
		states[state][yy * Art.PIX + xx] = v;
	}

	private void fill(int x0, int y0, int v) {
		int[] px = states[state];
		int from = px[y0 * Art.PIX + x0];
		if (from == v) return;
		java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
		q.add(new int[] {x0, y0});
		while (!q.isEmpty()) {
			int[] p = q.poll();
			int xx = p[0], yy = p[1];
			if (xx < 0 || yy < 0 || xx >= Art.PIX || yy >= Art.PIX || px[yy * Art.PIX + xx] != from) continue;
			px[yy * Art.PIX + xx] = v;
			q.add(new int[] {xx + 1, yy});
			q.add(new int[] {xx - 1, yy});
			q.add(new int[] {xx, yy + 1});
			q.add(new int[] {xx, yy - 1});
		}
	}

	@Override
	public boolean interactive() {
		return true;
	}
}
