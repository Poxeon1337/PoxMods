package dev.pox.poxmap.scroll;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.text.Style;
import net.minecraft.util.Identifier;

import java.util.HashSet;
import java.util.Set;

/**
 * Look of the map scroll (owner 2026-11-29: exception from PoxUI for the map window, like PoxJournal): PAINTED = drawn
 * parchment, wood and brass with old book fonts, smooth filtering; PIXEL = the same pictures made small, sharp pixels and
 * the Minecraft font. Both use the same layout and animations.
 */
public enum Look {
	PAINTED("painted", "Painted scroll", true),
	PIXEL("pixel", "Pixel scroll", false);

	public final String folder, label;
	public final boolean smooth;

	Look(String folder, String label, boolean smooth) {
		this.folder = folder;
		this.label = label;
		this.smooth = smooth;
	}

	private static final Set<Identifier> FILTERED = new HashSet<>();

	public Identifier tex(String name) {
		Identifier id = Identifier.of("poxmap", "textures/scroll/" + folder + "/" + name + ".png");
		if (FILTERED.add(id)) {
			AbstractTexture t = MinecraftClient.getInstance().getTextureManager().getTexture(id);
			t.setFilter(smooth, false);
		}
		return id;
	}

	private static Style font(String name) {
		return Style.EMPTY.withFont(Identifier.of("poxmap", name));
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

	public float titleScale() {
		return this == PIXEL ? 1.5f : 1f;
	}

	public int ink() {
		return this == PIXEL ? 0xFF3F2A14 : 0xFF3B2716;
	}

	public int faded() {
		return this == PIXEL ? 0xFF8A6F45 : 0xFF7A5F42;
	}

	public int redInk() {
		return this == PIXEL ? 0xFF8F2A1E : 0xFF7A1F1A;
	}
}
