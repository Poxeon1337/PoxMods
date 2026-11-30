package dev.pox.poxchat.mixin;

import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The chat input field (PoxChat's panel puts it into its bottom row). */
@Mixin(ChatScreen.class)
public interface ChatScreenAccess {
	@Accessor("chatField")
	TextFieldWidget poxchat$field();
}
