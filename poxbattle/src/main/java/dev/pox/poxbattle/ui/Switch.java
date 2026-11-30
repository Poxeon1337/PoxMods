package dev.pox.poxbattle.ui;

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

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean hover = over(mx, my);
		if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
		boolean on = get.getAsBoolean();
		Gfx.text(g, Gfx.trim(label, w - 60), x + 4, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT);
		String s = on ? "On" : "Off";
		int bw = 34, bx = x + w - bw - 2, by = y + (h - 14) / 2;
		Gfx.box(g, bx, by, bw, 14, on ? Theme.ACCENT : Theme.PANEL_LIGHT, on ? Theme.ACCENT : Theme.PANEL_BORDER);
		Gfx.textCentered(g, s, bx + bw / 2, by + 3, on ? Theme.ON_COLOR : Theme.TEXT_DIM);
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
