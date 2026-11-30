package dev.pox.inventory;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Marks containers in the world in two ways:
 * a glowing box drawn into the world (optionally through walls) and a HUD tag with name and distance
 * that sits on the container and moves to the screen edge with an arrow when it is off screen.
 * The HUD tag also works with shader packs, where world drawing can be hidden.
 */
public final class Highlighter {
	private Highlighter() {}

	private record Mark(String dim, long pos, long partner, long until, int color, String name, boolean chest, boolean free) {}

	private static final List<Mark> marks = new ArrayList<>();
	private static VertexFormat.DrawMode quads;
	private static boolean failed;


	public static void mark(StorageMemory.Entry e) {
		mark(e, "");
	}

	/** Marks with a text in front of the name (e.g. "#2 " for the collection route). */
	public static void mark(StorageMemory.Entry e, String prefix) {
		if (e.isEnder() || e.pos == StorageMemory.NONE) return;
		unmark(e.pos);
		int c = e.color != 0 ? e.color : Theme.ACCENT;
		boolean chest = e.block != null && (e.block.endsWith("chest")); // chests are smaller than a full block
		BlockPos bp = BlockPos.fromLong(e.pos);
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null) {
			Vec3d pp = mc.player.getPos();
			PoxInventoryClient.LOG.info("[PoxInventory] mark '" + StorageMemory.nameOf(e) + "' at " + bp.getX() + " " + bp.getY() + " " + bp.getZ()
				+ " (" + e.block + "), player at " + Math.round(pp.x) + " " + Math.round(pp.y) + " " + Math.round(pp.z));
		}
		marks.add(new Mark(e.dim, e.pos, e.partner, System.currentTimeMillis() + Config.markSeconds * 1000L, c, prefix + StorageMemory.nameOf(e), chest, false));
	}

	/** Called every client tick: particles on the marked containers and removal of marks whose block is gone. */
	public static void tick(MinecraftClient mc) {
		if (marks.isEmpty() || mc.world == null || mc.player == null) return;
		tickCount++;
		String dim = StorageMemory.currentDim();
		for (Mark m : new ArrayList<>(marks)) {
			if (!m.dim.equals(dim)) continue;
			BlockPos bp = BlockPos.fromLong(m.pos);
			if (!m.free && mc.world.isChunkLoaded(bp.getX() >> 4, bp.getZ() >> 4) && mc.world.getBlockEntity(bp) == null) {
				marks.remove(m); // the container is not there (any more)
				PoxInventoryClient.LOG.warn("[PoxInventory] mark removed, no container at " + bp.getX() + " " + bp.getY() + " " + bp.getZ());
				continue;
			}
			if (Config.markParticles && tickCount % 2 == 0) particles(mc, m);
		}
	}

	private static int tickCount;
	private static net.minecraft.particle.ParticleEffect endRod;

	/** Coloured dust running along the edges of the container plus a few rising sparks (drawn by Minecraft itself). */
	private static void particles(MinecraftClient mc, Mark m) {
		double[] b = box(m);
		java.util.Random r = new java.util.Random();
		int c = dev.pox.inventory.ui.Col.lighten(m.color, 0.2f);
		net.minecraft.particle.DustParticleEffect dust = new net.minecraft.particle.DustParticleEffect(
			new org.joml.Vector3f(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f), 0.9f);
		for (int i = 0; i < 10; i++) {
			// a random point on one of the 12 edges
			double[] p = {b[0] + r.nextDouble() * (b[3] - b[0]), b[1] + r.nextDouble() * (b[4] - b[1]), b[2] + r.nextDouble() * (b[5] - b[2])};
			int axis = r.nextInt(3);
			for (int k = 0; k < 3; k++) if (k != axis) p[k] = r.nextBoolean() ? b[k] : b[k + 3];
			mc.world.addImportantParticle(dust, true, p[0], p[1], p[2], 0, 0, 0);
		}
		try {
			if (endRod == null) endRod = (net.minecraft.particle.ParticleEffect) net.minecraft.registry.Registries.PARTICLE_TYPE.get(net.minecraft.util.Identifier.of("minecraft", "end_rod"));
			if (endRod != null && tickCount % 6 == 0) {
				mc.world.addImportantParticle(endRod, true, (b[0] + b[3]) / 2, b[4] + 0.1, (b[2] + b[5]) / 2, 0, 0.08, 0);
			}
		} catch (Exception ignored) {
		}
	}

	/** Marks a plain position (e.g. a villager), a full block high box without a container check. */
	public static void markPos(String dim, long pos, String name, int color) {
		unmark(pos);
		marks.add(new Mark(dim, pos, StorageMemory.NONE, System.currentTimeMillis() + Config.markSeconds * 1000L, color, name, false, true));
	}

	public static void unmark(long pos) {
		marks.removeIf(m -> m.pos == pos || m.partner == pos);
	}

	public static void clear() {
		marks.clear();
	}

	public static int count() {
		return marks.size();
	}

	private static boolean resolveModes() {
		if (quads != null) return true;
		for (VertexFormat.DrawMode m : VertexFormat.DrawMode.values()) {
			// QUADS: GL_TRIANGLES with 4 vertices per primitive; DEBUG_LINES: GL_LINES with 2
			if (m.glMode == 4 && m.firstVertexCount == 4 && m.additionalVertexCount == 4) quads = m;
			
		}
		if (quads == null) {
			for (VertexFormat.DrawMode m : VertexFormat.DrawMode.values()) {
				if (m.name().equals("QUADS")) quads = m;
				
			}
		}
		if (quads == null && !failed) {
			failed = true;
			PoxInventoryClient.LOG.warn("[PoxInventory] draw modes not found, only HUD marks are shown");
		}
		return quads != null;
	}

	/** Box corners (min x,y,z, max x,y,z) in world coordinates. */
	private static double[] box(Mark m) {
		BlockPos a = BlockPos.fromLong(m.pos);
		double x0 = a.getX(), y0 = a.getY(), z0 = a.getZ(), x1 = x0 + 1, y1 = y0 + 1, z1 = z0 + 1;
		if (m.partner != StorageMemory.NONE) {
			BlockPos b = BlockPos.fromLong(m.partner);
			x0 = Math.min(x0, b.getX());
			z0 = Math.min(z0, b.getZ());
			x1 = Math.max(x1, b.getX() + 1);
			z1 = Math.max(z1, b.getZ() + 1);
		}
		if (m.free) return new double[] {x0 + 0.2, y0, z0 + 0.2, x1 - 0.2, y0 + 1.95, z1 - 0.2};
		if (m.chest) { // follow the chest model: 1/16 inset at the sides, 14/16 high
			double p = 1 / 16.0;
			return new double[] {x0 + p, y0, z0 + p, x1 - p, y0 + 14 / 16.0, z1 - p};
		}
		return new double[] {x0, y0, z0, x1, y1, z1};
	}

	// ------------------------------------------------------------------ world (3D box)

	/**
	 * Called after translucent blocks. Uses exactly the setup of Fabric's own rendering test:
	 * the context's matrix stack, translated by the camera position, with absolute world coordinates.
	 */
	public static void render(WorldRenderContext ctx) {
		if (marks.isEmpty()) return;
		Vec3d cam = ctx.camera().getPos();
		net.minecraft.client.util.math.MatrixStack matrices = ctx.matrixStack();
		if (matrices == null) matrices = new net.minecraft.client.util.math.MatrixStack();
		matrices.push();
		matrices.translate(-cam.x, -cam.y, -cam.z);
		Matrix4f m4 = new Matrix4f(matrices.peek().getPositionMatrix());
		matrices.pop();
		try { // remember the full transformation (projection * model-view * stack) for the HUD tags
			Matrix4f full = new Matrix4f(RenderSystem.getProjectionMatrix());
			full.mul(RenderSystem.getModelViewMatrix());
			full.mul(m4);
			gpuFull = full;
		} catch (Throwable t) {
			gpuFull = null;
		}
		long now = System.currentTimeMillis();
		marks.removeIf(m -> m.until < now);
		if (marks.isEmpty() || !Config.markBox || failed || !resolveModes()) return;
		try {
			draw(m4, now);
		} catch (Throwable t) {
			failed = true;
			PoxInventoryClient.LOG.warn("[PoxInventory] world marks disabled, only HUD marks are shown: " + t);
		}
	}

	private static Matrix4f gpuFull;

	private static void draw(Matrix4f m4, long now) {
		Vec3d cam = Vec3d.ZERO; // coordinates are absolute, the matrix holds the camera offset
		String dim = StorageMemory.currentDim();
		List<Mark> here = new ArrayList<>();
		for (Mark m : marks) if (m.dim.equals(dim)) here.add(m);
		if (here.isEmpty()) return;

		float pulse = 0.5f + 0.5f * (float) Math.sin(now / 200.0);
		int fillA = (int) (55 + 70 * pulse);

		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		if (Config.markThroughWalls) {
			RenderSystem.depthFunc(519); // GL_ALWAYS: visible through blocks
			RenderSystem.disableDepthTest();
		} else RenderSystem.enableDepthTest();
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		try {
			Tessellator t = Tessellator.getInstance();
			BufferBuilder bb = t.begin(quads, VertexFormats.POSITION_COLOR);
			for (Mark m : here) {
				float[] q = rel(box(m), cam, 0.01f);
				faces(bb, m4, q, m.color, fillA);
				// thick, bright outline made of thin bars (line width is not reliable)
				int bright = dev.pox.inventory.ui.Col.lighten(m.color, 0.35f);
				float th = 0.035f + 0.015f * pulse;
				float[] o = rel(box(m), cam, 0.03f);
				float[] xs = {o[0], o[3]}, ys = {o[1], o[4]}, zs = {o[2], o[5]};
				for (float y : ys) for (float z : zs) faces(bb, m4, new float[] {o[0] - th, y - th, z - th, o[3] + th, y + th, z + th}, bright, 255);
				for (float x : xs) for (float z : zs) faces(bb, m4, new float[] {x - th, o[1] - th, z - th, x + th, o[4] + th, z + th}, bright, 255);
				for (float x : xs) for (float y : ys) faces(bb, m4, new float[] {x - th, y - th, o[2] - th, x + th, y + th, o[5] + th}, bright, 255);
				// light beam above the container, visible from far away
				float bx = (o[0] + o[3]) / 2, bz = (o[2] + o[5]) / 2;
				dev.pox.inventory.core.PoxBeam.column(bb, m4, bx, o[4], bz, m.color, (int) (40 + 40 * pulse), 24, dev.pox.inventory.core.PoxBeam.WIDTH, false);
			}
			BuiltBuffer built = bb.endNullable();
			if (built != null) BufferRenderer.drawWithGlobalProgram(built);
		} finally {
			RenderSystem.depthFunc(515); // GL_LEQUAL (default)
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
		}
	}

	private static float[] rel(double[] b, Vec3d cam, float g) {
		return new float[] {
			(float) (b[0] - cam.x) - g, (float) (b[1] - cam.y) - g, (float) (b[2] - cam.z) - g,
			(float) (b[3] - cam.x) + g, (float) (b[4] - cam.y) + g, (float) (b[5] - cam.z) + g};
	}

	private static void v(BufferBuilder bb, Matrix4f m, float x, float y, float z, int c, int a) {
		bb.vertex(m, x, y, z).color((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, a);
	}

	private static void faces(BufferBuilder bb, Matrix4f m, float[] q, int c, int a) {
		float x0 = q[0], y0 = q[1], z0 = q[2], x1 = q[3], y1 = q[4], z1 = q[5];
		v(bb, m, x0, y0, z0, c, a); v(bb, m, x1, y0, z0, c, a); v(bb, m, x1, y0, z1, c, a); v(bb, m, x0, y0, z1, c, a);
		v(bb, m, x0, y1, z0, c, a); v(bb, m, x0, y1, z1, c, a); v(bb, m, x1, y1, z1, c, a); v(bb, m, x1, y1, z0, c, a);
		v(bb, m, x0, y0, z0, c, a); v(bb, m, x0, y1, z0, c, a); v(bb, m, x1, y1, z0, c, a); v(bb, m, x1, y0, z0, c, a);
		v(bb, m, x0, y0, z1, c, a); v(bb, m, x1, y0, z1, c, a); v(bb, m, x1, y1, z1, c, a); v(bb, m, x0, y1, z1, c, a);
		v(bb, m, x0, y0, z0, c, a); v(bb, m, x0, y0, z1, c, a); v(bb, m, x0, y1, z1, c, a); v(bb, m, x0, y1, z0, c, a);
		v(bb, m, x1, y0, z0, c, a); v(bb, m, x1, y1, z0, c, a); v(bb, m, x1, y1, z1, c, a); v(bb, m, x1, y0, z1, c, a);
	}

	// ------------------------------------------------------------------ HUD tags

	/**
	 * Projects a world point to normalised screen coordinates from the camera's yaw, pitch and FOV
	 * (independent of other mods' render matrices). [2] is the depth (<= 0: behind the camera).
	 */
	private static double[] project(double x, double y, double z, double aspect) {
		MinecraftClient mc = MinecraftClient.getInstance();
		net.minecraft.client.render.Camera cam = mc.gameRenderer.getCamera();
		Vec3d c = cam.getPos();
		double dx = x - c.x, dy = y - c.y, dz = z - c.z;
		double yaw = Math.toRadians(cam.getYaw()), pitch = Math.toRadians(cam.getPitch());
		// forward, right and up vectors of the Minecraft camera (yaw 0 looks to +Z, pitch > 0 looks down)
		double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -Math.cos(yaw), ry = 0, rz = -Math.sin(yaw);
		double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
		double cxv = dx * rx + dy * ry + dz * rz, cyv = dx * ux + dy * uy + dz * uz, czv = dx * fx + dy * fy + dz * fz;
		double fov = 70;
		try {
			Object v = mc.options.getFov().getValue();
			if (v instanceof Number n) fov = n.doubleValue();
		} catch (Exception ignored) {
		}
		double f = 1.0 / Math.tan(Math.toRadians(fov) / 2);
		double depth = Math.max(Math.abs(czv), 1e-4);
		double nx = cxv * f / (aspect * depth), ny = cyv * f / depth;
		return new double[] {-nx, ny, czv}; // screen x grows to the right, camera right vector points the other way
	}

	/** Same transformation the GPU applies to the box (absolute world coordinates). */
	private static double[] projectGpu(double x, double y, double z) {
		Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1f);
		gpuFull.transform(v);
		float w = Math.abs(v.w) < 1e-4f ? 1e-4f : Math.abs(v.w);
		return new double[] {v.x / w, v.y / w, v.w};
	}

	public static void renderHud(DrawContext g) {
		if (marks.isEmpty() || !Config.markHud) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.options.hudHidden) return;
		long now = System.currentTimeMillis();
		marks.removeIf(m -> m.until < now);
		String dim = StorageMemory.currentDim();
		int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
		Vec3d pp = mc.player.getPos();
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 3000);
		for (Mark m : marks) {
			if (!m.dim.equals(dim)) continue;
			double[] b = box(m);
			double cx = (b[0] + b[3]) / 2, cy = b[4] + 0.15, cz = (b[2] + b[5]) / 2;
			double[] ndc = gpuFull != null ? projectGpu(cx, cy, cz) : project(cx, cy, cz, sw / (double) sh);
			boolean behind = ndc[2] <= 0;
			float nx = (float) ndc[0], ny = (float) ndc[1];
			float sx = (nx * 0.5f + 0.5f) * sw, sy = (1f - (ny * 0.5f + 0.5f)) * sh;
			boolean off = behind || sx < 0 || sx > sw || sy < 0 || sy > sh;
			int dist = (int) Math.round(Math.sqrt(pp.squaredDistanceTo(cx, b[1] + 0.5, cz)));
			String label = dist + " m";
			if (!off) label = Gfx.trim(m.name, 90) + "  " + label;
			int w = 4 + 10 + 3 + Gfx.width(label) + 5, h = 14;
			int x, y;
			if (off) {
				if (behind) { // behind the camera: keep only the direction, push it to the edge
					if (Math.abs(nx) < 1e-3f && Math.abs(ny) < 1e-3f) ny = -1f;
					nx *= 1000f;
					ny *= 1000f;
					sx = (nx * 0.5f + 0.5f) * sw;
					sy = (1f - (ny * 0.5f + 0.5f)) * sh;
				}
				float ex = sx - sw / 2f, ey = sy - sh / 2f;
				float k = Math.min((sw / 2f - w / 2f - 8) / Math.max(1e-3f, Math.abs(ex)), (sh / 2f - h / 2f - 8) / Math.max(1e-3f, Math.abs(ey)));
				x = Math.round(sw / 2f + ex * k - w / 2f);
				y = Math.round(sh / 2f + ey * k - h / 2f);
				String arrow = Math.abs(ex) > Math.abs(ey) ? (ex > 0 ? "→" : "←") : (ey > 0 ? "↓" : "↑");
				label = arrow + " " + label;
				w = 4 + 10 + 3 + Gfx.width(label) + 5;
			} else {
				x = Math.round(sx - w / 2f);
				y = Math.round(sy - h - 2);
			}
			Gfx.box(g, x, y, w, h, 0xD017191D, m.color);
			Gfx.icon(g, Icon.CHEST, x + 3, y + 2, 10, Theme.WHITE, m.color);
			Gfx.text(g, label, x + 16, y + 3, Theme.TEXT);
		}
		g.getMatrices().pop();
	}
}
