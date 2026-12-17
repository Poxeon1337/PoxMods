package dev.pox.poxhotbar.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.IdentityHashMap;
import java.util.Map;

/** Vertically scrolling container. Children are added with their unscrolled position via {@link #put}. */
public class ScrollBox extends Container {
	private final Map<Comp, Integer> baseY = new IdentityHashMap<>();
	public int contentH;
	private double scroll;

	public <T extends Comp> T put(T c) {
		add(c);
		baseY.put(c, c.y);
		contentH = Math.max(contentH, c.y + c.h - y);
		return c;
	}

	@Override
	public void clear() {
		super.clear();
		baseY.clear();
		contentH = 0;
	}

	public double scrollPos() {
		return scroll;
	}

	/** Sets the scroll position (kept in range when the box is drawn). */
	public void scrollTo(double s) {
		scroll = Math.max(0, s);
	}

	private int maxScroll() {
		return Math.max(0, contentH - h);
	}

	private void layoutChildren() {
		scroll = Math.max(0, Math.min(maxScroll(), scroll));
		int off = (int) Math.round(scroll);
		for (Comp c : children) {
			Integer by = baseY.get(c);
			if (by != null) c.y = by - off;
		}
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		layoutChildren();
		boolean inside = over(mx, my);
		g.enableScissor(x, y, x + w, y + h);
		for (Comp c : children) {
			if (!c.visible || c.y + c.h < y || c.y > y + h) continue;
			c.render(g, inside ? mx : -10000, inside ? my : -10000, delta);
		}
		g.disableScissor();
		if (maxScroll() > 0) {
			int th = Math.max(12, h * h / Math.max(1, contentH));
			int ty = y + (int) Math.round((h - th) * (scroll / maxScroll()));
			Gfx.fill(g, x + w - 2, y, 2, h, Theme.PANEL_LIGHT);
			Gfx.fill(g, x + w - 2, ty, 2, th, Theme.LINE_A);
		}
	}

	@Override
	public Comp clickChild(double mx, double my, int button) {
		if (!over(mx, my)) return null;
		return super.clickChild(mx, my, button);
	}

	@Override
	public Comp hovered(double mx, double my) {
		if (!over(mx, my)) return null;
		return super.hovered(mx, my);
	}

	@Override
	public boolean scroll(double mx, double my, double amount) {
		if (maxScroll() > 0) {
			scroll -= amount * 18;
			layoutChildren();
			return true;
		}
		return super.scroll(mx, my, amount);
	}
}
