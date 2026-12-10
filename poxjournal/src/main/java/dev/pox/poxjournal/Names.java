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
		String m = clean(message);
		// everything a server puts before the name (ranks, tags, icons) goes, then the name itself
		if (player != null && !player.isEmpty()) {
			int at = m.indexOf(player + " ");
			if (at >= 0 && at <= 40) m = m.substring(at + player.length() + 1);
		}
		m = m.trim();
		if (m.isEmpty()) return "Died";
		return m.substring(0, 1).toUpperCase(Locale.ROOT) + m.substring(1);
	}

	/**
	 * Text without what servers add for looks: colour codes, the icon and badge letters of server fonts (private use
	 * characters) and the spaces left over.
	 */
	public static String clean(String s) {
		if (s == null) return "";
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == '\u00A7') {
				if (i < s.length()) i++; // the code letter after it
				continue;
			}
			int type = Character.getType(cp);
			if (type == Character.PRIVATE_USE || type == Character.UNASSIGNED || type == Character.SURROGATE || type == Character.CONTROL && cp != '\n') continue;
			b.appendCodePoint(cp);
		}
		return b.toString().replaceAll("[\\s\\u00A0]+", " ").replaceAll("^[^\\p{L}\\p{N}]+", "").trim();
	}
}
