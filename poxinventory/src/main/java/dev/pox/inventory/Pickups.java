package dev.pox.inventory;

import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Watches the player inventory: items that arrive (pop-up, "Received" history, farm session, rare finds),
 * items that are lost (broken tools, death, vanished without any action) and a full inventory.
 */
public final class Pickups {
	private Pickups() {}

	public enum Kind { GAIN, RARE, LOSS, WARN, INFO }

	/** One history / pop-up entry. */
	public static final class Pick {
		public final String key, name, id;
		public final ItemStack icon;
		public final Kind kind;
		public String reason;
		public long count;
		public long time;
		public int slots; // inventory slots newly used by this item
		int seq = -1;     // position in the icon strip sequence (cell = seq % 10, round = seq / 10)
		long born;        // when it (re)appeared: fade-in and white flash

		Pick(Kind kind, String key, ItemStack icon, String name, String id, long count, long time) {
			this.kind = kind;
			this.key = key;
			this.icon = icon;
			this.name = name;
			this.id = id;
			this.count = count;
			this.time = time;
		}
	}

	private record Agg(ItemStack sample, int count) {}

	private static final int HISTORY = 200;
	public static final List<Pick> history = new ArrayList<>(); // received, newest first
	public static final List<Pick> lost = new ArrayList<>();    // lost, newest first
	// icon strip next to the hotbar: 2 rows of 5 cells, the 11th item goes onto cell 1 again
	private static final int COLS = 5, CELLS = 10, CELL = 20, GAP = 2, LABEL = 10;
	private static final int W = COLS * CELL + (COLS - 1) * GAP, H = LABEL + 2 * CELL + GAP;
	private static final Pick[] cells = new Pick[CELLS];
	private static int seq;
	private static Pick latest;
	private static long roundStart; // when the newest round began (older cells fade darker from here)

	private static Map<String, Agg> baseline;
	private static PlayerEntity lastPlayer;
	private static long graceUntil, lastAction;
	private static int lastEmpty = -1, slotsUsedThisTick;

	// farm session
	public static boolean farmRunning;
	public static long farmStart, farmPausedTotal, farmPauseAt;
	public static final Map<String, Pick> farm = new LinkedHashMap<>();

	// ------------------------------------------------------------------ tracking

