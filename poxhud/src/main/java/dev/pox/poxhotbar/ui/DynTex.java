package dev.pox.poxhotbar.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/** A GPU texture that is filled from an ARGB int array and drawn in the GUI (nearest filtering). */
public final class DynTex {
	private static int counter;

	private final Identifier id;
	private NativeImageBackedTexture tex;
	private int w, h;
	/** Smooth (bilinear) filtering, used for the icon atlas. */
	public boolean linear;

	public DynTex(String name) {
		this.id = Identifier.of(UiSettings.MOD_ID, "dyn/" + name + "_" + (counter++));
	}

	public Identifier id() { return id; }
	public int width() { return w; }
	public int height() { return h; }
	public boolean ready() { return tex != null; }

	public void upload(int[] argb, int width, int height) {
		if (width <= 0 || height <= 0) return;
		if (tex == null || width != w || height != h) {
			tex = new NativeImageBackedTexture(new NativeImage(width, height, false));
			MinecraftClient.getInstance().getTextureManager().registerTexture(id, tex);
			w = width;
			h = height;
		}
		NativeImage img = tex.getImage();
		if (img == null) return;
		int n = Math.min(argb.length, width * height);
		for (int i = 0; i < n; i++) {
			img.setColor(i % width, i / width, Col.swapRB(argb[i]));
		}
		tex.upload();
		// upload() switches the texture back to nearest filtering, so set smooth filtering afterwards
		if (linear) tex.setFilter(true, false);
	}

	/** Draws the whole texture into the rectangle (float position and size via the matrix stack). */
	public void draw(DrawContext g, float x, float y, float dw, float dh) {
		drawRegion(g, x, y, dw, dh, 0, 0, w, h);
	}

	/** Draws a region (in texture pixels) of the texture into the rectangle. */
	public void drawRegion(DrawContext g, float x, float y, float dw, float dh, int u, int v, int rw, int rh) {
		if (tex == null || rw <= 0 || rh <= 0) return;
		g.draw(); // flush pending fills/text so the texture is drawn in order
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		g.getMatrices().push();
		g.getMatrices().translate(x, y, 0);
		g.getMatrices().scale(dw / rw, dh / rh, 1f);
		g.drawTexture(id, 0, 0, rw, rh, (float) u, (float) v, rw, rh, w, h);
		g.getMatrices().pop();
		RenderSystem.disableBlend();
	}

	public void close() {
		if (tex != null) {
			MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
			tex = null;
			w = h = 0;
		}
	}
}
