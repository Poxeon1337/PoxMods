package dev.pox.poxmap.scroll;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxmap.PoxMap;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/**
 * The map on the scroll in ink: the 3D map is drawn into a picture of its own first, then a shader turns it into ink on
 * the paper - outlines where colour or height changes, hatching on water, a light wash where the ground is darker
 * (forests, slopes), nothing where the map knows nothing. Without the shader (another mod replaced the pipeline) the
 * map is drawn as it is.
 */
public final class InkPass {
	private InkPass() {}

	private static ShaderProgram shader;
	private static SimpleFramebuffer fb;
	private static boolean active;

	public static void register() {
		CoreShaderRegistrationCallback.EVENT.register(ctx -> ctx.register(Identifier.of("poxmap", "ink"), VertexFormats.POSITION_TEXTURE_COLOR,
			p -> shader = p));
	}

	public static boolean available() {
		return shader != null;
	}

	/** Starts drawing the map into the picture (false: no shader, draw as usual). */
	public static boolean begin() {
		if (shader == null) return false;
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			Framebuffer main = mc.getFramebuffer();
			int w = main.textureWidth, h = main.textureHeight;
			if (fb == null) fb = new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
			else if (fb.textureWidth != w || fb.textureHeight != h) fb.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
			fb.setClearColor(0, 0, 0, 0);
			fb.clear(MinecraftClient.IS_SYSTEM_MAC);
			fb.beginWrite(true);
			active = true;
			return true;
		} catch (Throwable t) {
			PoxMap.LOG.warn("[PoxMap] ink picture failed, map drawn as it is: " + t);
			shader = null;
			return false;
		}
	}

	/**
	 * Back to the screen, and the picture of the map rect (GUI coordinates) onto the paper as ink. pixel: size of the
	 * ink pixels for the pixel look (0 = smooth).
	 */
	public static void end(DrawContext g, float x, float y, float w, float h, float pixel, float alpha) {
		if (!active) return;
		active = false;
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.getFramebuffer().beginWrite(true);
		double s = mc.getWindow().getScaleFactor();
		float fw = fb.textureWidth, fh = fb.textureHeight;
		float u0 = (float) (x * s / fw), u1 = (float) ((x + w) * s / fw);
		float v0 = 1 - (float) (y * s / fh), v1 = 1 - (float) ((y + h) * s / fh);
		g.draw();
		RenderSystem.setShader(() -> shader);
		RenderSystem.setShaderTexture(0, fb.getColorAttachment());
		var ts = shader.getUniform("TexelSize");
		if (ts != null) ts.set(1f / fw, 1f / fh);
		var px = shader.getUniform("Pixel");
		if (px != null) px.set(pixel <= 0 ? 0f : (float) (pixel * s));
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableDepthTest();
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		int c = (Math.round(alpha * 255) << 24) | 0xFFFFFF;
		BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
		b.vertex(m, x, y, 0).texture(u0, v0).color(c);
		b.vertex(m, x, y + h, 0).texture(u0, v1).color(c);
		b.vertex(m, x + w, y + h, 0).texture(u1, v1).color(c);
		b.vertex(m, x + w, y, 0).texture(u1, v0).color(c);
		BufferRenderer.drawWithGlobalProgram(b.end());
	}
}
