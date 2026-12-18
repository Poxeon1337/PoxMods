package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While another mod's moved HUD part draws (Move HUD), the mouse it reads is moved back by the part's move, so its own
 * hover checks and hover tips fit where the part is drawn now (2.13.4). Nothing changes at any other time.
 */
@Mixin(Mouse.class)
public abstract class MouseHudPartMixin {
	@Inject(method = "getX", at = @At("RETURN"), cancellable = true)
	private void poxhotbar$partX(CallbackInfoReturnable<Double> cir) {
		double s = MinecraftClient.getInstance().getWindow().getScaleFactor();
		double v = HudSlots.mouseForPart(cir.getReturnValueD(), 0, s);
		if (v != cir.getReturnValueD()) cir.setReturnValue(v);
	}

	@Inject(method = "getY", at = @At("RETURN"), cancellable = true)
	private void poxhotbar$partY(CallbackInfoReturnable<Double> cir) {
		double s = MinecraftClient.getInstance().getWindow().getScaleFactor();
		double v = HudSlots.mouseForPart(cir.getReturnValueD(), 1, s);
		if (v != cir.getReturnValueD()) cir.setReturnValue(v);
	}
}
