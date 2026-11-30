package dev.pox.inventory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.Registries;
import net.minecraft.screen.MerchantScreenHandler;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.TradeOffer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Remembers the trades of villagers / traders whose trading screen was opened (per world / server). */
public final class TradeMemory {
	private TradeMemory() {}

	public static final class Item {
		public String id, name, extra = "";
		public int count;
	}

	public static final class Offer {
		public Item buy1, buy2, sell;
		public boolean disabled;
	}

	public static final class Trader {
		public String uuid, name, dim;
		public long pos, time;
		public List<Offer> offers = new ArrayList<>();
	}

	private static String key;
	private static final Map<String, Trader> traders = new LinkedHashMap<>();

	private static Screen screen;
	private static MerchantScreenHandler handler;
	private static Trader pending;

	private static Path file(String k) {
		return Config.dir().resolve("storage").resolve(k + ".trades.json");
	}

	// ------------------------------------------------------------------ persistence

	@SuppressWarnings("unchecked")
	private static boolean ensure() {
		String k = WorldKey.current();
		if (k == null) return false;
		if (k.equals(key)) return true;
		key = k;
		traders.clear();
		try {
			if (Files.exists(file(k))) {
				Object o = Json.parse(Files.readString(file(k), StandardCharsets.UTF_8));
				if (o instanceof List<?> l) {
					for (Object x : l) {
						Map<String, Object> m = (Map<String, Object>) x;
						Trader t = new Trader();
						t.uuid = Json.s(m, "uuid", "");
						t.name = Json.s(m, "name", "Trader");
						t.dim = Json.s(m, "dim", "");
						t.pos = Json.l(m, "pos", 0);
						t.time = Json.l(m, "time", 0);
						if (m.get("offers") instanceof List<?> ol) {
							for (Object y : ol) {
								Map<String, Object> om = (Map<String, Object>) y;
								Offer of = new Offer();
								of.buy1 = readItem(om.get("b1"));
								of.buy2 = readItem(om.get("b2"));
								of.sell = readItem(om.get("s"));
								of.disabled = Json.b(om, "off", false);
								if (of.sell != null && of.buy1 != null) t.offers.add(of);
							}
						}
						traders.put(t.uuid, t);
					}
				}
			}
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not read trades: " + e);
		}
		return true;
	}

	@SuppressWarnings("unchecked")
	private static Item readItem(Object o) {
		if (!(o instanceof Map<?, ?>)) return null;
		Map<String, Object> m = (Map<String, Object>) o;
		Item i = new Item();
		i.id = Json.s(m, "id", "minecraft:air");
		i.name = Json.s(m, "n", i.id);
		i.count = Json.i(m, "c", 1);
		i.extra = Json.s(m, "x", "");
		return i;
	}

	private static Map<String, Object> writeItem(Item i) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", i.id);
		m.put("n", i.name);
		m.put("c", i.count);
		if (!i.extra.isEmpty()) m.put("x", i.extra);
		return m;
	}

	private static void save() {
		List<Object> l = new ArrayList<>();
		for (Trader t : traders.values()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("uuid", t.uuid);
			m.put("name", t.name);
			m.put("dim", t.dim);
			m.put("pos", t.pos);
			m.put("time", t.time);
			List<Object> ol = new ArrayList<>();
			for (Offer of : t.offers) {
				Map<String, Object> om = new LinkedHashMap<>();
				om.put("b1", writeItem(of.buy1));
				if (of.buy2 != null) om.put("b2", writeItem(of.buy2));
				om.put("s", writeItem(of.sell));
				if (of.disabled) om.put("off", true);
				ol.add(om);
			}
			m.put("offers", ol);
			l.add(m);
		}
		try {
			Path f = file(key);
			Files.createDirectories(f.getParent());
			Files.writeString(f, Json.write(l), StandardCharsets.UTF_8);
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not save trades: " + e);
		}
	}

	// ------------------------------------------------------------------ capture

	public static void onScreenOpened(HandledScreen<?> s) {
		if (!Config.tradesEnabled || !(s.getScreenHandler() instanceof MerchantScreenHandler h)) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || !ensure()) return;
		if (handler == h) {
			screen = s;
			return;
		}
		if (!(mc.crosshairTarget instanceof EntityHitResult ehr)) return;
		Entity ent = ehr.getEntity();
		Trader t = new Trader();
		t.uuid = ent.getUuidAsString();
		t.name = s.getTitle().getString();
		t.dim = StorageMemory.currentDim();
		Vec3d p = ent.getPos();
		t.pos = BlockPos.ofFloored(p.x, p.y, p.z).asLong();
		screen = s;
		handler = h;
		pending = t;
	}

	public static void tick(MinecraftClient mc) {
		if (pending == null) return;
		if (mc.currentScreen != screen) { // closed before the offers arrived
			pending = null;
			handler = null;
			return;
		}
		List<TradeOffer> offers = handler.getRecipes();
		if (offers == null || offers.isEmpty()) return;
		Trader t = pending;
		pending = null;
		for (TradeOffer o : offers) {
			Offer of = new Offer();
			of.buy1 = item(o.getDisplayedFirstBuyItem());
			of.buy2 = item(o.getDisplayedSecondBuyItem());
			of.sell = item(o.getSellItem());
			of.disabled = o.isDisabled();
			if (of.buy1 != null && of.sell != null) t.offers.add(of);
		}
		t.time = System.currentTimeMillis();
		traders.put(t.uuid, t);
		save();
	}

	private static Item item(ItemStack st) {
		if (st == null || st.isEmpty()) return null;
		Item i = new Item();
		i.id = String.valueOf(Registries.ITEM.getId(st.getItem()));
		i.name = st.getName().getString();
		i.count = st.getCount();
		try { // enchantments of books etc.
			MinecraftClient mc = MinecraftClient.getInstance();
			List<Text> lines = st.getTooltip(net.minecraft.item.Item.TooltipContext.create(mc.world), mc.player, TooltipType.BASIC);
			StringBuilder b = new StringBuilder();
			for (int k = 1; k < lines.size() && b.length() < 120; k++) {
				String l = lines.get(k).getString().trim();
				if (l.isEmpty()) continue;
				if (b.length() > 0) b.append(", ");
				b.append(l);
			}
			i.extra = b.toString();
		} catch (Exception ignored) {
		}
		return i;
	}

	// ------------------------------------------------------------------ queries

	public static List<Trader> all() {
		return ensure() ? new ArrayList<>(traders.values()) : new ArrayList<>();
	}

	public static void forget(Trader t) {
		if (!ensure()) return;
		traders.remove(t.uuid);
		save();
	}

	public static void onLeave() {
		key = null;
		traders.clear();
		pending = null;
		handler = null;
	}
}
