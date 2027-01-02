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
		argb = dev.pox.poxhotbar.design.PartFx.col(argb);
		if ((argb >>> 24) == 0) return;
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

	/**
	 * 2.14.0: picture pieces {x0, y0, x1, y1, u0, v0, u1, v1} (u / v in texture px) cut to the areas {x0, y0, x1, y1}
	 * (rows of a rounded shape), in one draw. Instead of a scissor: that is in screen coordinates and cut away pictures
	 * drawn under a moved or scaled matrix (the party tiles' picture background stayed empty).
	 */
	public static void drawClipped(DrawContext g, DynTex tex, int argb, java.util.List<float[]> quads, java.util.List<float[]> areas) {
		if (tex == null || !tex.ready() || quads.isEmpty() || areas.isEmpty()) return;
		argb = dev.pox.poxhotbar.design.PartFx.col(argb);
		if ((argb >>> 24) == 0) return;
		float tw = tex.width(), th = tex.height();
		float bx0 = Float.MAX_VALUE, by0 = Float.MAX_VALUE, bx1 = -Float.MAX_VALUE, by1 = -Float.MAX_VALUE;
		for (float[] a : areas) {
			bx0 = Math.min(bx0, a[0]); by0 = Math.min(by0, a[1]); bx1 = Math.max(bx1, a[2]); by1 = Math.max(by1, a[3]);
		}
		if (dev.pox.poxhotbar.editor.HudSlots.recording())
			dev.pox.poxhotbar.editor.HudSlots.record(g, (int) Math.floor(bx0), (int) Math.floor(by0), (int) Math.ceil(bx1), (int) Math.ceil(by1));
		g.draw();
		RenderSystem.setShaderTexture(0, tex.id());
		RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
		int n = 0;
		for (float[] q : quads) {
			float qw = q[2] - q[0], qh = q[3] - q[1];
			if (qw <= 0 || qh <= 0) continue;
			for (float[] a : areas) {
				float x0 = Math.max(q[0], a[0]), y0 = Math.max(q[1], a[1]), x1 = Math.min(q[2], a[2]), y1 = Math.min(q[3], a[3]);
				if (x1 <= x0 || y1 <= y0) continue;
				float u0 = (q[4] + (x0 - q[0]) / qw * (q[6] - q[4])) / tw, u1 = (q[4] + (x1 - q[0]) / qw * (q[6] - q[4])) / tw;
				float v0 = (q[5] + (y0 - q[1]) / qh * (q[7] - q[5])) / th, v1 = (q[5] + (y1 - q[1]) / qh * (q[7] - q[5])) / th;
				b.vertex(m, x0, y0, 0).texture(u0, v0).color(argb);
				b.vertex(m, x0, y1, 0).texture(u0, v1).color(argb);
				b.vertex(m, x1, y1, 0).texture(u1, v1).color(argb);
				b.vertex(m, x1, y0, 0).texture(u1, v0).color(argb);
				n++;
			}
		}
		if (n > 0) BufferRenderer.drawWithGlobalProgram(b.end());
		else b.endNullable();
		RenderSystem.disableBlend();
	}

	/**
	 * 2.17.0 (curved bars): free quads in one draw. {@code xy} holds 8 floats per quad (corners in order: start top,
	 * start bottom, end bottom, end top), {@code col} one ARGB per corner.
	 */
	public static void colorQuads(DrawContext g, float[] xy, int[] col, int quads) {
		if (quads <= 0) return;
		float bx0 = Float.MAX_VALUE, by0 = Float.MAX_VALUE, bx1 = -Float.MAX_VALUE, by1 = -Float.MAX_VALUE;
		for (int i = 0; i < quads * 4; i++) {
			bx0 = Math.min(bx0, xy[2 * i]); bx1 = Math.max(bx1, xy[2 * i]);
			by0 = Math.min(by0, xy[2 * i + 1]); by1 = Math.max(by1, xy[2 * i + 1]);
		}
		if (dev.pox.poxhotbar.editor.HudSlots.recording())
			dev.pox.poxhotbar.editor.HudSlots.record(g, (int) Math.floor(bx0), (int) Math.floor(by0), (int) Math.ceil(bx1), (int) Math.ceil(by1));
		g.draw();
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
		for (int i = 0; i < quads * 4; i++) b.vertex(m, xy[2 * i], xy[2 * i + 1], 0).color(dev.pox.poxhotbar.design.PartFx.col(col[i]));
		BufferRenderer.drawWithGlobalProgram(b.end());
		RenderSystem.enableCull();
		RenderSystem.disableBlend();
	}

	/** Same with a texture: 16 floats per quad (x, y, u, v per corner, u / v in texture px), one tint. */
	public static void texQuads(DrawContext g, DynTex tex, int argb, float[] xyuv, int quads) {
		if (tex == null || !tex.ready() || quads <= 0) return;
		argb = dev.pox.poxhotbar.design.PartFx.col(argb);
		if ((argb >>> 24) == 0) return;
		float tw = tex.width(), th = tex.height();
		float bx0 = Float.MAX_VALUE, by0 = Float.MAX_VALUE, bx1 = -Float.MAX_VALUE, by1 = -Float.MAX_VALUE;
		for (int i = 0; i < quads * 4; i++) {
			bx0 = Math.min(bx0, xyuv[4 * i]); bx1 = Math.max(bx1, xyuv[4 * i]);
			by0 = Math.min(by0, xyuv[4 * i + 1]); by1 = Math.max(by1, xyuv[4 * i + 1]);
		}
		if (dev.pox.poxhotbar.editor.HudSlots.recording())
			dev.pox.poxhotbar.editor.HudSlots.record(g, (int) Math.floor(bx0), (int) Math.floor(by0), (int) Math.ceil(bx1), (int) Math.ceil(by1));
		g.draw();
		RenderSystem.setShaderTexture(0, tex.id());
		RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
		for (int i = 0; i < quads * 4; i++) b.vertex(m, xyuv[4 * i], xyuv[4 * i + 1], 0).texture(xyuv[4 * i + 2] / tw, xyuv[4 * i + 3] / th).color(argb);
		BufferRenderer.drawWithGlobalProgram(b.end());
		RenderSystem.enableCull();
		RenderSystem.disableBlend();
	}
}
