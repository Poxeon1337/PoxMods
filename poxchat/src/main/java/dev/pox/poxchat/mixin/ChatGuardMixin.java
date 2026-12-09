package dev.pox.poxchat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxchat.ChatPanel;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;

/**
 * PoxChat draws the whole chat itself, so other chat mods must not move it (owner 2026-12-09: a chat animation mod
 * slid the open panel down and back on every new message). This wrap sits outside other mods' wraps (high priority)
 * but inside PoxHud's "Move HUD" wrap (higher still): the place it sees is the chat's real place, and PoxChat draws
 * there, whatever other mods shifted inside.
 */
@Mixin(value = ChatHud.class, priority = 4000)
public abstract class ChatGuardMixin {
	@WrapMethod(method = "render")
	private void poxchat$guard(DrawContext ctx, int tick, int mouseX, int mouseY, boolean focused, Operation<Void> original) {
		ChatPanel.guard(ctx, () -> original.call(ctx, tick, mouseX, mouseY, focused));
	}
}
