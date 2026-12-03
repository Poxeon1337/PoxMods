package dev.pox.poxjournal.book;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.text.Style;
import net.minecraft.util.Identifier;

import java.util.HashSet;
import java.util.Set;

/**
 * Look of the book (setting "Look"): PAINTED = drawn leather and handmade paper with book fonts, smooth filtering;
 * PIXEL = the same pictures made small, sharp pixels and the Minecraft font. Both use the same layout and animations.
 */
public enum Theme {
	PAINTED("painted", "Painted leather", true),
	PIXEL("pixel", "Pixel", false);

	public final String folder, label;
	/** Smooth (bilinear) texture filtering. */
	public final boolean smooth;

	Theme(String folder, String label, boolean smooth) {
		this.folder = folder;
		this.label = label;
		this.smooth = smooth;
	}

	public static Theme of(String name) {
		try {
			return valueOf(name);
		} catch (Exception e) {
			return PAINTED;
		}
	}

	private static final Set<Identifier> FILTERED = new HashSet<>();

	/** Texture of this theme; on first use its filtering is set (smooth for the painted look). */
	public Identifier tex(String name) {
		Identifier id = Identifier.of("poxjournal", "textures/book/" + folder + "/" + name + ".png");
		if (smooth && FILTERED.add(id)) {
			AbstractTexture t = MinecraftClient.getInstance().getTextureManager().getTexture(id);
			t.setFilter(true, false);
		}
		return id;
	}

	// ------------------------------------------------------------------ fonts

	private static Style font(String name) {
		return Style.EMPTY.withFont(Identifier.of("poxjournal", name));
	}

	public Style body() {
		return this == PIXEL ? Style.EMPTY : font("book");
	}

	public Style italic() {
		return this == PIXEL ? Style.EMPTY.withItalic(true) : font("italic");
	}

	public Style title() {
		return this == PIXEL ? Style.EMPTY : font("title");
	}

	public Style small() {
		return this == PIXEL ? Style.EMPTY : font("small");
	}

	public Style hand() {
		return this == PIXEL ? Style.EMPTY : font("hand");
	}

	/** Scale of the title font (the pixel look draws the normal font bigger). */
	public float titleScale() {
		return this == PIXEL ? 2f : 1f;
	}

	/** Scale of small text (the pixel font is not made smaller: it would be unreadable). */
	public float smallScale() {
		return 1f;
	}

	// ------------------------------------------------------------------ ink colours

	/** Setting "stronger ink": darker writing on lighter paper. */
	public static boolean strong;

	private static int deep(int c, float f) {
		if (!strong) return c;
		int r = (int) ((c >> 16 & 255) * f), g = (int) ((c >> 8 & 255) * f), b = (int) ((c & 255) * f);
		return (c & 0xFF000000) | (r << 16) | (g << 8) | b;
	}

	public int ink() {
		return deep(this == PIXEL ? 0xFF3F2A14 : 0xFF3B2716, 0.45f);
	}

	public int faded() {
		return deep(this == PIXEL ? 0xFF8A6F45 : 0xFF7A5F42, 0.62f);
	}

	public int blueInk() {
		return deep(this == PIXEL ? 0xFF2D3F78 : 0xFF2F3F6B, 0.7f);
	}

	public int redInk() {
		return deep(this == PIXEL ? 0xFF8F2A1E : 0xFF7A1F1A, 0.8f);
	}

	/** Ink of an own note by its colour name ("" = blue). */
	public int noteInk(String name) {
		return switch (name == null ? "" : name) {
			case "black" -> ink();
			case "red" -> redInk();
			case "green" -> deep(0xFF2F5130, 0.75f);
			case "pencil" -> deep(0xFF6B655C, 0.7f);
			default -> blueInk();
		};
	}

	public int gold() {
		return this == PIXEL ? 0xFFD9B060 : 0xFFC9A052;
	}
}
