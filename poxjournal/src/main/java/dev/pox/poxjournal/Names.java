package dev.pox.poxjournal;

import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.Locale;

/** Readable names for dimensions, biomes and death messages. */
public final class Names {
	private Names() {}

	public static String dimension(String id) {
		if (id == null) return "";
		return switch (id) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "The Nether";
			case "minecraft:the_end" -> "The End";
			default -> pretty(id);
		};
	}

	/** Biome name as the game translates it ("Cherry Grove"), else from the id. */
	public static String biome(String id) {
		Identifier i = Identifier.tryParse(id);
		if (i == null) return pretty(id);
		String key = "biome." + i.getNamespace() + "." + i.getPath();
		String t = Text.translatable(key).getString();
		return t.equals(key) ? pretty(id) : t;
	}

	/** "minecraft:dark_forest" -> "Dark Forest". */
	public static String pretty(String id) {
		String p = id == null ? "" : id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		p = p.substring(p.lastIndexOf('/') + 1);
		StringBuilder b = new StringBuilder();
		for (String w : p.split("_")) {
			if (w.isEmpty()) continue;
			if (b.length() > 0) b.append(' ');
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return b.toString();
	}

	/** "Benny was slain by Zombie" -> "Slain by Zombie" (the player's own name in front is left out). */
	public static String deathTitle(String message, String player) {
		String m = message == null ? "" : message.trim();
		if (player != null && !player.isEmpty() && m.startsWith(player + " ")) m = m.substring(player.length() + 1);
		if (m.isEmpty()) return "Died";
		return m.substring(0, 1).toUpperCase(Locale.ROOT) + m.substring(1);
	}
}
