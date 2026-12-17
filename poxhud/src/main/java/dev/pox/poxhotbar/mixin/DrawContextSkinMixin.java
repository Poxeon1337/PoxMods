package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.skin.ScreenSkins;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.Sprite;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Window designs: swaps container pictures for their repainted copies while a vanilla container screen is drawn
 * (ScreenSkins decides; outside such screens every hook returns the value unchanged). Only arguments are changed,
 * nothing is cancelled, so other mods hooking DrawContext keep working.
 */
@Mixin(DrawContext.class)
public abstract class DrawContextSkinMixin {
	@ModifyVariable(method = {"drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFF)V",
		"drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFFFFFF)V"}, at = @At("HEAD"), argsOnly = true)
	private Identifier poxhotbar$skinTexture(Identifier id) {
		return ScreenSkins.swapTexture(id);
	}

	@Inject(method = "drawTexturedQuad(Lnet/minecraft/util/Identifier;IIIIIFFFF)V", at = @At("HEAD"))
	private void poxhotbar$notePanel(Identifier id, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2, CallbackInfo ci) {
		ScreenSkins.notePanel((DrawContext) (Object) this, id, x1, x2, y1, y2);
	}

	@ModifyVariable(method = {"drawSprite(Lnet/minecraft/client/texture/Sprite;IIIII)V",
		"drawSprite(Lnet/minecraft/client/texture/Sprite;IIIIIIIII)V",
		"drawSpriteTiled(Lnet/minecraft/client/texture/Sprite;IIIIIIIIIII)V",
		"drawSprite(Lnet/minecraft/client/texture/Sprite;Lnet/minecraft/client/texture/Scaling$NineSlice;IIIII)V"},
		at = @At("HEAD"), argsOnly = true)
	private Sprite poxhotbar$skinSprite(Sprite sprite) {
		return ScreenSkins.swapSprite(sprite);
	}

	@ModifyVariable(method = {"drawText(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;IIIZ)I",
		"drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;IIIZ)I"},
		at = @At("HEAD"), argsOnly = true, ordinal = 2)
	private int poxhotbar$skinLabel(int color) {
		return ScreenSkins.textColor(color);
	}
}
