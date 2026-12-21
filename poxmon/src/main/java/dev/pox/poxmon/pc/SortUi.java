package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Container;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** Toolbar › Sort (1.21.0): range, order, preview of the space, and the bar while it runs. */
public final class SortUi {
	private SortUi() {}

	/** Kept while the game runs, so the next sort starts with the last choice. */
	public static final Sorter LAST = new Sorter();
	static {
		LAST.to = 9;
	}

	// ------------------------------------------------------------------ pictures of the orders

	/** A small arrow pointing down (or up), drawn from fills (the font has no arrows). */
	static void arrow(DrawContext g, int cx, int y, int len, boolean down, int col) {
		Gfx.fill(g, cx, y, 1, len, col);
		int tip = down ? y + len - 1 : y;
		for (int i = 1; i <= 2; i++) {
			int yy = down ? tip - i : tip + i;
			Gfx.fill(g, cx - i, yy, 1, 1, col);
			Gfx.fill(g, cx + i, yy, 1, 1, col);
		}
	}

	/** What an order means, as a picture: A↓Z, #1↓#1025, bars, stars ... (reversed when going down). */
	static void picture(DrawContext g, Sorter.Key k, boolean down, int x, int y, int s, boolean on) {
		Gfx.fill(g, x, y, s, s, Theme.INPUT_BG);
		Gfx.outline(g, x, y, s, s, on ? Theme.ACCENT : Theme.PANEL_BORDER);
		int cx = x + s / 2, muted = Theme.TEXT_DIM, acc = Theme.ACCENT_LIGHT;
		var ms = g.getMatrices();
		switch (k) {
			case NAME, DEX, LEVEL, SKIN, FORM -> {
				boolean az = k == Sorter.Key.NAME || k == Sorter.Key.SKIN || k == Sorter.Key.FORM;
				String a = az ? "A" : k == Sorter.Key.DEX ? "#1" : "1", b = az ? "Z" : k == Sorter.Key.DEX ? "#1025" : "100";
				int letters = k == Sorter.Key.SKIN ? 0xFFFF7AD9 : k == Sorter.Key.FORM ? Theme.ACCENT_LIGHT : Theme.WHITE; // skins pink, forms blue
				if (down) {
					String t = a;
					a = b;
					b = t;
				}
				ms.push();
				ms.translate(cx, y + 2, 0);
				ms.scale(0.75f, 0.75f, 1);
				Gfx.textCentered(g, a, 0, 0, letters);
				ms.pop();
				arrow(g, cx, y + 9, s - 18, true, acc);
				ms.push();
				ms.translate(cx, y + s - 8, 0);
				ms.scale(0.75f, 0.75f, 1);
				Gfx.textCentered(g, b, 0, 0, letters);
				ms.pop();
			}
			case IVS -> {
				int[] hs = {s / 4, s / 2, s * 3 / 4};
				int[] cs = {Theme.LINE_A, Theme.ACCENT, Theme.GOOD};
				for (int i = 0; i < 3; i++) {
					int j = down ? 2 - i : i;
					Gfx.fill(g, x + 4 + i * (s - 8) / 3, y + s - 3 - hs[j], Math.max(2, (s - 8) / 3 - 2), hs[j], cs[j]);
				}
			}
			case SHINY -> {
				int[] cs = down ? new int[] {muted, Theme.CONFLICT, 0xFFFF7AD9} : new int[] {0xFFFF7AD9, Theme.CONFLICT, muted};
				for (int i = 0; i < 3; i++) star(g, cx, y + 3 + i * (s - 6) / 3, cs[i]);
			}
			case TYPE -> {
				int[] cs = {Dex.typeColor("dragon"), Dex.typeColor("water"), Dex.typeColor("ground")};
				for (int i = 0; i < 3; i++) Gfx.fill(g, x + 4, y + 4 + i * (s - 8) / 3, s - 8, Math.max(2, (s - 8) / 3 - 2), cs[down ? 2 - i : i]);
			}
			case SIZE -> {
				int[] r = {2, 4, 6};
				for (int i = 0; i < 3; i++) {
					int rr = r[down ? 2 - i : i];
					Gfx.fill(g, x + 3 + i * (s - 6) / 3 + 3 - rr / 2, y + s / 2 - rr / 2, rr, rr, muted);
				}
			}
			case MARKS -> {
				List<Marks.Tag> t = Marks.tags();
				for (int i = 0; i < 3; i++) {
					int c = t.size() > i ? t.get(down ? Math.max(0, Math.min(t.size(), 3) - 1 - i) : i).color : Marks.SWATCHES[i];
					Gfx.fill(g, x + 4 + i * (s - 8) / 3, y + 4, Math.max(2, (s - 8) / 3 - 2), s - 8, c);
				}
			}
		}
	}

