package dev.pox.poxmap.screen;

import dev.pox.poxmap.Config;
import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.render.MapRenderer;
import dev.pox.poxmap.scroll.Anim;
import dev.pox.poxmap.scroll.Arms;
import dev.pox.poxmap.scroll.Ink;
import dev.pox.poxmap.scroll.Look;
import dev.pox.poxmap.scroll.Quad;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Style;

import java.util.List;

/**
 * The small leather book for the menus of the map scroll: the left hand brings it in and takes it away. Two spreads,
 * chosen with paper tabs on its top edge: "Waypoints" (the list on the left, the chosen one with what you can do on the
 * right) and "The map" (view on the left, settings on the right). Everything is ink on the pages; a click on an
 * underlined word does it.
 */
final class ScrollBook {
	private final ScrollScreen s;
	/** 0 = waypoints, 1 = the map. */
	int page;
	private boolean wanted;
	private long moveStart;
	private float from, to = 0;
	private int listOffset;
	private boolean askTear;

	ScrollBook(ScrollScreen s) {
		this.s = s;
	}

	boolean shown() {
		return wanted || inOut() > 0.001f;
	}

	void show(int page) {
		this.page = page;
		if (wanted) return;
		wanted = true;
		startMove(1);
		s.sound(SoundEvents.ITEM_BOOK_PUT, 1f);
	}

