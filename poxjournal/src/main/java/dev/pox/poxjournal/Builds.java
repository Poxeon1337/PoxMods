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
			e.title = "Build near " + e.x + " " + e.z;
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
