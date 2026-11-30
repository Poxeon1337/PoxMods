package dev.pox.poxhotbar.editor;

import dev.pox.poxhotbar.ui.KScreen;

/** Editor sounds through PoxHud's UI kit (its sound switches apply). */
final class Sounds {
	private Sounds() {}

	private static long lastHover;

	static void key() {
		KScreen.clickSound();
	}

	static void mouse() {
		KScreen.clickSound();
	}

	static void hover(boolean mouseButton) {
		long now = System.currentTimeMillis();
		if (now - lastHover < 35) return; // sweeping across many rows should not machine-gun
		lastHover = now;
		KScreen.hoverSound();
	}
}
