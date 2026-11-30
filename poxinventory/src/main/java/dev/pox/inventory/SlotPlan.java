package dev.pox.inventory;

import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Slot assignments with stock targets: an item kind belongs into a fixed inventory slot and should be
 * kept at a target amount. Items of that kind are moved into their slot, the restock button fills
 * the slot from containers, a pop-up warns when the stock falls below the target, and sorting
 * leaves the slot alone. Stored per world / server.
 */
public final class SlotPlan {
	private SlotPlan() {}

	public static final class Plan {
		public String id, name;
		public int target;
		ItemStack icon;
		boolean warned;
	}

	private static final Map<String, TreeMap<Integer, Plan>> all = new LinkedHashMap<>();
	private static boolean loaded;
	private static String key;
	private static TreeMap<Integer, Plan> current = new TreeMap<>();

	// ------------------------------------------------------------------ storage

	private static Path file() {
		return Config.dir().resolve("slotplans.json");
	}

	@SuppressWarnings("unchecked")
	private static void ensure() {
		if (!loaded) {
			loaded = true;
			try {
				if (Files.exists(file())) {
					Map<String, Object> m = (Map<String, Object>) Json.parse(Files.readString(file(), StandardCharsets.UTF_8));
					for (Map.Entry<String, Object> e : m.entrySet()) {
						TreeMap<Integer, Plan> t = new TreeMap<>();
						for (Map.Entry<String, Object> pe : ((Map<String, Object>) e.getValue()).entrySet()) {
							Map<String, Object> pm = (Map<String, Object>) pe.getValue();
							Plan p = new Plan();
							p.id = Json.s(pm, "id", "minecraft:air");
							p.name = Json.s(pm, "name", p.id);
							p.target = Json.i(pm, "target", 1);
							t.put(Integer.parseInt(pe.getKey()), p);
						}
						all.put(e.getKey(), t);
					}
				}
			} catch (Exception e) {
				PoxInventoryClient.LOG.warn("[PoxInventory] could not read slot plans: " + e);
			}
		}
		String k = WorldKey.current();
		if (k == null) {
			key = null;
			current = new TreeMap<>();
		} else if (!k.equals(key)) {
			key = k;
			current = all.computeIfAbsent(k, x -> new TreeMap<>());
		}
	}

	private static void save() {
		Map<String, Object> m = new LinkedHashMap<>();
		for (Map.Entry<String, TreeMap<Integer, Plan>> e : all.entrySet()) {
			if (e.getValue().isEmpty()) continue;
			Map<String, Object> t = new LinkedHashMap<>();
			for (Map.Entry<Integer, Plan> pe : e.getValue().entrySet()) {
				Map<String, Object> pm = new LinkedHashMap<>();
				pm.put("id", pe.getValue().id);
				pm.put("name", pe.getValue().name);
				pm.put("target", pe.getValue().target);
				t.put(String.valueOf(pe.getKey()), pm);
			}
			m.put(e.getKey(), t);
		}
		try {
			Files.createDirectories(Config.dir());
			Files.writeString(file(), Json.write(m), StandardCharsets.UTF_8);
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not save slot plans: " + e);
		}
	}

	public static Plan get(int idx) {
		ensure();
		return current.get(idx);
	}

	public static boolean isAssigned(int idx) {
		return idx >= 0 && get(idx) != null;
	}

	public static Map<Integer, Plan> all() {
		ensure();
		return current;
	}

	static boolean matches(Plan p, ItemStack st) {
		return !st.isEmpty() && p.id.equals(String.valueOf(Registries.ITEM.getId(st.getItem())));
	}

	private static ItemStack icon(Plan p) {
		if (p.icon == null) p.icon = SearchScreen.stack(p.id);
		return p.icon;
	}

	// ------------------------------------------------------------------ editing (assign mode)

