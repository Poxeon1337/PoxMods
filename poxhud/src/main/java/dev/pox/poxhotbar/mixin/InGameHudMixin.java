package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.PoxHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.JumpingMount;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the vanilla hotbar elements with PoxHotbar while it is enabled. */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
	@Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$hotbar(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		if (PoxHud.active()) {
			PoxHud.render(context);
			ci.cancel();
		}
	}

	@Inject(method = "renderStatusBars", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$statusBars(DrawContext context, CallbackInfo ci) {
		if (PoxHud.active()) ci.cancel();
	}

	@Inject(method = "renderMountHealth", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$mountHealth(DrawContext context, CallbackInfo ci) {
		if (PoxHud.active()) ci.cancel();
	}

	@Inject(method = "renderExperienceBar", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$xpBar(DrawContext context, int x, CallbackInfo ci) {
		if (PoxHud.active()) ci.cancel();
	}

	@Inject(method = "renderMountJumpBar", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$jumpBar(JumpingMount mount, DrawContext context, int x, CallbackInfo ci) {
		if (PoxHud.active()) ci.cancel();
	}

	@Inject(method = "renderExperienceLevel", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$xpLevel(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		if (PoxHud.active()) ci.cancel();
	}

	@Inject(method = "renderStatusEffectOverlay", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$effects(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		if (dev.pox.poxhotbar.Effects.hidesVanilla()) ci.cancel();
	}

	@Inject(method = "renderHeldItemTooltip", at = @At("HEAD"), cancellable = true)
	private void poxhotbar$heldItem(DrawContext context, CallbackInfo ci) {
		if (PoxHud.active()) ci.cancel();
	}
}
