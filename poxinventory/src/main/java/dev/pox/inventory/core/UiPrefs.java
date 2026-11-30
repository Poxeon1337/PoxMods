package dev.pox.inventory.core;

/** UI choices of the Pox mods (shared by all of them, so they look and sound alike). */
public final class UiPrefs {
	private UiPrefs() {}

	public static boolean uiAnimations = true;
	public static boolean uiEasterEggs = true;
	public static int uiClickSound = 0, uiHoverSound = 0;
	public static PoxBackdrop.Mode backdrop = PoxBackdrop.Mode.CLEAR;
	public static int backdropDim = 30, backdropBlur = 5, popupDim = 45;
	static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("poxinventory");
}
