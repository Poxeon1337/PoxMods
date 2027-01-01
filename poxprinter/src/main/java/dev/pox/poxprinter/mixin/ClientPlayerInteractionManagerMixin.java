package dev.pox.poxprinter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxprinter.Hotbar;
import dev.pox.poxprinter.Printer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

/** A click by the player's own hand: the server gets the player's real look first (see Printer.beforeHandClick). */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
	@WrapMethod(method = "interactBlock")
	private ActionResult poxprinter$handBlock(ClientPlayerEntity player, Hand hand, BlockHitResult hit, Operation<ActionResult> original) {
		if (!Printer.ownClick) Printer.beforeHandClick(player, MinecraftClient.getInstance().getNetworkHandler());
		return original.call(player, hand, hit);
	}

	@WrapMethod(method = "interactItem")
	private ActionResult poxprinter$handItem(PlayerEntity player, Hand hand, Operation<ActionResult> original) {
		if (!Printer.ownClick && player instanceof ClientPlayerEntity p) Printer.beforeHandClick(p, MinecraftClient.getInstance().getNetworkHandler());
		return original.call(player, hand);
	}

	/** Another block put into a hotbar slot in creative mode, by whoever: see Hotbar.creativeView. */
	@WrapMethod(method = "clickCreativeStack")
	private void poxprinter$creative(ItemStack stack, int slot, Operation<Void> original) {
		original.call(stack, slot);
		Hotbar.creativeSet(slot - 36, stack);
	}
}
