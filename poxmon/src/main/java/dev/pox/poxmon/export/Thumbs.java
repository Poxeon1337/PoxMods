package dev.pox.poxmon.export;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.pc.Models;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.texture.NativeImage;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/**
 * Pictures of Pokemon for the export (1.27.0): the same model drawing as the PC cells, into an image of its own with a
 * clear background, saved as PNG. Only on the game's render thread (the export draws a few per tick).
 */
final class Thumbs {
	private Thumbs() {}

	private static SimpleFramebuffer fb;
	private static int fbSize;

	/** PNG of {@code mon} (a Cobblemon Pokemon) at {@code px} x {@code px}; null when it cannot be drawn. */
	static byte[] render(Object mon, int px) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!RenderSystem.isOnRenderThread()) return null;
		Matrix4f oldProj = new Matrix4f(RenderSystem.getProjectionMatrix());
		VertexSorter oldSort = RenderSystem.getVertexSorting();
		Matrix4fStack mv = RenderSystem.getModelViewStack();
		boolean pushed = false;
		try {
			if (fb == null || fbSize != px) {
				if (fb != null) fb.delete();
				fb = new SimpleFramebuffer(px, px, true, MinecraftClient.IS_SYSTEM_MAC);
				fbSize = px;
			}
			fb.setClearColor(0f, 0f, 0f, 0f);
			fb.clear(MinecraftClient.IS_SYSTEM_MAC);
			fb.beginWrite(true);
			RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, px, px, 0, 1000f, 21000f), VertexSorter.BY_Z);
			mv.pushMatrix();
			pushed = true;
			mv.translation(0f, 0f, -11000f);
			RenderSystem.applyModelViewMatrix();
			DiffuseLighting.enableGuiDepthLighting();
			DrawContext g = new DrawContext(mc, mc.getBufferBuilders().getEntityVertexConsumers());
			boolean ok = Models.drawPicture(g, mon, px, 1.3f);
			g.draw();
			if (!ok) return null;
			NativeImage img = new NativeImage(px, px, false);
			try {
				RenderSystem.bindTexture(fb.getColorAttachment());
				img.loadFromTextureImage(0, false);
				img.mirrorVertically();
				return empty(img) ? null : img.getBytes();
			} finally {
				img.close();
			}
		} catch (Throwable t) {
			PoxMon.LOG.warn("PoxMon: export picture failed: {}", t.toString());
			return null;
		} finally {
			if (pushed) {
				mv.popMatrix();
				RenderSystem.applyModelViewMatrix();
			}
			RenderSystem.setProjectionMatrix(oldProj, oldSort);
			mc.getFramebuffer().beginWrite(true);
		}
	}

	/** Nothing was drawn (fully clear). */
	private static boolean empty(NativeImage img) {
		for (int y = 0; y < img.getHeight(); y += 2)
			for (int x = 0; x < img.getWidth(); x += 2)
				if ((img.getColor(x, y) >>> 24) != 0) return false;
		return true;
	}

	static void release() {
		if (fb != null && RenderSystem.isOnRenderThread()) {
			fb.delete();
			fb = null;
		}
	}
}
