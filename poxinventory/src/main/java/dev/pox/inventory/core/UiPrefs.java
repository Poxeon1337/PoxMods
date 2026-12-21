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

	/**
	 * Look of the settings windows (PoxUi.LOOK_*) for all public Pox mods, and the mods with their own look
	 * ("modid=1,..."); kept in config/poxmods-ui.properties, which every public Pox mod reads at start.
	 */
	public static int uiSettingsLook = 0;
	public static String uiSettingsLooks = "";
	private static final java.nio.file.Path FILE = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("poxmods-ui.properties");

	private static long stamp = Long.MIN_VALUE;

	static {
		refreshLooks();
	}

	/** Reads the file again when another public Pox mod (e.g. PoxHub's settings) wrote it since; PoxUi calls this. */
	public static void refreshLooks() {
		try {
			long m = java.nio.file.Files.exists(FILE) ? java.nio.file.Files.getLastModifiedTime(FILE).toMillis() : 0;
			if (m == stamp) return;
			stamp = m;
			if (m == 0) return;
			java.util.Properties p = new java.util.Properties();
			try (java.io.Reader r = java.nio.file.Files.newBufferedReader(FILE)) {
				p.load(r);
			}
			uiSettingsLook = Integer.parseInt(p.getProperty("settingsLook", "0").trim());
			uiSettingsLooks = p.getProperty("settingsLooks", "").trim();
		} catch (Exception e) {
			LOG.warn("could not read " + FILE + ": " + e);
		}
	}

	public static void save() {
		try {
			java.util.Properties p = new java.util.Properties();
			p.setProperty("settingsLook", String.valueOf(uiSettingsLook));
			p.setProperty("settingsLooks", uiSettingsLooks == null ? "" : uiSettingsLooks);
			try (java.io.Writer w = java.nio.file.Files.newBufferedWriter(FILE)) {
				p.store(w, "Pox mods: look of the settings windows");
			}
			stamp = java.nio.file.Files.getLastModifiedTime(FILE).toMillis();
		} catch (Exception e) {
			LOG.warn("could not write " + FILE + ": " + e);
		}
	}
}
