package dev.pox.poxbattle;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.screen.HomeScreen;

/** Mod Menu opens PoxBattle itself (only used when Mod Menu is installed). */
public class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> {
			Data.get().ensureLoaded();
			return new HomeScreen(parent);
		};
	}
}
