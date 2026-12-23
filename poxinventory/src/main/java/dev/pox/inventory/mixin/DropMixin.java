package dev.pox.inventory.mixin;

import dev.pox.inventory.LockGuard;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Locked hotbar slot: no drop with Q, whatever the timing (a slot change and Q in the same tick ...). */
@Mixin(ClientPlayerEntity.class)
public class DropMixin {
	@Inject(method = "dropSelectedItem", at = @At("HEAD"), cancellable = true)
	private void poxinventory$lockedDrop(boolean entireStack, CallbackInfoReturnable<Boolean> cir) {
		if (LockGuard.blocksSelectedDrop()) cir.setReturnValue(false);
	}
}
