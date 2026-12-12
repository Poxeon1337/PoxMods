package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Settings row: label on the left, "On / Off" toggle on the right. */
public class Switch extends Comp {
	public final String label;
	public String description;
	private final BooleanSupplier get;
	private final Consumer<Boolean> set;

	public Switch(String label, BooleanSupplier get, Consumer<Boolean> set) {
		this.label = label;
		this.get = get;
		this.set = set;
	}

	public Switch desc(String d) {
		this.description = d;
		this.tooltip = d;
		return this;
	}

	// PoxUI lever (2026-11): sunken slot, pivot in the middle, the stem tips over it and the raised head follows
	private boolean shown, seen;
	private long movedAt;
	// easter egg: flipped far too often, the head flies off; it clicks back on a few seconds later
	private final Fx.Burst flips = new Fx.Burst();
	private long headOffUntil;
	private int headX, headY;

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean hover = over(mx, my);
		if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
		boolean on = get.getAsBoolean();
		long now = System.currentTimeMillis();
		if (!seen || !Fx.motion()) {
			seen = true;
			shown = on;
			movedAt = 0;
		} else if (on != shown) {
			shown = on;
			movedAt = now;
		}
		float t = Math.min(1, (now - movedAt) / 120f);
		t = 1 - (1 - t) * (1 - t); // ease out
		float pos = on ? t : 1 - t; // 0 = off (left), 1 = on (right)
		Gfx.text(g, Gfx.trim(label, w - 44), x + 4, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT);
		int sw = 30, sh = 14, sx = x + w - sw - 3, sy = y + (h - sh) / 2;
		Fx.sunken(g, sx, sy, sw, sh, on ? Theme.SELECTED : Theme.INPUT_BG, on ? Theme.ACCENT : Theme.PANEL_BORDER);
		int cx = sx + sw / 2, cy = sy + sh / 2;
		Gfx.fill(g, cx - 3, cy - 2, 6, 4, 0xFF0B0C0E); // pivot
		int reach = Math.round((pos * 2 - 1) * 8);
		if (reach != 0) Gfx.fill(g, reach > 0 ? cx : cx + reach, cy - 1, Math.abs(reach), 3, Theme.LINE_A); // stem
		int hx = sx + 2 + Math.round(pos * (sw - 4 - 10 - 1)), hy = sy + 1;
		boolean lit = pos > 0.5f;
		headX = hx;
		headY = hy;
		if (headOffUntil != 0 && now >= headOffUntil) {
			headOffUntil = 0;
			Fx.egg("ploink");
		}
		if (headOffUntil == 0) Fx.raised(g, hx, hy, 10, 10, 1, 1, lit ? Theme.WHITE : Theme.TEXT_DIM, lit ? Theme.ACCENT : Theme.PANEL_BORDER,
			lit ? Fx.ACCENT_EDGE : 0xFF3C4048);
	}

	@Override
	public void pressSound() {
		boolean on = get.getAsBoolean();
		Fx.toggle(on);
		if (headOffUntil == 0 && Fx.eggs() && flips.hit(8, 4000)) {
			headOffUntil = System.currentTimeMillis() + 4500;
			Fx.fling(headX, headY, 10, 10, on ? Theme.WHITE : Theme.TEXT_DIM, on ? Theme.ACCENT : Theme.PANEL_BORDER, on ? Fx.ACCENT_EDGE : 0xFF3C4048);
		}
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		set.accept(!get.getAsBoolean());
		return true;
	}

	@Override
	public boolean interactive() {
		return true;
	}
}
