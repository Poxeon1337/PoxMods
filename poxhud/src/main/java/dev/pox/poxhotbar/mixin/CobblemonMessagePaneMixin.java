package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.party.BattleHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cobblemon's battle log is left out (and takes no clicks) while PoxHud draws its own. */
@Pseudo
@Mixin(targets = "com.cobblemon.mod.common.client.gui.battle.widgets.BattleMessagePane", remap = false)
public abstract class CobblemonMessagePaneMixin {
	@Inject(method = {"method_48579", "renderWidget"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void poxhud$render(CallbackInfo ci) {
		if (BattleHud.on()) ci.cancel();
	}

	@Inject(method = {"method_25402", "mouseClicked"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void poxhud$click(CallbackInfoReturnable<Boolean> cir) {
		if (BattleHud.on()) cir.setReturnValue(false);
	}

	@Inject(method = {"method_25403", "mouseDragged"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void poxhud$drag(CallbackInfoReturnable<Boolean> cir) {
		if (BattleHud.on()) cir.setReturnValue(false);
	}
}
