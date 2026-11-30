package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.skin.ScreenSkins;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Window designs end with the screen's own drawing, so what other mods draw afterwards (afterRender) stays as it is. */
@Mixin(Screen.class)
public abstract class ScreenSkinMixin {
	@Inject(method = "renderWithTooltip(Lnet/minecraft/client/gui/DrawContext;IIF)V", at = @At("TAIL"))
	private void poxhotbar$endSkin(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		ScreenSkins.screenDrawn();
	}
}
