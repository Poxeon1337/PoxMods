package dev.pox.poxhotbar.editormixin;

import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Measures what a HUD element paints (only while one is being drawn; otherwise a single boolean check). */
@Mixin(DrawContext.class)
public abstract class DrawContextMixin {
    @Inject(method = "fill(Lnet/minecraft/client/render/RenderLayer;IIIIII)V", at = @At("HEAD"))
    private void poxhud$fill(RenderLayer layer, int x1, int y1, int x2, int y2, int z, int color, CallbackInfo ci) {
        if (HudSlots.recording() && HudSlots.guiLayer(layer)) HudSlots.recordFill((DrawContext) (Object) this, x1, y1, x2, y2, color);
    }

    @Inject(method = "fillGradient(Lnet/minecraft/client/render/RenderLayer;IIIIIII)V", at = @At("HEAD"))
    private void poxhud$gradient(RenderLayer layer, int x1, int y1, int x2, int y2, int c1, int c2, int z, CallbackInfo ci) {
        if (HudSlots.recording() && HudSlots.guiLayer(layer) && ((c1 >>> 24) != 0 || (c2 >>> 24) != 0)) HudSlots.record((DrawContext) (Object) this, x1, y1, x2, y2);
    }

    @Inject(method = "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFF)V", at = @At("HEAD"))
    private void poxhud$quad(Identifier tex, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2, CallbackInfo ci) {
        if (HudSlots.recording()) HudSlots.record((DrawContext) (Object) this, x1, y1, x2, y2);
    }

    @Inject(method = "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFFFFFF)V", at = @At("HEAD"))
    private void poxhud$quadColor(Identifier tex, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2,
                                       float r, float g, float b, float a, CallbackInfo ci) {
        if (HudSlots.recording()) HudSlots.record((DrawContext) (Object) this, x1, y1, x2, y2);
    }

    @Inject(method = "drawText(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;IIIZ)I", at = @At("HEAD"))
    private void poxhud$text(TextRenderer tr, String text, int x, int y, int color, boolean shadow, CallbackInfoReturnable<Integer> cir) {
        if (HudSlots.recording() && text != null) HudSlots.record((DrawContext) (Object) this, x, y, x + tr.getWidth(text), y + 9);
    }

    @Inject(method = "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;IIIZ)I", at = @At("HEAD"))
    private void poxhud$orderedText(TextRenderer tr, OrderedText text, int x, int y, int color, boolean shadow, CallbackInfoReturnable<Integer> cir) {
        if (HudSlots.recording() && text != null) HudSlots.record((DrawContext) (Object) this, x, y, x + tr.getWidth(text), y + 9);
    }

    @Inject(method = "drawItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;IIII)V", at = @At("HEAD"))
    private void poxhud$item(LivingEntity entity, World world, ItemStack stack, int x, int y, int seed, int z, CallbackInfo ci) {
        if (HudSlots.recording()) HudSlots.record((DrawContext) (Object) this, x, y, x + 16, y + 16);
    }

    // while one of the methods above runs, its own vertices are not measured again (they are measured above)
    @Inject(method = {
            "fill(Lnet/minecraft/client/render/RenderLayer;IIIIII)V",
            "fillGradient(Lnet/minecraft/client/render/RenderLayer;IIIIIII)V",
            "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFF)V",
            "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFFFFFF)V",
            "drawItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;IIII)V"},
            at = @At("HEAD"))
    private void poxhud$enterPrimitive(CallbackInfo ci) {
        HudSlots.primitiveDepth++;
    }

    @Inject(method = {
            "fill(Lnet/minecraft/client/render/RenderLayer;IIIIII)V",
            "fillGradient(Lnet/minecraft/client/render/RenderLayer;IIIIIII)V",
            "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFF)V",
            "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFFFFFF)V",
            "drawItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;IIII)V"},
            at = @At("RETURN"))
    private void poxhud$leavePrimitive(CallbackInfo ci) {
        if (HudSlots.primitiveDepth > 0) HudSlots.primitiveDepth--;
    }

    @Inject(method = {
            "drawText(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;IIIZ)I",
            "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;IIIZ)I"},
            at = @At("HEAD"))
    private void poxhud$enterText(CallbackInfoReturnable<Integer> cir) {
        HudSlots.primitiveDepth++;
    }

    @Inject(method = {
            "drawText(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;IIIZ)I",
            "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;IIIZ)I"},
            at = @At("RETURN"))
    private void poxhud$leaveText(CallbackInfoReturnable<Integer> cir) {
        if (HudSlots.primitiveDepth > 0) HudSlots.primitiveDepth--;
    }
}
