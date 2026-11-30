package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.ui.Gfx;
import dev.pox.poxbattle.ui.Theme;
import net.minecraft.client.gui.DrawContext;

import java.util.List;
import java.util.Map;

/** Small type labels in the type's colour ("Fire", "Water" ...). */
public final class TypeChips {
	private TypeChips() {}

	public static final Map<String, Integer> COLORS = Map.ofEntries(
		Map.entry("Normal", 0xFFA8A77A), Map.entry("Fire", 0xFFEE8130), Map.entry("Water", 0xFF6390F0), Map.entry("Electric", 0xFFF7D02C),
		Map.entry("Grass", 0xFF7AC74C), Map.entry("Ice", 0xFF96D9D6), Map.entry("Fighting", 0xFFC22E28), Map.entry("Poison", 0xFFA33EA1),
		Map.entry("Ground", 0xFFE2BF65), Map.entry("Flying", 0xFFA98FF3), Map.entry("Psychic", 0xFFF95587), Map.entry("Bug", 0xFFA6B91A),
		Map.entry("Rock", 0xFFB6A136), Map.entry("Ghost", 0xFF735797), Map.entry("Dragon", 0xFF6F35FC), Map.entry("Dark", 0xFF8C7A6E),
		Map.entry("Steel", 0xFFB7B7CE), Map.entry("Fairy", 0xFFD685AD), Map.entry("Stellar", 0xFF40B5A5));

	public static int width(List<String> types, boolean shortNames) {
		int w = 0;
		for (String t : types) w += Gfx.width(label(t, shortNames)) + 8 + 3;
		return Math.max(0, w - 3);
	}

	static String label(String t, boolean shortNames) { return shortNames && t.length() > 3 ? t.substring(0, 3) : t; }

	/** Draws the chips from (x, y) to the right, 10 px high; returns the width used. */
	public static int draw(DrawContext g, List<String> types, int x, int y, boolean shortNames) {
		int tx = x;
		for (String t : types) {
			String l = label(t, shortNames);
			int c = COLORS.getOrDefault(t, Theme.TEXT_DIM);
			int tw = Gfx.width(l) + 8;
			Gfx.box(g, tx, y, tw, 10, Theme.light() ? dev.pox.poxbattle.ui.Col.shade(c, 0.85f) : (c & 0x00FFFFFF) | 0x55000000, c);
			Gfx.text(g, l, tx + 4, y + 1, Theme.ON_COLOR);
			tx += tw + 3;
		}
		return tx - x;
	}

	/** Draws the chips so that they end at x (right aligned); returns the left edge. */
	public static int drawRight(DrawContext g, List<String> types, int x, int y, boolean shortNames) {
		int w = width(types, shortNames);
		draw(g, types, x - w, y, shortNames);
		return x - w;
	}
}