	/** What a direction means for an order ("A → Z", "radiant first" ...). */
	static String dirText(Sorter.Key k, boolean down) {
		return switch (k) {
			case NAME, SKIN, FORM -> down ? "Z → A" : "A → Z";
			case DEX -> down ? "#1025 → #1" : "#1 → #1025";
			case LEVEL -> down ? "high first (100 → 1)" : "low first (1 → 100)";
			case IVS -> down ? "best first" : "lowest first";
			case SHINY -> down ? "the rest first" : "radiant, shiny first";
			case TYPE -> down ? "last type first" : "Normal first";
			case SIZE -> down ? "biggest first" : "smallest first";
			case MARKS -> down ? "mark list from below" : "mark list from above";
		};
	}

	/** A small solid triangle pointing up or down, 7 wide, 4 high. */
	static void tri(DrawContext g, int cx, int y, boolean up, int col) {
		for (int i = 0; i < 4; i++) {
			int half = up ? i : 3 - i;
			Gfx.fill(g, cx - half, y + i, half * 2 + 1, 1, col);
		}
	}

	private static void star(DrawContext g, int cx, int y, int col) {
		Gfx.fill(g, cx - 1, y, 3, 5, col);
		Gfx.fill(g, cx - 3, y + 1, 7, 2, col);
	}

	// ------------------------------------------------------------------ the window

	public static final class SortPopup extends Popup {
		final GlassPc pc;
		final Sorter s = LAST;
		Sorter.Plan plan;
		long planAt;
		boolean stripDrag;

		public SortPopup(GlassPc pc) {
			super("Sort boxes");
			this.pc = pc;
			closeOnOutside = false;
			int n = pc.store.boxes();
			s.from = Math.max(0, Math.min(s.from, n - 1));
			s.to = Math.max(0, Math.min(s.to, n - 1));
			onEnter = this::start;
		}

		Sorter.Plan plan() {
			long now = System.currentTimeMillis();
			if (plan == null || now - planAt > 700) {
				plan = s.plan(pc);
				planAt = now;
			}
			return plan;
		}

		void changed() {
			plan = null;
		}

		int lw() {
			return Math.max(220, (w - 26) * 52 / 100);
		}

		int tileH() {
			return h >= 300 ? 28 : 22;
		}

