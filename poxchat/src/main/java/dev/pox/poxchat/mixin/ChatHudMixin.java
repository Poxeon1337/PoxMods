package dev.pox.poxchat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxchat.ChatLogic;
import dev.pox.poxchat.ChatPanel;
import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;

/**
 * PoxChat on the vanilla chat. Only @WrapMethod / @Inject, so other mods (and other Pox mods) can hook the same
 * methods: lines keep their server format, links and hover texts; a moved or scaled chat keeps working.
 */
@Mixin(ChatHud.class)
public abstract class ChatHudMixin {
	/** Every new line: hide / highlight / merge, history, notifications. */
	@WrapMethod(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V")
	private void poxchat$add(Text text, MessageSignatureData sig, MessageIndicator indicator, Operation<Void> original) {
		ChatLogic.incoming((ChatHud) (Object) this, text, sig, indicator, original);
	}

	/** PoxChat's look: the open chat as a panel with side bar, the closed chat as cards (see ChatPanel). */
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void poxchat$look(DrawContext ctx, int tick, int mouseX, int mouseY, boolean focused, CallbackInfo ci) {
		if (ChatPanel.renderHud((ChatHud) (Object) this, ctx, tick, mouseX, mouseY, focused)) ci.cancel();
	}

	/** The panel's lines start right of its side bar: mouse positions move along (links, hover texts, scrolling). */
	@WrapMethod(method = "toChatLineX")
	private double poxchat$lineX(double x, Operation<Double> original) {
		return original.call(x) - ChatPanel.shift();
	}

	/** The panel moved up (tabs under the lines): mouse rows follow (links, hover texts, scrolling). */
	@WrapMethod(method = "toChatLineY")
	private double poxchat$lineY(double y, Operation<Double> original) {
		return original.call(y) - ChatPanel.liftRows(((ChatHudAccess) this).poxchat$lineHeight());
	}

	/** Only lines of the open tab become visible (the others stay stored for the other tabs). */
	@WrapMethod(method = "addVisibleMessage")
	private void poxchat$visible(ChatHudLine line, Operation<Void> original) {
		ChatLogic.place((ChatHud) (Object) this, line, original);
	}
}
