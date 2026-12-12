package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/** A component that holds child components and forwards input to them. */
public class Container extends Comp {
	public final List<Comp> children = new ArrayList<>();

	public <T extends Comp> T add(T c) {
		children.add(c);
		c.holder = this;
		return c;
	}

	public void clear() {
		children.clear();
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		for (Comp c : children) if (c.visible) c.render(g, mx, my, delta);
	}

	/** The child that handled the click (it gets drag/release events), or null. */
	public Comp clickChild(double mx, double my, int button) {
		for (int i = children.size() - 1; i >= 0; i--) {
			Comp c = children.get(i);
			if (!c.visible || !c.enabled) continue;
			if (c instanceof Container ct && ct.over(mx, my)) {
				Comp hit = ct.clickChild(mx, my, button);
				if (hit != null) return hit;
				if (ct.click(mx, my, button)) return ct;
				continue;
			}
			if (c.over(mx, my) && c.click(mx, my, button)) return c;
		}
		return null;
	}

	@Override
	public boolean scroll(double mx, double my, double amount) {
		for (int i = children.size() - 1; i >= 0; i--) {
			Comp c = children.get(i);
			if (c.visible && c.enabled && c.over(mx, my) && c.scroll(mx, my, amount)) return true;
		}
		return false;
	}

	/** Deepest visible child under the mouse. */
	public Comp hovered(double mx, double my) {
		for (int i = children.size() - 1; i >= 0; i--) {
			Comp c = children.get(i);
			if (!c.over(mx, my)) continue;
			if (c instanceof Container ct) {
				Comp inner = ct.hovered(mx, my);
				return inner != null ? inner : ct;
			}
			return c;
		}
		return null;
	}

	@Override
	public boolean key(int key, int scan, int mods) {
		for (int i = children.size() - 1; i >= 0; i--) {
			Comp c = children.get(i);
			if (c.visible && c.enabled && c.key(key, scan, mods)) return true;
		}
		return false;
	}
}