		@Override
		protected void build(int sw, int sh) {
			int w = Math.min(sw - 12, 700), h = Math.min(sh - 10, 324);
			center(sw, sh, w, h);
			int lx = x + 8, lw = lw(), rx = lx + lw + 10, rw = x + w - 8 - rx, top = contentY() + 2, th = tileH();
			int n = pc.store.boxes();
			// range
			int ry = top + 12;
			add(new Button(Icon.ARROW_LEFT, () -> {
				s.from = Math.max(0, s.from - 1);
				changed();
			})).bounds(lx + 30, ry, 14, 16);
			add(new BoxLabel(true)).bounds(lx + 45, ry, 40, 16);
			add(new Button(Icon.ARROW_RIGHT, () -> {
				s.from = Math.min(n - 1, s.from + 1);
				changed();
			})).bounds(lx + 86, ry, 14, 16);
			add(new Button(Icon.ARROW_LEFT, () -> {
				s.to = Math.max(0, s.to - 1);
				changed();
			})).bounds(lx + 120, ry, 14, 16);
			add(new BoxLabel(false)).bounds(lx + 135, ry, 40, 16);
			add(new Button(Icon.ARROW_RIGHT, () -> {
				s.to = Math.min(n - 1, s.to + 1);
				changed();
			})).bounds(lx + 176, ry, 14, 16);
			Button all = new Button("All", () -> {
				s.from = 0;
				s.to = n - 1;
				changed();
			}).tip("Every box");
			Button one = new Button("This box", () -> {
				s.from = s.to = pc.box;
				changed();
			}).tip("Only the open box");
			int ow = one.preferredWidth(), aw = all.preferredWidth();
			if (lx + 196 + aw + 4 + ow <= lx + lw) {
				add(all).bounds(lx + lw - ow - 4 - aw, ry, aw, 16);
				add(one).bounds(lx + lw - ow, ry, ow, 16);
			}
			int rows = (n + 19) / 20;
			add(new Strip()).bounds(lx, ry + 20, lw, rows * 13);
			int ky = ry + 20 + rows * 13 + 14 + 12;
			// keys
			Sorter.Key[] keys = Sorter.Key.values();
			int tw = (lw - 4) / 2, keyRows = (keys.length + 1) / 2;
			int kh = Math.max(16, Math.min(th, ((y + h - 8) - ky - 22) / keyRows - 3)); // tiles get lower when room is short
			for (int i = 0; i < keys.length; i++) {
				Sorter.Key k = keys[i];
				add(new KeyTile(k)).bounds(lx + (i % 2) * (tw + 4), ky + (i / 2) * (kh + 3), tw, kh);
			}
			// right: then by, options
			int y2 = top + 12;
			add(new Toggle("Close gaps", "fill from the first box of the range", () -> s.closeGaps, v -> {
				s.closeGaps = v;
				changed();
			})).bounds(rx, y2, rw, 14);
			add(new Toggle("New box per group", "by number 1, e.g. every type starts a new box", () -> s.groupBoxes, v -> {
				s.groupBoxes = v;
				changed();
			})).bounds(rx, y2 + 16, rw, 14);
			var cfg = dev.pox.poxmon.Config.get();
			add(new TeamsUi.Drop(() -> "Speed: " + dev.pox.poxmon.Config.SORT_SPEED[Math.max(0, Math.min(3, cfg.sortSpeed))] + " (" + cfg.sortBatch()
				+ (cfg.sortBatch() == 1 ? " at a time)" : " at once)"), () -> {
				cfg.sortSpeed = (Math.max(0, cfg.sortSpeed) + 1) % dev.pox.poxmon.Config.SORT_BATCH.length;
				cfg.save();
			}).tip("How many moves are on the way at once (also in Settings › PC › Sort speed)\nLower it if the server is slow or kicks you for sending too much")).bounds(rx, y2 + 34, Math.min(rw, 180), 16);
			// buttons
			int by = y + h - 24;
			add(new Button("Cancel", this::close)).bounds(rx, by, 56, 18);
			add(new Button("", this::start) {
				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					int a = Math.min(s.from, s.to) + 1, b = Math.max(s.from, s.to) + 1;
					label = a == b ? "Sort box " + a : "Sort boxes " + a + " – " + b;
					super.render(g, mx, my, delta);
				}
			}.style(Button.Style.ACCENT).enabledWhen(() -> plan().moves > 0 && plan().problem == null && !pc.queueRunning())
				.tip("Moves the Pokemon for real, one after the other  [Enter]")).bounds(x + w - 8 - 140, by, 140, 18);
		}

