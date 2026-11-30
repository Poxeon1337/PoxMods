package dev.pox.inventory;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Optional support for PoxHotbar (read through reflection, no hard dependency):
 * where its hotbar slots are, so lock markers sit on them.
 */
public final class PoxHotbarCompat {
	private PoxHotbarCompat() {}

	private static boolean checked, present;
	private static Method active;
	private static Field style, scale;
	private static boolean art;

	private static void init() {
		if (checked) return;
		checked = true;
		// PoxHud is the renamed PoxHotbar (same classes)
		if (!FabricLoader.getInstance().isModLoaded("poxhotbar") && !FabricLoader.getInstance().isModLoaded("poxhud")) return;
		try {
			Class<?> hud = Class.forName("dev.pox.poxhotbar.PoxHud");
			Class<?> cfg = Class.forName("dev.pox.poxhotbar.Config");
			active = hud.getMethod("active");
			style = cfg.getField("style");
			scale = cfg.getField("scale");
			present = true;
		} catch (Throwable t) {
			PoxInventoryClient.LOG.warn("[PoxInventory] PoxHotbar found but not readable: " + t);
		}
	}

	/** @return {scale, unused, slot row y relative to the screen bottom} while PoxHotbar draws the hotbar, else null */
	public static float[] layout() {
		init();
		if (!present) return null;
		try {
			if (!(Boolean) active.invoke(null)) return null;
			art = style.getInt(null) >= 2; // picture styles use a slightly different layout
			float sc = (float) scale.getDouble(null);
			return new float[] {sc <= 0 ? 1f : sc, 0, art ? -46 : -37};
		} catch (Throwable t) {
			present = false;
			return null;
		}
	}

	/** X of hotbar slot i relative to the screen centre (4 slots left of the heart, 5 right). */
	public static int slotX(int i) {
		if (art) return i < 4 ? -118 + i * 22 : 32 + (i - 4) * 22;
		return i < 4 ? -110 + i * 22 : 24 + (i - 4) * 22;
	}
}
