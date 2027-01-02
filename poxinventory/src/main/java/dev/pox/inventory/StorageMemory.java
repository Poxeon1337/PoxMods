package dev.pox.inventory;

import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.ComponentType;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers the contents of storage blocks the player opened, per world / server and dimension.
 * The client only knows a container after it was opened, so nothing is scanned automatically.
 */
public final class StorageMemory {
	private StorageMemory() {}

	public static final long NONE = Long.MIN_VALUE;
	public static final String ENDER_DIM = "*ender";

	/** One item kind in a container (counts of equal stacks are added up). */
	public static final class Rec {
		public String id, name, extra, inside;
		/** item with its server look (custom model, head skin, colour ...) as SNBT, null = plain item */
		public String look;
		public int count;
		/** damageable items with damage: durability left / max (0 = not damaged / not damageable), Mending */
		public int dur, maxDur;
		public boolean mending;
	}

	/** One remembered container. */
	public static final class Entry {
		public String dim;
		public long pos = NONE, partner = NONE;
		public String block, title;
		public String label = "";
		public String rules = "";
		public int color;
		/** own sort order (index of Config.SORT_ORDERS), -1 = the general one */
		public int sortOrder = -1;
		public int slots, used;
		public long time;
		public List<Rec> items = new ArrayList<>();

		public boolean isEnder() {
			return ENDER_DIM.equals(dim);
		}

		public BlockPos blockPos() {
			return BlockPos.fromLong(pos);
		}
	}

	private static String key;
	private static final Map<String, Map<Long, Entry>> dims = new LinkedHashMap<>();
	private static Entry ender;
	private static boolean dirty;
	/** counts up with every change (for the shared PoxStorage) */
	static long version;

	// ------------------------------------------------------------------ persistence

	private static Path file(String k) {
		return Config.dir().resolve("storage").resolve(k + ".json");
	}

	/** Makes sure the data of the current world is loaded. */
	public static boolean ensure() {
		String k = WorldKey.current();
		if (k == null) return false;
		if (k.equals(key)) return true;
		flush();
		key = k;
		dims.clear();
		ender = null;
		load();
		version++;
		return true;
	}

	@SuppressWarnings("unchecked")
	private static void load() {
		try {
			Path f = file(key);
			if (!Files.exists(f)) return;
			Map<String, Object> root = (Map<String, Object>) Json.parse(Files.readString(f, StandardCharsets.UTF_8));
			Object list = root.get("containers");
			if (list instanceof List<?> l) {
				for (Object o : l) {
					Entry e = readEntry((Map<String, Object>) o);
					dims.computeIfAbsent(e.dim, d -> new LinkedHashMap<>()).put(e.pos, e);
				}
			}
			if (root.get("ender") instanceof Map<?, ?> m) {
				ender = readEntry((Map<String, Object>) m);
				ender.dim = ENDER_DIM;
			}
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not read storage data: " + e);
		}
	}

	@SuppressWarnings("unchecked")
	private static Entry readEntry(Map<String, Object> m) {
		Entry e = new Entry();
		e.dim = Json.s(m, "dim", "minecraft:overworld");
		e.pos = Json.l(m, "pos", NONE);
		e.partner = Json.l(m, "partner", NONE);
		e.block = Json.s(m, "block", "");
		e.title = Json.s(m, "title", "");
		e.time = Json.l(m, "time", 0);
		e.label = Json.s(m, "label", "");
		e.sortOrder = Json.i(m, "so", -1);
		e.rules = Json.s(m, "rules", "");
		e.color = (int) Json.l(m, "color", 0);
		e.slots = Json.i(m, "slots", 0);
		e.used = Json.i(m, "used", 0);
		if (m.get("items") instanceof List<?> l) {
			for (Object o : l) {
				Map<String, Object> im = (Map<String, Object>) o;
				Rec r = new Rec();
				r.id = Json.s(im, "id", "minecraft:air");
				r.count = Json.i(im, "c", 1);
				r.name = Json.s(im, "n", r.id);
				r.extra = Json.s(im, "x", "");
				r.inside = Json.s(im, "in", null);
				r.look = Json.s(im, "lk", null);
				r.dur = Json.i(im, "du", 0);
				r.maxDur = Json.i(im, "md", 0);
				r.mending = Json.b(im, "mn", false);
				e.items.add(r);
			}
		}
		return e;
	}