		void start() {
			Sorter.Plan p = plan = s.plan(pc);
			if (p.moves == 0 || p.problem != null || pc.queueRunning()) return;
			int a = Math.min(s.from, s.to) + 1, b = Math.max(s.from, s.to) + 1;
			pc.startQueue(new MoveQueue("Sorting " + (a == b ? "box " + a : "boxes " + a + " – " + b) + " by " + s.label(), p.target, pc.store));
			close();
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			Gfx.textRight(g, Gfx.trim("The Pokemon really move: Cobblemon's PC shows the same order", w - 90), x + w - 8, y + 7, Theme.TEXT_MUTED);
			int lx = x + 8, lw = lw(), rx = lx + lw + 10, rw = x + w - 8 - rx, top = contentY() + 2, th = tileH();
			int n = pc.store.boxes(), rows = (n + 19) / 20;
			Sorter.Plan p = plan();
			int a = Math.min(s.from, s.to), b = Math.max(s.from, s.to);
			Gfx.header(g, "RANGE", lx, top, lw);
			Gfx.textRight(g, (b - a + 1) + (b == a ? " box · " : " boxes · ") + p.places0 + " places", lx + lw, top, Theme.TEXT_DIM);
			int ry = top + 12;
			Gfx.text(g, "From", lx, ry + 4, Theme.TEXT_DIM);
			Gfx.text(g, "to", lx + 106, ry + 4, Theme.TEXT_DIM);
			Gfx.text(g, Gfx.trim("Click a box for the start, drag or Shift-click for the end", lw), lx, ry + 20 + rows * 13 + 2, Theme.TEXT_MUTED);
			int ky = ry + 20 + rows * 13 + 14;
			Gfx.header(g, "SORT BY", lx, ky, lw);
			Gfx.textRight(g, "click to combine · 1 counts most", lx + lw, ky, Theme.TEXT_MUTED);
			// under the tiles: the whole order in one line
			int keyRows = (Sorter.Key.values().length + 1) / 2, kh = Math.max(16, Math.min(th, ((y + h - 8) - (ky + 12) - 22) / keyRows - 3));
			int dy = ky + 12 + keyRows * (kh + 3) + 2;
			StringBuilder order = new StringBuilder();
			for (Sorter.Key k : s.keys)
				order.append(order.length() == 0 ? "" : "  ›  ").append(s.rank(k)).append(' ').append(k.label);
			Gfx.text(g, Gfx.trim(order.toString(), lw), lx, dy + 2, Theme.TEXT_DIM);
			Gfx.text(g, Gfx.trim("Arrows: number up / down  ·  right box: direction", lw), lx, dy + 12, Theme.TEXT_MUTED);
			// right column
			int y2 = top;
			Gfx.header(g, "OPTIONS", rx, y2, rw);
			int sy = y2 + 12 + 50 + 12;
			Gfx.header(g, "SPACE · NOW → AFTER", rx, sy, rw);
			Gfx.textRight(g, p.pokemon + " Pokemon", rx + rw, sy, Theme.TEXT_DIM);
			int by = y + h - 24, cardsH = 22, listTop = sy + 12, listBottom = by - 6 - 10 - 4 - cardsH - 4;
			int lineH = 11, fit = Math.max(1, (listBottom - listTop) / lineH);
			int bw = Math.max(30, (rw - 54 - 46 - 10 - 46) / 2);
			int count = b - a + 1;
			for (int i = 0; i < count && i < fit; i++) {
				int yy = listTop + i * lineH;
				if (i == fit - 1 && count > fit) {
					int restNow = 0, restAfter = 0, restPlaces = 0;
					for (int j = i; j < count; j++) {
						restNow += p.now[j];
						restAfter += p.after[j];
						restPlaces += pc.store.boxSize(a + j);
					}
					Gfx.text(g, Gfx.trim("Box " + (a + i + 1) + " – " + (b + 1) + ": " + restNow + " → " + restAfter + " of " + restPlaces, rw), rx, yy, Theme.TEXT_DIM);
					break;
				}
				int size = Math.max(1, pc.store.boxSize(a + i)), nw = p.now[i], af = p.after[i];
				Gfx.text(g, "Box " + (a + i + 1), rx, yy, Theme.TEXT_DIM);
				int bx = rx + 44;
				bar(g, bx, yy + 2, bw, nw, size, Theme.LINE_A);
				Gfx.text(g, nw + "/" + size, bx + bw + 3, yy, Theme.TEXT_DIM);
				int ax = bx + bw + 3 + 40;
				Gfx.text(g, "→", ax - 8, yy, Theme.TEXT_MUTED);
				int ac = af >= size ? Theme.GOOD : af == 0 ? Theme.ACCENT_LIGHT : Theme.TEXT;
				bar(g, ax, yy + 2, bw, af, size, ac);
				Gfx.text(g, af == 0 ? "empty" : af + "/" + size, ax + bw + 3, yy, ac);
			}
			// cards
			int cy = by - 6 - 10 - 4 - cardsH, cw = (rw - 8) / 3;
			int used = 0, emptyAfter = 0, emptyNow = 0;
			for (int i = 0; i < count; i++) {
				if (p.now[i] > 0) used++;
				else emptyNow++;
				if (p.after[i] == 0) emptyAfter++;
			}
			int pct = p.places0 == 0 ? 0 : Math.round(100f * p.pokemon / p.places0);
			card(g, rx, cy, cw, "FULL NOW", pct + " % · " + used + " used", Theme.PANEL_BORDER, Theme.TEXT_DIM);
			card(g, rx + cw + 4, cy, cw, "AFTER", emptyAfter + (emptyAfter == 1 ? " empty box" : " empty boxes"), emptyAfter > emptyNow ? Theme.GOOD : Theme.PANEL_BORDER,
				emptyAfter > emptyNow ? Theme.GOOD : Theme.TEXT_DIM);
			card(g, rx + 2 * (cw + 4), cy, rw - 2 * (cw + 4), "FREE PLACES", String.valueOf(p.places0 - p.pokemon), Theme.PANEL_BORDER, Theme.TEXT_DIM);
			int batch = dev.pox.poxmon.Config.get().sortBatch();
			String est = p.problem != null ? p.problem : p.moves == 0 ? "Already in this order: nothing to move."
				: "About " + p.moves + " moves, roughly " + Math.max(1, Math.round((p.moves + batch - 1) / batch * 0.2)) + " s ("
					+ dev.pox.poxmon.Config.SORT_SPEED[Math.max(0, Math.min(3, dev.pox.poxmon.Config.get().sortSpeed))] + ", Settings › Sort speed).";
			Gfx.text(g, Gfx.trim(est, rw), rx, by - 6 - 10, p.problem != null ? Theme.CONFLICT : Theme.TEXT_MUTED);
		}

