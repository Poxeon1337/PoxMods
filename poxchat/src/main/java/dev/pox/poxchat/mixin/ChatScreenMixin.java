package dev.pox.poxchat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxchat.ChatLogic;
import dev.pox.poxchat.ChatPanel;
import dev.pox.poxchat.CopyMenu;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pox.poxchat.TabBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tab bar clicks; what you type in a tab with a prefix ("/p") is sent as "/p text"; empty text and commands stay as they are. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
	@Shadow
	protected TextFieldWidget chatField;

	/**
	 * Clicks on PoxChat's tab bar. Inside mouseClicked, so other mods' Fabric mouse events (PoxMusic's chat buttons)
	 * come first, and only clicks on the bar itself are used.
	 */
	@WrapMethod(method = "mouseClicked")
	private boolean poxchat$click(double mx, double my, int button, Operation<Boolean> original) {
		if (CopyMenu.click(mx, my, button)) return true;
		if (ChatPanel.openActive() ? ChatPanel.click(mx, my, button) : TabBar.click(mx, my, button)) return true;
		// right click on a chat line: the copy menu
		if (button == 1 && CopyMenu.rightClick(mx, my)) return true;
		return original.call(mx, my, button);
	}

	/** Enter / Esc / arrows while the search field has the focus: back to the input field, nothing is sent. */
	@WrapMethod(method = "keyPressed")
	private boolean poxchat$keys(int key, int scancode, int mods, Operation<Boolean> original) {
		if (CopyMenu.key(key)) return true;
		if (!ChatPanel.allowKey((ChatScreen) (Object) this, key, scancode)) return true;
		return original.call(key, scancode, mods);
	}

	/** The tab bar, drawn after the chat (see TabBar). */
	@Inject(method = "render", at = @At("TAIL"))
	private void poxchat$tabs(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		ChatPanel.hideIfInactive();
		if (!ChatPanel.openActive()) TabBar.render(ctx, mouseX, mouseY, chatField == null ? ctx.getScaledWindowHeight() - 12 : chatField.getY());
		CopyMenu.render(ctx, mouseX, mouseY);
	}

	/** The vanilla input background: PoxChat's panel draws its own input row. */
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;fill(IIIII)V"))
	private void poxchat$fieldBg(DrawContext ctx, int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
		if (!ChatPanel.openActive()) original.call(ctx, x1, y1, x2, y2, color);
	}

	@WrapMethod(method = "sendMessage")
	private void poxchat$send(String chatText, boolean addToHistory, Operation<Void> original) {
		String out = ChatLogic.outgoing(chatText);
		if (out != null) original.call(out, addToHistory);
	}
}
