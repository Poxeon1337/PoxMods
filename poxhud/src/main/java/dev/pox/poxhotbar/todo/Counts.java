package dev.pox.poxhotbar.todo;

import dev.pox.poxhotbar.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import dev.pox.poxhotbar.core.PoxStorage;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How many of an item the player has: in the inventory (main, offhand) and, when a Pox mod remembers chests
 * ({@link PoxStorage}, e.g. PoxInventory) and the setting is on, in the remembered containers. Rebuilt at most twice
 * a second (chests every 2 seconds).
 */
public final class Counts {
	private Counts() {}

	private static final Map<String, Integer> INV = new HashMap<>(), CHESTS = new HashMap<>();
	private static long invAt, chestAt;

	private static void refresh() {
		long now = System.currentTimeMillis();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (now - invAt > 500) {
			invAt = now;
			INV.clear();
			if (mc.player != null) {
				PlayerInventory inv = mc.player.getInventory();
				for (ItemStack st : inv.main) add(INV, st);
				for (ItemStack st : inv.offHand) add(INV, st);
				ItemStack cursor = mc.player.currentScreenHandler == null ? ItemStack.EMPTY : mc.player.currentScreenHandler.getCursorStack();
				add(INV, cursor);
			}
		}
		if (now - chestAt > 2000) {
			chestAt = now;
			CHESTS.clear();
			if (Config.todoChests && PoxStorage.available()) {
				for (PoxStorage.Container c : PoxStorage.containers())
					for (Map.Entry<String, Integer> e : c.items().entrySet()) CHESTS.merge(e.getKey(), e.getValue(), Integer::sum);
			}
		}
	}

	private static void add(Map<String, Integer> m, ItemStack st) {
		if (st == null || st.isEmpty()) return;
		m.merge(Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), Integer::sum);
	}

	/** Forget the cache (after the inventory changed in a test, or the setting changed). */
	public static void invalidate() {
		invAt = chestAt = 0;
	}

	public static int inventory(String id) {
		refresh();
		return INV.getOrDefault(id, 0);
	}

	public static int chests(String id) {
		refresh();
		return CHESTS.getOrDefault(id, 0);
	}

	public static int inventory(List<String> any) {
		int n = 0;
		for (String id : any) n += inventory(id);
		return n;
	}

	public static int chests(List<String> any) {
		int n = 0;
		for (String id : any) n += chests(id);
		return n;
	}

	/** True when chest contents are counted (setting on and a mod provides them). */
	public static boolean chestsCounted() {
		return Config.todoChests && PoxStorage.available();
	}

	/** "256 (4 st)" style amount for bigger numbers. */
	public static String stacks(int n) {
		if (n < 64) return String.valueOf(n);
		int st = n / 64, rest = n % 64;
		return n + " (" + st + " st" + (rest > 0 ? " +" + rest : "") + ")";
	}
}
