package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.party.BattleHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Battle screen in the hotbar style: Cobblemon's battle overlay keeps running (animations, timing), only its Pokemon
 * tiles are left out and PoxHud's cards, party and log are drawn after it. Only with Cobblemon; names: intermediary
 * (game) and named (bench).
 */
@Pseudo
@Mixin(targets = "com.cobblemon.mod.common.client.gui.battle.BattleOverlay", remap = false)
public abstract class CobblemonBattleOverlayMixin {
	@Inject(method = "drawTile", at = @At("HEAD"), cancellable = true, require = 0)
	private void poxhud$tile(CallbackInfo ci) {
		if (BattleHud.on()) ci.cancel();
	}

	@Inject(method = {"method_1753", "render"}, at = @At("RETURN"), require = 0)
	private void poxhud$after(DrawContext g, RenderTickCounter tick, CallbackInfo ci) {
		BattleHud.render(g, tick.getTickDelta(true));
	}
}
