package dev.pox.inventory.mixin;

import dev.pox.inventory.LockGuard;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last guard for locked slots: shift-moves and drops that other mods (shift + drag ...) send straight away. */
@Mixin(ClientPlayerInteractionManager.class)
public class ClickSlotMixin {
	@Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true)
	private void poxinventory$lockedSlots(int syncId, int slotId, int button, SlotActionType action, PlayerEntity player, CallbackInfo ci) {
		if (LockGuard.blocks(syncId, slotId, button, action, player)) ci.cancel();
	}
}
