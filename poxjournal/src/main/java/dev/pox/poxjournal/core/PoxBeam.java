package dev.pox.poxjournal.core;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.joml.Matrix4f;

import java.util.Collection;

/**
 * Vertical light beams in the world, the same look in every Pox mod. A beam is a thin
 * column of see-through boxes standing on a point; optionally it fades out towards the top in 4 block segments.
 * <p>
 * Two ways to use it: {@link #column} adds a beam to a POSITION_COLOR quad buffer a mod already fills (and draws
 * itself), {@link #drawAll} draws a list of beams on its own (call it from a world render event).
 * <p>
 * API rule: methods are only ever added, never removed or changed.
 */
public final class PoxBeam {
	private PoxBeam() {}

	/** Default beam width (half of the side length, in blocks). */
	public static final float WIDTH = 0.12f;
	/** Height of one fading segment. */
	public static final float SEGMENT = 4f;

	/**
	 * One beam for {@link #drawAll}: absolute world position of its foot, colour (0xRRGGBB), alpha 0-255 at the foot,
	 * height in blocks, half width, fading towards the top or not.
	 */
	public record Beam(double x, double y, double z, int rgb, int alpha, float height, float width, boolean fade) {
		public Beam(double x, double y, double z, int rgb, int alpha, float height) {
			this(x, y, z, rgb, alpha, height, WIDTH, true);
		}
	}

	/**
	 * Adds one beam to a quad buffer with the vertex format POSITION_COLOR.
	 *
	 * @param bb     buffer (draw mode QUADS, POSITION_COLOR)
	 * @param m      matrix applied to every vertex, or null for none
	 * @param x      foot of the beam (centre), in the buffer's coordinates (usually relative to the camera)
	 * @param alpha  opacity at the foot (0-255)
	 * @param height beam height in blocks
	 * @param width  half side length (e.g. {@link #WIDTH})
	 * @param fade   true: 4 block segments that get fainter towards the top; false: one even column
	 */
	public static void column(BufferBuilder bb, Matrix4f m, float x, float y, float z, int rgb, int alpha, float height,
			float width, boolean fade) {
		if (alpha <= 0 || height <= 0) return;
		if (!fade) {
			box(bb, m, x - width, y, z - width, x + width, y + height, z + width, rgb, Math.min(255, alpha));
			return;
		}
		int n = Math.max(1, (int) Math.ceil(height / SEGMENT));
		for (int i = 0; i < n; i++) {
			int a = Math.round(alpha * (1f - i * 0.08f));
			if (a <= 4) break;
			float y0 = y + i * SEGMENT, y1 = Math.min(y + height, y0 + SEGMENT);
			box(bb, m, x - width, y0, z - width, x + width, y1, z + width, rgb, Math.min(255, a));
		}
	}

	/**
	 * Draws beams on their own with blending and without writing depth.
	 *
	 * @param matrix       extra matrix for the vertices, or null. The game's model-view matrix (with the camera
	 *                     rotation) is applied anyway; in a world render event pass null or
	 *                     {@code ctx.matrixStack().peek().getPositionMatrix()}, NOT {@code ctx.positionMatrix()}
	 *                     (that would turn the beams twice)
	 * @param camX         camera position (beams are drawn relative to it)
	 * @param throughWalls   true: visible through blocks
	 */
	public static void drawAll(Matrix4f matrix, double camX, double camY, double camZ, Collection<Beam> beams,
			boolean throughWalls) {
		if (beams == null || beams.isEmpty()) return;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		if (throughWalls) RenderSystem.disableDepthTest();
		else RenderSystem.enableDepthTest();
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		try {
			BufferBuilder bb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
			for (Beam b : beams)
				column(bb, matrix, (float) (b.x() - camX), (float) (b.y() - camY), (float) (b.z() - camZ), b.rgb(),
						b.alpha(), b.height(), b.width(), b.fade());
			BuiltBuffer built = bb.endNullable();
			if (built != null) BufferRenderer.drawWithGlobalProgram(built);
		} finally {
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
		}
	}

	private static void v(BufferBuilder bb, Matrix4f m, float x, float y, float z, int c, int a) {
		(m == null ? bb.vertex(x, y, z) : bb.vertex(m, x, y, z)).color((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, a);
	}

	/** Six faces, counter-clockwise seen from outside (works with culling on or off). */
	private static void box(BufferBuilder bb, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int c, int a) {
		v(bb, m, x0, y0, z0, c, a); v(bb, m, x1, y0, z0, c, a); v(bb, m, x1, y0, z1, c, a); v(bb, m, x0, y0, z1, c, a);
		v(bb, m, x0, y1, z0, c, a); v(bb, m, x0, y1, z1, c, a); v(bb, m, x1, y1, z1, c, a); v(bb, m, x1, y1, z0, c, a);
		v(bb, m, x0, y0, z0, c, a); v(bb, m, x0, y1, z0, c, a); v(bb, m, x1, y1, z0, c, a); v(bb, m, x1, y0, z0, c, a);
		v(bb, m, x0, y0, z1, c, a); v(bb, m, x1, y0, z1, c, a); v(bb, m, x1, y1, z1, c, a); v(bb, m, x0, y1, z1, c, a);
		v(bb, m, x0, y0, z0, c, a); v(bb, m, x0, y0, z1, c, a); v(bb, m, x0, y1, z1, c, a); v(bb, m, x0, y1, z0, c, a);
		v(bb, m, x1, y0, z0, c, a); v(bb, m, x1, y1, z0, c, a); v(bb, m, x1, y1, z1, c, a); v(bb, m, x1, y0, z1, c, a);
	}
}
