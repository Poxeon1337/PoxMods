package dev.pox.poxmon.screen;

import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.KScreen;
import dev.pox.poxmon.ui.Theme;
import dev.pox.poxmon.ui.TitleBar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/** Base of the PoxMon screens: title bar, status bar, Esc goes back to the screen that opened it. */
public abstract class Base extends KScreen {
	public static final int TITLE_H = 24, STATUS_H = 16;
	protected final Screen parent;
	private final Icon icon;
	private final String sub;

	protected Base(Screen parent, Icon icon, String sub) {
		super("PoxMon");
		this.parent = parent;
		this.icon = icon;
		this.sub = sub;
	}

	protected void titleBar() {
		root.add(new TitleBar(icon, "PoxMon", sub)).bounds(0, 0, width, TITLE_H);
	}

	protected String status() {
		return "";
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		int sy = height - STATUS_H;
		Gfx.fill(g, 0, sy, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, sy, width, 1, Theme.PANEL_BORDER);
		Gfx.text(g, Gfx.trim(status(), width - 90), 8, sy + 4, Theme.TEXT_MUTED);
		Gfx.textRight(g, "Esc: back", width - 8, sy + 4, Theme.TEXT_MUTED);
	}

	@Override
	public void close() {
		MinecraftClient.getInstance().setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
