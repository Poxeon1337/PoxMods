package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.party.PartyHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While PoxHotbar's party HUD is on, Cobblemon's own party list is held back for the HUD frame (nothing cancelled). */
@Mixin(InGameHud.class)
public abstract class InGameHudPartyMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void poxhotbar$partyStart(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		PartyHud.frameStart();
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void poxhotbar$partyEnd(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		PartyHud.frameEnd();
	}
}
