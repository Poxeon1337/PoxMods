package dev.pox.poxhotbar;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.joml.Matrix4f;

/**
 * Draws a texture region tinted through the vertex colour instead of the shader colour. Some setups ignore the
 * shader colour in the HUD (HUD batching / shader mods, some laptop drivers): the white masks then stayed white
 * (owner: white heart on the laptop). The vertex colour always reaches the picture.
 */
public final class Tint {
	private Tint() {}

	/** Adds light instead of covering (saturation shine on the food bar). */
	public static boolean additive;

	public static void draw(DrawContext g, DynTex tex, int argb, float x, float y, float dw, float dh, int u, int v, int rw, int rh) {
		if (tex == null || !tex.ready() || rw <= 0 || rh <= 0 || dw <= 0 || dh <= 0) return;
		int tw = tex.width(), th = tex.height();
		// "Move HUD" measures elements by what they draw (it hooks DrawContext; this quad goes past it)
		if (dev.pox.poxhotbar.editor.HudSlots.recording())
			dev.pox.poxhotbar.editor.HudSlots.record(g, (int) Math.floor(x), (int) Math.floor(y), (int) Math.ceil(x + dw), (int) Math.ceil(y + dh));
		g.draw(); // flush pending fills / text so the picture lands in order
		RenderSystem.setShaderTexture(0, tex.id());
		RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.enableBlend();
		if (additive) RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.SRC_ALPHA, com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE);
		else RenderSystem.defaultBlendFunc();
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		float u0 = u / (float) tw, u1 = (u + rw) / (float) tw, v0 = v / (float) th, v1 = (v + rh) / (float) th;
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
		b.vertex(m, x, y, 0).texture(u0, v0).color(argb);
		b.vertex(m, x, y + dh, 0).texture(u0, v1).color(argb);
		b.vertex(m, x + dw, y + dh, 0).texture(u1, v1).color(argb);
		b.vertex(m, x + dw, y, 0).texture(u1, v0).color(argb);
		BufferRenderer.drawWithGlobalProgram(b.end());
		if (additive) RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
	}

	/** Whole texture. */
	public static void draw(DrawContext g, DynTex tex, int argb, float x, float y, float dw, float dh) {
		if (tex == null || !tex.ready()) return;
		draw(g, tex, argb, x, y, dw, dh, 0, 0, tex.width(), tex.height());
	}
}
