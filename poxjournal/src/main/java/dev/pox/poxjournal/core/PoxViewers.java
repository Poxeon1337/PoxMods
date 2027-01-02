package dev.pox.poxjournal.core;

import java.util.Collection;
import net.minecraft.client.gui.DrawContext;
import org.joml.Matrix4f;

/** Without a window for viewers everything is simply drawn. */
public final class PoxViewers {
	private PoxViewers() {}

	public static boolean isOpen() {
		return false;
	}

	public static boolean drawing() {
		return false;
	}

	public static void markPrivate(String... ids) {}

	public static void part(DrawContext g, String id, String name, Runnable body) {
		body.run();
	}

	public static void begin(DrawContext g, String id, String name) {}

	public static void end(DrawContext g) {}

	public static void waypointBeams(Matrix4f matrix, double camX, double camY, double camZ, Collection<PoxBeam.Beam> beams,
			boolean throughWalls) {
		PoxBeam.drawAll(matrix, camX, camY, camZ, beams, throughWalls);
	}
}
