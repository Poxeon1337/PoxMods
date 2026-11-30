package dev.pox.inventory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Locked player inventory slots, stored per world / server in config/poxinventory/locks.json. */
public final class LockManager {
	private LockManager() {}

	private static final Map<String, TreeSet<Integer>> all = new LinkedHashMap<>();
	private static boolean loaded;
	private static String cachedKey;
	private static TreeSet<Integer> current = new TreeSet<>();

	private static Path file() {
		return Config.dir().resolve("locks.json");
	}

	@SuppressWarnings("unchecked")
	private static void ensureLoaded() {
		if (loaded) return;
		loaded = true;
		try {
			if (Files.exists(file())) {
				Map<String, Object> m = (Map<String, Object>) Json.parse(Files.readString(file(), StandardCharsets.UTF_8));
				for (Map.Entry<String, Object> e : m.entrySet()) {
					TreeSet<Integer> set = new TreeSet<>();
					if (e.getValue() instanceof List<?> l) for (Object o : l) if (o instanceof Number n) set.add(n.intValue());
					all.put(e.getKey(), set);
				}
			}
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not read locks: " + e);
		}
	}

	private static void save() {
		Map<String, Object> m = new LinkedHashMap<>();
		for (Map.Entry<String, TreeSet<Integer>> e : all.entrySet()) {
			if (!e.getValue().isEmpty()) m.put(e.getKey(), new ArrayList<>(e.getValue()));
		}
		try {
			Files.createDirectories(Config.dir());
			Files.writeString(file(), Json.write(m), StandardCharsets.UTF_8);
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not save locks: " + e);
		}
	}

	/** Re-reads the world key; call when joining a world. */
	public static void refresh() {
		ensureLoaded();
		cachedKey = WorldKey.current();
		current = cachedKey == null ? new TreeSet<>() : all.computeIfAbsent(cachedKey, k -> new TreeSet<>());
	}

	private static TreeSet<Integer> set() {
		if (cachedKey == null) refresh();
		return current;
	}

	public static boolean isLocked(int playerIndex) {
		return Config.lockEnabled && playerIndex >= 0 && set().contains(playerIndex);
	}

	public static boolean anyLocked() {
		return Config.lockEnabled && !set().isEmpty();
	}

	/** @return true if the slot is locked now */
	public static boolean toggle(int playerIndex) {
		if (playerIndex < 0) return false;
		TreeSet<Integer> s = set();
		boolean locked = !s.remove(playerIndex);
		if (locked) s.add(playerIndex);
		save();
		return locked;
	}

	public static void clearWorld() {
		set().clear();
		save();
	}

	public static int count() {
		return set().size();
	}

	public static void onLeave() {
		cachedKey = null;
		current = new TreeSet<>();
	}
}
