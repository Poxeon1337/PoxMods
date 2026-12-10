package dev.pox.poxjournal;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds: blocks the player places. Placed blocks near an open project of the player (started by hand) count into it.
 * Otherwise they are gathered into "sites" (same dimension, within {@link #RADIUS} blocks of the site's middle, same
 * day); a site that reaches the setting's block count becomes a build entry, which then keeps counting.
 */
public final class Builds {
	private Builds() {}

	static final int RADIUS = 48, PROJECT_RADIUS = 64;

	private static final class Site {
		String dim;
		LocalDate day;
		double cx, cz, sy;
		int count;
		Entry entry;
	}

	private static final List<Site> SITES = new ArrayList<>();

	/** A block the player placed (from the interaction mixin, client thread). */
	public static void placed(BlockPos pos) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Store.loaded() || Store.readingOther() || mc.world == null || pos == null) return;
		String dim = mc.world.getRegistryKey().getValue().toString();
		// an open project of the player nearby takes it
		Entry best = null;
		double bestD = PROJECT_RADIUS * PROJECT_RADIUS;
		for (Entry e : Store.data().entries) {
			if (!e.open || !dim.equals(e.dim)) continue;
			double dx = e.x - pos.getX(), dz = e.z - pos.getZ(), dd = dx * dx + dz * dz;
			if (dd <= bestD) {
				best = e;
				bestD = dd;
			}
		}
		if (best != null) {
			best.blocks++;
			best.detail = best.blocks + " blocks placed · open";
			Store.changed();
			return;
		}
		if (!Config.get().builds) return;
		LocalDate today = LocalDate.now();
		SITES.removeIf(s -> !s.day.equals(today));
		Site site = null;
		for (Site s : SITES) {
			double dx = s.cx - pos.getX(), dz = s.cz - pos.getZ();
			if (s.dim.equals(dim) && dx * dx + dz * dz <= RADIUS * RADIUS) {
				site = s;
				break;
			}
		}
		if (site == null) {
			site = new Site();
			site.dim = dim;
			site.day = today;
			site.cx = pos.getX();
			site.cz = pos.getZ();
			site.sy = pos.getY();
			// a build already written down here today (before a rejoin) goes on counting, no second line
			Entry old = nearBuild(dim, pos.getX(), pos.getZ(), today, null);
			if (old != null) {
				site.entry = old;
				site.count = old.blocks;
				site.cx = old.x;
				site.cz = old.z;
				site.sy = old.y;
			}
			SITES.add(site);
		}
		// the middle follows the blocks slowly
		site.count++;
		site.cx += (pos.getX() - site.cx) / site.count;
		site.cz += (pos.getZ() - site.cz) / site.count;
		site.sy += (pos.getY() - site.sy) / site.count;
		int need = Config.get().buildBlocks;
		if (site.entry == null && site.count >= need) {
			Entry e = new Entry();
			e.kind = Kind.BUILD.name();
			e.dim = dim;
			e.x = (int) Math.round(site.cx);
			e.y = (int) Math.round(site.sy);
			e.z = (int) Math.round(site.cz);
			e.title = name(dim, e.x, e.y, e.z, mc);
			e.blocks = site.count;
			e.detail = e.blocks + " blocks placed today";
			site.entry = Store.add(e);
			Recorder.announce(site.entry);
		} else if (site.entry != null) {
			if (Store.byId(site.entry.id) == null) return; // deleted by the player: stays deleted today
			site.entry.blocks = site.count;
			site.entry.detail = site.count + " blocks placed today";
			Store.changed();
		}
	}

	/** An automatic build of that day in that dimension within RADIUS, or null. */
	static Entry nearBuild(String dim, int x, int z, LocalDate day, Entry not) {
		if (!Store.loaded()) return null;
		for (Entry e : Store.of(day)) {
			if (e == not || e.kind() != Kind.BUILD || e.manual || !dim.equals(e.dim)) continue;
			double dx = e.x - x, dz = e.z - z;
			if (dx * dx + dz * dz <= RADIUS * RADIUS) return e;
		}
		return null;
	}

	/** A name for a build: after the player's waypoint close by, else after the biome, else the place. */
	static String name(String dim, int x, int y, int z, MinecraftClient mc) {
		String wp = waypointNear(Store.data(), dim, x, z);
		if (wp != null) return "Build at " + wp;
		try {
			if (mc != null && mc.world != null) {
				var key = mc.world.getBiome(new BlockPos(x, y, z)).getKey();
				if (key.isPresent()) return "Build in " + Names.biome(key.get().getValue().toString());
			}
		} catch (Exception ignored) {
		}
		return "Build near " + x + " " + z;
	}

	/** The name of the nearest waypoint the journal knows within 96 blocks, or null. */
	static String waypointNear(Store.Data d, String dim, int x, int z) {
		String best = null;
		double bestD = 96 * 96;
		for (Entry e : d.entries) {
			if (e.kind() != Kind.PLACE || !e.title.startsWith("Waypoint: ") || !e.hasPos() || !dim.equals(e.dim)) continue;
			double dx = e.x - x, dz = e.z - z, dd = dx * dx + dz * dz;
			if (dd < bestD) {
				bestD = dd;
				best = e.title.substring("Waypoint: ".length()).trim();
			}
		}
		return best == null || best.isEmpty() ? null : best;
	}

	private static final java.util.regex.Pattern AUTO_NAME = java.util.regex.Pattern.compile("^Build near -?\\d+ -?\\d+$");

	/**
	 * Old journals: automatic builds of a day close together (written twice after a rejoin) become one, and builds
	 * only named by their place get the name of a waypoint close by. Not touched: builds with a note, pin, sticker
	 * or tag. True when something changed.
	 */
	public static boolean tidy(Store.Data d) {
		boolean changed = false;
		List<Entry> builds = new ArrayList<>();
		for (Entry e : d.entries) if (e.kind() == Kind.BUILD && !e.manual && e.hasPos()) builds.add(e);
		builds.sort((a, b) -> Long.compare(a.time, b.time));
		List<Entry> gone = new ArrayList<>();
		for (int i = 0; i < builds.size(); i++) {
			Entry a = builds.get(i);
			if (gone.contains(a)) continue;
			for (int j = i + 1; j < builds.size(); j++) {
				Entry b = builds.get(j);
				if (gone.contains(b) || !a.day().equals(b.day()) || !a.dim.equals(b.dim)) continue;
				double dx = a.x - b.x, dz = a.z - b.z;
				if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
				if (!b.note.isEmpty() || b.pinned || !b.stickers.isEmpty() || !b.tags.isEmpty()) continue;
				a.blocks += b.blocks;
				a.detail = a.blocks + " blocks placed today";
				gone.add(b);
			}
		}
		if (!gone.isEmpty()) {
			d.entries.removeAll(gone);
			changed = true;
		}
		for (Entry e : d.entries) {
			if (e.kind() != Kind.BUILD || e.manual || !e.hasPos() || !AUTO_NAME.matcher(e.title).matches()) continue;
			String wp = waypointNear(d, e.dim, e.x, e.z);
			if (wp != null) {
				e.title = "Build at " + wp;
				changed = true;
			}
		}
		return changed;
	}

	/** Twice a second: nothing yet (sites live in memory for the day). */
	static void tick(MinecraftClient mc) {
	}

	/** Leaving the world: sites start fresh. */
	static void reset() {
		SITES.clear();
	}

	/** The player starts a build project where he stands. */
	public static Entry startProject(String name) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Entry e = new Entry();
		e.kind = Kind.BUILD.name();
		e.manual = true;
		e.open = true;
		e.title = name == null || name.isBlank() ? "Build project" : name.trim();
		e.detail = "0 blocks placed · open";
		Recorder.at(e, mc);
		return Store.add(e);
	}

	public static void finish(Entry e) {
		e.open = false;
		e.detail = e.blocks + " blocks placed · finished " + LocalDate.now();
		Store.changed();
	}
}
