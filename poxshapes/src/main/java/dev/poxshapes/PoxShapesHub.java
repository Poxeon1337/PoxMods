package dev.poxshapes;

import dev.poxshapes.ui.PoxScreen;
import dev.poxshapes.core.PoxEntrypoint;
import dev.poxshapes.core.PoxEntry;
import dev.poxshapes.core.PoxHub;

/** PoxShapes tile in the mod list (replaces the old pause-menu button). */
public final class PoxShapesHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		hub.add(PoxEntry.of("poxshapes", "PoxShapes")
			.description("Shape and blueprint guides for building")
			.iconImage(PoxShapesHub.class, "/assets/poxshapes/textures/gui/hub.png").color(0x2DD4BF)
			.opens(PoxScreen::new));
	}
}
