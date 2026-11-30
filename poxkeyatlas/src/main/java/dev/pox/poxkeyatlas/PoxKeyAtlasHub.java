package dev.pox.poxkeyatlas;

import dev.pox.poxkeyatlas.ui.AtlasScreen;
import dev.pox.poxkeyatlas.core.PoxEntrypoint;
import dev.pox.poxkeyatlas.core.PoxEntry;
import dev.pox.poxkeyatlas.core.PoxHub;

/** PoxKeyAtlas tiles in the mod list (replace the two old pause-menu buttons). */
public final class PoxKeyAtlasHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		hub.add(PoxEntry.of("poxkeyatlas", "PoxKeyAtlas")
			.description("All keybinds on one keyboard, conflicts")
			.iconImage(PoxKeyAtlasHub.class, "/assets/poxkeyatlas/textures/gui/hub.png").color(0xA78BFA)
			.opens(AtlasScreen::new));
	}
}
