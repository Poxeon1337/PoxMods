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
}
