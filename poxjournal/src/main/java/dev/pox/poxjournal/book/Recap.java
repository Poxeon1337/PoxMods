package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Entry;
import dev.pox.poxjournal.Kind;
import dev.pox.poxjournal.Store;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.DrawContext;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A short look back at the session when the player leaves a world: how long, how far, what was new. Shown as a slip of
 * paper on the next screens (title, server list) for a few seconds; can be switched off.
 */
public final class Recap {
	private Recap() {}

	private static boolean waiting;
	private static long startId = -1, startMs;
	private static double startWay;
	private static int startBattles, startWon;
	private static LocalDate startDay;

	private static List<String> lines;
	private static long shownAt;
	private static final long SHOW_MS = 10000;

	/** Joined a world: the numbers are taken once its journal is there. */
	public static void joined() {
		waiting = true;
		startId = -1;
	}

	/** Every tick (client thread). */
	public static void tick() {
		if (!waiting || !Store.loaded() || Store.readingOther()) return;
		waiting = false;
		Store.Data d = Store.data();
		startId = d.nextId;
		startMs = System.currentTimeMillis();
		startDay = LocalDate.now();
		Store.Day day = Store.today();
		startWay = way(day);
		startBattles = day.battles;
		startWon = day.battlesWon;
	}

	private static double way(Store.Day d) {
		return d.walk + d.fly + d.ride + d.swim;
	}

	/** Leaving the world (before the journal is put away). */
	public static void leaving() {
		waiting = false;
		if (startId < 0 || !Config.get().recap || !Store.loaded() || Store.readingOther()) return;
		long minutes = (System.currentTimeMillis() - startMs) / 60000;
		if (minutes < 2) return;
		int biomes = 0, finds = 0, mons = 0, deaths = 0, pics = 0, builds = 0;
		for (Entry e : Store.data().entries) {
			if (e.id < startId) continue;
			switch (e.kind()) {
				case PLACE -> {
					if (e.title.startsWith("New biome")) biomes++;
				}
				case FIND -> finds++;
				case POKEMON -> mons++;
				case DEATH -> deaths++;
				case PICTURE -> pics++;
				case BUILD -> builds++;
				default -> {
				}
			}
		}
		Store.Day day = Store.today();
		double way = LocalDate.now().equals(startDay) ? way(day) - startWay : 0;
		int battles = LocalDate.now().equals(startDay) ? day.battles - startBattles : 0, won = LocalDate.now().equals(startDay) ? day.battlesWon - startWon : 0;
		List<String> l = new ArrayList<>();
		String world = Store.data().name == null || Store.data().name.isEmpty() ? "this world" : Store.data().name;
		l.add("Your time in " + world + ": " + (minutes >= 60 ? minutes / 60 + " h " + minutes % 60 + " min" : minutes + " min"));
		List<String> p = new ArrayList<>();
		if (way >= 50) p.add(way >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f km on the way", way / 1000) : (int) way + " m on the way");
		if (biomes > 0) p.add(biomes + (biomes == 1 ? " new biome" : " new biomes"));
		if (finds > 0) p.add(finds + (finds == 1 ? " find" : " finds"));
		if (mons > 0) p.add(mons + " new Pokémon");
		if (battles > 0) p.add(battles + (battles == 1 ? " battle" : " battles") + (won > 0 ? " (" + won + " won)" : ""));
		if (builds > 0) p.add(builds + (builds == 1 ? " build" : " builds"));
		if (pics > 0) p.add(pics + (pics == 1 ? " picture" : " pictures"));
		if (deaths > 0) p.add(deaths + (deaths == 1 ? " death" : " deaths"));
		if (p.isEmpty()) p.add("a quiet time");
		// two parts a line
		for (int i = 0; i < p.size(); i += 2) l.add(p.get(i) + (i + 1 < p.size() ? " · " + p.get(i + 1) : ""));
		l.add("written in your journal");
		lines = l;
		shownAt = System.currentTimeMillis();
	}

	/** Puts the slip on every screen opened while it is shown. */
	public static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (lines == null || System.currentTimeMillis() - shownAt > SHOW_MS) return;
			if (screen instanceof BookScreen) return;
			ScreenEvents.afterRender(screen).register((sc, g, mx, my, d) -> draw(g, sc.width, sc.height));
		});
	}

	/** Bench: the text of the last recap (null when none). */
	public static List<String> last() {
		return lines;
	}

	private static void draw(DrawContext g, int width, int height) {
		if (lines == null) return;
		long age = System.currentTimeMillis() - shownAt;
		if (age > SHOW_MS) {
			lines = null;
			return;
		}
		float a = Math.min(1, Math.min(age / 400f, (SHOW_MS - age) / 700f));
		Theme th = Theme.of(Config.get().theme);
		var it = th.italic();
		var body = th.body();
		float w = 0;
		for (int i = 0; i < lines.size(); i++) w = Math.max(w, Ink.width(lines.get(i), i == 0 ? body : it));
		w += 28;
		float h = 14 + lines.size() * 11 + 4;
		float x = (width - w) / 2f, y = 8 - (1 - a) * 10;
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 500);
		Quad.rect(g, th.tex("slip"), x, y, w, h, Quad.alpha(0xFFFFFFFF, a));
		float ly = y + 8;
		for (int i = 0; i < lines.size(); i++) {
			boolean head = i == 0, last = i == lines.size() - 1;
			var st = head ? body : it;
			String t = lines.get(i);
			int col = head ? th.ink() : last ? th.blueInk() : th.faded();
			Ink.draw(g, t, st, x + (w - Ink.width(t, st)) / 2f, ly, Quad.alpha(col, a));
			ly += 11;
		}
		m.pop();
	}
}
