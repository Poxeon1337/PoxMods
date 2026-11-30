package dev.pox.poxjournal.mixin;

import dev.pox.poxjournal.Recorder;
import net.minecraft.client.network.ClientAdvancementManager;
import net.minecraft.network.packet.s2c.play.AdvancementUpdateS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Advancements: after the game took in an update (same rule as its toasts). */
@Mixin(ClientAdvancementManager.class)
public abstract class AdvancementMixin {
	@Inject(method = "onAdvancements", at = @At("TAIL"))
	private void poxjournal$advancements(AdvancementUpdateS2CPacket packet, CallbackInfo ci) {
		try {
			Recorder.advancements(packet);
		} catch (Throwable ignored) {
			// never break advancements
		}
	}
}
