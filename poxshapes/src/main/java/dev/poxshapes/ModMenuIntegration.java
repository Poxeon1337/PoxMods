package dev.poxshapes;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.poxshapes.ui.PoxScreen;

/** Opens the PoxShapes menu from Mod Menu's config button (only loaded when Mod Menu is installed). */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return PoxScreen::new;
    }
}
