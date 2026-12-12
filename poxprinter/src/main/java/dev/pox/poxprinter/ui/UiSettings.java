package dev.pox.poxprinter.ui;

/**
 * Global settings of the PoxUI toolkit. Set MOD_ID and ICON_ATLAS once in the client initializer
 * and bind the booleans to your mod's config.
 */
public final class UiSettings {
	private UiSettings() {}

	/** Namespace used for the dynamic textures (must be your mod id). */
	public static String MOD_ID = "poxui";
	/** Class path of the icon atlas made by draw_icons.py. */
	public static String ICON_ATLAS = "/assets/poxui/textures/gui/icons.png";

	public static boolean tooltips = true;
	public static boolean sounds = true;
	public static boolean hoverSounds = true;
	/** Keys sinking, cracks, lever swing, tooltip fade (PoxUI 2026-11). */
	public static boolean animations = true;
}
