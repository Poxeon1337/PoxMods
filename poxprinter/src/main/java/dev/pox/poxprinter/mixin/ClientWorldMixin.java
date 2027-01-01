package dev.pox.poxprinter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxprinter.Clicks;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;

/** The server's answer to the clicks up to a number: what the game shows is the server's world again (see Clicks). */
@Mixin(ClientWorld.class)
public abstract class ClientWorldMixin {
	@WrapMethod(method = "handlePlayerActionResponse")
	private void poxprinter$answered(int sequence, Operation<Void> original) {
		original.call(sequence);
		Clicks.answered((ClientWorld) (Object) this, sequence);
	}
}
