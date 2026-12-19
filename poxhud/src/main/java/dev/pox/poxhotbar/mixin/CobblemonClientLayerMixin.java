package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.party.CobbleLayer;
import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cobblemon's HUD hook (party list, battle overlay, ride controls) is held back when Minecraft calls it as the first
 * HUD layer and drawn after the other HUD parts instead ({@link CobbleLayer}, setting "Cobblemon above other HUD").
 * Only applies when Cobblemon is installed.
 */
@Pseudo
@Mixin(targets = "com.cobblemon.mod.common.client.CobblemonClient", remap = false)
public abstract class CobblemonClientLayerMixin {
	@Inject(method = "beforeChatRender", at = @At("HEAD"), cancellable = true, require = 0)
	private void poxhud$layer(DrawContext ctx, float delta, CallbackInfo ci) {
		if (ctx != null && CobbleLayer.holdBack(delta)) ci.cancel();
	}
}
