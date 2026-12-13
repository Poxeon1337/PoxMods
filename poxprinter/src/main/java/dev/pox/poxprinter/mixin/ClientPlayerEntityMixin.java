package dev.pox.poxprinter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxprinter.Printer;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * While the printer places blocks that face a direction, the game's own movement packet carries the look they need
 * (the camera stays where it is): servers that judge a placement by the look of the movement packets see the right one.
 */
@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {
	@WrapMethod(method = "sendMovementPackets")
	private void poxprinter$look(Operation<Void> original) {
		if (Printer.lookDir < 0) {
			original.call();
			Printer.serverFake = false;
			return;
		}
		ClientPlayerEntity p = (ClientPlayerEntity) (Object) this;
		float yaw = p.getYaw(), pitch = p.getPitch();
		p.setYaw(Printer.lookYaw);
		p.setPitch(Printer.lookPitch);
		try {
			original.call();
			Printer.lookSent++;
			Printer.serverFake = true;
			Printer.sentYaw = Printer.lookYaw;
			Printer.sentPitch = Printer.lookPitch;
		} finally {
			p.setYaw(yaw);
			p.setPitch(pitch);
		}
	}
}
