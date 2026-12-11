package dev.pox.poxjournal;

import dev.pox.poxjournal.book.Ink;
import dev.pox.poxjournal.book.Quad;
import dev.pox.poxjournal.book.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import dev.pox.poxjournal.core.PoxHud;

import java.util.ArrayList;
import java.util.List;

/**
 * Expeditions: the player sets out (named), the journal draws the way in ink, puts a tent where each night was
 * spent and counts what the road gave. Near home again (after being far away) the expedition ends by itself and the
 * book stamps it "Back home". While one runs, a small brass compass on the HUD points home.
 */
public final class Expeditions {
	private Expeditions() {}

	/** One expedition. */
	public static final class Expedition {
		public long id;
		public String name = "";
		/** Set out / came back (ms, end 0 = still on the road). */
		public long start, end;
		/** Where it started (home): dimension and block. */
		public String dim = "";
		public int hx, hy, hz;
		/** The way: x, z, x, z ... (a point every 16 blocks, in the home dimension). */
		public List<Integer> route = new ArrayList<>();
		/** Nights spent on the road: x, z pairs. */
		public List<Integer> nights = new ArrayList<>();
		/** Furthest from home (blocks). */
		public int furthest;
		/** Ended near home by itself (the "Back home" stamp), else ended by hand. */
		public boolean home;
		/** The stamp was shown in the book. */
		public boolean stamped;
		/** The player's note for the chapter. */
		public String note = "";

		public void fix() {
			if (name == null) name = "";
			if (dim == null) dim = "";
			if (route == null) route = new ArrayList<>();
			if (nights == null) nights = new ArrayList<>();
			if (note == null) note = "";
		}

		public boolean running() {
			return end == 0;
		}

		/** Days on the road (counted as real days, at least 1). */
		public int days() {
			long to = end == 0 ? System.currentTimeMillis() : end;
			java.time.LocalDate a = java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
			java.time.LocalDate b = java.time.Instant.ofEpochMilli(to).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
			return (int) Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(a, b) + 1);
		}

		/** Blocks along the way. */
		public double length() {
			double d = 0;
			for (int i = 2; i + 1 < route.size(); i += 2) {
				int x0 = route.get(i - 2), z0 = route.get(i - 1), x1 = route.get(i), z1 = route.get(i + 1);
				if (x0 == Integer.MIN_VALUE || x1 == Integer.MIN_VALUE) continue;
				d += Math.sqrt((double) (x1 - x0) * (x1 - x0) + (double) (z1 - z0) * (z1 - z0));
			}
			return d;
		}

