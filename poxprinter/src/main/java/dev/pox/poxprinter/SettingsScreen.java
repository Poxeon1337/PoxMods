package dev.pox.poxprinter;

import dev.pox.poxprinter.ui.Icon;
import dev.pox.poxprinter.ui.Opts;
import dev.pox.poxprinter.ui.SettingsView;
import net.minecraft.client.gui.screen.Screen;

/** PoxPrinter settings (PoxUI settings window, Stage or Pause menu look). Every change is saved immediately. */
public class SettingsScreen extends SettingsView {
	public SettingsScreen(Screen parent) {
		super("PoxPrinter", "poxprinter", Icon.CUBE, parent);
	}

	@Override
	protected void save() {
		Config.save();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	protected void define(Opts o) {
		o.cat("Printer", Icon.CUBE, "Puts down the missing blocks of the shown PoxShapes plans around you.");
		o.toggle("Printer on", () -> Printer.on, v -> { if (v != Printer.on) Printer.toggle(client); })
			.tip("While it is on, the missing blocks of the shown PoxShapes plans around you are put down by themselves.")
			.details("Blocks are taken from the hotbar or the inventory; only empty places are filled. Many servers do not allow "
				+ "printers - check their rules.", "Switch it on while you stand at a plan, off when you are done.");
		o.slider("Blocks per second", 1, 20, 1, () -> Config.speed, v -> Config.speed = (int) Math.round(v), 8)
			.tip("How fast blocks are put down.").details("Each block only counts once the server has answered its click, so nothing is built on a block that is not there. "
				+ "If a server turns many blocks down, the printer slows down by itself and speeds up again.", "Some servers do not like fast building: lower it there.");
		o.slider("Reach", 2, 6, 0.5, () -> Config.reach, v -> Config.reach = Math.round(v * 2) / 2.0, 4.5)
			.tip("How far from your eyes blocks are printed (never further than the game allows).")
			.details("Blocks further away wait until you come closer.", "Lower it on strict servers.");
		o.toggle("Turn the view for facing blocks", () -> Config.turn, v -> Config.turn = v, true)
			.tip("Tells the server the right look direction for stairs, furnaces ... while placing them.");
		o.toggle("Sneak while placing", () -> Config.sneak, v -> Config.sneak = v, true)
			.tip("Holds sneak for each block, so a chest, door, lever ... it clicks on is never opened or switched.");
		o.toggle("Place without support", () -> Config.airPlace, v -> Config.airPlace = v, true)
			.tip("Logs, stairs, slabs ... with no block to click on the right way are put down in the air, turned right.")
			.details("Some servers check for this.", "Switch it off on those servers.").adv();
		o.toggle("Panel on the HUD", () -> Config.hud, v -> Config.hud = v, true)
			.tip("While the printer is on: blocks printed and what it waits for.");
		o.toggle("Sound when switched", () -> Config.toggleSound, v -> Config.toggleSound = v, true)
			.tip("A short sound when the printer is switched on or off.");
		o.info("On/off key", () -> (PoxPrinterClient.toggleKey == null ? "-" : PoxPrinterClient.toggleKey.getBoundKeyLocalizedText().getString()) + "  (Controls > PoxPrinter)")
			.tip("The key that switches the printer on and off.");
		o.info("Left out", () -> "vines, lichen").tip("Blocks the printer never puts down.").adv();
		o.interfaceCat(() -> Config.tooltips, v -> Config.tooltips = v, () -> Config.sounds, v -> Config.sounds = v,
			() -> Config.hoverSounds, v -> Config.hoverSounds = v);
	}
}
