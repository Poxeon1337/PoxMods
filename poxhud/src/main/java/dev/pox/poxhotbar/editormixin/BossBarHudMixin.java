package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.BossBarHud;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BossBarHud.class)
public abstract class BossBarHudMixin {
    @WrapMethod(method = "render")
    private void poxhud$bossBars(DrawContext ctx, Operation<Void> original) {
        HudSlots.wrap(ctx, "bossbar", () -> original.call(ctx));
    }
}
