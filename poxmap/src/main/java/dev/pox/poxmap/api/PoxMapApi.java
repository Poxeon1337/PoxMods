package dev.pox.poxmap.api;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PoxMap's API for add-ons (since PoxMap 1.4.0). Only ever grows: methods are never removed or changed.
 * <p>
 * <b>Full detail</b>: by itself PoxMap records only what can be seen from outside (the surface, roofs and the ground
 * under them where the gap is open, cave walls you saw). An add-on may ask for everything the client has loaded: every
 * floor below every roof and the cave layer from all open block faces of the loaded chunks. The player can still turn
 * it off in PoxMap's settings.
 */
public final class PoxMapApi {
	private PoxMapApi() {}

	private static final Map<String, String> fullDetail = new ConcurrentHashMap<>();
	/** Grows when the requests change (PoxMap re-reads the loaded chunks then). */
	public static volatile int version;

	/**
	 * Asks for (or stops asking for) full detail.
	 *
	 * @param modId the asking mod's id
	 * @param name  shown in PoxMap's settings ("Full detail from &lt;name&gt;")
	 */
	public static void setFullDetail(String modId, String name, boolean on) {
		if (on) fullDetail.put(modId, name == null ? modId : name);
		else fullDetail.remove(modId);
		version++;
	}

	/** True when an add-on asked for full detail (PoxMap's own setting decides whether it is used). */
	public static boolean fullDetailRequested() {
		return !fullDetail.isEmpty();
	}

	/** Names of the add-ons that asked (for the settings). */
	public static String fullDetailBy() {
		return String.join(", ", fullDetail.values());
	}
}
