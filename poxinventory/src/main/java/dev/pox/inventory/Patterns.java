package dev.pox.inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * Item filters typed by the player, separated by commas:
 * "minecraft:dirt" or "dirt" (item ID), "*_ore" / "raw_*" (wildcards), "@create" (all items of a mod),
 * "\"oak log\"" (part of the item name).
 */
public final class Patterns {
	private final List<String> parts = new ArrayList<>();
	private final String source;

	public Patterns(String text) {
		this.source = text == null ? "" : text;
		for (String p : source.split(",")) {
			String t = p.trim().toLowerCase();
			if (!t.isEmpty()) parts.add(t);
		}
	}

	public boolean isEmpty() {
		return parts.isEmpty();
	}

	public String source() {
		return source;
	}

	public boolean matches(String id, String name) {
		String lname = name == null ? "" : name.toLowerCase();
		int c = id.indexOf(':');
		String ns = c > 0 ? id.substring(0, c) : "minecraft", path = c > 0 ? id.substring(c + 1) : id;
		for (String p : parts) {
			if (p.startsWith("@")) {
				if (ns.equals(p.substring(1))) return true;
			} else if (p.startsWith("\"")) {
				String q = p.replace("\"", "");
				if (!q.isEmpty() && lname.contains(q)) return true;
			} else if (p.contains("*")) {
				String pat = p.contains(":") ? p : "*:" + p;
				if (glob(pat, ns + ":" + path)) return true;
			} else {
				String full = p.contains(":") ? p : "minecraft:" + p;
				if (full.equals(id)) return true;
			}
		}
		return false;
	}

	private static boolean glob(String pattern, String text) {
		StringBuilder re = new StringBuilder();
		for (char ch : pattern.toCharArray()) {
			if (ch == '*') re.append(".*");
			else if ("\\.[]{}()+-?^$|".indexOf(ch) >= 0) re.append('\\').append(ch);
			else re.append(ch);
		}
		return text.matches(re.toString());
	}
}
