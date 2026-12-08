package dev.pox.poxhub;

import dev.pox.poxhub.ui.Gfx;
import dev.pox.poxhub.ui.Icon;
import dev.pox.poxhub.ui.KScreen;
import dev.pox.poxhub.ui.Switch;
import dev.pox.poxhub.ui.TitleBar;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/** PoxHub settings: where its button shows, the update check, tooltips and sounds. Saved at once. */
public final class SettingsScreen extends KScreen {
	private static final int TITLE_H = 24, ROW = 18;
	private final Screen parent;
	private int headY1, headY2, colX, colW;

	public SettingsScreen(Screen parent) {
		super("PoxHub - Settings");
		this.parent = parent;
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.GEAR, "PoxHub", "Settings")).bounds(0, 0, width, TITLE_H);
		colW = Math.min(300, width - 16);
		colX = (width - colW) / 2;
		int y = TITLE_H + 10;
		headY1 = y;
		y += 14;
		y = sw(y, "Button in the pause menu", "Left of \"Back to Game\".", () -> Config.pauseButton, v -> Config.pauseButton = v);
		y = sw(y, "Button on the title screen", "Left of \"Singleplayer\".", () -> Config.titleButton, v -> Config.titleButton = v);
		y = sw(y, "Look for updates on start", "Asks GitHub once per game start. Nothing is downloaded without your click.",
			() -> Config.checkOnStart, v -> Config.checkOnStart = v);
		y += 8;
		headY2 = y;
		y += 14;
		y = sw(y, "Tooltips", null, () -> Config.tooltips, v -> Config.tooltips = v);
		y = sw(y, "Click sounds", null, () -> Config.sounds, v -> Config.sounds = v);
		sw(y, "Hover sounds", null, () -> Config.hoverSounds, v -> Config.hoverSounds = v);
	}

	private int sw(int y, String label, String desc, BooleanSupplier get, Consumer<Boolean> set) {
		Switch s = new Switch(label, get, v -> {
			set.accept(v);
			Config.save();
		});
		if (desc != null) s.desc(desc);
		root.add(s).bounds(colX, y, colW, ROW);
		return y + ROW + 2;
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		Gfx.header(g, "PoxHub", colX, headY1, colW);
		Gfx.header(g, "Look and sound", colX, headY2, colW);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}
}
