package dev.pox.inventory.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

/** Horizontal slider with label and value text. */
public class Slider extends Comp {
	public String label;
	public final double min, max, step;
	private final DoubleSupplier get;
	private final DoubleConsumer set;
	public DoubleFunction<String> format = v -> String.valueOf((int) Math.round(v));
	public Runnable onRelease;

	public Slider(String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set) {
		this.label = label;
		this.min = min;
		this.max = max;
		this.step = step;
		this.get = get;
		this.set = set;
	}

	public Slider fmt(DoubleFunction<String> f) {
		this.format = f;
		return this;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean hover = enabled && over(mx, my);
		double v = get.getAsDouble();
		double t = max > min ? (v - min) / (max - min) : 0;
		t = Math.max(0, Math.min(1, t));
		// PoxUI (2026-11): sunken track, blue fill, a small raised key as the handle
		Fx.sunken(g, x, y, w, h, Theme.INPUT_BG, hover ? 0xFF3C414A : Theme.PANEL_BORDER);
		int fw = (int) Math.round((w - 2) * t);
		Gfx.fill(g, x + 1, y + 1, fw, h - 2, enabled ? Theme.SELECTED : Theme.KEY_DISABLED);
		int kx = x + 1 + Math.max(0, Math.min(w - 2 - 6, fw - 3));
		Fx.raised(g, kx, y + 1, 5, h - 4, 1, 2, enabled ? (hover || held ? Theme.ROW_HOVER : Theme.PANEL_LIGHT) : Theme.KEY_DISABLED,
			enabled ? Theme.PANEL_BORDER : Fx.GREY_BORDER, Fx.KEY_EDGE);
		int ty = y + (h - 8) / 2;
		String val = format.apply(v);
		int valW = Gfx.width(val);
		if (label != null && !label.isEmpty()) Gfx.text(g, Gfx.trim(label, w - valW - 10), x + 4, ty, enabled ? Theme.TEXT_DIM : Theme.TEXT_MUTED);
		Gfx.textRight(g, val, x + w - 4, ty, enabled ? Theme.TEXT : Theme.TEXT_MUTED);
	}

	private void setFromMouse(double mx) {
		double t = (mx - x - 1) / Math.max(1, w - 2);
		t = Math.max(0, Math.min(1, t));
		double v = min + (max - min) * t;
		if (step > 0) v = Math.round((v - min) / step) * step + min;
		v = Math.max(min, Math.min(max, v));
		if (v != get.getAsDouble() && max > min) Fx.notch((v - min) / (max - min));
		set.accept(v);
	}

	@Override
	public void pressSound() {
		// the notch tick of the new value is enough
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		setFromMouse(mx);
		return true;
	}

	@Override
	public void drag(double mx, double my, int button, double dx, double dy) {
		setFromMouse(mx);
	}

	@Override
	public void release(double mx, double my, int button) {
		if (onRelease != null) onRelease.run();
	}

	@Override
	public boolean scroll(double mx, double my, double amount) {
		double s = step > 0 ? step : (max - min) / 50.0;
		set.accept(Math.max(min, Math.min(max, get.getAsDouble() + Math.signum(amount) * s)));
		if (onRelease != null) onRelease.run();
		return true;
	}

	@Override
	public boolean interactive() {
		return true;
	}
}
