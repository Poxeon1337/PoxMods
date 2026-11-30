package dev.pox.poxhotbar.editormixin;

import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Measures HUDs that other mods draw with their own buffers (minimaps ...): only while such a mod element is being
 * drawn and outside DrawContext's own methods - otherwise a single boolean check.
 */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderMixin {
    @Inject(method = "vertex(FFF)Lnet/minecraft/client/render/VertexConsumer;", at = @At("HEAD"), require = 0)
    private void poxhud$vertex(float x, float y, float z, CallbackInfoReturnable<VertexConsumer> cir) {
        if (HudSlots.vertexRecording()) HudSlots.recordVertex(this, x, y);
    }

    @Inject(method = "endNullable", at = @At("HEAD"), require = 0)
    private void poxhud$end(CallbackInfoReturnable<?> cir) {
        HudSlots.bufferEnded(this);
    }
}
