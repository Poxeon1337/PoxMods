package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/** Base of the PoxBattle screens: title bar, status bar at the bottom, Esc goes back. */
public abstract class PbScreen extends KScreen {
	public static final int TITLE_H = 24, STATUS_H = 16, M = 8;
	protected final Screen parent;

	protected PbScreen(String title, Screen parent) {
		super(title);
		this.parent = parent;
	}

	private boolean sawLoaded = Data.get().loaded();

	/** A screen opened while the data was still loading builds itself again as soon as the data is there. */
	@Override
	public void tick() {
		super.tick();
		if (!sawLoaded && Data.get().loaded()) { sawLoaded = true; rebuild(); }
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		// portraits shown for the first time are measured before anything is drawn (see Models.portrait)
		dev.pox.poxbattle.render.Models.measurePending();
		super.render(g, mx, my, delta);
	}

	protected int top() { return TITLE_H + M; }
	protected int bottom() { return height - STATUS_H - M; }

	protected String status() { return Data.get().status(); }
	protected String statusRight() { return "Esc: back · Shift+Esc: leave"; }

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		int sy = height - STATUS_H;
		Gfx.fill(g, 0, sy, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, sy, width, 1, Theme.PANEL_BORDER);
		String right = statusRight();
		Gfx.text(g, Gfx.trim(status(), width - Gfx.width(right) - 30), M, sy + 4, Theme.TEXT_MUTED);
		Gfx.textRight(g, right, width - M, sy + 4, Theme.TEXT_MUTED);
	}

	public Screen parentScreen() { return parent; }

	@Override
	protected void onEscape() {
		client.setScreen(parent);
	}

	/**
	 * Ctrl+Esc (or Shift+Esc: Windows uses Ctrl+Esc for its Start menu) leaves PoxBattle at once from any window;
	 * the PoxBattle key then comes back to exactly this window (a running battle goes on meanwhile).
	 */
	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (mods & (org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL | org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT)) != 0) {
			dev.pox.poxbattle.PoxBattle.resume = this;
			client.setScreen(null);
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	/** Small helper: a Panel background at the given bounds. */
	protected Panel panel(String title, int x, int y, int w, int h) {
		return root.add(new Panel(title)).bounds(x, y, w, h);
	}

	protected static String trimTo(String s, int w) { return Gfx.trim(s, w); }
}