	void putAway(boolean instant) {
		if (!wanted) return;
		wanted = false;
		askTear = false;
		if (instant) {
			from = to = 0;
			return;
		}
		startMove(0);
		s.sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.8f);
	}

	private void startMove(float target) {
		from = inOut();
		to = target;
		moveStart = Anim.now();
		if (!Config.get().scrollAnimations) from = target;
	}

	private long moveMs() {
		return Math.round((s.hands() ? 750 : 400) / s.speed());
	}

	/** 0 = away, 1 = lying in place. */
	float inOut() {
		float p = Anim.clamp((Anim.now() - moveStart) / (float) moveMs());
		return Anim.lerp(from, to, Anim.inOut(p));
	}

	boolean moving() {
		return Anim.now() - moveStart < moveMs() && from != to;
	}

	void tick() {}

	// ------------------------------------------------------------------ layout

	float bw() {
		return Math.min(s.width * 0.56f, 330);
	}

	float bh() {
		return bw() * 0.6f;
	}

	float bx() {
		return 10;
	}

	float by() {
		float rest = s.height - bh() - 8;
		return Anim.lerp(s.height + 12, rest, inOut());
	}

	boolean over(double mx, double my) {
		if (!shown()) return false;
		return mx >= bx() && mx <= bx() + bw() && my >= by() - 12 && my <= by() + bh();
	}

	void scroll(double v) {
		if (page == 2) findOffset = Math.max(0, findOffset - 2 * (int) Math.signum(v));
		else listOffset = Math.max(0, listOffset - (int) Math.signum(v));
	}

	// ------------------------------------------------------------------ drawing

	void render(DrawContext g, Look lk, int mx, int my) {
		float k = inOut();
		if (k <= 0.001f && !wanted) {
			drawPeek(g, lk, mx, my);
			return;
		}
		float x = bx(), y = by(), w = bw(), h = bh();
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 200);
		boolean live = !moving() && wanted;
		// tabs on the top edge (behind the cover)
		String[] tabs = {"Waypoints", "The map", "Find"};
		float tx = x + w * 0.56f;
		for (int i = 0; i < tabs.length; i++) {
			Style st = lk.small();
			float tw = Ink.width(tabs[i], st) + 12;
			boolean on = page == i;
			float ty = y - (on ? 11 : 9);
			Quad.rect(g, lk.tex("note_" + (i + 1)), tx, ty, tw, 14, on ? 0xFFFFFFFF : 0xFFD8CCB0);
			Ink.draw(g, tabs[i], st, tx + 6, ty + 3, on ? lk.ink() : lk.faded());
			int pi = i;
			if (live) s.hots.add(new ScrollScreen.Hot(tx, ty, tw, 12, () -> { page = pi; askTear = false; s.sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.1f); }));
			tx += tw + 3;
		}
		Quad.rect(g, lk.tex("book_cover"), x + 4, y + 5, w, h, 0x66000000);
		Quad.rect(g, lk.tex("book_cover"), x, y, w, h, 0xFFFFFFFF);
		float pw = (w - 16) / 2f, ph = h - 10;
		float lx = x + 6, rx = x + 10 + pw, py = y + 5;
		Quad.rect(g, lk.tex("page_left"), lx, py, pw, ph, 0xFFFFFFFF);
		Quad.rect(g, lk.tex("page_right"), rx, py, pw, ph, 0xFFFFFFFF);
		Quad.rect(g, lk.tex("ribbon"), x + w / 2f - 2.5f, y - 2, 5, h * 0.5f + 16, 0xFFFFFFFF);
		if (page == 0) waypointPages(g, lk, lx, rx, py, pw, ph, mx, my, live);
		else if (page == 1) mapPages(g, lk, lx, rx, py, pw, ph, mx, my, live);
		else findPages(g, lk, lx, rx, py, pw, ph, mx, my, live);
		m.pop();
		if (live) s.hots.add(0, new ScrollScreen.Hot(x, y - 12, w, h + 12, () -> {}));   // clicks on paper go nowhere
		// the left hand bringing it or taking it away
		if (s.hands() && moving()) {
			float size = s.height * 0.5f;
			float shX = -size * 0.2f, shY = s.height + size * 0.5f;
			float fade = to > from ? 1 - Anim.phase(Anim.clamp((Anim.now() - moveStart) / (float) moveMs()), 0.75f, 1f) : 1;
			if (fade > 0.01f) Arms.draw(g, x + w * 0.18f, y + h * 0.8f + (1 - fade) * size, false, shX, shY, size);
		}
	}

	/** The closed book lying at the bottom edge, partly off the screen: click (or B) to take it. */
	private void drawPeek(DrawContext g, Look lk, int mx, int my) {
		if (s.phase != ScrollScreen.Phase.OPEN) return;
		float w = 70, h = 26, x = 10, y = s.height - h + 6;
		boolean over = mx >= x && mx <= x + w && my >= y;
		if (over) y -= 4;
		Quad.rect(g, lk.tex("book_cover"), x + 3, y + 3, w, h + 20, 0x66000000);
		Quad.rect(g, lk.tex("book_cover"), x, y, w, h + 20, 0, 0, 0.3f, 0.2f, 0xFFFFFFFF);
		Ink.draw(g, "Book", lk.italic(), x + 8, y + 6, 0xFFD9C08A);
		s.hots.add(new ScrollScreen.Hot(x, y, w, h, () -> show(page)));
	}

	// ------------------------------------------------------------------ helpers

	private void title(DrawContext g, Look lk, String t, float x, float y, float w) {
		float sc = lk.titleScale() * 0.75f;
		String tt = Ink.trim(t, lk.title(), (int) (w / sc));
		Ink.draw(g, tt, lk.title(), x, y, lk.ink(), sc);
		Quad.fill(g, x, y + 16, x + w, y + 16, x + w, y + 16.6f, x, y + 16.6f, Quad.alpha(lk.ink(), 0.6f));
	}

	/** Underlined when the mouse is on it; a click runs it. */
	private float link(DrawContext g, Look lk, String text, Style st, float x, float y, int color, int mx, int my, boolean live, Runnable r) {
		int w = Ink.width(text, st);
		boolean over = live && mx >= x && mx <= x + w && my >= y - 1 && my <= y + 9;
		Ink.draw(g, text, st, x, y, color);
		if (over) Ink.underline(g, x, y + 9, w, color);
		if (live) s.hots.add(new ScrollScreen.Hot(x - 1, y - 1, w + 2, 11, r));
		return w;
	}

	private void check(DrawContext g, Look lk, String text, boolean on, float x, float y, int mx, int my, boolean live, Runnable r) {
		int c = lk.ink();
		ScrollScreen.frame(g, x, y + 1, 7, 7, 0.7f, c);
		if (on) {
			Quad.fill(g, x + 1.2f, y + 4.5f, x + 2.2f, y + 3.6f, x + 3.6f, y + 6.6f, x + 2.6f, y + 7.4f, c);
			Quad.fill(g, x + 2.6f, y + 7.4f, x + 3.6f, y + 6.6f, x + 7.6f, y - 0.4f, x + 6.6f, y - 1f, c);
		}
		link(g, lk, text, lk.body(), x + 11, y, c, mx, my, live, r);
		if (live) s.hots.add(new ScrollScreen.Hot(x, y, 10, 9, r));
	}

	// ------------------------------------------------------------------ spread 1: waypoints

	private void waypointPages(DrawContext g, Look lk, float lx, float rx, float py, float pw, float ph, int mx, int my, boolean live) {
		MinecraftClient mc = MinecraftClient.getInstance();
		float pad = 16, x = lx + pad, w = pw - 2 * pad;
		title(g, lk, "Waypoints", x, py + 15, w);
		Style hand = lk.hand(), body = lk.body();
		List<Waypoints.Shown> list = mc.world == null ? List.of() : Waypoints.shown(mc.world.getRegistryKey().getValue().toString());
		float rowH = 11, y0 = py + 35, yEnd = py + ph - 32;
		int fit = Math.max(1, (int) ((yEnd - y0) / rowH));
		listOffset = Math.max(0, Math.min(listOffset, Math.max(0, list.size() - fit)));
		if (list.isEmpty()) Ink.draw(g, "No pins on the map yet.", lk.italic(), x, y0, lk.faded());
		for (int i = listOffset; i < list.size() && i < listOffset + fit; i++) {
			Waypoints.Shown sh = list.get(i);
			Waypoints.Waypoint wp = sh.wp();
			float y = y0 + (i - listOffset) * rowH;
			double d = mc.player == null ? 0 : Math.sqrt(mc.player.squaredDistanceTo(sh.x() + 0.5, mc.player.getY(), sh.z() + 0.5));
			String dist = ScrollScreen.dist(d);
			int dw = Ink.width(dist, lk.small());
			String name = Ink.trim(wp.name, hand, (int) (w - dw - 8));
			int c = wp.visible ? lk.ink() : lk.faded();
			float nw = link(g, lk, name, hand, x, y - 1, c, mx, my, live, () -> {
				s.selected = wp;
				askTear = false;
				s.flyTo(sh.x() + 0.5, sh.y(), sh.z() + 0.5, false);
			});
			if (wp == s.selected) Ink.underline(g, x, y + 8.5f, nw, lk.redInk());
			Ink.draw(g, dist, lk.small(), x + w - dw, y + 1, lk.faded());
		}
		if (list.size() > fit) Ink.draw(g, (listOffset + 1) + "-" + Math.min(list.size(), listOffset + fit) + " of " + list.size() + "  (wheel)", lk.small(), x, yEnd + 1, lk.faded());
		link(g, lk, "+ pin a note where I stand", lk.italic(), x, py + ph - 26, lk.ink(), mx, my, live, () -> {
			putAway(false);
			s.place(MapScreen.newAtPlayer());
		});

		// right page: the chosen one
		x = rx + pad;
		Waypoints.Waypoint wp = s.selected;
		if (wp == null) {
			title(g, lk, "Pick one", x, py + 15, w);
			float y = py + 37;
			for (String l : Ink.wrap("Pick a waypoint on the left, or right click on the map to pin a note.", lk.italic(), (int) w)) {
				Ink.draw(g, l, lk.italic(), x, y, lk.faded());
				y += 10;
			}
			return;
		}
		title(g, lk, wp.name, x, py + 15, w);
		float y = py + 35;
		Style it = lk.italic();
		Ink.draw(g, "where", it, x, y, lk.faded());
		Ink.draw(g, wp.x + ", " + wp.y + ", " + wp.z, hand, x + 32, y - 1, lk.ink());
		y += 11;
		Ink.draw(g, "world", it, x, y, lk.faded());
		Ink.draw(g, MapScreen.dimName(wp.dim == null ? "" : wp.dim), hand, x + 32, y - 1, lk.ink());
		y += 16;
		boolean guided = Waypoints.focus == wp;
		Waypoints.Waypoint w2 = wp;
		link(g, lk, "show on the map", body, x, y, lk.ink(), mx, my, live, () -> s.flyTo(w2.x + 0.5, w2.y, w2.z + 0.5, false));
		y += 11;
		link(g, lk, guided ? "stop guiding me" : "guide me there", body, x, y, lk.ink(), mx, my, live, () -> Waypoints.focus = guided ? null : w2);
		y += 11;
		link(g, lk, wp.visible ? "hide it in the world" : "show it in the world", body, x, y, lk.ink(), mx, my, live, () -> { w2.visible = !w2.visible; Waypoints.save(); });
		y += 11;
		link(g, lk, "rename", body, x, y, lk.ink(), mx, my, live, () -> { putAway(false); s.edit = new ScrollScreen.Edit(w2, false); });
		y += 11;
		link(g, lk, "copy the place", body, x, y, lk.ink(), mx, my, live, () -> s.copyCoords(w2.x, w2.y, w2.z));
		y += 15;
		if (!askTear) {
			link(g, lk, "tear it out", body, x, y, lk.redInk(), mx, my, live, () -> askTear = true);
		} else {
			Ink.draw(g, "Really tear it out?", it, x, y, lk.redInk());
			y += 11;
			float yw = link(g, lk, "yes", body, x, y, lk.redInk(), mx, my, live, () -> {
				Waypoints.remove(w2);
				if (s.selected == w2) s.selected = null;
				askTear = false;
				s.sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.4f);
			});
			link(g, lk, "no", body, x + yw + 12, y, lk.ink(), mx, my, live, () -> askTear = false);
		}
	}

	// ------------------------------------------------------------------ spread 2: the map and settings

	private void mapPages(DrawContext g, Look lk, float lx, float rx, float py, float pw, float ph, int mx, int my, boolean live) {
		float pad = 16, x = lx + pad, w = pw - 2 * pad;
		Style body = lk.body();
		title(g, lk, "The map", x, py + 15, w);
		float y = py + 35;
		boolean caves = MapScreen.caves;
		float sw = link(g, lk, "surface", body, x, y, lk.ink(), mx, my, live, () -> s.setCaves(false));
		if (!caves) Ink.underline(g, x, y + 9, sw, lk.redInk());
		Ink.draw(g, "/", body, x + sw + 4, y, lk.faded());
		float cw = link(g, lk, "caves", body, x + sw + 12, y, lk.ink(), mx, my, live, () -> s.setCaves(true));
		if (caves) Ink.underline(g, x + sw + 12, y + 9, cw, lk.redInk());
		y += 12;
		if (caves) {
			Ink.draw(g, "cut at height", lk.italic(), x, y, lk.faded());
			float cx = x + Ink.width("cut at height", lk.italic()) + 6;
			float a = link(g, lk, "<", body, cx, y, lk.ink(), mx, my, live, () -> { MapScreen.cut--; MapScreen.cutFollows = false; });
			String v = String.valueOf(MapScreen.cut);
			Ink.draw(g, v, lk.hand(), cx + a + 5, y - 1, lk.ink());
			link(g, lk, ">", body, cx + a + 10 + Ink.width(v, lk.hand()), y, lk.ink(), mx, my, live, () -> { MapScreen.cut++; MapScreen.cutFollows = false; });
			y += 12;
		}
		float fw = link(g, lk, "from above", body, x, y, lk.ink(), mx, my, live, () -> MapScreen.want.pitch = Math.toRadians(90));
		Ink.draw(g, "/", body, x + fw + 4, y, lk.faded());
		link(g, lk, "at an angle", body, x + fw + 12, y, lk.ink(), mx, my, live,
			() -> MapScreen.want.pitch = Math.toRadians(Config.get().startPitch < 80 ? Config.get().startPitch : 55));
		y += 12;
		link(g, lk, "back to where I stand", body, x, y, lk.ink(), mx, my, live, s::centerOnMe);
		y += 12;
		link(g, lk, "turn north up", body, x, y, lk.ink(), mx, my, live, () -> {
			double two = Math.PI * 2;
			MapScreen.want.yaw = Math.round(MapScreen.want.yaw / two) * two;
		});
		y += 16;
		link(g, lk, "maps of this server...", body, x, y, lk.ink(), mx, my, live, s::openWorlds);
		y += 12;
		link(g, lk, "take pins from Xaero's map...", body, x, y, lk.ink(), mx, my, live, s::openImport);

		// right page: settings
		x = rx + pad;
		title(g, lk, "Settings", x, py + 15, w);
		Config c = Config.get();
		y = py + 35;
		String[] looks = {"painted scroll", "pixel scroll", "plain window"};
		Ink.draw(g, "look", lk.italic(), x, y, lk.faded());
		link(g, lk, looks[c.look], body, x + 26, y, lk.ink(), mx, my, live, () -> {
			c.look = (c.look + 1) % 3;
			c.save();
			if (c.look == 2) {
				MapRenderer.forceStyle = -1;
				MinecraftClient.getInstance().setScreen(new MapScreen(s.parent));
			}
		});
		y += 13;
		Ink.draw(g, "map", lk.italic(), x, y, lk.faded());
		link(g, lk, c.inkMap ? "old, in ink" : "modern", body, x + 26, y, lk.ink(), mx, my, live, () -> {
			c.inkMap = !c.inkMap;
			c.save();
			MapRenderer.forceStyle = c.inkMap ? 0 : -1;
		});
		y += 13;
		// 1.12.0: how far buildings are drawn block by block
		String[] ranges = {"off", "small", "medium", "large", "huge"};
		Ink.draw(g, "detail", lk.italic(), x, y, lk.faded());
		link(g, lk, ranges[c.detailRange], body, x + 32, y, lk.ink(), mx, my, live, () -> { c.detailRange = (c.detailRange + 1) % 5; c.save(); });
		y += 13;
		check(g, lk, "see through glass", c.seeThroughGlass, x, y, mx, my, live, () -> { c.seeThroughGlass = !c.seeThroughGlass; c.save(); MapRenderer.clear(); });
		y += 11;
		check(g, lk, "animations", c.scrollAnimations, x, y, mx, my, live, () -> { c.scrollAnimations = !c.scrollAnimations; c.save(); });
		y += 11;
		check(g, lk, "my hands", c.hands, x, y, mx, my, live, () -> { c.hands = !c.hands; c.save(); });
		y += 11;
		check(g, lk, "open at once", c.startOpen, x, y, mx, my, live, () -> { c.startOpen = !c.startOpen; c.save(); });
		y += 11;
		check(g, lk, "sounds", c.scrollSounds, x, y, mx, my, live, () -> { c.scrollSounds = !c.scrollSounds; c.save(); });
		y += 13;
		Ink.draw(g, "speed", lk.italic(), x, y, lk.faded());
		float[] speeds = {0.5f, 0.75f, 1f, 1.5f, 2f};
		String[] names = {"very slow", "slow", "normal", "quick", "very quick"};
		int si = 2;
		for (int i = 0; i < speeds.length; i++) if (Math.abs(speeds[i] - c.scrollSpeed) < 0.01f) si = i;
		int next = (si + 1) % speeds.length;
		link(g, lk, names[si], body, x + 30, y, lk.ink(), mx, my, live, () -> { c.scrollSpeed = speeds[next]; c.save(); });
		y += 16;
		link(g, lk, "all other settings...", body, x, y, lk.ink(), mx, my, live, () -> MinecraftClient.getInstance().setScreen(new SettingsScreen(s)));
	}

	// ------------------------------------------------------------------ spread 3: find (1.13.0, from the seed)

	/** Typing a biome's name on the left page. */
	boolean typing;
	final StringBuilder biomeText = new StringBuilder();
	private java.util.List<dev.pox.poxmap.seed.Seeds.Hit> hits = new java.util.ArrayList<>();
	private boolean busy, asked;
	private int findOffset;

	void find() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || dev.pox.poxmap.seed.Seeds.ready() == null) return;
		asked = true;
		String dim = mc.world.getRegistryKey().getValue().toString();
		int px = mc.player == null ? (int) MapScreen.cam.tx : mc.player.getBlockX(), pz = mc.player == null ? (int) MapScreen.cam.tz : mc.player.getBlockZ();
		busy = true;
		if (!biomeText.toString().isBlank()) {
			dev.pox.poxmap.seed.Seeds.findBiome(dim, biomeText.toString(), px, pz, 4000, 8, h -> { busy = false; hits = h; });
		} else {
			java.util.Set<String> names = new java.util.HashSet<>(Config.get().seedFind);
			if (names.isEmpty()) { busy = false; hits = new java.util.ArrayList<>(); return; }
			dev.pox.poxmap.seed.Seeds.findStructures(dim, names, px, pz, 3000, 8, h -> { busy = false; hits = h; });
		}
	}

	private void findPages(DrawContext g, Look lk, float lx, float rx, float py, float pw, float ph, int mx, int my, boolean live) {
		MinecraftClient mc = MinecraftClient.getInstance();
		float pad = 16, x = lx + pad, w = pw - 2 * pad;
		Style body = lk.body(), it = lk.italic();
		Config c = Config.get();
		title(g, lk, "Find", x, py + 15, w);
		float y = py + 35;
		Long seed = dev.pox.poxmap.seed.Seeds.seed();
		if (seed == null) {
			for (String l : Ink.wrap("The seed of this world is not known. With it, the map shows biomes and structures everywhere.", it, (int) w)) {
				Ink.draw(g, l, it, x, y, lk.faded());
				y += 10;
			}
			y += 6;
			link(g, lk, "write the seed in...", body, x, y, lk.ink(), mx, my, live, () -> MinecraftClient.getInstance().setScreen(new SettingsScreen(s)));
			return;
		}
		String dim = mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString();
		Ink.draw(g, "structures", it, x, y, lk.faded());
		y += 11;
		java.util.List<String> names = dev.pox.poxmap.seed.Seeds.structureNames(dim);
		if (names.isEmpty()) {
			Ink.draw(g, dev.pox.poxmap.seed.Seeds.ready() == null ? "working the world out..." : "none here", it, x, y, lk.faded());
			y += 11;
		}
		float colW = w / 2f;
		int rows = Math.max(1, Math.min(5, (int) ((py + ph - 98 - y) / 11)));
		int perPage = rows * 2;
		findOffset = Math.max(0, Math.min(findOffset, Math.max(0, names.size() - perPage)));
		for (int i = findOffset; i < names.size() && i < findOffset + perPage; i++) {
			String n = names.get(i);
			int k = i - findOffset;
			float cx = x + (k % 2) * colW, cy = y + (k / 2) * 11;
			boolean on = c.seedFind.contains(n);
			checkSmall(g, lk, Ink.trim(n.toLowerCase(java.util.Locale.ROOT), lk.small(), (int) colW - 14), on, cx, cy, mx, my, live, () -> {
				if (on) c.seedFind.remove(n); else c.seedFind.add(n);
				c.save();
				biomeText.setLength(0);
				find();
			});
		}
		y += rows * 11 + (names.size() > perPage ? 0 : 0);
		if (names.size() > perPage) {
			Ink.draw(g, "more: wheel", lk.small(), x + w - Ink.width("more: wheel", lk.small()), y - 2, lk.faded());
		}
		y += 4;
		Ink.draw(g, "biome", it, x, y, lk.faded());
		y += 11;
		String bt = biomeText.toString() + (typing && (System.currentTimeMillis() / 500) % 2 == 0 ? "|" : "");
		Ink.draw(g, bt.isEmpty() ? (typing ? "" : "write a name...") : bt, lk.hand(), x, y - 1, bt.isEmpty() ? lk.faded() : lk.ink());
		Quad.fill(g, x, y + 9, x + w, y + 9, x + w, y + 9.6f, x, y + 9.6f, Quad.alpha(lk.ink(), 0.5f));
		if (live) s.hots.add(new ScrollScreen.Hot(x, y - 2, w, 12, () -> typing = true));
		y += 15;
		check(g, lk, "biomes on the map", c.seedBiomes, x, y, mx, my, live, () -> { c.seedBiomes = !c.seedBiomes; c.save(); });
		y += 11;
		check(g, lk, "structures on the map", c.seedStructures, x, y, mx, my, live, () -> { c.seedStructures = !c.seedStructures; c.save(); });
		y += 13;
		int fit = dev.pox.poxmap.seed.Seeds.fitPercent();
		Ink.draw(g, Ink.trim(fit < 0 ? "seed known, checking it" : "fits the land: " + fit + " in 100", lk.hand(), (int) w), lk.hand(), x, y - 1, lk.ink());
		y += 11;
		link(g, lk, "change the seed...", it, x, y, lk.ink(), mx, my, live, () -> MinecraftClient.getInstance().setScreen(new SettingsScreen(s)));

		// right page: the nearest ones
		x = rx + pad;
		title(g, lk, "Nearest", x, py + 15, w);
		if (!asked && !busy) find();
		y = py + 35;
		if (busy && hits.isEmpty()) {
			Ink.draw(g, "working it out...", it, x, y, lk.faded());
			return;
		}
		if (hits.isEmpty()) {
			Ink.draw(g, "nothing found nearby", it, x, y, lk.faded());
			return;
		}
		for (var h : hits) {
			if (y > py + ph - 30) break;
			if (h.kind() >= 0) SeedLayer.symbol(g, h.kind(), x - 1, y, 12, Quad.alpha(lk.ink(), h.seen() ? 1f : 0.6f));
			float nx = x + (h.kind() >= 0 ? 15 : 0);
			double dx = mc.player == null ? 0 : h.x() - mc.player.getX(), dz = mc.player == null ? 0 : h.z() - mc.player.getZ();
			float nw = link(g, lk, h.name(), body, nx, y, lk.ink(), mx, my, live, () -> s.flyTo(h.x() + 0.5, h.y() == 0 ? 64 : h.y(), h.z() + 0.5, false));
			if (h.seen()) SeedLayer.symbol(g, dev.pox.poxmap.seed.Kinds.TICK, nx + nw + 3, y - 1, 8, lk.redInk());
			String sub = ScrollScreen.dist(Math.hypot(dx, dz)) + ", " + SeedLayer.direction(dx, dz) + (h.detail().isEmpty() || h.kind() < 0 ? "" : ", " + h.detail());
			Ink.draw(g, Ink.trim(sub, lk.small(), (int) (w - 30)), lk.small(), nx, y + 9, lk.faded());
			link(g, lk, "pin", it, x + w - Ink.width("pin", it), y, lk.ink(), mx, my, live, () -> {
				putAway(false);
				var wp = MapScreen.newAtPlayer();
				wp.name = h.name();
				wp.x = h.x(); wp.y = h.y() == 0 ? 64 : h.y(); wp.z = h.z();
				s.place(wp);
			});
			y += 21;
		}
		Ink.draw(g, "faded: only told by the seed", lk.small(), x, py + ph - 24, lk.faded());
	}

	private void checkSmall(DrawContext g, Look lk, String text, boolean on, float x, float y, int mx, int my, boolean live, Runnable r) {
		int c = lk.ink();
		ScrollScreen.frame(g, x, y + 1, 6, 6, 0.6f, c);
		if (on) {
			Quad.fill(g, x + 1f, y + 4f, x + 2f, y + 3.2f, x + 3.2f, y + 5.8f, x + 2.3f, y + 6.5f, c);
			Quad.fill(g, x + 2.3f, y + 6.5f, x + 3.2f, y + 5.8f, x + 6.6f, y - 0.3f, x + 5.7f, y - 0.9f, c);
		}
		link(g, lk, text, lk.small(), x + 9, y, c, mx, my, live, r);
		if (live) s.hots.add(new ScrollScreen.Hot(x, y, 8, 8, r));
	}
}
