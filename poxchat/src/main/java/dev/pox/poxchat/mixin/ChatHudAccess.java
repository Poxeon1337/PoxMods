package dev.pox.poxchat.mixin;

import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Reads the chat's stored and visible lines and its scroll position (PoxChat's tabs rebuild what is visible). */
@Mixin(ChatHud.class)
public interface ChatHudAccess {
	@Accessor("messages")
	List<ChatHudLine> poxchat$messages();

	@Accessor("visibleMessages")
	List<ChatHudLine.Visible> poxchat$visibleMessages();

	@Accessor("scrolledLines")
	int poxchat$scrolledLines();

	@Accessor("scrolledLines")
	void poxchat$setScrolledLines(int lines);

	@Invoker("refresh")
	void poxchat$refresh();

	/** Mouse x -> chat x (other mods that move the chat change this too, so clicks stay right). */
	@Invoker("toChatLineX")
	double poxchat$toChatLineX(double x);

	/** Mouse y -> lines above the bottom of the chat. */
	@Invoker("toChatLineY")
	double poxchat$toChatLineY(double y);

	@Invoker("getMessageLineIndex")
	int poxchat$messageLineIndex(double chatLineX, double chatLineY);

	@Invoker("getLineHeight")
	int poxchat$lineHeight();

	@Invoker("isChatHidden")
	boolean poxchat$chatHidden();
}