	/** Click in assign mode: assign the item in the slot (target = its count), or remove the assignment. */
	public static void toggle(Slot slot, int idx) {
		ensure();
		if (idx < 0 || idx > 35) {
			InventoryUi.message("Only hotbar and inventory slots can be assigned.");
			return;
		}
		if (current.remove(idx) != null) {
			save();
			Pickups.info(Icon.PIN, slot.hasStack() ? slot.getStack() : null, "Slot unassigned", Theme.TEXT_MUTED);
			return;
		}
		if (!slot.hasStack()) {
			InventoryUi.message("Put the item into the slot first, then click it.");
			return;
		}
		ItemStack st = slot.getStack();
		Plan p = new Plan();
		p.id = String.valueOf(Registries.ITEM.getId(st.getItem()));
		p.name = st.getName().getString();
		p.target = Math.max(1, st.getMaxCount() > 1 ? st.getMaxCount() : 1);
		current.put(idx, p);
		save();
		Pickups.info(Icon.PIN, st, "Assigned: " + p.name + " (target " + p.target + ")", Theme.ACCENT);
	}

	/** Mouse wheel over an assigned slot in assign mode changes the target. */
	public static boolean scroll(int idx, double amount, boolean big) {
		Plan p = get(idx);
		if (p == null) return false;
		int max = Math.max(1, icon(p).getMaxCount());
		int step = big ? 8 : 1;
		p.target = Math.max(1, Math.min(max, p.target + (amount > 0 ? step : -step)));
		p.warned = false;
		save();
		return true;
	}

	public static void clearWorld() {
		ensure();
		current.clear();
		save();
	}

	// ------------------------------------------------------------------ drawing

