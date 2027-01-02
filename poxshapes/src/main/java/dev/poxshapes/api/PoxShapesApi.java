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

	// ------------------------------------------------------------------ marked area (since PoxShapes 1.52.0)

	/** The area marked with the corners A and B: {x1, y1, z1, x2, y2, z2} (smallest corner first), null when not marked. */
	public static int[] markedArea() {
		return dev.poxshapes.Plans.markedArea();
	}

	/** Marks an area (both corners included), as if the player had marked it; null takes the marks away. */
	public static void markArea(int[] box) {
		dev.poxshapes.Plans.markArea(box);
	}

	/** Opens the live editor with its area tool (click two corners, push the walls); closing it goes back to {@code parent}. */
	public static void openAreaTool(net.minecraft.client.gui.screen.Screen parent) {
		dev.poxshapes.ui.LiveEditorScreen.openAreaTool(parent);
	}

	/** What another mod can do with the marked area: the name typed for it ("" when empty) and {x1, y1, z1, x2, y2, z2}. */
	public interface AreaAction {
		void run(String name, int[] box);
	}

	/** One button other mods have added to the area tool. */
	public record AreaButton(String label, String tip, AreaAction action) {}

	private static final java.util.List<AreaButton> AREA_BUTTONS = new java.util.concurrent.CopyOnWriteArrayList<>();

	/**
	 * Adds a button to the live editor's area tool. It can be pressed when both corners are marked; the editor closes
	 * first, then the action runs. Since PoxShapes 1.53.0.
	 */
	public static void addAreaAction(String label, String tip, AreaAction action) {
		if (label != null && action != null) AREA_BUTTONS.add(new AreaButton(label, tip == null ? "" : tip, action));
	}

	/** The buttons added with {@link #addAreaAction}. */
	public static java.util.List<AreaButton> areaActions() {
		return java.util.List.copyOf(AREA_BUTTONS);
	}

	// ------------------------------------------------------------------ block mixes (since PoxShapes 1.52.0)

	/**
	 * Blocks with weights and a pattern (index into {@link #mixPatterns()}), as in PoxShapes' block palettes.
	 * Block ids without states, weights 0..100.
	 */
	public record Mix(java.util.List<String> blocks, java.util.List<Integer> weights, int pattern) {}

	/** Which block of a mix belongs to a place: always the same one for the same place. May be asked on any thread. */
	public interface MixPicker {
		int pick(int x, int y, int z);
	}

	/** Names of the patterns a mix can have ("Random mix", "Patches", gradients ...). */
	public static java.util.List<String> mixPatterns() {
		return java.util.List.of(dev.poxshapes.Palettes.PATTERNS);
	}

	/** The player's own block palettes, then the ready-made ones: name -> mix. */
	public static java.util.Map<String, Mix> mixes() {
		return dev.poxshapes.Plans.mixes();
	}

	/** A mix written out in one line, and read back ({@link #readMix}). Null when no block has a weight. */
	public static String writeMix(Mix mix) {
		return dev.poxshapes.Plans.write(mix);
	}

	public static Mix readMix(String text) {
		return dev.poxshapes.Plans.read(text);
	}

	/**
	 * Spreads a mix over an area.
	 *
	 * @param box  {x1, y1, z1, x2, y2, z2}, for the gradients
	 * @param seed another number gives another spread
	 */
	public static MixPicker mixPicker(Mix mix, int[] box, long seed) {
		return dev.poxshapes.Plans.picker(mix, box, seed);
	}

	// ------------------------------------------------------------------ making plans (since PoxShapes 1.52.0)

	/**
	 * Saves blocks as a blueprint (an older one with this name is replaced, its versions are kept) and shows it as a plan.
	 *
	 * Spots with air (since PoxShapes 1.53.0) mean "nothing may stand here": blocks that still stand there show red, the
	 * plan is only done when they are gone.
	 *
	 * @param inPlace true: exactly at the blocks' own coordinates (what stands there and is another block shows red);
	 *                false: at the player's place, selected, so it can be moved
	 * @return null when it worked, else what went wrong (English, for the player)
	 */
	public static String showPlan(String name, java.util.List<Spot> blocks, boolean inPlace) {
		return dev.poxshapes.Plans.show(name, blocks, inPlace);
	}

	// ------------------------------------------------------------------ the live editor in another window (since PoxShapes 1.60.0)

	/**
	 * The live editor's tools for a world another mod shows in a window of its own: shapes, blueprints and paths that can be
	 * moved about before they become blocks, area and terrain tools. The player's own plans are not touched and not shown there.
	 * Call {@link SpaceEditor#close} when the window closes. Client thread only.
	 */
	public static SpaceEditor openSpace(SpaceHost host) {
		return dev.poxshapes.ui.LiveEditorScreen.inSpace(host);
	}
}
