package dev.pox.inventory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

/**
 * Own text notes on items (e.g. "price 500 each", "keep for Benny"): shown in the tooltip and found by the storage
 * search. One note per item id + name, the same in every world. Stored in config/poxinventory/notes.json.
 */
public final class ItemNotes {
	private ItemNotes() {}

	private static Map<String, String> notes;

	private static Path file() {
		return Config.dir().resolve("notes.json");
	}

	@SuppressWarnings("unchecked")
	private static Map<String, String> notes() {
		if (notes == null) {
			notes = new LinkedHashMap<>();
			try {
				Path f = file();
				if (Files.exists(f)) {
					Object o = Json.parse(Files.readString(f, StandardCharsets.UTF_8));
					if (o instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet())
						if (e.getValue() instanceof String s && !s.isBlank()) notes.put(String.valueOf(e.getKey()), s);
				}
			} catch (Exception ignored) {
			}
		}
		return notes;
	}

	private static void save() {
		try {
			Files.createDirectories(Config.dir());
			Files.writeString(file(), Json.write(notes()), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	static String key(String id, String name) {
		return id + "|" + name;
	}

	static String key(ItemStack st) {
		return key(String.valueOf(Registries.ITEM.getId(st.getItem())), st.getName().getString());
	}

	public static String get(String id, String name) {
		return notes().get(key(id, name));
	}

	public static String get(ItemStack st) {
		return st == null || st.isEmpty() ? null : notes().get(key(st));
	}

	public static void set(ItemStack st, String text) {
		set(String.valueOf(Registries.ITEM.getId(st.getItem())), st.getName().getString(), text);
	}

	public static void set(String id, String name, String text) {
		String k = key(id, name);
		if (text == null || text.isBlank()) notes().remove(k);
		else notes().put(k, text.trim());
		save();
	}

	/** Tooltip lines: the note in gold, long notes wrapped. */
	public static void tooltip(ItemStack stack, List<Text> lines) {
		if (!Config.itemNotes) return;
		String n = get(stack);
		if (n == null) return;
		String rest = n;
		boolean first = true;
		while (!rest.isEmpty()) {
			int cut = rest.length() <= 40 ? rest.length() : Math.max(rest.lastIndexOf(' ', 40), 20);
			String part = rest.substring(0, cut).trim();
			rest = rest.substring(cut).trim();
			lines.add(Text.literal((first ? "✎ " : "  ") + part).withColor(0xFFD54F));
			first = false;
		}
	}
}