	/** Ghost item, target number and outline on assigned slots. */
	public static void draw(HandledScreen<?> s, DrawContext g, boolean assignMode, int mx, int my) {
		ensure();
		if (current.isEmpty() && !assignMode) return;
		int ox = Slots.left(s), oy = Slots.top(s);
		Slot hover = Slots.at(s, mx, my);
		for (Slot slot : s.getScreenHandler().slots) {
			if (!slot.isEnabled()) continue;
			int idx = Slots.playerIndex(slot);
			if (idx < 0 || idx > 35) continue;
			int x = ox + slot.x, y = oy + slot.y;
			Plan p = current.get(idx);
			if (assignMode) Gfx.rectOutline(g, x - 1, y - 1, 18, 18, slot == hover ? 0xFF22D3EE : 0x5522D3EE);
			if (p == null) continue;
			ItemStack st = slot.getStack();
			boolean right = matches(p, st);
			if (!right) { // ghost of the assigned item
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, -50);
				g.drawItem(icon(p), x, y);
				g.getMatrices().pop();
				Gfx.fill(g, x, y, 16, 16, 0x99373737);
			}
			int have = right ? st.getCount() : 0;
			int c = have >= p.target ? 0xFF22D3EE : (have == 0 ? Theme.DANGER : Theme.CONFLICT);
			Gfx.fill(g, x, y + 15, 16, 1, c);
			if (assignMode || have < p.target) {
				g.getMatrices().push();
				g.getMatrices().translate(x, y, 0);
				g.getMatrices().scale(0.5f, 0.5f, 1f);
				g.drawText(Gfx.font(), "/" + p.target, 0, 23, c, true);
				g.getMatrices().pop();
			}
		}
	}

	// ------------------------------------------------------------------ restock from a container

	/** Fills assigned slots up to their target from the open container. */
	public static void restockAssigned(ScreenHandler h0) {
		ensure();
		if (current.isEmpty()) return;
		int[] state = {-1, -1, 0}; // container slot id the cursor came from, target slot id, clicks left
		Transfers.start(h0, h -> {
			ItemStack cursor = h.getCursorStack();
			if (cursor.isEmpty()) {
				for (Slot ps : h.slots) {
					int idx = Slots.playerIndex(ps);
					Plan p = idx >= 0 && idx <= 35 ? current.get(idx) : null;
					if (p == null) continue;
					ItemStack have = ps.getStack();
					if (!have.isEmpty() && !matches(p, have)) continue; // something else is in the slot
					int need = p.target - (have.isEmpty() ? 0 : have.getCount());
					if (need <= 0) continue;
					for (Slot cs : h.slots) {
						if (Transfers.isPlayer(cs) || !cs.hasStack() || !matches(p, cs.getStack())) continue;
						if (!have.isEmpty() && !ItemStack.areItemsAndComponentsEqual(have, cs.getStack())) continue;
						state[0] = cs.id;
						state[1] = ps.id;
						state[2] = need >= cs.getStack().getCount() ? -1 : Math.min(need, 16);
						Transfers.click(h, cs, SlotActionType.PICKUP);
						return true;
					}
				}
				return false;
			}
			if (state[1] >= 0) {
				Slot target = h.getSlot(state[1]);
				if (state[2] == -1) { // take everything
					Transfers.click(h, target, SlotActionType.PICKUP);
					state[1] = -1;
				} else if (state[2] > 0) { // place one by one (right click)
					Transfers.click(h, target, 1, SlotActionType.PICKUP);
					if (--state[2] == 0) state[1] = -1;
				} else state[1] = -1;
				return true;
			}
			// put the rest back
			Slot back = state[0] >= 0 ? h.getSlot(state[0]) : null;
			if (back == null || (back.hasStack() && !ItemStack.areItemsAndComponentsEqual(back.getStack(), cursor))) {
				back = null;
				for (Slot c : h.slots) if (!Transfers.isPlayer(c) && !c.hasStack()) { back = c; break; }
			}
			if (back == null) return false;
			Transfers.click(h, back, SlotActionType.PICKUP);
			state[0] = -1;
			return true;
		});
	}

	// ------------------------------------------------------------------ while playing

	private static long nextMove;
	private static final Map<Integer, Integer> lastCount = new HashMap<>();

	/** Moves assigned items into their slot (no screen open) and warns when the stock gets low. */
	public static void tick(MinecraftClient mc) {
		if (mc.player == null || mc.interactionManager == null) return;
		ensure();
		if (current.isEmpty()) return;
		PlayerInventory inv = mc.player.getInventory();
		// stock warnings
		for (Map.Entry<Integer, Plan> e : current.entrySet()) {
			Plan p = e.getValue();
			ItemStack st = inv.getStack(e.getKey());
			int have = matches(p, st) ? st.getCount() : 0;
			Integer before = lastCount.put(e.getKey(), have);
			if (have >= p.target) p.warned = false;
			else if (Config.stockWarnings && before != null && have < before && !p.warned && (have * 4 <= p.target || have == 0)) {
				p.warned = true;
				Pickups.info(Icon.WARN, icon(p), p.name + " low: " + have + " / " + p.target, Theme.CONFLICT);
				Pickups.sound("block.note_block.chime", 0.7f, 0.5f);
			}
		}
		// move items into their slot
		if (mc.currentScreen != null || mc.player.currentScreenHandler != mc.player.playerScreenHandler) return;
		ScreenHandler h = mc.player.playerScreenHandler;
		if (!h.getCursorStack().isEmpty() || Transfers.running() || System.currentTimeMillis() < nextMove) return;
		for (Map.Entry<Integer, Plan> e : current.entrySet()) {
			int target = e.getKey();
			Plan p = e.getValue();
			ItemStack in = inv.getStack(target);
			if (!in.isEmpty() && (!matches(p, in) || in.getCount() >= in.getMaxCount())) continue;
			for (int i = 0; i < 36; i++) {
				if (i == target || current.containsKey(i) || LockManager.isLocked(i)) continue;
				ItemStack st = inv.getStack(i);
				if (!matches(p, st) || (!in.isEmpty() && !ItemStack.areItemsAndComponentsEqual(in, st))) continue;
				int from = i < 9 ? 36 + i : i, to = target < 9 ? 36 + target : target;
				List<Integer> clicks = new ArrayList<>(List.of(from, to, from));
				Transfers.start(h, hh -> {
					if (clicks.isEmpty()) return false;
					int id = clicks.remove(0);
					if (hh.getCursorStack().isEmpty() && clicks.size() == 0) return false; // nothing left to put back
					Transfers.click(hh, hh.getSlot(id), SlotActionType.PICKUP);
					return true;
				});
				nextMove = System.currentTimeMillis() + 400;
				return;
			}
		}
	}
}
