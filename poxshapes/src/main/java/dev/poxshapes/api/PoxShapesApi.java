package dev.poxshapes.api;

/**
 * Small public API of PoxShapes for other mods. Plain Java types only, so a mod can call it by reflection without
 * depending on PoxShapes:
 * <pre>{@code Class.forName("dev.poxshapes.api.PoxShapesApi").getMethod("lightOverlayFrom", String.class).invoke(null, "MyMod");}</pre>
 *
 * API rule: methods are only ever added, never removed or changed.
 */
public final class PoxShapesApi {
	private PoxShapesApi() {}

	private static volatile String lightOverlayOwner;

	/**
	 * Another mod draws a light level overlay itself: PoxShapes leaves its own off (no double drawing) and says so in
	 * its settings. Null gives it back to PoxShapes.
	 *
	 * @param modName shown in PoxShapes' settings, e.g. "MyMod"
	 */
	public static void lightOverlayFrom(String modName) {
		lightOverlayOwner = modName == null || modName.isBlank() ? null : modName;
	}

	/** Name of the mod that draws the light level overlay, or null when PoxShapes draws it. */
	public static String lightOverlayOwner() {
		return lightOverlayOwner;
	}
	// ------------------------------------------------------------------ plan blocks (since PoxShapes 1.49.0)
	// These use Minecraft types: call them directly from a mod that depends on PoxShapes.

	/** A block of a shown plan that is not built yet: where, and the block state the plan wants there. */
	public record Spot(int x, int y, int z, net.minecraft.block.BlockState state) {}

	/**
	 * Plan blocks that are still missing near a point: from the shapes that are shown, with real blocks (blueprints and
	 * shapes with a block palette), only where the world has air or a plant; layer mode is respected. Lowest first,
	 * then nearest. Client thread only.
	 *
	 * @param radius distance from the point (block centres)
	 * @param max    at most this many
	 */
	public static java.util.List<Spot> missingNear(double x, double y, double z, double radius, int max) {
		return dev.poxshapes.PickBlock.missingNear(x, y, z, radius, max);
	}

	/**
	 * How a block state is placed like a player would: {look, side, side, ...}. look = the direction to look in
	 * (0 down, 1 up, 2 north, 3 south, 4 west, 5 east) or -1 when it does not matter; the sides are the neighbours
	 * (seen from the block, same numbers) to click on, best first. All six sides = any side will do.
	 */
	public static int[] placeHow(net.minecraft.block.BlockState state) {
		dev.poxshapes.PlaceHint.Plan p = dev.poxshapes.PlaceHint.plan(state);
		int[] r = new int[1 + p.neighbours.size()];
		r[0] = p.look;
		for (int i = 0; i < p.neighbours.size(); i++) r[i + 1] = p.neighbours.get(i);
		return r;
	}

	/** Where on the clicked side to click for this state: 0.25 lower half, 0.75 upper half (slabs, stairs), 0.5 middle. */
	public static double placeHeight(net.minecraft.block.BlockState state) {
		return dev.poxshapes.PlaceHint.plan(state).hitY;
	}

	/**
	 * The block state a shown plan wants at a place, whatever stands there now (null: no plan block there, or not a
	 * real block, or outside the shown layers). Since PoxShapes 1.50.0.
	 */
	public static net.minecraft.block.BlockState plannedAt(int x, int y, int z) {
		return dev.poxshapes.PickBlock.plannedAt(x, y, z);
	}

	/** Tells PoxShapes a block is about to be placed here for its plan (counts it for the build statistics). */
	public static void placing(int x, int y, int z) {
		dev.poxshapes.BuildWatch.expect(x, y, z);
	}
}
