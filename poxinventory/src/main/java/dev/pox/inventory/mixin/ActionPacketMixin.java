package dev.pox.inventory.mixin;

import dev.pox.inventory.LockGuard;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Last guard: drop / hand-swap requests for a locked slot never leave the game (also when other mods send them). */
@Mixin(ClientCommonNetworkHandler.class)
public class ActionPacketMixin {
	@Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
	private void poxinventory$lockedAction(Packet<?> packet, CallbackInfo ci) {
		if (LockGuard.blocksPacket(packet)) ci.cancel();
	}
}
