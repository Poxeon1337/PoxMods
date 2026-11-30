package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.ui.*;
import net.minecraft.client.MinecraftClient;

/**
 * "Dex" button for the title bars: opens Pokedex, MoveDex, AbilityDex, ItemDex and the damage calculator from
 * everywhere (one button instead of five). Each tool goes back to the screen it was opened from.
 */
public final class DexMenu {
	private DexMenu() {}

	public static final String LABEL = "Dex";

	public static int width() { return Gfx.width(LABEL) + 26; }

	/** Adds the button at the right end of the title bar. */
	public static Button add(KScreen screen, Container root, int width) {
		return addAt(screen, root, width - 8 - width(), width);
	}

	public static Button addAt(KScreen screen, Container root, int x, int screenWidth) {
		Button b = root.add(new Button(LABEL, null).withIcon(Icon.ARROW_DOWN));
		b.action = () -> open(screen, Math.min(x, screenWidth - 170), 22);
		b.tip("Pokedex, MoveDex, AbilityDex, ItemDex, PlushDex, damage calculator");
		b.bounds(x, 3, width(), 18);
		return b;
	}

	public static void open(KScreen from, int x, int y) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Menu m = new Menu(x, y);
		m.item("Pokedex", "every Pokemon and form", () -> mc.setScreen(new PokedexScreen(from)));
		m.item("MoveDex", "moves and who learns them", () -> mc.setScreen(new MoveDexScreen(from, "")));
		m.item("AbilityDex", "abilities and who has them", () -> mc.setScreen(new InfoDexScreen(from, InfoDexScreen.Kind.ABILITY, "")));
		m.item("ItemDex", "items, Mega Stones, Z-Crystals", () -> mc.setScreen(new InfoDexScreen(from, InfoDexScreen.Kind.ITEM, "")));
		m.item("PlushDex", "the server's plushies by name", () -> mc.setScreen(new PlushDexScreen(from)));
		m.item("Damage calculator", "two sets against each other", () -> mc.setScreen(new CalcScreen(from)));
		from.openPopup(m);
	}
}
