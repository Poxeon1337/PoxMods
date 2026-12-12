package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;

/** Base class of all PoxUI UI components. Coordinates are GUI pixels. */
public abstract class Comp {
	public int x, y, w, h;
	public boolean visible = true;
	public boolean enabled = true;
	public String tooltip;
	/** The mouse button is held on this component (set by KScreen). */
	public boolean held;
	/** The container this component was added to. */
	public Container holder;

	@SuppressWarnings("unchecked")
	public <T extends Comp> T bounds(int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		return (T) this;
	}

	@SuppressWarnings("unchecked")
	public <T extends Comp> T tip(String tooltip) {
		this.tooltip = tooltip;
		return (T) this;
	}

	public boolean over(double mx, double my) {
		return visible && mx >= x && my >= y && mx < x + w && my < y + h;
	}

	public abstract void render(DrawContext g, int mx, int my, float delta);

	/** @return true if the click was used. The component then receives drag and release events. */
	public boolean click(double mx, double my, int button) { return false; }

	public void drag(double mx, double my, int button, double dx, double dy) {}

	public void release(double mx, double my, int button) {}

	public boolean scroll(double mx, double my, double amount) { return false; }

	public boolean key(int key, int scan, int mods) { return false; }

	/** Sound after a click was used (KScreen); keys and switches have their own. */
	public void pressSound() {
		Fx.press();
	}

	/** Components that react to clicks (used for the hover sound). */
	public boolean interactive() { return false; }

	/** Tooltip for the current mouse position (components with many parts can override). */
	public String tooltipAt(double mx, double my) { return tooltip; }
}
