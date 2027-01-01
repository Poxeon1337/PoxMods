package dev.pox.poxprinter.mixin;

import net.minecraft.client.network.ClientPlayerInteractionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Tells the server the chosen hotbar slot now (the game does it before its next click). */
@Mixin(ClientPlayerInteractionManager.class)
public interface InteractionSlotInvoker {
	@Invoker("syncSelectedSlot")
	void poxprinter$syncSlot();
}
