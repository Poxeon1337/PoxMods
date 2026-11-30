package dev.pox.poxkeyatlas.core;

import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Data the Pox mods share with each other without a shared library: Fabric Loader's object share holds one object per
 * key, made by whichever mod asks first. Only Java and Minecraft types go in, so every mod's own copy can read them.
 */
public final class Share {
	private Share() {}

	@SuppressWarnings("unchecked")
	public static <T> T get(String key, Supplier<T> make) {
		var share = FabricLoader.getInstance().getObjectShare();
		Object have = share.get(key);
		if (have == null) {
			T made = make.get();
			have = share.putIfAbsent(key, made);
			if (have == null) return made;
		}
		return (T) have;
	}
}
