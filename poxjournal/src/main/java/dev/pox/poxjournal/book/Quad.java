package dev.pox.poxjournal.book;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/**
 * Textured shapes beyond rectangles: a quad with four free corners (the cover, a page or the flap seen in perspective,
 * drawn in narrow strips so the picture is not bent wrongly), plain rectangles with a colour, and shades.
 * Everything flushes the DrawContext first, so it lands in the right order.
 */
public final class Quad {
	private Quad() {}

	/**
	 * True while a double page is drawn into a picture (snapshot): alpha is then kept properly (the picture stores
	 * premultiplied colour), so torn, see-through page edges look the same in the picture as on the screen.
	 */
	public static boolean intoSnapshot;

	/** Light is added (candle light): colours brighten what is under them. */
	public static boolean additive;
	/** Coloured light: what is under it is multiplied by the colour (use with the premultiplied "glow_pm"). */
	public static boolean multiply;

	private static void blend(boolean snapshotTexture) {
		RenderSystem.enableBlend();
		if (multiply) RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.DST_COLOR,
			com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
		else if (additive) RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.SRC_ALPHA, com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE);
		else if (intoSnapshot) RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.SRC_ALPHA,
			com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA, com.mojang.blaze3d.platform.GlStateManager.SrcFactor.ONE,
			com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
		else if (snapshotTexture) RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.ONE,
			com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
		else RenderSystem.defaultBlendFunc();
	}

	/** Textured rectangle: region u0..u1 / v0..v1 (0..1) of the texture, tinted and with alpha. */
	public static void rect(DrawContext g, Identifier tex, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int argb) {
		quad(g, tex, 0, x, y, x + w, y, x + w, y + h, x, y + h, u0, v0, u1, v1, argb);
	}

	public static void rect(DrawContext g, Identifier tex, float x, float y, float w, float h, int argb) {
		rect(g, tex, x, y, w, h, 0, 0, 1, 1, argb);
	}

	/** Same with a GL texture id (a page snapshot). */
	public static void rect(DrawContext g, int glTex, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int argb) {
		quad(g, null, glTex, x, y, x + w, y, x + w, y + h, x, y + h, u0, v0, u1, v1, argb);
	}

	/**
	 * Quad with free corners: top-left, top-right, bottom-right, bottom-left. tex == null uses glTex. u0/u1 may be
	 * swapped to mirror the picture.
	 */
	public static void quad(DrawContext g, Identifier tex, int glTex, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
	                        float u0, float v0, float u1, float v1, int argb) {
		g.draw();
		RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
		if (tex != null) RenderSystem.setShaderTexture(0, tex);
		else RenderSystem.setShaderTexture(0, glTex);
		blend(tex == null);
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
		b.vertex(m, x0, y0, 0).texture(u0, v0).color(argb);
		b.vertex(m, x3, y3, 0).texture(u0, v1).color(argb);
		b.vertex(m, x2, y2, 0).texture(u1, v1).color(argb);
		b.vertex(m, x1, y1, 0).texture(u1, v0).color(argb);
		RenderSystem.disableCull(); // a mirrored (turned over) quad runs the other way round
		BufferRenderer.drawWithGlobalProgram(b.end());
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
	}

	/** Plain colour polygon with four corners (shadows, page edges). */
	public static void fill(DrawContext g, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
		g.draw();
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		blend(false);
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
		b.vertex(m, x0, y0, 0).color(argb);
		b.vertex(m, x3, y3, 0).color(argb);
		b.vertex(m, x2, y2, 0).color(argb);
		b.vertex(m, x1, y1, 0).color(argb);
		RenderSystem.disableCull();
		BufferRenderer.drawWithGlobalProgram(b.end());
		RenderSystem.enableCull();
		RenderSystem.defaultBlendFunc();
	}

	/** Horizontal shade: colour a on the left fading to colour b on the right. */
	public static void hshade(DrawContext g, float x, float y, float w, float h, int a, int b) {
		g.draw();
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		blend(false);
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		BufferBuilder bb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
		bb.vertex(m, x, y, 0).color(a);
		bb.vertex(m, x, y + h, 0).color(a);
		bb.vertex(m, x + w, y + h, 0).color(b);
		bb.vertex(m, x + w, y, 0).color(b);
		BufferRenderer.drawWithGlobalProgram(bb.end());
		RenderSystem.defaultBlendFunc();
	}

	public static int alpha(int argb, float a) {
		int al = Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, a)));
		return (al << 24) | (argb & 0xFFFFFF);
	}

	public static int gray(float shade, float a) {
		int c = Math.round(Math.max(0, Math.min(1, shade)) * 255);
		int al = Math.round(Math.max(0, Math.min(1, a)) * 255);
		return (al << 24) | (c << 16) | (c << 8) | c;
	}
}
