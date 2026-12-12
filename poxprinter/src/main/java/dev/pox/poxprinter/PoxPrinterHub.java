package dev.pox.poxprinter;

import dev.pox.poxprinter.core.PoxEntrypoint;
import dev.pox.poxprinter.core.PoxEntry;
import dev.pox.poxprinter.core.PoxHub;

/** Hub tile: opens the settings. */
public final class PoxPrinterHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		hub.add(PoxEntry.of("poxprinter", "PoxPrinter")
			.description("Prints PoxShapes plans around you")
			.iconImage(PoxPrinterHub.class, "/assets/poxprinter/textures/gui/hub.png").color(0xF59E0B)
			.opens(SettingsScreen::new)
			.status(() -> Printer.on ? "On" : null));
	}
}
