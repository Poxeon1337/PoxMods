package dev.poxshapes.mixin;

import dev.poxshapes.Adjust;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the "adjust" key is held in the game (no menu), the mouse wheel changes the selected shape, not the hotbar slot. */
@Mixin(Mouse.class)
public class MouseScrollMixin {
    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void poxshapes$adjust(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (Adjust.scroll(vertical)) ci.cancel();
    }
}
