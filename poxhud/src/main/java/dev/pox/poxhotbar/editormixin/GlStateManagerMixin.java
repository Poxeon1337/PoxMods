package dev.pox.poxhotbar.editormixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.pox.poxhotbar.editor.HudSlots;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Knows when a HUD mod draws into its own framebuffer (Xaero's map picture) instead of onto the screen. */
@Mixin(value = GlStateManager.class, remap = false)
public abstract class GlStateManagerMixin {
    @Inject(method = "_glBindFramebuffer", at = @At("HEAD"), require = 0)
    private static void poxhud$bind(int target, int framebuffer, CallbackInfo ci) {
        if (target == 36160 || target == 36009) HudSlots.framebufferBound(framebuffer); // GL_FRAMEBUFFER, GL_DRAW_FRAMEBUFFER
    }
}
