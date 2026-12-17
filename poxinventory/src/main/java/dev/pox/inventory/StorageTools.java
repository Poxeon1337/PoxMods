package dev.pox.inventory;

import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;

/**
 * Small helpers around the storage memory:
 * - preview of a remembered container while you look at it (HUD panel),
 * - "where does this go?": marks the containers that already hold the item in your hand.
 */
public final class StorageTools {
	private StorageTools() {}

	public static final String PREVIEW_ID = "poxinventory:preview";

	static ItemStack icon(StorageMemory.Rec r) {
		ItemStack lk = StorageMemory.lookStack(r.look);
		if (lk != null && !lk.isEmpty()) return lk;
		Identifier id = Identifier.tryParse(r.id);
		return id == null || !Registries.ITEM.containsId(id) ? ItemStack.EMPTY : new ItemStack(Registries.ITEM.get(id));
	}

	static String shortCount(long n) {
		if (n < 1000) return String.valueOf(n);
		if (n < 10000) return String.format(java.util.Locale.ROOT, "%.1fk", n / 1000.0).replace(".0k", "k");
		return (n / 1000) + "k";
	}

	// ------------------------------------------------------------------ preview while looking at a container

	public static void renderPreview(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		boolean editor = dev.pox.inventory.core.PoxHud.isEditorOpen();
		if (!Config.lookPreview || mc.options.hudHidden || mc.player == null || (mc.currentScreen != null && !editor)) return;
		StorageMemory.Entry e = null;
		if (mc.crosshairTarget instanceof BlockHitResult bhr && mc.crosshairTarget.getType() == HitResult.Type.BLOCK)
			e = StorageMemory.entryAt(bhr.getBlockPos());
		if (e == null && !editor) return;

		// the container's items, same kinds together (shulker contents are not listed)
		Map<String, StorageMemory.Rec> sum = new LinkedHashMap<>();
		if (e != null) for (StorageMemory.Rec r : e.items) {
			if (r.inside != null) continue;
			StorageMemory.Rec s = sum.computeIfAbsent(r.id + "|" + r.name + "|" + r.look, k -> {
				StorageMemory.Rec n = new StorageMemory.Rec();
				n.id = r.id;
				n.name = r.name;
				n.look = r.look;
				return n;
			});
			s.count += r.count;
		}
		List<StorageMemory.Rec> items = new ArrayList<>(sum.values());
		items.sort((a, b) -> Integer.compare(b.count, a.count));
		int w = dev.pox.inventory.core.PoxPanel.width(PREVIEW_ID, 180);
		int cols = Math.max(1, (w - 2 * dev.pox.inventory.core.PoxPanel.PAD_X) / 18);
		int maxRows = 3, shown = Math.min(items.size(), cols * maxRows);
		int rows = Math.max(1, (shown + cols - 1) / cols);
		boolean more = items.size() > shown;
		int h = dev.pox.inventory.core.PoxPanel.gridHeight(11 + rows * 18 + (more ? 10 : 0));
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		int x = Math.min(sw - w - 4, sw / 2 + 14), y = Math.min(sh - h - 30, sh / 2 + 10);
		dev.pox.inventory.core.PoxPanel.frame(g, PREVIEW_ID, x, y, w, h, e != null && e.color != 0 ? e.color : 0);
		int ix = x + dev.pox.inventory.core.PoxPanel.PAD_X, iy = y + dev.pox.inventory.core.PoxPanel.PAD_Y;
		String title = e == null ? "Container preview" : StorageMemory.nameOf(e);
		String right = e == null ? "" : e.used + "/" + e.slots;
		String tFit = Gfx.trim(title, w - 2 * dev.pox.inventory.core.PoxPanel.PAD_X - Gfx.width(right) - 6);
		// title place of the HUD design (left / centre / right); the count moves left when the title is on the right
		boolean tRight = dev.pox.inventory.core.PoxPanel.titleAlign(PREVIEW_ID) == dev.pox.inventory.core.PoxPanel.TITLE_RIGHT;
		Gfx.text(g, tFit, dev.pox.inventory.core.PoxPanel.titleX(PREVIEW_ID, ix, x + w - dev.pox.inventory.core.PoxPanel.PAD_X, Gfx.width(tFit)), iy, Theme.WHITE);
		if (!right.isEmpty()) {
			int rc = e.slots > 0 && e.used >= e.slots ? Theme.CONFLICT : Theme.TEXT_MUTED;
			if (tRight) Gfx.text(g, right, ix, iy, rc);
			else Gfx.textRight(g, right, x + w - dev.pox.inventory.core.PoxPanel.PAD_X, iy, rc);
		}
		if (e != null && items.isEmpty()) Gfx.text(g, "Empty", ix, iy + 15, Theme.TEXT_MUTED);
		for (int i = 0; i < shown; i++) {
			StorageMemory.Rec r = items.get(i);
			int cx = ix + (i % cols) * 18, cy = iy + 11 + (i / cols) * 18;
			ItemStack st = icon(r);
			if (st.isEmpty()) continue;
			g.drawItem(st, cx, cy);
			g.drawItemInSlot(mc.textRenderer, st, cx, cy, r.count > 1 ? shortCount(r.count) : "");
		}
		if (more) Gfx.text(g, "+" + (items.size() - shown) + " more", ix, iy + 11 + rows * 18 + 1, Theme.TEXT_MUTED);
	}

	// ------------------------------------------------------------------ where does this go?

	/** Marks every remembered container (this dimension) that holds the item in the main hand. */
	public static void whereTo(MinecraftClient mc) {
		if (mc.player == null) return;
		ItemStack hand = mc.player.getMainHandStack();
		if (hand.isEmpty()) {
			Pickups.warn(Icon.WARN, null, "Hold an item first");
			return;
		}
		String id = String.valueOf(Registries.ITEM.getId(hand.getItem())), name = hand.getName().getString();
		String dim = StorageMemory.currentDim();
		int n = 0;
		for (StorageMemory.Entry e : StorageMemory.all()) {
			if (e.isEnder() || !dim.equals(e.dim)) continue;
			for (StorageMemory.Rec r : e.items) {
				if (r.inside == null && r.id.equals(id) && r.name.equals(name)) {
					Highlighter.mark(e);
					n++;
					break;
				}
			}
		}
		if (n == 0) {
			Pickups.warn(Icon.WARN, hand, "Item not found in storage");
			return;
		}
		SlotFinder.find(id, name);
		Pickups.info(Icon.CHEST, hand, "Stored in " + n + (n == 1 ? " container" : " containers"), Theme.ACCENT);
	}
}
