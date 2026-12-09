package dev.pox.poxchat.mixin;

import dev.pox.poxchat.ChatPanel;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The widgets of the open chat screen (input field, search field): drawn at the guarded place (see ChatScreenGuardMixin). */
@Mixin(Screen.class)
public abstract class ScreenGuardMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void poxchat$guard(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if ((Object) this instanceof ChatScreen) ChatPanel.unshiftScreen(ctx);
	}
}
