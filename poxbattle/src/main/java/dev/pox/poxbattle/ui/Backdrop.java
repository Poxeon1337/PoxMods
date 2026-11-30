package dev.pox.poxbattle.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/**
 * PoxBattle runs without the shared code, so it cannot use the shared shared background setting. Same look as the shared code's
 * "Dim" mode: the game stays visible, darkened; without a world (title screen) the background is opaque.
 */
public final class Backdrop {
	private Backdrop() {}

	public static void draw(DrawContext g, int w, int h, float delta) {
		boolean world = MinecraftClient.getInstance().world != null;
		// dark: the game shows through, darkened. Light: nearly opaque, or dark text would stand on the dark world
		g.fill(0, 0, w, h, !world ? Theme.BG : Theme.light() ? Col.withAlpha(Theme.BG, 0xF2) : 0xC00E0F12);
	}

	public static int popupScrim() {
		return Theme.light() ? 0x66303640 : 0x880E0F12;
	}
}
