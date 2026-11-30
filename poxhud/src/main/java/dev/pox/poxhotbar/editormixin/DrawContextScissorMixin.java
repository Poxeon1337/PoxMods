package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.Mixin;

/** Clipping areas of moved HUD elements move with them (Cobblemon's party portraits). */
@Mixin(DrawContext.class)
public abstract class DrawContextScissorMixin {
    @WrapMethod(method = "enableScissor(IIII)V")
    private void poxhud$scissor(int x1, int y1, int x2, int y2, Operation<Void> original) {
        int[] r = HudSlots.recording() ? HudSlots.scissor(x1, y1, x2, y2) : null;
        if (r == null) {
            original.call(x1, y1, x2, y2);
        } else {
            original.call(r[0], r[1], r[2], r[3]);
        }
    }
}
