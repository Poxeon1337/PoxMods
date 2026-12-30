package dev.pox.poxhotbar.editormixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Cobblemon draws all its HUDs in one hook. The ride controls is its own movable element ("cobblemon:ride"); the
 * battle HUD is not wrapped, so it (and its mouse-over areas) stays where Cobblemon puts it.
 * Only applies when Cobblemon is installed. Names: intermediary (game) and named (dev bench).
 */
@Pseudo
@Mixin(targets = "com.cobblemon.mod.common.client.gui.RideControlsOverlay", remap = false)
public abstract class CobblemonRideControlsOverlayMixin {
    @WrapMethod(method = {"method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V",
            "render(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/client/render/RenderTickCounter;)V"}, require = 0)
    private void poxhud$render(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        if (ctx == null || HudSlots.recording()) {
            original.call(ctx, tick);
            return;
        }
        String part = HudSlots.cobblemonPart("ride");
        HudSlots.wrap(ctx, part, () -> dev.pox.poxhotbar.core.PoxViewers.part(ctx, part, "Cobblemon ride controls", () -> original.call(ctx, tick)));
    }
}
