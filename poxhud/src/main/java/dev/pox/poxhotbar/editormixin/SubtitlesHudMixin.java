package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.SubtitlesHud;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(SubtitlesHud.class)
public abstract class SubtitlesHudMixin {
    @WrapMethod(method = "render")
    private void poxhud$subtitles(DrawContext ctx, Operation<Void> original) {
        HudSlots.wrap(ctx, "subtitles", () -> original.call(ctx));
    }
}
