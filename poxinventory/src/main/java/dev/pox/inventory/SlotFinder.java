package dev.pox.inventory;

import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * After a container was marked from the storage window, the searched items are highlighted inside
 * that container when it is opened (also shulker boxes holding them). Other slots are dimmed.
 */
public final class SlotFinder {
	private SlotFinder() {}

	/** item id -> exact names ("" = any name) */
	private static final Map<String, Set<String>> wanted = new HashMap<>();
	private static long until;

	public static void find(String id, String name) {
		if (System.currentTimeMillis() > until) wanted.clear();
		wanted.computeIfAbsent(id, k -> new HashSet<>()).add(name == null ? "" : name);
		// as long as the world marks ("Mark duration"), not longer
		until = System.currentTimeMillis() + Config.markSeconds * 1000L;
	}

	/** Stops highlighting this item (only the given name; null = every name of the id). */
	public static void forget(String id, String name) {
		if (name == null) {
			wanted.remove(id);
			return;
		}
		Set<String> names = wanted.get(id);
		if (names == null) return;
		names.remove(name);
		if (names.isEmpty()) wanted.remove(id);
	}

	public static void forget(String id) {
		forget(id, null);
	}

	public static void clear() {
		wanted.clear();
	}

	public static boolean active() {
		if (wanted.isEmpty()) return false;
		if (System.currentTimeMillis() > until) {
			wanted.clear();
			SearchScreen.marksExpired();
			return false;
		}
		return true;
	}

	private static boolean matches(ItemStack st) {
		if (st == null || st.isEmpty()) return false;
		String id = String.valueOf(Registries.ITEM.getId(st.getItem()));
		Set<String> names = wanted.get(id);
		if (names == null) return false;
		return names.contains("") || names.contains(st.getName().getString());
	}

	/** 2 = the item itself, 1 = a shulker box that holds it, 0 = nothing */
	private static int level(ItemStack st) {
		if (matches(st)) return 2;
		ContainerComponent c = StorageMemory.containerOf(st);
		if (c != null) for (ItemStack in : c.iterateNonEmpty()) if (matches(in)) return 1;
		return 0;
	}

	/** Called after a container screen was drawn. */
	public static void draw(HandledScreen<?> s, DrawContext g) {
		if (!active() || !Slots.isStorage(s.getScreenHandler())) return;
		int ox = Slots.left(s), oy = Slots.top(s);
		boolean any = false;
		for (Slot slot : s.getScreenHandler().slots) if (!(slot.inventory instanceof PlayerInventory) && level(slot.getStack()) > 0) { any = true; break; }
		if (!any) return;
		float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 160.0);
		int a = (int) (150 + 105 * pulse);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 330);
		for (Slot slot : s.getScreenHandler().slots) {
			if (!slot.isEnabled() || slot.inventory instanceof PlayerInventory) continue;
			int x = ox + slot.x, y = oy + slot.y;
			int lv = level(slot.getStack());
			if (lv == 0) {
				Gfx.fill(g, x, y, 16, 16, 0x99000000); // dim everything else
				continue;
			}
			int c = lv == 2 ? Theme.ACCENT_LIGHT : Theme.CONFLICT;
			Gfx.fill(g, x, y, 16, 16, (c & 0xFFFFFF) | 0x30000000);
			Gfx.rectOutline(g, x - 1, y - 1, 18, 18, (c & 0xFFFFFF) | (a << 24));
			Gfx.rectOutline(g, x - 2, y - 2, 20, 20, (c & 0xFFFFFF) | ((a / 3) << 24));
		}
		g.getMatrices().pop();
	}
}
