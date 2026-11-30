package dev.pox.poxhotbar.editormixin;

import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Other mods' HUDs that reset the matrix (Xaero's Minimap) still follow their moved place. */
@Mixin(MatrixStack.class)
public abstract class MatrixStackMixin {
    @Inject(method = "loadIdentity", at = @At("TAIL"), require = 0)
    private void poxhud$loadIdentity(CallbackInfo ci) {
        HudSlots.afterLoadIdentity((MatrixStack) (Object) this);
    }
}
