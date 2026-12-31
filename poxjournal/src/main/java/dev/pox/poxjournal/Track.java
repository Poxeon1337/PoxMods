package dev.pox.poxjournal;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.item.ItemStack;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Measures the day: way and distance (on foot, flying, riding, swimming), highest and lowest point, rain, the
 * Minecraft days of the main world, bosses, legendary / mythical Pokémon, Pokémon battles or killed mobs, and what was
 * lost at a death (only when the world does not keep the inventory).
 */
public final class Track {
	private Track() {}

	private static double lx, ly, lz;
	private static String ldim;
	private static boolean have;
	private static int ticks;
	private static boolean dirty;
	/** Last route point per dimension. */
	private static final Map<String, int[]> lastPoint = new HashMap<>();
	/** True after joining a server until the main world was seen again (its time is then read fresh). */
	private static boolean stale = true;

	/** A new connection (not a world switch on the same server): the Minecraft day is read fresh. */
	public static void joined() {
		stale = true;
		have = false;
		lastPoint.clear();
		hits.clear();
		bosses.clear();
		battle = null;
		pendingDeath = null;
	}

	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		ClientWorld w = mc.world;
		if (p == null || w == null || !Store.loaded() || Store.readingOther()) return;
		Config c = Config.get();
		Store.Day day = Store.today();
		String dim = w.getRegistryKey().getValue().toString();
		ticks++;
		if (c.travel) travel(p, day, dim);
		days(w, day, dim, c);
		if (ticks % 40 == 0 && c.rainStains && !day.rain && w.isRaining() && w.isSkyVisible(p.getBlockPos())
			&& w.getBiome(p.getBlockPos()).value().hasPrecipitation()) {
			day.rain = true;
			dirty = true;
		}
		if (ticks % 40 == 7) met(w, p, day, dim);
		if (ticks % 20 == 0) {
			if (c.bosses) bosses(mc, w, p);
			if (c.legends && Cobble.LOADED) legends(mc, w);
			inventory(p);
		}
		if (c.tally && Cobble.LOADED) battles(day);
		if (c.tally && !Cobble.LOADED && ticks % 5 == 0) kills(w, day);
		death(mc, p);
		if (dirty && ticks % 20 == 0) {
			dirty = false;
			Store.changed();
		}
	}

	// ------------------------------------------------------------------ way, distance, height

	private static void travel(ClientPlayerEntity p, Store.Day day, String dim) {
		double x = p.getX(), y = p.getY(), z = p.getZ();
		if (!have || !dim.equals(ldim)) {
			have = true;
			ldim = dim;
		} else {
			double dx = x - lx, dy = y - ly, dz = z - lz;
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			// a jump of more than 12 blocks in one tick is a teleport, not a way
			if (d > 0.01 && d < 12) {
				if (p.hasVehicle()) day.ride += d;
				else if (p.isFallFlying() || p.getAbilities().flying) day.fly += d;
				else if (p.isTouchingWater() || p.isSwimming()) day.swim += d;
				else day.walk += Math.sqrt(dx * dx + dz * dz);
				dirty = true;
			}
		}
		lx = x;
		ly = y;
		lz = z;
		int by = p.getBlockY();
		if (by < day.minY || by > day.maxY) {
			day.minY = Math.min(day.minY, by);
			day.maxY = Math.max(day.maxY, by);
			dirty = true;
		}
		// the way for the day's map: a point every 12 blocks
		int bx = p.getBlockX(), bz = p.getBlockZ();
		int[] last = lastPoint.get(dim);
		if (last == null || (bx - last[0]) * (bx - last[0]) + (bz - last[1]) * (bz - last[1]) >= 144) {
			List<Integer> r = day.route.computeIfAbsent(dim, k -> new ArrayList<>());
			if (r.size() < 8000) {
				// a jump (teleport, nether portal): a break in the line
				if (last != null && (Math.abs(bx - last[0]) > 200 || Math.abs(bz - last[1]) > 200)) {
					r.add(Integer.MIN_VALUE);
					r.add(Integer.MIN_VALUE);
				}
				r.add(bx);
				r.add(bz);
				dirty = true;
			}
			lastPoint.put(dim, new int[] {bx, bz});
		}
	}

	// ------------------------------------------------------------------ creatures met (the Herald, the Pokédex)

	/** Mobs and Pokémon within 24 blocks that the player can see: met (ever and today). */
	private static void met(ClientWorld w, ClientPlayerEntity p, Store.Day day, String dim) {
		Store.Data d = Store.data();
		for (Entity e : w.getEntities()) {
			if (!(e instanceof LivingEntity) || e == p || e instanceof net.minecraft.entity.player.PlayerEntity) continue;
			if (e.squaredDistanceTo(p) > 24 * 24 || e.isInvisible() || !p.canSee(e)) continue;
			String key;
			if (Cobble.isPokemon(e)) {
				Dex.met(e, dim);
				Object sp = Cobble.call(Cobble.call(e, "getPokemon"), "getSpecies");
				String name = String.valueOf(Cobble.call(sp, "getName"));
				if (sp == null || name.isEmpty() || "null".equals(name)) continue;
				key = "mon:" + Dex.id(name);
			} else {
				var id = net.minecraft.registry.Registries.ENTITY_TYPE.getId(e.getType());
				key = "mob:" + ("minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString());
			}
			if (day.met.add(key)) dirty = true;
			if (!d.met.containsKey(key)) {
				d.met.put(key, System.currentTimeMillis());
				dirty = true;
			}
		}
	}

	// ------------------------------------------------------------------ Minecraft days of the main world

	/** Name of the world the player is in: dimension and spawn point (worlds on one server differ by spawn). */
	public static String worldKey(ClientWorld w) {
		var s = w.getSpawnPos();
		// asked every tick: the text is made again only when the world or its spawn point changed
		if (w == keyWorld.get() && s.equals(keySpawn)) return keyText;
		keyWorld = new java.lang.ref.WeakReference<>(w);
		keySpawn = s.toImmutable();
		keyText = w.getRegistryKey().getValue() + " " + s.getX() + " " + s.getY() + " " + s.getZ();
		return keyText;
	}

	private static java.lang.ref.WeakReference<ClientWorld> keyWorld = new java.lang.ref.WeakReference<>(null);
	private static net.minecraft.util.math.BlockPos keySpawn;
	private static String keyText;

	/** The world the player is in now becomes the one whose days are counted. */
	public static void countHere() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || !Store.loaded()) return;
		Store.data().mainWorld = worldKey(mc.world);
		Store.data().mcTicks = mc.world.getTimeOfDay();
		stale = false;
		Store.changed();
	}

	public static boolean inMainWorld() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.world != null && Store.loaded() && worldKey(mc.world).equals(Store.data().mainWorld);
	}

	private static void days(ClientWorld w, Store.Day day, String dim, Config c) {
		Store.Data d = Store.data();
		boolean cycle = !w.getDimension().hasFixedTime();
		// the book's main world: the first world with day and night it was in
		if (d.mainWorld.isEmpty() && cycle && ticks > 60) {
			d.mainWorld = worldKey(w);
			dirty = true;
		}
		if (d.mainWorld.isEmpty()) return;
		if (worldKey(w).equals(d.mainWorld)) {
			d.mcTicks = w.getTimeOfDay();
			stale = false;
		} else if (!stale && d.mcTicks >= 0) {
			d.mcTicks++; // counts on by itself while the player is in another world
		}
		if (stale || d.mcTicks < 0 || !c.mcDays) return;
		long n = d.mcTicks / 24000 + 1;
		if (day.mcFrom < 0 || n < day.mcFrom) {
			day.mcFrom = n;
			dirty = true;
		}
		if (n > day.mcTo) {
			day.mcTo = n;
			dirty = true;
		}
	}

	// ------------------------------------------------------------------ bosses

	private record Boss(String name, Entity e) {}

	private static final Map<String, Boss> bosses = new HashMap<>();

	private static void bosses(MinecraftClient mc, ClientWorld w, ClientPlayerEntity p) {
		Store.Data d = Store.data();
		for (Entity e : w.getEntities()) {
			String name = e instanceof WitherEntity ? "the Wither" : e instanceof EnderDragonEntity ? "the Ender Dragon"
				: e instanceof WardenEntity ? "a Warden" : null;
			if (name == null || e.squaredDistanceTo(p) > 96 * 96) continue;
			String id = e.getUuid().toString();
			bosses.putIfAbsent(id, new Boss(name, e));
			if (d.seenRare.add(id)) {
				dirty = true;
				Entry en = new Entry();
				en.kind = Kind.ADVANCEMENT.name();
				en.title = "Met " + name;
				en.detail = "Boss";
				Recorder.at(en, mc);
				Recorder.announce(Store.add(en));
			}
		}
		// a boss that dies near the player was beaten (wardens are only met: they dig away)
		for (Iterator<Map.Entry<String, Boss>> it = bosses.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, Boss> b = it.next();
			Entity e = b.getValue().e();
			boolean dead = e instanceof LivingEntity le && (le.isDead() || le.getHealth() <= 0);
			if (dead && !b.getValue().name().equals("a Warden") && d.seenRare.add(b.getKey() + ":beaten")) {
				Entry en = new Entry();
				en.kind = Kind.ADVANCEMENT.name();
				en.title = "Beat " + b.getValue().name();
				en.detail = "Boss";
				Recorder.at(en, mc);
				Recorder.announce(Store.add(en));
				dirty = true;
			}
			if (dead || e.isRemoved()) it.remove();
		}
	}

	// ------------------------------------------------------------------ Cobblemon: legendary / mythical, battles

	private static void legends(MinecraftClient mc, ClientWorld w) {
		Store.Data d = Store.data();
		for (Entity e : w.getEntities()) {
			if (!Cobble.isPokemon(e) || d.seenRare.contains(e.getUuid().toString())) continue;
			if (e instanceof net.minecraft.entity.Tameable t && t.getOwnerUuid() != null) continue; // someone's own (never by name: other names in the real game)
			Object mon = Cobble.call(e, "getPokemon");
			Object sp = Cobble.call(mon, "getSpecies");
			Object labels = Cobble.call(sp, "getLabels");
			if (!(labels instanceof java.util.Collection<?> l)) continue;
			String what = l.contains("mythical") ? "Mythical" : l.contains("legendary") ? "Legendary" : null;
			if (what == null) continue;
			d.seenRare.add(e.getUuid().toString());
			dirty = true;
			String name = String.valueOf(Cobble.call(sp, "getName"));
			Object lvl = Cobble.call(mon, "getLevel");
			boolean shiny = Boolean.TRUE.equals(Cobble.call(mon, "getShiny"));
			Entry en = new Entry();
			en.kind = Kind.POKEMON.name();
			en.title = what + " Pokémon met: " + (shiny ? "shiny " : "") + name + (lvl != null ? " (Lv " + lvl + ")" : "");
			en.detail = what + " encounter";
			en.x = e.getBlockX();
			en.y = e.getBlockY();
			en.z = e.getBlockZ();
			en.dim = w.getRegistryKey().getValue().toString();
			Recorder.announce(Store.add(en));
		}
	}

	private static Object battle;
	private static boolean battleWon, battleLost;

	private static void battles(Store.Day day) {
		Object b = Cobble.battle();
		if (b != null && b != battle) {
			day.battles++;
			if (Boolean.TRUE.equals(Cobble.call(b, "isPvW"))) day.battlesWild++;
			else if (Boolean.TRUE.equals(Cobble.call(b, "isPvP"))) day.battlesPlayer++;
			else day.battlesTrainer++;
			battleWon = battleLost = false;
			dirty = true;
		}
		if (b != null) {
			// who is still standing (read each tick: at the end the battle is simply gone)
			int[] left = Cobble.standing(b, MinecraftClient.getInstance().player.getUuid());
			if (left != null) {
				battleWon = left[1] == 0 && left[0] > 0;
				battleLost = left[0] == 0;
			}
		}
		if (b == null && battle != null && battleWon && !battleLost) {
			day.battlesWon++;
			dirty = true;
		}
		battle = b;
	}

	// ------------------------------------------------------------------ mobs killed (without Cobblemon)

	/** Entity ids the player hit lately -> when. */
	private static final Map<Integer, Long> hits = new LinkedHashMap<>();

	/** From the attack callback: the player hit this entity. */
	public static void hit(Entity e) {
		if (!(e instanceof LivingEntity) || e instanceof ClientPlayerEntity) return;
		hits.put(e.getId(), System.currentTimeMillis());
		if (hits.size() > 64) hits.remove(hits.keySet().iterator().next());
	}

	private static void kills(ClientWorld w, Store.Day day) {
		long now = System.currentTimeMillis();
		for (Iterator<Map.Entry<Integer, Long>> it = hits.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Integer, Long> h = it.next();
			Entity e = w.getEntityById(h.getKey());
			if (e instanceof LivingEntity le && (le.isDead() || le.getHealth() <= 0)) {
				if (!(e instanceof net.minecraft.entity.player.PlayerEntity)) {
					day.kills++;
					dirty = true;
				}
				it.remove();
			} else if (e == null || now - h.getValue() > 6000) it.remove();
		}
	}

	// ------------------------------------------------------------------ death report

	/** What the player carried a moment ago: name -> count. */
	private static Map<String, Integer> carried = new LinkedHashMap<>();
	private static Entry pendingDeath;
	private static long diedAt;
	/** The things lying at the death place: when and where, for the timer note. */
	public static long lostAt;
	public static int lostX, lostY, lostZ;
	public static String lostDim;
	private static int lostCount;
	private static Map<String, Integer> lostItems = new LinkedHashMap<>();

	private static Map<String, Integer> count(ClientPlayerEntity p) {
		Map<String, Integer> m = new LinkedHashMap<>();
		List<ItemStack> all = new ArrayList<>(p.getInventory().main);
		all.addAll(p.getInventory().armor);
		all.addAll(p.getInventory().offHand);
		for (ItemStack s : all) if (!s.isEmpty()) m.merge(s.getName().getString(), s.getCount(), Integer::sum);
		return m;
	}

	private static int total(Map<String, Integer> m) {
		int n = 0;
		for (int v : m.values()) n += v;
		return n;
	}

	private static void inventory(ClientPlayerEntity p) {
		if (p.isDead() || p.getHealth() <= 0 || pendingDeath != null) return;
		carried = count(p);
		// picked most of the lost things up again: the timer note goes
		if (lostAt > 0 && lostCount > 0) {
			int back = 0;
			for (Map.Entry<String, Integer> l : lostItems.entrySet()) back += Math.min(l.getValue(), carried.getOrDefault(l.getKey(), 0));
			if (back * 2 >= lostCount) lostAt = 0;
		}
	}

	/** A death was written down: after the respawn we see whether the things are gone. */
	public static void died(Entry e) {
		if (!Config.get().deathReport || e == null) return;
		// learned again on every death (the rule can be switched)
		if (carried.isEmpty()) return;
		pendingDeath = e;
		diedAt = System.currentTimeMillis();
	}

	private static void death(MinecraftClient mc, ClientPlayerEntity p) {
		if (lostAt > 0 && System.currentTimeMillis() - lostAt > 5 * 60_000L) lostAt = 0;
		if (pendingDeath == null) return;
		if (System.currentTimeMillis() - diedAt > 10 * 60_000L) {
			pendingDeath = null;
			return;
		}
		if (p.isDead() || p.getHealth() <= 0 || ticks % 10 != 0) return;
		// alive again: still carrying most of it = the world keeps the inventory
		Map<String, Integer> now = count(p);
		Entry e = pendingDeath;
		pendingDeath = null;
		int before = total(carried), after = total(now);
		boolean keeps = after >= before / 2;
		Store.data().keepInventory = keeps;
		dirty = true;
		if (keeps) return;
		List<Map.Entry<String, Integer>> list = new ArrayList<>(carried.entrySet());
		list.sort((a, b) -> b.getValue() - a.getValue());
		e.lost = new ArrayList<>();
		for (Map.Entry<String, Integer> en : list) e.lost.add(en.getValue() + " " + en.getKey());
		Store.changed();
		if (e.hasPos()) {
			lostAt = diedAt;
			lostX = e.x;
			lostY = e.y;
			lostZ = e.z;
			lostDim = e.dim;
			lostCount = before;
			lostItems = new LinkedHashMap<>(carried);
		}
	}

	/** Seconds until the things at the death place are gone (items vanish after 5 minutes in loaded chunks). */
	public static int lostSecondsLeft() {
		if (lostAt <= 0) return -1;
		return (int) Math.max(0, (lostAt + 5 * 60_000L - System.currentTimeMillis()) / 1000);
	}

	/** Bench: the data a fresh join starts with. */
	public static void benchReset() {
		joined();
		carried = new LinkedHashMap<>();
		lostAt = 0;
	}

	static LocalDate today() {
		return LocalDate.now();
	}
}
