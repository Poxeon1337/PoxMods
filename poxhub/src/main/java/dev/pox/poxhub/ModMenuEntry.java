package dev.pox.poxhub;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** PoxHub in Mod Menu (only used when Mod Menu is installed): the button opens the hub. */
public final class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return HubScreen::new;
	}
}