		static void bar(DrawContext g, int x, int y, int w, int v, int max, int col) {
			Gfx.fill(g, x, y, w, 4, Theme.KEY_FILL);
			Gfx.fill(g, x, y, w * Math.min(v, max) / Math.max(1, max), 4, col);
		}

		static void card(DrawContext g, int x, int y, int w, String head, String val, int border, int headCol) {
			Gfx.fill(g, x, y, w, 22, Theme.INPUT_BG);
			Gfx.outline(g, x, y, w, 22, border);
			var ms = g.getMatrices();
			ms.push();
			ms.translate(x + 4, y + 2, 0);
			ms.scale(0.75f, 0.75f, 1);
			Gfx.text(g, head, 0, 0, headCol);
			ms.pop();
			Gfx.text(g, Gfx.trim(val, w - 8), x + 4, y + 11, Theme.TEXT);
		}

		final class BoxLabel extends Comp {
			final boolean start;

			BoxLabel(boolean start) {
				this.start = start;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				Gfx.fill(g, x, y, w, h, Theme.PANEL_LIGHT);
				Gfx.outline(g, x, y, w, h, Theme.PANEL_BORDER);
				Gfx.textCentered(g, "Box " + ((start ? s.from : s.to) + 1), x + w / 2, y + 4, Theme.WHITE);
			}
		}

		/** All boxes as small numbered chips; the range is lit. */
		final class Strip extends Comp {
			int at(double mx, double my) {
				int n = pc.store.boxes(), cw = (w + 2) / 20;
				int c = (int) ((mx - x) / cw), r = (int) ((my - y) / 13);
				int i = r * 20 + c;
				return c >= 0 && c < 20 && r >= 0 && i < n ? i : -1;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				int n = pc.store.boxes(), cw = (w + 2) / 20;
				int a = Math.min(s.from, s.to), b = Math.max(s.from, s.to);
				for (int i = 0; i < n; i++) {
					int cx = x + (i % 20) * cw, cy = y + (i / 20) * 13;
					boolean on = i >= a && i <= b;
					Gfx.fill(g, cx, cy, cw - 2, 11, on ? Theme.SELECTED : Theme.PANEL_LIGHT);
					Gfx.outline(g, cx, cy, cw - 2, 11, on ? Theme.ACCENT : i == pc.box ? Theme.LINE_A : Theme.PANEL_BORDER);
					var ms = g.getMatrices();
					ms.push();
					ms.translate(cx + (cw - 2) / 2f, cy + 2.5f, 0);
					ms.scale(0.75f, 0.75f, 1);
					Gfx.textCentered(g, String.valueOf(i + 1), 0, 0, on ? Theme.WHITE : Theme.TEXT_MUTED);
					ms.pop();
				}
			}

			@Override
			public boolean click(double mx, double my, int button) {
				int i = at(mx, my);
				if (i < 0 || button != 0) return true;
				if (Screen.hasShiftDown()) s.to = i;
				else s.from = s.to = i;
				stripDrag = true;
				changed();
				return true;
			}

