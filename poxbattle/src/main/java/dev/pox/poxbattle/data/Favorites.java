package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.PoxBattle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Starred Pokemon, moves, abilities and items (favorites.json); the dexes can show only these. */
public final class Favorites {
	public static final String POKEMON = "pokemon", MOVE = "move", ABILITY = "ability", ITEM = "item";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, Set<String>> data;

	private static Path file() { return PoxBattle.dir().resolve("favorites.json"); }

	@SuppressWarnings("unchecked")
	private static synchronized Map<String, Set<String>> data() {
		if (data != null) return data;
		data = new HashMap<>();
		try {
			if (Files.exists(file())) {
				Map<String, List<String>> m = GSON.fromJson(Files.readString(file()), Map.class);
				if (m != null) m.forEach((k, v) -> data.put(k, new TreeSet<>(v)));
			}
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not read the favourites ({})", e.toString());
		}
		return data;
	}

	public static boolean has(String kind, String name) { return data().getOrDefault(kind, Set.of()).contains(Data.toId(name)); }

	public static int count(String kind) { return data().getOrDefault(kind, Set.of()).size(); }

	public static synchronized void toggle(String kind, String name) {
		Set<String> s = data().computeIfAbsent(kind, k -> new TreeSet<>());
		String id = Data.toId(name);
		if (!s.remove(id)) s.add(id);
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the favourites ({})", e.toString());
		}
	}
}
