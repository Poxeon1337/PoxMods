package dev.pox.poxmap.data;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Block ids of one map (index -> "minecraft:grass_block"), stored as palette.txt beside the region files. */
public final class Palette {
	private final List<String> ids = new ArrayList<>();
	private final Map<String, Integer> index = new HashMap<>();
	private boolean dirty;

	public synchronized short id(String blockId) {
		Integer i = index.get(blockId);
		if (i != null) return (short) (int) i;
		if (ids.size() >= Short.MAX_VALUE) return 0;
		ids.add(blockId);
		index.put(blockId, ids.size() - 1);
		dirty = true;
		return (short) (ids.size() - 1);
	}

	public synchronized String name(int i) {
		return i >= 0 && i < ids.size() ? ids.get(i) : "minecraft:air";
	}

	public synchronized int size() {
		return ids.size();
	}

	synchronized void load(Path file) {
		ids.clear();
		index.clear();
		try {
			if (Files.exists(file)) for (String l : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				if (l.isBlank()) continue;
				index.put(l.trim(), ids.size());
				ids.add(l.trim());
			}
		} catch (Exception e) {
			dev.pox.poxmap.PoxMap.LOG.warn("[PoxMap] palette could not be read: " + e);
		}
		if (ids.isEmpty()) { ids.add("minecraft:air"); index.put("minecraft:air", 0); }
		dirty = false;
	}

	synchronized void saveIfDirty(Path file) {
		if (!dirty) return;
		try {
			Files.createDirectories(file.getParent());
			Files.write(file, ids, StandardCharsets.UTF_8);
			dirty = false;
		} catch (Exception e) {
			dev.pox.poxmap.PoxMap.LOG.warn("[PoxMap] palette could not be saved: " + e);
		}
	}
}
