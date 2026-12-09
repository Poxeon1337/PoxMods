package dev.pox.poxchat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxchat.ChatPanel;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;

/** Same as ChatGuardMixin for the open chat screen: the input row and the search field stay with the panel. */
@Mixin(value = ChatScreen.class, priority = 4000)
public abstract class ChatScreenGuardMixin {
	@WrapMethod(method = "render")
	private void poxchat$guard(DrawContext ctx, int mouseX, int mouseY, float delta, Operation<Void> original) {
		ChatPanel.guardScreen(ctx, () -> original.call(ctx, mouseX, mouseY, delta));
	}
}
