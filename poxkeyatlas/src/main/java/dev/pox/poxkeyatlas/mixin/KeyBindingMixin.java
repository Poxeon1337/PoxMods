package dev.pox.poxkeyatlas.mixin;

import dev.pox.poxkeyatlas.binding.KeyDispatch;
import dev.pox.poxkeyatlas.binding.ModAttribution;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyBinding.class)
public abstract class KeyBindingMixin {
    /** Remembers which class created each key binding, so the atlas can group bindings by mod. */
    @Inject(method = "<init>(Ljava/lang/String;Lnet/minecraft/client/util/InputUtil$Type;ILjava/lang/String;)V",
            at = @At("RETURN"))
    private void poxkeyatlas$recordCreator(String translationKey, InputUtil.Type type, int code, String category,
                                        CallbackInfo ci) {
        ModAttribution.recordCreation((KeyBinding) (Object) this);
    }

    /** Key combinations: decide which binding gets the press. */
    @Inject(method = "onKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void poxkeyatlas$onKeyPressed(InputUtil.Key key, CallbackInfo ci) {
        if (KeyDispatch.press(key, true)) {
            ci.cancel();
        }
    }

    @Inject(method = "setKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void poxkeyatlas$setKeyPressed(InputUtil.Key key, boolean pressed, CallbackInfo ci) {
        if (pressed ? KeyDispatch.press(key, false) : KeyDispatch.release(key)) {
            ci.cancel();
        }
    }

    @Inject(method = "updatePressedStates", at = @At("TAIL"))
    private static void poxkeyatlas$updatePressedStates(CallbackInfo ci) {
        KeyDispatch.afterPressedStatesUpdated();
    }
}
