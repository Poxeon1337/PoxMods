package dev.pox.poxmon.screen;

import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Panel;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** Shown instead of everything else when Cobblemon is not installed. */
public final class HintScreen extends Base {
	private static final String TEXT = "PoxMon adds PC info, a breeding planner, daycare checks and battle helpers for Cobblemon. "
		+ "Without Cobblemon there is nothing to show. Install Cobblemon 1.8 or newer for Fabric 1.21.1, then restart.";
	private int px, py, pw, ph;

	public HintScreen(Screen parent) {
		super(parent, Icon.INFO, "Cobblemon not found");
	}

	@Override
	protected void build() {
		titleBar();
		pw = Math.min(300, width - 16);
		List<String> lines = Dialogs.wrap(TEXT, pw - 16);
		ph = 22 + 14 + lines.size() * 10 + 30;
		px = (width - pw) / 2;
		py = Math.max(TITLE_H + 8, (height - ph) / 2);
		root.add(new Panel("PoxMon")).bounds(px, py, pw, ph);
		root.add(new Button("OK", this::close).style(Button.Style.ACCENT)).bounds(px + pw - 8 - 60, py + ph - 24, 60, 18);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		super.renderOverlay(g, mx, my, delta);
		Gfx.text(g, "Cobblemon is not installed.", px + 8, py + 24, Theme.CONFLICT);
		int y = py + 38;
		for (String l : Dialogs.wrap(TEXT, pw - 16)) {
			Gfx.text(g, l, px + 8, y, Theme.TEXT);
			y += 10;
		}
	}

	@Override
	protected String status() {
		return "PoxMon only works together with Cobblemon";
	}
}
