package dev.pox.poxhotbar;

import dev.pox.poxhotbar.editor.EditorGuard;
import dev.pox.poxhotbar.editor.HudEditorScreen;
import dev.pox.poxhotbar.core.PoxEntrypoint;
import dev.pox.poxhotbar.core.PoxEntry;
import dev.pox.poxhotbar.core.PoxHub;

/** PoxHud tiles in the mod list: settings and the "Move HUD" editor (taken over from PoxKeyAtlas). */
public final class PoxHotbarHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		if (!EditorGuard.HUD) return; // the old PoxHotbar is still installed: it keeps its tile until it is gone
		hub.add(PoxEntry.of("poxhud", "PoxHud")
			.description("Hotbar styles, windows, party, to-do list  [H]")
			.iconImage(PoxHotbarHub.class, "/assets/poxhotbar/textures/gui/hub.png").color(0xF472B6)
			.opens(SettingsScreen::new));
		if (EditorGuard.ON) {
			hub.add(PoxEntry.of("poxhud_editor", "Move HUD")
				.description("Move and scale every HUD element")
				.iconImage(PoxHotbarHub.class, "/assets/poxhotbar/textures/gui/hub_hud.png").color(0xC084FC)
				.opens(HudEditorScreen::new));
		}
	}
}
