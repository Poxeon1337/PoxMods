package dev.pox.poxbattle.render;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Textures of held items: a Showdown item name ("Choice Band", "Charizardite X") is looked up as a Minecraft item
 * ("cobblemon:choice_band", "cobblemon:charizardite_x"; Delta's items are in the cobblemon namespace too).
 * Items without a Minecraft item get no icon.
 */
public final class ItemIcons {
	private ItemIcons() {}

	private static final String[] NAMESPACES = {"cobblemon", "delta", "minecraft"};
	private static final Map<String, ItemStack> CACHE = new HashMap<>();

	public static String path(String name) {
		return name.toLowerCase(Locale.ROOT).replace("'", "").replace(".", "").replace("é", "e")
			.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
	}

	/** The item for a Showdown item name, or ItemStack.EMPTY. */
	public static ItemStack stack(String name) {
		if (name == null || name.isEmpty()) return ItemStack.EMPTY;
		return CACHE.computeIfAbsent(name, n -> {
			String p = path(n);
			if (p.isEmpty()) return ItemStack.EMPTY;
			for (String ns : NAMESPACES) {
				try {
					Identifier id = Identifier.of(ns, p);
					if (Registries.ITEM.containsId(id)) {
						Item it = Registries.ITEM.get(id);
						if (it != Items.AIR) return new ItemStack(it);
					}
				} catch (Exception ignored) {}
			}
			return ItemStack.EMPTY;
		});
	}

	public static boolean has(String name) { return !stack(name).isEmpty(); }

	/** Draws the item at (x, y) size x size (16 = normal). Returns false when there is no texture. */
	public static boolean draw(DrawContext g, String name, int x, int y, int size) {
		ItemStack s = stack(name);
		if (s.isEmpty()) return false;
		g.getMatrices().push();
		g.getMatrices().translate(x, y, 0);
		float k = size / 16f;
		g.getMatrices().scale(k, k, 1);
		g.drawItem(s, 0, 0);
		g.getMatrices().pop();
		return true;
	}
}