	private static Map<String, Object> writeEntry(Entry e) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("dim", e.dim);
		m.put("pos", e.pos);
		if (e.partner != NONE) m.put("partner", e.partner);
		m.put("block", e.block);
		m.put("title", e.title);
		m.put("time", e.time);
		if (e.label != null && !e.label.isEmpty()) m.put("label", e.label);
		if (e.sortOrder >= 0) m.put("so", e.sortOrder);
		if (e.rules != null && !e.rules.isEmpty()) m.put("rules", e.rules);
		if (e.color != 0) m.put("color", (long) e.color & 0xFFFFFFFFL);
		m.put("slots", e.slots);
		m.put("used", e.used);
		List<Object> items = new ArrayList<>();
		for (Rec r : e.items) {
			Map<String, Object> im = new LinkedHashMap<>();
			im.put("id", r.id);
			im.put("c", r.count);
			im.put("n", r.name);
			if (r.extra != null && !r.extra.isEmpty()) im.put("x", r.extra);
			if (r.inside != null) im.put("in", r.inside);
			if (r.look != null) im.put("lk", r.look);
			if (r.maxDur > 0) {
				im.put("du", r.dur);
				im.put("md", r.maxDur);
				if (r.mending) im.put("mn", true);
			}
			items.add(im);
		}
		m.put("items", items);
		return m;
	}

	public static void flush() {
		if (!dirty || key == null) return;
		dirty = false;
		Map<String, Object> root = new LinkedHashMap<>();
		List<Object> list = new ArrayList<>();
		for (Map<Long, Entry> d : dims.values()) for (Entry e : d.values()) list.add(writeEntry(e));
		root.put("containers", list);
		if (ender != null) root.put("ender", writeEntry(ender));
		try {
			Path f = file(key);
			Files.createDirectories(f.getParent());
			Files.writeString(f, Json.write(root), StandardCharsets.UTF_8);
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not save storage data: " + e);
		}
	}

	public static void onLeave() {
		flush();
		ItemTrace.onLeave();
		key = null;
		dims.clear();
		ender = null;
		session = null;
	}

	// ------------------------------------------------------------------ capturing

	private static final class Session {
		Screen screen;
		ScreenHandler handler;
		Entry target;
		List<Rec> snapshot, openSnapshot;
		int signature, slots, used;
		List<Change> openDiff = new ArrayList<>();
		long previousTime;
		boolean firstVisit;
	}

	private static Session session;

	/** Container blocks right-clicked recently, oldest first: {pos, time}. The server opens them in this order. */
	private static final java.util.ArrayDeque<long[]> clicks = new java.util.ArrayDeque<>();
	private static final long CLICK_MS = 2000;

	/** Called on the client when the player right-clicks a block (before the click is sent). */
	public static void onUseBlock(net.minecraft.world.World w, BlockPos pos) {
		if (!w.isClient || !isContainerBlock(w, pos)) return;
		// a chest with a block on top does not open: that click must not be used for the next screen
		if (w.getBlockState(pos).getBlock() instanceof ChestBlock && ChestBlock.isChestBlocked(w, pos)) return;
		long now = System.currentTimeMillis();
		long[] last = clicks.peekLast();
		if (last != null && last[0] == pos.asLong() && now - last[1] < 150) return; // same click, other hand
		while (!clicks.isEmpty() && now - clicks.peekFirst()[1] > CLICK_MS) clicks.pollFirst();
		if (clicks.size() > 16) clicks.pollFirst();
		clicks.addLast(new long[] {pos.asLong(), now});
	}

	/** The oldest recent click that fits the opened screen (a shulker screen needs a shulker box and back). */
	/**
	 * A block that really holds items (chest, barrel, shulker box, containers of other mods) or an ender chest - not
	 * any block with block data (signs, heads, banners, spawners ...): servers open their own menus from those.
	 */
	static boolean isContainerBlock(net.minecraft.world.World w, BlockPos pos) {
		net.minecraft.block.entity.BlockEntity be = w.getBlockEntity(pos);
		if (be == null) return false;
		return be instanceof net.minecraft.inventory.Inventory || w.getBlockState(pos).getBlock() instanceof net.minecraft.block.EnderChestBlock;
	}

	/** How many slots the window of a game container block has (chest 27 / double 54 ...), 0 = not known. */
	private static int expectedSlots(BlockState state) {
		net.minecraft.block.Block b = state.getBlock();
		if (b == net.minecraft.block.Blocks.CHEST || b == net.minecraft.block.Blocks.TRAPPED_CHEST)
			return state.get(ChestBlock.CHEST_TYPE) == net.minecraft.block.enums.ChestType.SINGLE ? 27 : 54;
		if (b == net.minecraft.block.Blocks.BARREL || b == net.minecraft.block.Blocks.ENDER_CHEST || b instanceof net.minecraft.block.ShulkerBoxBlock) return 27;
		return 0;
	}

	private static BlockPos clickedFor(MinecraftClient mc, ScreenHandler h) {
		long now = System.currentTimeMillis();
		boolean shulkerScreen = h instanceof net.minecraft.screen.ShulkerBoxScreenHandler;
		while (!clicks.isEmpty()) {
			long[] c = clicks.pollFirst();
			if (now - c[1] > CLICK_MS) continue;
			BlockPos p = BlockPos.fromLong(c[0]);
			if (!isContainerBlock(mc.world, p)) continue;
			boolean shulkerBlock = mc.world.getBlockState(p).getBlock() instanceof net.minecraft.block.ShulkerBoxBlock;
			if (shulkerBlock != shulkerScreen) continue; // that click opened nothing (or something else)
			return p;
		}
		return null;
	}

	/** Called after a handled screen opened. */
	public static void onScreenOpened(HandledScreen<?> screen) {
		if (!Config.storageEnabled || !Slots.isStorage(screen.getScreenHandler())) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || mc.player == null || !ensure()) return;
		if (session != null && session.handler == screen.getScreenHandler()) {
			session.screen = screen; // resized
			return;
		}
		// the block that was clicked (the crosshair may already be on the next box when the server answers)
		if (Sorter.deltaBag(screen.getScreenHandler()) != null) return; // a bag opened from the hand: no block
		// only a container block right-clicked just before counts: servers open menus as chest windows (commands,
		// people, items, signs ...), and the block under the crosshair must not get their contents
		BlockPos pos = clickedFor(mc, screen.getScreenHandler());
		if (pos == null) return;
		BlockState state = mc.world.getBlockState(pos);
		int expected = expectedSlots(state), shown = screen.getScreenHandler().slots.size() - 36;
		if (expected > 0 && shown != expected) { // a server menu that opened instead of the chest
			PoxInventoryClient.LOG.info("[PoxInventory] window with " + shown + " slots at a block with " + expected + ": not saved");
			return;
		}
		String blockId = String.valueOf(Registries.BLOCK.getId(state.getBlock()));

		Entry e = new Entry();
		e.block = blockId;
		e.title = screen.getTitle().getString();
		if (blockId.equals("minecraft:ender_chest")) {
			e.dim = ENDER_DIM;
		} else {
			e.dim = String.valueOf(mc.world.getRegistryKey().getValue());
			e.pos = pos.asLong();
			// double chests, also of other mods (ruby / sapphire ... chests with the same block states)
			if (state.contains(ChestBlock.CHEST_TYPE) && state.contains(ChestBlock.FACING) && isDoubleChest(state.get(ChestBlock.CHEST_TYPE))
				&& screen.getScreenHandler().slots.size() >= 54 + 36) {
				e.partner = BlockPos.offset(pos.asLong(), ChestBlock.getFacing(state));
			}
		}
		PoxInventoryClient.LOG.info("[PoxInventory] opened " + blockId + " at " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
		Session s = new Session();
		s.screen = screen;
		s.handler = screen.getScreenHandler();
		s.target = e;
		session = s;
		Highlighter.unmark(pos.asLong());
		capture();
	}

	/** Called every client tick. */
	public static void tick(MinecraftClient mc) {
		if (session != null) {
			if (mc.currentScreen != session.screen) finishSession();
			else capture();
		}
		if (Config.autoForget && mc.world != null && mc.player != null && (++forgetTimer % 40) == 0) forgetBroken(mc);
	}

	private static int forgetTimer;

	private static boolean isDoubleChest(Object chestType) {
		return chestType instanceof Enum<?> en && en.ordinal() != 0; // SINGLE is the first constant
	}

	public static void onScreenRemoved(Screen screen) {
		if (session != null && session.screen == screen) finishSession();
	}

	private static void capture() {
		Session s = session;
		if (s == null || s.handler.getRevision() == 0) return; // contents not received yet
		int sig = 1;
		List<ItemStack> stacks = new ArrayList<>();
		int slots = 0;
		for (Slot slot : s.handler.slots) {
			if (Slots.isPlayerSlot(slot)) continue;
			slots++;
			ItemStack st = slot.getStack();
			sig = sig * 31 + (st.isEmpty() ? 0 : st.getItem().hashCode() * 7 + st.getCount() + st.getName().getString().hashCode());
			if (!st.isEmpty()) stacks.add(st);
		}
		if (s.snapshot != null && sig == s.signature) return;
		s.signature = sig;
		s.slots = slots;
		s.used = stacks.size();
		Map<String, Rec> agg = new LinkedHashMap<>();
		for (ItemStack st : stacks) {
			add(agg, st, null);
			if (Config.storageShulkers) {
				ContainerComponent inner = containerOf(st);
				if (inner != null) {
					String in = st.getName().getString();
					for (ItemStack is : inner.iterateNonEmpty()) add(agg, is, in);
				}
			}
		}
		s.snapshot = new ArrayList<>(agg.values());
		if (s.openSnapshot == null) { // first complete view of the container: compare with the last visit
			s.openSnapshot = s.snapshot;
			Entry old = ensure() ? find(s.target) : null;
			s.firstVisit = old == null || old.time == 0 || old.items.isEmpty() && old.slots == 0;
			if (old != null) {
				s.previousTime = old.time;
				s.target.label = old.label;
				s.target.color = old.color;
				s.target.rules = old.rules;
				s.target.sortOrder = old.sortOrder;
				s.openDiff = diff(old.items, s.snapshot);
				for (Change c : s.openDiff) ItemTrace.add(c.id, c.name, c.delta, c.delta > 0 ? "added while away" : "removed while away", s.target);
			}
			if (s.firstVisit) for (Rec r : s.snapshot) ItemTrace.add(r.id, r.name, r.count, "seen", s.target);
		}
	}

	/** Difference of two content lists, grouped by item and name. */
	public record Change(String id, String name, long delta) {}

	public static List<Change> diff(List<Rec> before, List<Rec> after) {
		Map<String, long[]> m = new LinkedHashMap<>();
		Map<String, String[]> names = new LinkedHashMap<>();
		for (Rec r : before) {
			String k = r.id + "|" + r.name;
			m.computeIfAbsent(k, x -> new long[1])[0] -= r.count;
			names.put(k, new String[] {r.id, r.name});
		}
		for (Rec r : after) {
			String k = r.id + "|" + r.name;
			m.computeIfAbsent(k, x -> new long[1])[0] += r.count;
			names.put(k, new String[] {r.id, r.name});
		}
		List<Change> out = new ArrayList<>();
		for (Map.Entry<String, long[]> e : m.entrySet()) {
			if (e.getValue()[0] != 0) out.add(new Change(names.get(e.getKey())[0], names.get(e.getKey())[1], e.getValue()[0]));
		}
		out.sort((a, b) -> Long.compare(Math.abs(b.delta()), Math.abs(a.delta())));
		return out;
	}

	/** Changes since the last visit of the container of this screen (empty if none / unknown). */
	public static List<Change> openDiff(Screen screen) {
		return session != null && session.screen == screen ? session.openDiff : List.of();
	}

	public static long previousVisit(Screen screen) {
		return session != null && session.screen == screen ? session.previousTime : 0;
	}

	public static boolean contentsKnown(Screen screen) {
		return session != null && session.screen == screen && session.openSnapshot != null;
	}

	private static ComponentType<?> containerType;

	static ContainerComponent containerOf(ItemStack st) {
		try {
			if (containerType == null) containerType = Registries.DATA_COMPONENT_TYPE.get(Identifier.of("minecraft", "container"));
			if (containerType == null) return null;
			Object v = st.get(containerType);
			return v instanceof ContainerComponent c ? c : null;
		} catch (Exception e) {
			return null;
		}
	}

	private static void add(Map<String, Rec> agg, ItemStack st, String inside) {
		String id = String.valueOf(Registries.ITEM.getId(st.getItem()));
		String name = st.getName().getString();
		String extra = extra(st);
		String look = look(st);
		int max = st.isDamageable() ? st.getMaxDamage() : 0, left = max > 0 ? max - st.getDamage() : 0;
		if (max > 0 && left >= max) max = left = 0; // undamaged: nothing to repair
		String k = id + "\u0000" + name + "\u0000" + extra + "\u0000" + inside + "\u0000" + look + (max > 0 ? "\u0000" + left : "");
		Rec r = agg.get(k);
		if (r == null) {
			r = new Rec();
			r.id = id;
			r.name = name;
			r.extra = extra;
			r.inside = inside;
			r.look = look;
			r.dur = left;
			r.maxDur = max;
			r.mending = max > 0 && hasMending(st);
			agg.put(k, r);
		}
		r.count += st.getCount();
	}

	static boolean hasMending(ItemStack st) {
		for (var e : st.getEnchantments().getEnchantmentEntries())
			if (e.getKey().matchesKey(net.minecraft.enchantment.Enchantments.MENDING)) return true;
		return false;
	}

	/** The remembered container at this block (either half of a double chest), in the current dimension. */
	public static Entry entryAt(BlockPos pos) {
		if (!ensure()) return null;
		Map<Long, Entry> m = dims.get(currentDim());
		if (m == null) return null;
		long l = pos.asLong();
		Entry e = m.get(l);
		if (e != null) return e;
		for (Entry x : m.values()) if (x.partner == l) return x;
		return null;
	}

	/** Components that change how an item is drawn (server resource packs use custom_model_data in 1.21.1). */
	private static final String[] LOOK_COMPONENTS = {"custom_model_data", "profile", "dyed_color", "potion_contents", "trim",
		"enchantment_glint_override", "banner_patterns", "base_color", "map_color", "firework_explosion"};
	private static ComponentType<?>[] lookTypes;
	private static final Map<String, ItemStack> lookCache = new java.util.HashMap<>();

	private static ComponentType<?>[] lookTypes() {
		if (lookTypes == null) {
			List<ComponentType<?>> l = new ArrayList<>();
			for (String n : LOOK_COMPONENTS) {
				ComponentType<?> t = Registries.DATA_COMPONENT_TYPE.get(Identifier.of("minecraft", n));
				if (t != null) l.add(t);
			}
			lookTypes = l.toArray(new ComponentType<?>[0]);
		}
		return lookTypes;
	}

	/** The look of the stack (only the drawing components) as SNBT, or null when it looks like the plain item. */
	@SuppressWarnings("unchecked")
	static String look(ItemStack st) {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.world == null) return null;
			ItemStack plain = new ItemStack(st.getItem());
			ItemStack copy = new ItemStack(st.getItem());
			boolean changed = false;
			for (ComponentType<?> t : lookTypes()) {
				Object v = st.get(t);
				if (v != null && !v.equals(plain.get(t))) {
					copy.set((ComponentType<Object>) t, v);
					changed = true;
				}
			}
			if (st.hasGlint() && !plain.hasGlint()) {
				ComponentType<?> g = Registries.DATA_COMPONENT_TYPE.get(Identifier.of("minecraft", "enchantment_glint_override"));
				if (g != null) {
					copy.set((ComponentType<Object>) g, Boolean.TRUE);
					changed = true;
				}
			}
			if (!changed) return null;
			String s = copy.encode(mc.world.getRegistryManager()).toString();
			return s.length() > 4000 ? null : s;
		} catch (Exception e) {
			return null;
		}
	}

	/** For add-ons: the stack's server look (drawing components as SNBT), null for the plain item. Only grows. */
	public static String lookOf(ItemStack st) {
		return look(st);
	}

	/** Item stack drawn for a remembered item: with its server look when one was saved. */
	public static ItemStack lookStack(String look) {
		if (look == null) return null;
		return lookCache.computeIfAbsent(look, k -> {
			try {
				MinecraftClient mc = MinecraftClient.getInstance();
				if (mc.world == null) return ItemStack.EMPTY;
				return ItemStack.fromNbt(mc.world.getRegistryManager(), net.minecraft.nbt.StringNbtReader.parse(k)).orElse(ItemStack.EMPTY);
			} catch (Exception e) {
				return ItemStack.EMPTY;
			}
		});
	}

	/** Searchable tooltip lines (enchantments, potion effects, ...), lower case. */
	private static String extra(ItemStack st) {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			List<Text> lines = st.getTooltip(Item.TooltipContext.create(mc.world), mc.player, TooltipType.BASIC);
			StringBuilder b = new StringBuilder();
			for (int i = 1; i < lines.size() && b.length() < 200; i++) {
				String l = lines.get(i).getString().trim();
				if (l.isEmpty()) continue;
				if (b.length() > 0) b.append(" | ");
				b.append(l);
			}
			return b.toString();
		} catch (Exception e) {
			return "";
		}
	}

	private static void finishSession() {
		Session s = session;
		session = null;
		if (s == null || s.snapshot == null || !ensure()) return;
		Entry e = s.target;
		StorageMemory.Entry before = find(e);
		List<Rec> beforeItems = s.openSnapshot != null ? s.openSnapshot : before != null ? before.items : null;
		e.items = s.snapshot;
		e.slots = s.slots;
		e.used = s.used;
		StorageMemory.Entry old = find(e);
		if (old != null) {
			e.label = old.label;
			e.color = old.color;
			e.rules = old.rules;
			e.sortOrder = old.sortOrder;
		}
		if (s.openSnapshot != null) { // what the player stored or took during this visit
			for (Change c : diff(s.openSnapshot, s.snapshot)) ItemTrace.add(c.id, c.name, c.delta, c.delta > 0 ? "stored" : "taken", e);
		}
		e.time = System.currentTimeMillis();
		if (e.isEnder()) {
			ender = e;
		} else {
			Map<Long, Entry> d = dims.computeIfAbsent(e.dim, x -> new LinkedHashMap<>());
			if (e.partner != NONE) d.remove(e.partner);
			d.put(e.pos, e);
		}
		dirty = true;
		version++;
		flush();
		if (Config.autoUnmark) SearchScreen.onContainerSaved(e, beforeItems);
	}

	/** first time a remembered container looked gone (pos -> ms); forgotten only when still gone 10 s later */
	private static final Map<Long, Long> gone = new java.util.HashMap<>();

	/**
	 * Removes remembered containers whose block is gone (broken / replaced). Only in chunks the server really sent
	 * (no cached chunks of other mods such as Bobby: they have the blocks but no block entities) and only by the block
	 * itself (some containers of other mods have no block entity on the client); a container has to look gone twice,
	 * 10 s apart, before it is forgotten.
	 */
	private static void forgetBroken(MinecraftClient mc) {
		if (!ensure()) return;
		Map<Long, Entry> d = dims.get(String.valueOf(mc.world.getRegistryKey().getValue()));
		if (d == null || d.isEmpty()) {
			gone.clear();
			return;
		}
		Vec3d p = mc.player.getPos();
		long now = System.currentTimeMillis();
		boolean changed = false;
		java.util.Set<Long> still = new java.util.HashSet<>();
		for (Iterator<Entry> it = d.values().iterator(); it.hasNext(); ) {
			Entry e = it.next();
			BlockPos bp = e.blockPos();
			if (p.squaredDistanceTo(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5) > 64 * 64) continue;
			if (!mc.world.isChunkLoaded(bp.getX() >> 4, bp.getZ() >> 4)) continue;
			net.minecraft.world.chunk.WorldChunk chunk = mc.world.getChunk(bp.getX() >> 4, bp.getZ() >> 4);
			if (chunk == null || chunk.getClass() != net.minecraft.world.chunk.WorldChunk.class || chunk.isEmpty()) continue;
			BlockState state = mc.world.getBlockState(bp);
			String id = String.valueOf(Registries.BLOCK.getId(state.getBlock()));
			boolean there = id.equals(e.block) || mc.world.getBlockEntity(bp) != null
				|| e.block.isEmpty() && !state.isAir() // old entries without a block id
				|| e.block.endsWith("shulker_box") && id.endsWith("shulker_box"); // dyed / undyed
			if (there) continue;
			Long first = gone.get(e.pos);
			if (first == null) first = now;
			if (now - first >= 10_000) {
				it.remove();
				changed = true;
				PoxInventoryClient.LOG.info("[PoxInventory] forgot " + e.block + " at " + bp.getX() + " " + bp.getY() + " " + bp.getZ() + " (now " + id + ")");
			} else still.add(e.pos);
			gone.put(e.pos, first);
		}
		gone.keySet().retainAll(still);
		if (changed) {
			dirty = true;
			version++;
			flush();
		}
	}

	/** Stored entry for the same block (or its double chest partner). */
	private static Entry find(Entry e) {
		if (e.isEnder()) return ender;
		Map<Long, Entry> d = dims.get(e.dim);
		if (d == null) return null;
		Entry x = d.get(e.pos);
		if (x == null && e.partner != NONE) x = d.get(e.partner);
		return x;
	}

	/** The container of the open screen (stored entry if known, otherwise the one being recorded). */
	public static Entry target(Screen screen) {
		if (session == null || session.screen != screen) return null;
		Entry stored = ensure() ? find(session.target) : null;
		return stored != null ? stored : session.target;
	}

	/** Sets name and colour of a container; the entry is kept even before its contents are saved. */
	public static void setLabel(Entry e, String label, int color) {
		setLabel(e, label, color, e.rules);
	}

	public static void setLabel(Entry e, String label, int color, String rules) {
		setLabel(e, label, color, rules, e.sortOrder);
	}

	public static void setLabel(Entry e, String label, int color, String rules, int sortOrder) {
		if (!ensure()) return;
		e.sortOrder = sortOrder;
		e.label = label == null ? "" : label.trim();
		e.color = color;
		e.rules = rules == null ? "" : rules.trim();
		Entry stored = find(e);
		if (stored != null && stored != e) {
			stored.label = e.label;
			stored.color = e.color;
			stored.rules = e.rules;
			stored.sortOrder = e.sortOrder;
		} else if (stored == null) {
			if (e.time == 0) e.time = System.currentTimeMillis();
			if (e.isEnder()) ender = e;
			else dims.computeIfAbsent(e.dim, x -> new LinkedHashMap<>()).put(e.pos, e);
		}
		dirty = true;
		version++;
		flush();
	}

	/** Display name: own label, otherwise the screen title. */
	public static String nameOf(Entry e) {
		if (e.label != null && !e.label.isEmpty()) return e.label;
		String other = modLabel(e);
		if (other != null) return other;
		return e.title == null || e.title.isEmpty() ? "Container" : e.title;
	}

	/** 1.5.14: a name another Pox mod gave the block (e.g. "Storage"), either half of a double chest. */
	public static String modLabel(Entry e) {
		if (e.isEnder() || e.pos == NONE) return null;
		try {
			BlockPos b = BlockPos.fromLong(e.pos);
			String s = dev.pox.inventory.core.PoxLabels.get(e.dim, b.getX(), b.getY(), b.getZ());
			if (s == null && e.partner != NONE) {
				BlockPos q = BlockPos.fromLong(e.partner);
				s = dev.pox.inventory.core.PoxLabels.get(e.dim, q.getX(), q.getY(), q.getZ());
			}
			return s;
		} catch (LinkageError old) { // an older the shared without PoxLabels
			return null;
		}
	}

	// ------------------------------------------------------------------ queries

	public static List<Entry> all() {
		List<Entry> out = new ArrayList<>();
		if (!ensure()) return out;
		for (Map<Long, Entry> d : dims.values()) out.addAll(d.values());
		if (ender != null) out.add(ender);
		return out;
	}

	public static void forget(Entry e) {
		if (!ensure()) return;
		if (e.isEnder()) ender = null;
		else {
			Map<Long, Entry> d = dims.get(e.dim);
			if (d != null) d.remove(e.pos);
		}
		dirty = true;
		version++;
		flush();
	}

	public static void forgetAll() {
		if (!ensure()) return;
		dims.clear();
		ender = null;
		dirty = true;
		version++;
		flush();
	}

	public static String currentDim() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.world == null ? "" : String.valueOf(mc.world.getRegistryKey().getValue());
	}
}
