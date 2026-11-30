package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.BossBars;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.BossBarHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Boss bars in the hotbar style while PoxHud's boss bars are on (the vanilla drawing is skipped then). */
@Mixin(BossBarHud.class)
public abstract class BossBarHudStyleMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void poxhud$styled(DrawContext context, CallbackInfo ci) {
		if (BossBars.on() && BossBars.render(context, ((BossBarHudAccessor) this).poxhud$bars().values())) ci.cancel();
	}
}
