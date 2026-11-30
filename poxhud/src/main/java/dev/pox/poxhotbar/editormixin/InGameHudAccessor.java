package dev.pox.poxhotbar.editormixin;

import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read access for the HUD editor's previews (title / action bar shown while selected, if none is active). */
@Mixin(InGameHud.class)
public interface InGameHudAccessor {
    @Accessor("title")
    Text poxhud$getTitle();

    @Accessor("overlayMessage")
    Text poxhud$getOverlayMessage();

    @Accessor("overlayRemaining")
    int poxhud$getOverlayRemaining();
}
