package dev.pox.poxhub;

import dev.pox.poxhub.core.PoxBackdrop;
import dev.pox.poxhub.core.UiPrefs;
import dev.pox.poxhub.ui.Icon;
import dev.pox.poxhub.ui.Opts;
import dev.pox.poxhub.ui.SettingsView;
import net.minecraft.client.gui.screen.Screen;

/**
 * PoxHub settings (PoxUI settings window, Stage or Pause menu look): the look of the settings windows of all public
 * Pox mods (like PoxCore's Design in the private builds), the background, where PoxHub's button shows, the update
 * check, tooltips and sounds. Saved at once.
 */
public final class SettingsScreen extends SettingsView {
	public SettingsScreen(Screen parent) {
		super("PoxHub", "poxhub", Icon.GEAR, parent);
	}

	@Override
	protected void save() {
		Config.save();
	}

	@Override
	protected void define(Opts o) {
		o.cat("Design", Icon.SLIDERS, "How the menus of all Pox mods look: settings windows and the background behind PoxHub.");
		lookOptions(o);
		PoxBackdrop.Mode[] modes = PoxBackdrop.Mode.values();
		o.choice("Background", modes, () -> UiPrefs.backdrop, m -> {
				UiPrefs.backdrop = m;
				Config.background = m.name();
			}, PoxBackdrop.Mode.BLUR_DIM, m -> m == PoxBackdrop.Mode.BLUR_DIM ? "Both" : m.label)
			.tip("What is behind the PoxHub screens: the game clear, dimmed, blurred, both, or a solid colour.")
			.details("Clear: the game stays fully visible around the panels. Dim: the game is darkened. Blur: the game is "
				+ "blurred. Both: blurred and darkened. Solid: a plain dark background.",
				"Clear looks nice but busy worlds can make text harder to read: then try Dim or Both.");

		o.cat("PoxHub", Icon.HOME, "Where PoxHub's button shows and the update check.");
		o.toggle("Button in the pause menu", () -> Config.pauseButton, v -> Config.pauseButton = v, true)
			.tip("A PoxHub button left of \"Back to Game\".")
			.details("Opens PoxHub with all your Pox mods from the pause menu.", "Turn it off if you open PoxHub with its key or from Mod Menu.");
		o.toggle("Button on the title screen", () -> Config.titleButton, v -> Config.titleButton = v, true)
			.tip("A PoxHub button left of \"Singleplayer\".")
			.details("Opens PoxHub before you join a world, e.g. to check for updates.", "Turn it off for a clean main menu.");
		o.toggle("Look for updates on start", () -> Config.checkOnStart, v -> Config.checkOnStart = v, true)
			.tip("Asks GitHub once per game start. Nothing is downloaded without your click.")
			.details("PoxHub only looks at the newest public release and shows what is new; it asks before downloading and "
				+ "never restarts the game.", "Turn it off if you check for updates by hand.");

		o.interfaceCat(() -> Config.tooltips, v -> Config.tooltips = v, () -> Config.sounds, v -> Config.sounds = v,
			() -> Config.hoverSounds, v -> Config.hoverSounds = v);
	}
}
