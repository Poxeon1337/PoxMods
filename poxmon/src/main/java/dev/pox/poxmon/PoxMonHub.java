package dev.pox.poxmon;

import dev.pox.poxmon.breed.PlannerScreen;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.screen.HintScreen;
import dev.pox.poxmon.screen.SettingsScreen;
import dev.pox.poxmon.core.PoxEntrypoint;
import dev.pox.poxmon.core.PoxEntry;
import dev.pox.poxmon.core.PoxHub;

/** PoxMon tile in the mod list: opens the breeding planner, the gear the settings. Without Cobblemon: a hint. */
public final class PoxMonHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		PoxEntry e = PoxEntry.of("poxmon", "PoxMon")
			.description(Cobble.LOADED ? "Cobblemon: PC info, breeding planner, daycare, battle help" : "Cobblemon not found")
			.iconImage(PoxMonHub.class, "/assets/poxmon/textures/gui/hub.png").color(0xF59E0B);
		if (Cobble.LOADED) {
			e.opens(PlannerScreen::new).settings(SettingsScreen::new)
				.status(() -> Cobble.boxCount() + " boxes known");
		} else {
			e.opens(HintScreen::new).status(() -> "Cobblemon not installed");
		}
		hub.add(e);
	}
}
