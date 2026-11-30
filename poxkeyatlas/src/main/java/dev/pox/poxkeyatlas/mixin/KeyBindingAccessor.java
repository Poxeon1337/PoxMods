package dev.pox.poxkeyatlas.mixin;

import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyBinding.class)
public interface KeyBindingAccessor {
    @Accessor("timesPressed")
    int poxkeyatlas$getTimesPressed();

    @Accessor("timesPressed")
    void poxkeyatlas$setTimesPressed(int value);
}
