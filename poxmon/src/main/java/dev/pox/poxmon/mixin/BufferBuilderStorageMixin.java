package dev.pox.poxmon.mixin;

import dev.pox.poxmon.pc.Models;
import net.minecraft.client.render.BufferBuilderStorage;
import net.minecraft.client.render.VertexConsumerProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While PoxMon measures a Pokemon model (once per species and form, see {@link Models}), Cobblemon's drawing call gets
 * a buffer source of PoxMon's own that only counts the model's corners and draws nothing. At every other time this
 * does nothing.
 * <p>
 * 1.25.1: the whole buffer source, not its getBuffer: mods like ImmediatelyFast put their own buffer source there whose
 * getBuffer never reaches Minecraft's, so the 1.25.0 hook never saw a vertex there and every model kept Cobblemon's
 * own placement (owner's screenshot: skinned Pokemon far too big).
 */
@Mixin(BufferBuilderStorage.class)
public class BufferBuilderStorageMixin {
	@Inject(method = "getEntityVertexConsumers", at = @At("HEAD"), cancellable = true)
	private void poxmon$measure(CallbackInfoReturnable<VertexConsumerProvider.Immediate> cir) {
		VertexConsumerProvider.Immediate probe = Models.measuring();
		if (probe != null) cir.setReturnValue(probe);
	}
}