			@Override
			public void drag(double mx, double my, int button, double dx, double dy) {
				int i = at(mx, my);
				if (stripDrag && i >= 0 && i != s.to) {
					s.to = i;
					changed();
				}
			}

			@Override
			public void release(double mx, double my, int button) {
				stripDrag = false;
			}

			@Override
			public boolean interactive() {
				return true;
			}
		}

		/**
		 * One order. Click: use it (it gets the next number) or stop using it. While used: its number with arrows
		 * (up = higher number, counts less; down = lower number, counts more) and its own direction (1.25.0).
		 */
		final class KeyTile extends Comp {
			final Sorter.Key k;

			KeyTile(Sorter.Key k) {
				this.k = k;
			}

			/** 0 the tile, 1 number up, 2 number down, 3 direction. */
			int zone(double mx, double my) {
				if (s.rank(k) == 0) return 0;
				int dx = x + w - 17, ax = dx - 11;
				if (mx >= dx && mx < dx + 15) return 3;
				if (mx >= ax && mx < ax + 10) return my < y + h / 2.0 ? 1 : 2;
				return 0;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				int rank = s.rank(k);
				boolean on = rank > 0, o = over(mx, my);
				int z = o ? zone(mx, my) : -1;
				Gfx.fill(g, x, y, w, h, on ? Theme.SELECTED : o && z == 0 ? Theme.ROW_HOVER : Theme.PANEL_LIGHT);
				Gfx.outline(g, x, y, w, h, on ? Theme.ACCENT : Theme.PANEL_BORDER);
				int ps = h - 4;
				picture(g, k, s.down(k), x + 2, y + 2, ps, on);
				int tx = x + ps + 7, right = on ? 48 : 4;
				Gfx.text(g, Gfx.trim(k.label, w - ps - 6 - right), tx, y + (h >= 26 ? 4 : 3), on ? Theme.WHITE : Theme.TEXT);
				var ms = g.getMatrices();
				ms.push();
				ms.translate(tx, y + (h >= 26 ? 15 : 13), 0);
				ms.scale(0.75f, 0.75f, 1);
				String sub = on ? dirText(k, s.down(k)) : k.sub;
				Gfx.text(g, Gfx.trim(sub, (int) ((w - ps - 6 - right) / 0.75f)), 0, 0, on ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM);
				ms.pop();
				if (!on) return;
				// the number, its arrows, the direction
				int dx = x + w - 17, ax = dx - 11, nx = ax - 15, cy = y + h / 2;
				Gfx.fill(g, nx, y + 3, 14, h - 6, Theme.INPUT_BG);
				Gfx.outline(g, nx, y + 3, 14, h - 6, Theme.ACCENT);
				Gfx.textCentered(g, String.valueOf(rank), nx + 7, cy - 4, Theme.WHITE);
				boolean canUp = rank < s.keys.size(), canDown = rank > 1;
				if (z == 1 && canUp) Gfx.fill(g, ax, y + 2, 10, cy - y - 2, Theme.ROW_HOVER);
				if (z == 2 && canDown) Gfx.fill(g, ax, cy, 10, y + h - 2 - cy, Theme.ROW_HOVER);
				tri(g, ax + 5, cy - 6, true, canUp ? (z == 1 ? Theme.WHITE : Theme.TEXT) : Theme.LINE_A);
				tri(g, ax + 5, cy + 3, false, canDown ? (z == 2 ? Theme.WHITE : Theme.TEXT) : Theme.LINE_A);
				Gfx.fill(g, dx, y + 3, 14, h - 6, z == 3 ? Theme.ROW_HOVER : Theme.PANEL_LIGHT);
				Gfx.outline(g, dx, y + 3, 14, h - 6, Theme.PANEL_BORDER);
				int len = Math.max(6, h - 12);
				arrow(g, dx + 7, cy - len / 2, len, !s.down(k), Theme.ACCENT_LIGHT);
			}

			@Override
			public String tooltipAt(double mx, double my) {
				int rank = s.rank(k);
				return switch (zone(mx, my)) {
					case 1 -> rank < s.keys.size() ? "Number up: counts less (" + rank + " → " + (rank + 1) + ")" : "Already the last number";
					case 2 -> rank > 1 ? "Number down: counts more (" + rank + " → " + (rank - 1) + ")" : "Already number 1: counts most";
					case 3 -> "Direction: " + dirText(k, s.down(k)) + "\nClick: " + dirText(k, !s.down(k));
					default -> rank == 0 ? k.label + ": " + k.sub + "\nClick: use it too (it gets number " + (s.keys.size() + 1) + ")"
						: s.keys.size() == 1 ? "The only order in use: click another one to add it" : "Click: stop using " + k.label;
				};
			}