	public static void tick(MinecraftClient mc) {
		PlayerEntity p = mc.player;
		if (p == null) {
			baseline = null;
			lastPlayer = null;
			return;
		}
		long now = System.currentTimeMillis();
		if (p != lastPlayer) { // join, respawn, dimension change: inventory is re-sent by the server
			lastPlayer = p;
			baseline = null;
			lastEmpty = -1;
			graceUntil = now + 2000;
		}
		GameOptions o = mc.options;
		if (mc.currentScreen != null || o.useKey.isPressed() || o.attackKey.isPressed() || o.dropKey.isPressed()
			|| o.swapHandsKey.isPressed() || o.pickItemKey.isPressed()) lastAction = now;

		int emptyNow = 0;
		for (int i = 0; i < 36; i++) if (p.getInventory().getStack(i).isEmpty()) emptyNow++;
		slotsUsedThisTick = lastEmpty >= 0 ? Math.max(0, lastEmpty - emptyNow) : 0;
		Map<String, Agg> current = count(p);
		boolean container = p.currentScreenHandler != null && p.currentScreenHandler != p.playerScreenHandler;
		boolean grace = now < graceUntil;
		boolean dead = p.isDead() || p.getHealth() <= 0;
		if (baseline != null && !grace && !(mc.currentScreen instanceof CreativeInventoryScreen)) {
			for (Map.Entry<String, Agg> e : current.entrySet()) {
				Agg before = baseline.get(e.getKey());
				int diff = e.getValue().count - (before == null ? 0 : before.count);
				if (diff > 0 && !(container && Config.popupIgnoreContainers)) received(e.getKey(), e.getValue().sample, diff, now);
			}
			if (!container) {
				for (Map.Entry<String, Agg> e : baseline.entrySet()) {
					Agg after = current.get(e.getKey());
					int diff = e.getValue().count - (after == null ? 0 : after.count);
					if (diff <= 0) continue;
					ItemStack s = e.getValue().sample;
					String reason = null;
					if (dead) reason = "death";
					else if (s.isDamageable() && after == null && s.getMaxDamage() - s.getDamage() <= Math.max(2, s.getMaxDamage() / 50)) reason = "broke";
					else if (mc.currentScreen == null && now - lastAction > 1500) reason = "vanished";
					if (reason != null) lostItem(e.getKey(), s, diff, reason, now);
				}
			}
		}
		baseline = current;

		int empty = 0;
		PlayerInventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) if (inv.getStack(i).isEmpty()) empty++;
		if (Config.fullWarning && !grace && lastEmpty > 0 && empty == 0) {
			warn(Icon.WARN, null, "Inventory full");
			sound("block.note_block.bass", 0.8f, 0.6f);
		}
		lastEmpty = empty;
	}

	private static Map<String, Agg> count(PlayerEntity p) {
		Map<String, Agg> m = new HashMap<>();
		PlayerInventory inv = p.getInventory();
		for (int i = 0; i < inv.size(); i++) add(m, inv.getStack(i));
		if (p.currentScreenHandler != null) add(m, p.currentScreenHandler.getCursorStack());
		// the 2x2 crafting grid of the inventory screen (items there come back when it closes)
		if (p.playerScreenHandler != null) {
			for (Slot s : p.playerScreenHandler.slots) {
				if (!(s.inventory instanceof PlayerInventory) && s.id >= 1 && s.id <= 4) add(m, s.getStack());
			}
		}
		return m;
	}

	private static void add(Map<String, Agg> m, ItemStack st) {
		if (st == null || st.isEmpty()) return;
		String k = key(st);
		Agg a = m.get(k);
		m.put(k, new Agg(a == null ? st.copy() : a.sample, (a == null ? 0 : a.count) + st.getCount()));
	}

	private static net.minecraft.component.ComponentType<?> modelType;
	private static boolean modelLooked;

	/**
	 * Same item = same id, name and server model (custom_model_data): servers give out different custom items
	 * on one base item (e.g. three "stones" on flint), those must not be counted as one.
	 */
	static String key(ItemStack st) {
		if (!modelLooked) {
			modelLooked = true;
			modelType = Registries.DATA_COMPONENT_TYPE.get(Identifier.of("minecraft", "custom_model_data"));
		}
		Object model = modelType == null ? null : st.get(modelType);
		return Registries.ITEM.getId(st.getItem()) + "|" + st.getName().getString() + (model == null ? "" : "|" + model);
	}

	private static Pick merge(List<Pick> list, Kind kind, String key, ItemStack sample, long n, long now) {
		for (Pick x : list) {
			if (now - x.time > 10_000) break;
			if (x.key.equals(key) && x.kind == kind) {
				x.count += n;
				x.time = now;
				list.remove(x);
				list.add(0, x);
				return x;
			}
		}
		Pick p = new Pick(kind, key, sample.copyWithCount(1), sample.getName().getString(),
			String.valueOf(Registries.ITEM.getId(sample.getItem())), n, now);
		list.add(0, p);
		while (list.size() > HISTORY) list.remove(list.size() - 1);
		return p;
	}

	private static void received(String key, ItemStack sample, int n, long now) {
		Pick h = merge(history, Kind.GAIN, key, sample, n, now);
		if (farmRunning) {
			Pick f = farm.get(key);
			if (f == null) farm.put(key, new Pick(Kind.GAIN, key, h.icon, h.name, h.id, n, now));
			else {
				f.count += n;
				f.time = now;
			}
		}
		Extras.onReceived(h.id, h.name);
		int slots = slotsUsedThisTick;
		slotsUsedThisTick = 0; // the first item of this tick gets the used slots
		boolean rare = Config.rarePopups && (Config.rareIds().contains(h.id) || (Config.rareEnchanted && sample.hasGlint()));
		if (rare) {
			popup(Kind.RARE, key, sample, null, n, now).slots += slots;
			sound("block.amethyst_block.chime", 1.2f, 1.0f);
			sound("entity.experience_orb.pickup", 1.4f, 0.4f);
		} else if (Config.popups) {
			popup(Kind.GAIN, key, sample, null, n, now).slots += slots;
		}
	}

	private static void lostItem(String key, ItemStack sample, int n, String reason, long now) {
		Pick p = merge(lost, Kind.LOSS, key, sample, n, now);
		p.reason = reason;
		ItemTrace.add(p.id, p.name, -n, "lost (" + reason + ")", null);
		if (Config.lossPopups) {
			popup(Kind.LOSS, key, sample, null, n, now);
			if (!reason.equals("death")) sound("block.note_block.bass", 0.6f, 0.5f);
		}
	}

	private static final Map<String, Icon> warnIcons = new HashMap<>();

	/** Warning pop-up (tool protection, full inventory, ...). */
	public static void warn(Icon icon, ItemStack item, String text) {
		warnIcons.put("warn|" + text, icon);
		popup(Kind.WARN, "warn|" + text, item, text, 0, System.currentTimeMillis());
	}

	/** Neutral notice pop-up in the given colour (e.g. slot locked / unlocked). */
	public static void info(Icon icon, ItemStack item, String text, int color) {
		String key = "info|" + text + "|" + (item == null ? "" : item.getName().getString());
		warnIcons.put(key, icon);
		infoColors.put(key, color);
		popup(Kind.INFO, key, item, text, 0, System.currentTimeMillis());
	}

	private static final Map<String, Integer> infoColors = new HashMap<>();

	private static long lifeOf(Pick p) {
		long life = Config.popupSeconds * 1000L;
		return p.kind == Kind.RARE ? life * 2 : life;
	}

	private static Pick popup(Kind kind, String key, ItemStack sample, String text, long n, long now) {
		for (int i = 0; i < CELLS; i++) {
			Pick x = cells[i];
			if (x == null || !x.key.equals(key) || x.kind != kind || now - x.time >= lifeOf(x)) continue;
			x.count += n;
			x.time = now;
			x.born = now;
			// still in the newest round: counts up in its cell; an older (dimmed) one comes back as a new cell
			if (x.seq / CELLS < (seq - 1) / CELLS) {
				cells[i] = null;
				place(x, now);
			} else latest = x;
			return x;
		}
		// the same item again a little later (slow mining, minigames): the new cell counts on from the last one
		if (kind == Kind.GAIN || kind == Kind.RARE) {
			long[] r = recent.get(key);
			if (r != null && now - r[1] < COUNT_ON_MS) n += r[0];
		}
		Pick p = new Pick(kind, key, sample == null ? null : sample.copyWithCount(1),
			text != null ? text : sample.getName().getString(), "", n, now);
		place(p, now);
		return p;
	}

	/** key -> {shown count, last time} of gains whose cell is gone */
	private static final Map<String, long[]> recent = new HashMap<>();
	private static final long COUNT_ON_MS = 60_000;

	private static void remember(Pick c) {
		if (c.kind != Kind.GAIN && c.kind != Kind.RARE) return;
		recent.put(c.key, new long[] {c.count, c.time});
		if (recent.size() > 64) recent.values().removeIf(r -> System.currentTimeMillis() - r[1] > COUNT_ON_MS);
	}

	private static void place(Pick p, long now) {
		boolean empty = true;
		for (Pick c : cells) if (c != null) empty = false;
		if (empty) seq = 0; // a fresh start begins on cell 1 again
		p.seq = seq++;
		p.born = now;
		if (p.seq > 0 && p.seq % CELLS == 0) roundStart = now;
		Pick old = cells[p.seq % CELLS];
		if (old != null && old != p) remember(old);
		cells[p.seq % CELLS] = p;
		latest = p;
	}

	public static void sound(String id, float pitch, float volume) {
		if (!Config.sounds) return;
		try {
			MinecraftClient.getInstance().getSoundManager()
				.play(PositionedSoundInstance.master(SoundEvent.of(Identifier.of("minecraft", id)), pitch, volume));
		} catch (Exception ignored) {
		}
	}

	public static void clearHistory() {
		history.clear();
	}

	public static void clearLost() {
		lost.clear();
	}

	public static void reset() {
		baseline = null;
		lastPlayer = null;
		java.util.Arrays.fill(cells, null);
		recent.clear();
		latest = null;
		seq = 0;
		history.clear();
		lost.clear();
		farmReset();
	}

	// ------------------------------------------------------------------ farm session

	public static void farmToggle() {
		long now = System.currentTimeMillis();
		if (farmStart == 0) {
			farm.clear();
			farmRunning = true;
			farmStart = now;
			farmPausedTotal = 0;
		} else if (farmRunning) {
			farmRunning = false;
			farmPauseAt = now;
		} else {
			farmRunning = true;
			farmPausedTotal += now - farmPauseAt;
		}
	}

	public static void farmReset() {
		farm.clear();
		farmRunning = false;
		farmStart = 0;
		farmPausedTotal = 0;
	}

	/** Active farming time in ms. */
	public static long farmElapsed() {
		if (farmStart == 0) return 0;
		long end = farmRunning ? System.currentTimeMillis() : farmPauseAt;
		return Math.max(0, end - farmStart - farmPausedTotal);
	}

	// ------------------------------------------------------------------ HUD

	/** Top left corner of the strip's fixed frame for the chosen place. */
	private static int[] frame(int sw, int sh) {
		return switch (Config.popupPlace) {
			case 1 -> new int[] {sw - 8 - W, sh - 8 - H};
			case 2 -> new int[] {sw - 8 - W, sh / 2 - H / 2};
			case 3 -> new int[] {sw - 8 - W, 34};
			case 4 -> new int[] {8, 8};
			case 5 -> new int[] {8, sh - 8 - H};
			default -> new int[] {Math.min(sw - 4 - W, sw / 2 + 91 + 6), sh - 1 - H}; // next to the hotbar
		};
	}

	private static int alpha(int color, float f) {
		int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, f)));
		return (a << 24) | (color & 0xFFFFFF);
	}

	/** Items of this kind in the player inventory now. */
	private static int inInventory(String key) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return 0;
		PlayerInventory inv = mc.player.getInventory();
		int n = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack st = inv.getStack(i);
			if (!st.isEmpty() && key(st).equals(key)) n += st.getCount();
		}
		return n;
	}

	public static void renderHud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden) return;
		long now = System.currentTimeMillis();
		boolean any = false;
		for (int i = 0; i < CELLS; i++) {
			Pick c = cells[i];
			if (c != null && now - c.time > lifeOf(c)) {
				remember(c);
				cells[i] = null;
			}
			if (cells[i] != null) any = true;
		}
		if (latest != null && cells[latest.seq % CELLS] != latest) latest = null;
		boolean editor = dev.pox.inventory.core.PoxHud.isEditorOpen();
		if (!any && !editor) return;

		int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
		int[] f = frame(sw, sh);
		int fx = f[0], fy = f[1];
		boolean top = Config.popupPlace == 3 || Config.popupPlace == 4; // rows grow downwards from a top corner
		boolean anim = Config.popupAnimations;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 3000);
		// the frame always has the same size, so "Move HUD" moves the whole strip, not its first cell
		Gfx.fill(g, fx, fy, W, H, 0x01000000);
		int labelY = top ? fy + 2 * CELL + GAP + 2 : fy + 1;
		if (!any) { // editor open, nothing to show: placeholder cells
			for (int s = 0; s < CELLS; s++) {
				int[] cp = cellPos(s, fx, fy, top);
				Gfx.box(g, cp[0], cp[1], CELL, CELL, 0x6617191D, 0x9930343B);
			}
			Gfx.text(g, "Item pop-ups", fx, labelY, Theme.TEXT_DIM);
			g.getMatrices().pop();
			return;
		}
		int round = latest != null ? latest.seq / CELLS : (seq - 1) / CELLS;
		float dimF = anim ? Math.min(1f, (now - roundStart) / 300f) : 1f;
		for (int s = 0; s < CELLS; s++) {
			Pick p = cells[s];
			if (p == null) continue;
			long life = lifeOf(p), age = now - p.born, left = life - (now - p.time);
			float a = 1f;
			if (anim) a = Math.min(Math.min(1f, age / 150f), Math.min(1f, left / 500f));
			if (a <= 0.02f) continue;
			int[] cp = cellPos(s, fx, fy, top);
			int x = cp[0], y = cp[1];
			int accent = accent(p);
			int border = p.kind == Kind.RARE ? 0xFFEAB308 : (p.kind == Kind.LOSS ? Theme.DANGER : (p.kind == Kind.WARN || p.kind == Kind.INFO ? accent : Theme.PANEL_BORDER));
			Gfx.box(g, x, y, CELL, CELL, alpha(0xEB17191D, a), alpha(border, a));
			com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, a);
			if (p.icon != null && !p.icon.isEmpty()) g.drawItem(p.icon, x + 2, y + 2);
			else Gfx.icon(g, warnIcons.getOrDefault(p.key, Icon.WARN), x + 3, y + 3, 14, Theme.TEXT, accent);
			com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 200);
			if (p.kind == Kind.INFO && p.icon != null && !p.icon.isEmpty())
				Gfx.icon(g, warnIcons.getOrDefault(p.key, Icon.LOCK), x + 10, y + 10, 9, Theme.WHITE, accent, 0xFF0E0F12);
			if (p.kind == Kind.WARN && p.icon != null && !p.icon.isEmpty())
				Gfx.icon(g, warnIcons.getOrDefault(p.key, Icon.WARN), x + 10, y + 10, 9, Theme.WHITE, accent, 0xFF0E0F12);
			if (p.kind == Kind.RARE) Gfx.icon(g, Icon.STAR, x + 1, y + 1, 7, 0xFFEAB308, 0xFFEAB308);
			String count = switch (p.kind) {
				case LOSS -> "-" + p.count;
				case GAIN, RARE -> "+" + p.count;
				default -> "";
			};
			if (!count.isEmpty() && a > 0.1f) {
				int cc = p.kind == Kind.LOSS ? Theme.DANGER : (p.kind == Kind.RARE ? 0xFFEAB308 : Theme.WHITE);
				Gfx.text(g, count, x + CELL - 1 - Gfx.width(count), y + CELL - 8, alpha(cc, a));
			}
			// older items (from before the strip started over on cell 1) are darker
			if (p.seq / CELLS < round) Gfx.fill(g, x + 1, y + 1, CELL - 2, CELL - 2, alpha(0x9E0E0F12, dimF * a));
			// new or counted up: the border lights up white for half a second
			if (anim && age < 500) Gfx.outline(g, x, y, CELL, CELL, alpha(Theme.WHITE, (1f - age / 500f) * a));
			g.getMatrices().pop();
		}
		// name of the newest item above the strip (below it in a top corner)
		Pick n = latest;
		if (n != null) {
			float a = anim ? Math.min(Math.min(1f, (now - n.born) / 150f), Math.min(1f, (lifeOf(n) - (now - n.time)) / 500f)) : 1f;
			if (a > 0.1f) {
				String extra = switch (n.kind) {
					case GAIN, RARE -> " \u00b7 " + inInventory(n.key);
					case LOSS -> n.reason != null ? " \u00b7 " + n.reason : "";
					default -> "";
				};
				String slot = (n.kind == Kind.GAIN || n.kind == Kind.RARE) && Config.slotPopups && n.slots > 0
					? "  -" + n.slots + (n.slots == 1 ? " slot" : " slots") : "";
				int nameC = n.kind == Kind.WARN || n.kind == Kind.INFO ? accent(n) : (n.kind == Kind.RARE ? 0xFFEAB308 : Theme.TEXT);
				String name = Gfx.trim(n.name, Math.max(20, W - Gfx.width(extra) - Gfx.width(slot)));
				int tx = fx;
				Gfx.text(g, name, tx, labelY, alpha(nameC, a));
				tx += Gfx.width(name);
				if (!extra.isEmpty() && tx + Gfx.width(extra) <= fx + W) {
					Gfx.text(g, extra, tx, labelY, alpha(Theme.TEXT_MUTED, a));
					tx += Gfx.width(extra);
				}
				if (!slot.isEmpty() && tx + Gfx.width(slot) <= fx + W) Gfx.text(g, slot, tx, labelY, alpha(Theme.CONFLICT, a));
			}
		}
		g.getMatrices().pop();
	}

	private static int accent(Pick p) {
		return switch (p.kind) {
			case RARE -> 0xFFEAB308;
			case LOSS -> Theme.DANGER;
			case WARN -> Theme.CONFLICT;
			case INFO -> infoColors.getOrDefault(p.key, Theme.ACCENT);
			default -> Theme.GOOD;
		};
	}

	/** Cell s (0-9): first row next to the anchor edge, left to right; the second row further away. */
	private static int[] cellPos(int s, int fx, int fy, boolean top) {
		int col = s % COLS, row = s / COLS;
		int x = fx + col * (CELL + GAP);
		int y = top ? fy + row * (CELL + GAP) : fy + H - CELL - row * (CELL + GAP);
		return new int[] {x, y};
	}
}
