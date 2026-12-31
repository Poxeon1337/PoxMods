package dev.pox.poxmon.mixin;

import dev.pox.poxmon.gts.GtsOverlay;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.32.2 (owner 2026-12-31: "when I go into the GTS my FPS drop a lot"): while PoxMon's GTS window lies over the
 * server's GTS screen, that screen no longer draws at all (it drew its whole market, models included, every frame, and
 * PoxMon painted it away again). Fabric's before / after render events sit around this call, so PoxMon's window still
 * draws. For every other screen this does nothing; the setting "Server's GTS screen draws too" brings the old way back.
 */
@Mixin(Screen.class)
public class ScreenRenderMixin {
	@Inject(method = "renderWithTooltip", at = @At("HEAD"), cancellable = true)
	private void poxmon$skipServerGts(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (GtsOverlay.skips((Screen) (Object) this)) ci.cancel();
	}
}
