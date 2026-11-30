package dev.pox.poxmap;

import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.screen.MapScreen;
import dev.pox.poxmap.screen.SettingsScreen;
import dev.pox.poxmap.core.PoxEntrypoint;
import dev.pox.poxmap.core.PoxEntry;
import dev.pox.poxmap.core.PoxHub;

import java.util.Locale;

/** PoxMap tile in the mod list: opens the map, the gear opens the settings. */
public final class PoxMapHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		if (Boolean.getBoolean("poxmap.off")) return;
		hub.add(PoxEntry.of("poxmap", "PoxMap")
			.description("3D map of the world you explored, waypoints")
			.iconImage(PoxMapHub.class, "/assets/poxmap/textures/gui/hub.png").color(0x38BDF8)
			.opens(MapScreen::open)
			.settings(SettingsScreen::new)
			.status(PoxMapHub::status));
	}

	/** "1,284 chunks explored" (null = description). */
	private static String status() {
		MapStore s = MapStore.current();
		if (s == null) return null;
		return String.format(Locale.ROOT, "%,d chunks explored", s.chunkTotal());
	}
}