			@Override
			public boolean click(double mx, double my, int button) {
				if (button != 0) return false;
				int rank = s.rank(k);
				switch (zone(mx, my)) {
					case 1 -> s.setRank(k, rank + 1);
					case 2 -> s.setRank(k, rank - 1);
					case 3 -> s.flip(k);
					default -> s.toggle(k);
				}
				changed();
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}
		}
	}

	/** A switch row: lever, label, a muted hint behind it. */
	static final class Toggle extends Comp {
		final String label, hint;
		final java.util.function.BooleanSupplier get;
		final java.util.function.Consumer<Boolean> set;

		Toggle(String label, String hint, java.util.function.BooleanSupplier get, java.util.function.Consumer<Boolean> set) {
			this.label = label;
			this.hint = hint;
			this.get = get;
			this.set = set;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean on = get.getAsBoolean();
			Gfx.fill(g, x, y + 2, 18, 10, on ? Theme.ACCENT : Theme.PANEL_BORDER);
			Gfx.fill(g, on ? x + 10 : x + 2, y + 4, 6, 6, on ? Theme.WHITE : Theme.LINE_A);
			Gfx.text(g, label, x + 24, y + 3, over(mx, my) ? Theme.WHITE : Theme.TEXT);
			Gfx.text(g, Gfx.trim(hint, w - 30 - Gfx.width(label)), x + 30 + Gfx.width(label), y + 3, Theme.TEXT_MUTED);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			set.accept(!get.getAsBoolean());
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	// ------------------------------------------------------------------ while it runs

	/** The bar over the PC while a sort or a team swap runs: progress, what moves now, Pause / Go on, Stop. */
	public static final class RunPanel extends Container {
		final GlassPc pc;

		public RunPanel(GlassPc pc) {
			this.pc = pc;
		}

		/** Places the buttons; call after bounds. */
		public RunPanel build() {
			clear();
			add(new Button("", () -> {
				if (pc.queue != null) pc.queue.togglePause();
			}) {
				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					label = pc.queue != null && pc.queue.paused ? "Go on" : "Pause";
					super.render(g, mx, my, delta);
				}
			}).bounds(x + w - 6 - 40 - 4 - 46, y + h - 6 - 16, 46, 16);
			add(new Button("Stop", () -> {
				if (pc.queue != null) pc.queue.stop();
			}).style(Button.Style.DANGER).tip("Stops here: the Pokemon stay where they are right now, nothing is lost")).bounds(x + w - 6 - 40, y + h - 6 - 16, 40, 16);
			return this;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			MoveQueue q = pc.queue;
			if (q == null) return;
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 300); // over the stage's texts and chips
			Gfx.box(g, x, y, w, h, Theme.PANEL, q.paused ? Theme.CONFLICT : Theme.ACCENT);
			int tw = w - 12;
			String count = q.done + " / " + q.total + " moves";
			Gfx.text(g, Gfx.trim(q.title, tw - Gfx.width(count) - 8), x + 6, y + 5, Theme.WHITE);
			Gfx.textRight(g, count, x + w - 6, y + 5, q.paused ? Theme.CONFLICT : Theme.GOOD);
			Gfx.fill(g, x + 6, y + 16, tw, 3, Theme.KEY_FILL);
			Gfx.fill(g, x + 6, y + 16, tw * q.done / Math.max(1, q.total), 3, q.paused ? Theme.CONFLICT : Theme.GOOD);
			String line = q.paused ? q.problem.isEmpty() ? "Paused: other moves wait until it is done or stopped" : q.problem
				: q.now.isEmpty() ? "Waiting for the server ..." : "Now: " + q.now + "  ·  about " + q.secondsLeft() + " s left";
			Gfx.text(g, Gfx.trim(line, tw - 100), x + 6, y + h - 6 - 12, q.paused && !q.problem.isEmpty() ? Theme.CONFLICT : Theme.TEXT_DIM);
			super.render(g, mx, my, delta);
			g.getMatrices().pop();
		}
	}
}
