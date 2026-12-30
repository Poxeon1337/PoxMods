package dev.pox.poxmap.render;

import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.ui.Gfx;
import dev.pox.poxmap.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import dev.pox.poxmap.core.PoxBeam;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Waypoints in the world: a light beam and a label with name and distance. */
public final class WorldMarks {
	private WorldMarks() {}

	private static boolean failed;

	private static double alphaFor(double dist) {
		Config c = Config.get();
		if (c.maxDistance > 0 && dist > c.maxDistance) return 0;
		if (c.fadeNear <= 0) return 1;
		return Math.max(0, Math.min(1, (dist - c.fadeNear * 0.5) / Math.max(1, c.fadeNear)));
	}

	public static void render(WorldRenderContext ctx) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (failed || !c.beams || mc.world == null || PoxMap.hidden()) return;
		List<Waypoints.Shown> shown = Waypoints.shown(mc.world.getRegistryKey().getValue().toString());
		if (shown.isEmpty()) return;
		Vec3d cam = ctx.camera().getPos();
		// beams beyond the view distance are drawn closer, in the same direction (else they would be cut off)
		double far = Math.max(32, mc.options.getClampedViewDistance() * 16 - 24);
		List<PoxBeam.Beam> beams = new ArrayList<>();
		for (Waypoints.Shown s : shown) {
			if (!s.wp().visible) continue;
			double x = s.x() + 0.5, y = s.y(), z = s.z() + 0.5;
			double dx = x - cam.x, dz = z - cam.z, d = Math.sqrt(dx * dx + dz * dz);
			double a = alphaFor(Math.sqrt(dx * dx + dz * dz + (y - cam.y) * (y - cam.y)));
			if (a <= 0.01) continue;
			float height = c.beamHeight, width = PoxBeam.WIDTH;
			if (d > far) {
				double f = far / d;
				x = cam.x + dx * f;
				z = cam.z + dz * f;
				y = cam.y + (y - cam.y) * f;
				width = (float) Math.max(PoxBeam.WIDTH, PoxBeam.WIDTH * 2.5);
			}
			int alpha = (int) Math.round((s.converted() ? 90 : 150) * a);
			if (s.wp() == Waypoints.focus) {
				alpha = Math.max(alpha, 200);
				width *= 2.2f;
			}
			beams.add(new PoxBeam.Beam(x, y, z, s.wp().color, alpha, height, width, true));
		}
		try {
			var ms = ctx.matrixStack();
			// (viewers of a stream do not see where the waypoints are)
			dev.pox.poxmap.core.PoxViewers.waypointBeams(ms == null ? null : ms.peek().getPositionMatrix(), cam.x, cam.y, cam.z, beams, c.beamsThroughWalls);
		} catch (Throwable t) {
			failed = true;
			PoxMap.LOG.warn("[PoxMap] beams switched off after an error: " + t);
		}
	}

	/** Labels (HUD layer): name and distance above the waypoint, only when in front of the camera. */
	public static void renderLabels(DrawContext g) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!c.labels || mc.world == null || mc.player == null || mc.options.hudHidden || PoxMap.hidden()) return;
		List<Waypoints.Shown> shown = Waypoints.shown(mc.world.getRegistryKey().getValue().toString());
		if (shown.isEmpty()) return;
		Camera cam = mc.gameRenderer.getCamera();
		Vec3d cp = cam.getPos();
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		double aspect = (double) sw / sh;
		// nearest first; a label that would cover another one moves down a line
		shown = new java.util.ArrayList<>(shown);
		shown.sort(java.util.Comparator.comparingDouble(s -> (s.x() - cp.x) * (s.x() - cp.x) + (s.z() - cp.z) * (s.z() - cp.z)));
		List<int[]> placed = new ArrayList<>();
		for (Waypoints.Shown s : shown) {
			if (!s.wp().visible) continue;
			double x = s.x() + 0.5, y = s.y() + 1.6, z = s.z() + 0.5;
			double dist = Math.sqrt((x - cp.x) * (x - cp.x) + (y - cp.y) * (y - cp.y) + (z - cp.z) * (z - cp.z));
			double a = alphaFor(dist);
			if (a <= 0.05) continue;
			double[] p = project(cam, x, y, z, aspect);
			if (p == null) continue;
			int px = (int) Math.round((p[0] * 0.5 + 0.5) * sw), py = (int) Math.round((0.5 - p[1] * 0.5) * sh);
			if (px < -50 || px > sw + 50 || py < -20 || py > sh + 20) continue;
			String name = s.wp().name + (s.converted() ? " *" : "");
			String d = dist >= 1000 ? String.format(Locale.ROOT, "%.1f km", dist / 1000) : (int) Math.round(dist) + " m";
			int w = Gfx.width(name) + Gfx.width(d) + 14;
			int alphaInt = (int) (a * 255);
			int x0 = px - w / 2, y0 = py - 6;
			for (int tries = 0; tries < 6; tries++) {
				boolean hit = false;
				for (int[] r : placed) if (x0 < r[0] + r[2] && x0 + w > r[0] && y0 < r[1] + 13 && y0 + 13 > r[1]) { hit = true; break; }
				if (!hit) break;
				y0 += 13;
			}
			placed.add(new int[] {x0, y0, w});
			Gfx.fill(g, x0, y0, w, 12, ((int) (alphaInt * 0.8) << 24) | (Theme.PANEL & 0xFFFFFF));
			Gfx.fill(g, x0, y0, 2, 12, (alphaInt << 24) | (s.wp().color & 0xFFFFFF));
			Gfx.text(g, name, x0 + 5, y0 + 2, (alphaInt << 24) | (Theme.TEXT & 0xFFFFFF));
			Gfx.text(g, d, x0 + w - 4 - Gfx.width(d), y0 + 2, (alphaInt << 24) | (Theme.TEXT_DIM & 0xFFFFFF));
		}
	}

	private static final org.joml.Matrix4f view = new org.joml.Matrix4f(), proj = new org.joml.Matrix4f();
	private static Vec3d frameCam;

	/** Matrices of the world frame (render thread, WorldRenderEvents.START). */
	public static void frame(org.joml.Matrix4f positionMatrix, org.joml.Matrix4f projectionMatrix, Vec3d cam) {
		view.set(positionMatrix);
		proj.set(projectionMatrix);
		frameCam = cam;
	}

	/**
	 * World point -> normalised screen position (-1..1, x to the right, y up), with the same view and projection
	 * matrices the game drew the world (and the beams) with; null when behind the camera. Public for the test bench.
	 * (1.3.2: before, a hand-made camera made the labels appear mirrored left/right of their beams.)
	 */
	public static double[] project(Camera cam, double x, double y, double z, double aspect) {
		if (frameCam == null) return null;
		Vec3d c = frameCam;
		org.joml.Vector4f v = new org.joml.Vector4f((float) (x - c.x), (float) (y - c.y), (float) (z - c.z), 1f);
		view.transform(v);
		proj.transform(v);
		if (v.w < 0.2f) return null;
		return new double[] {v.x / v.w, v.y / v.w};
	}
}
