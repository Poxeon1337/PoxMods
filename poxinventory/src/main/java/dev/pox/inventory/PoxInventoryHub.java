package dev.pox.inventory;

import dev.pox.inventory.core.PoxEntrypoint;
import dev.pox.inventory.core.PoxEntry;
import dev.pox.inventory.core.PoxHub;

/** PoxInventory tile in the mod list (replaces the old pause-menu button). */
public final class PoxInventoryHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		hub.add(PoxEntry.of("poxinventory", "PoxInventory")
			.description("Search stored chests, lock slots, sort")
			.iconImage(PoxInventoryHub.class, "/assets/poxinventory/textures/gui/hub.png").color(0xF59E0B)
			.opens(SearchScreen::new)
			.settings(SettingsScreen::new));
	}
}
