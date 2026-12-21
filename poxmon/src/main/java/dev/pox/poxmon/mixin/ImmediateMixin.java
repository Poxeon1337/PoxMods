package dev.pox.poxmon.mixin;

import dev.pox.poxmon.pc.Models;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While PoxMon measures a Pokemon model (once per species and form, see {@link Models}), the model's vertices go to a
 * counter instead of the screen. At every other time this does nothing.
 */
@Mixin(VertexConsumerProvider.Immediate.class)
public class ImmediateMixin {
	@Inject(method = "getBuffer", at = @At("HEAD"), cancellable = true)
	private void poxmon$measure(RenderLayer layer, CallbackInfoReturnable<VertexConsumer> cir) {
		VertexConsumer c = Models.measuring();
		if (c != null) cir.setReturnValue(c);
	}
}