		/** The journal's entries written while on the road. */
		public List<Entry> entries() {
			List<Entry> out = new ArrayList<>();
			if (!Store.loaded()) return out;
			long to = end == 0 ? Long.MAX_VALUE : end;
			for (Entry e : Store.data().entries) if (e.time >= start && e.time <= to) out.add(e);
			out.sort((a, b) -> Long.compare(a.time, b.time));
			return out;
		}
	}

	/** The expedition on the road now, or null. */
	public static Expedition current() {
		if (!Store.loaded()) return null;
		for (Expedition x : Store.data().expeditions) if (x.running()) return x;
		return null;
	}

	/** Sets out from where the player stands. */
	public static Expedition start(String name) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Store.loaded() || mc.player == null || mc.world == null) return null;
		Expedition old = current();
		if (old != null) finish(old, false);
		Expedition x = new Expedition();
		Store.Data d = Store.data();
		x.id = d.nextId++;
		x.name = name == null || name.isBlank() ? "Expedition " + (d.expeditions.size() + 1) : name.trim();
		x.start = System.currentTimeMillis();
		x.dim = mc.world.getRegistryKey().getValue().toString();
		x.hx = mc.player.getBlockX();
		x.hy = mc.player.getBlockY();
		x.hz = mc.player.getBlockZ();
		x.route.add(x.hx);
		x.route.add(x.hz);
		d.expeditions.add(x);
		Entry e = new Entry();
		e.kind = Kind.PLACE.name();
		e.title = "Set out: " + x.name;
		e.detail = "Expedition";
		e.dim = x.dim;
		e.x = x.hx;
		e.y = x.hy;
		e.z = x.hz;
		Store.add(e);
		Store.changed();
		return x;
	}

	/** Ends the expedition (home: came back near the start by itself). */
	public static void finish(Expedition x, boolean home) {
		if (x == null || !x.running()) return;
		x.end = System.currentTimeMillis();
		x.home = home;
		MinecraftClient mc = MinecraftClient.getInstance();
		Entry e = new Entry();
		e.kind = Kind.PLACE.name();
		e.title = (home ? "Back home: " : "Expedition ended: ") + x.name;
		e.detail = x.days() + (x.days() == 1 ? " day, " : " days, ") + dev.pox.poxjournal.book.Pages.distText(x.length());
		if (mc.player != null && mc.world != null) {
			e.dim = mc.world.getRegistryKey().getValue().toString();
			e.x = mc.player.getBlockX();
			e.y = mc.player.getBlockY();
			e.z = mc.player.getBlockZ();
		}
		Store.add(e);
		Store.changed();
	}

	/** The expedition whose "Back home" stamp has not been shown yet. */
	public static Expedition toStamp() {
		if (!Store.loaded()) return null;
		for (Expedition x : Store.data().expeditions) if (!x.running() && x.home && !x.stamped) return x;
		return null;
	}

	private static long lastTime = -1;
	private static int ticks;

	/** Every tick: the way, the nights, coming home. */
	public static void tick(MinecraftClient mc) {
		Expedition x = current();
		ClientPlayerEntity p = mc.player;
		ClientWorld w = mc.world;
		if (x == null || p == null || w == null) {
			lastTime = -1;
			return;
		}
		ticks++;
		String dim = w.getRegistryKey().getValue().toString();
		boolean homeDim = dim.equals(x.dim);
		int bx = p.getBlockX(), bz = p.getBlockZ();
		if (homeDim && ticks % 10 == 0) {
			int n = x.route.size();
			int lx = n >= 2 ? x.route.get(n - 2) : Integer.MIN_VALUE, lz = n >= 2 ? x.route.get(n - 1) : Integer.MIN_VALUE;
			long dd = lx == Integer.MIN_VALUE ? Long.MAX_VALUE : (long) (bx - lx) * (bx - lx) + (long) (bz - lz) * (bz - lz);
			if (dd >= 256 && x.route.size() < 12000) {
				// a jump (teleport, portal back): a break in the line
				if (lx != Integer.MIN_VALUE && dd > 300L * 300L) {
					x.route.add(Integer.MIN_VALUE);
					x.route.add(Integer.MIN_VALUE);
				}
				x.route.add(bx);
				x.route.add(bz);
				int far = (int) Math.sqrt((double) (bx - x.hx) * (bx - x.hx) + (double) (bz - x.hz) * (bz - x.hz));
				if (far > x.furthest) x.furthest = far;
				Store.changed();
			}
		}
		// a night on the road: the evening comes (time of day passes 13000) in a world with days
		if (w.getDimension().hasFixedTime()) lastTime = -1;
		else {
			long t = w.getTimeOfDay() % 24000L;
			if (lastTime >= 0 && lastTime < 13000 && t >= 13000 && homeDim) {
				x.nights.add(bx);
				x.nights.add(bz);
				Store.changed();
			}
			lastTime = t;
		}
		// home again: near the start after having been far away, and a while on the road
		if (homeDim && ticks % 20 == 0 && x.furthest >= 300 && System.currentTimeMillis() - x.start > 5 * 60_000L) {
			double d = Math.sqrt((double) (bx - x.hx) * (bx - x.hx) + (double) (bz - x.hz) * (bz - x.hz));
			if (d < 48) finish(x, true);
		}
	}

	// ------------------------------------------------------------------ HUD: the brass compass

	public static final String HUD = "poxjournal:compass";
	private static final Identifier COMPASS = Identifier.of("poxjournal", "textures/book/compass.png");

	public static void render(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden || mc.player == null || mc.world == null || !Config.get().expeditionCompass) return;
		boolean editor = PoxHud.isEditorOpen();
		Expedition x = current();
		if (x == null && !editor) return;
		Theme th = Theme.of(Config.get().theme);
		int size = 34, w = 128, h = 40;
		int px = 4, py = g.getScaledWindowHeight() / 4 - h - 6;
		String name = x == null ? "To the Ice Spikes" : x.name;
		String days = x == null ? "day 3" : "day " + x.days();
		float ang;
		String far;
		if (x != null && mc.world.getRegistryKey().getValue().toString().equals(x.dim)) {
			double dx = x.hx + 0.5 - mc.player.getX(), dz = x.hz + 0.5 - mc.player.getZ();
			// the needle: where home is, seen from where the player looks (up = ahead)
			double toHome = Math.atan2(dz, dx);
			double look = Math.toRadians(mc.player.getYaw() + 90);
			ang = (float) (toHome - look + Math.PI / 2);
			far = dev.pox.poxjournal.book.Pages.distText(Math.sqrt(dx * dx + dz * dz)) + " from home";
		} else if (x != null) {
			ang = Float.NaN;
			far = "home is in " + Names.dimension(x.dim);
		} else {
			ang = 0.6f;
			far = "1.2 km from home";
		}
		String f2 = far;
		float a2 = ang;
		PoxHud.draw(g, HUD, "Journal: expedition compass", () -> {
			var m = g.getMatrices();
			Quad.rect(g, th.tex("slip"), px + size - 6, py + 6, w - size + 6, h - 12, 0xFFFFFFFF);
			Ink.draw(g, Ink.trim(name, th.body(), w - size - 4), th.body(), px + size + 2, py + 9, th.ink());
			Ink.draw(g, Ink.trim(days + " · " + f2, th.small(), w - size - 4), th.small(), px + size + 2, py + 21, th.faded());
			Quad.rect(g, COMPASS, px, py + (h - size) / 2f, size, size, 0f, 0f, 0.5f, 1f, 0xFFFFFFFF);
			if (!Float.isNaN(a2)) {
				m.push();
				m.translate(px + size / 2f, py + h / 2f, 0);
				m.multiply(RotationAxis.POSITIVE_Z.rotation(a2));
				Quad.rect(g, COMPASS, -size / 2f, -size / 2f, size, size, 0.5f, 0f, 1f, 1f, 0xFFFFFFFF);
				m.pop();
			}
		});
	}
}
