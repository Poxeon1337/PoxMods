package dev.pox.poxmon.pc;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Toolbar › Move (1.33.0, owner 2027-01-02: "a mass move option like the Sort button"): boxes to take from, boxes to
 * put into, which Pokemon, the space before and after, then the same real moves as sorting (bar with Pause / Stop).
 */
public final class MoveUi {
	private MoveUi() {}

	/** Kept while the game runs, so the next move starts with the last choice. */
	public static final MassMove LAST = new MassMove();

	public static final class MovePopup extends Popup {
		final GlassPc pc;
		final MassMove m = LAST;
		MassMove.Plan plan;
		long planAt;

		public MovePopup(GlassPc pc) {
			super("Move Pokemon");
			this.pc = pc;
			closeOnOutside = false;
			if (m.from.isEmpty() && m.to.isEmpty()) m.from.add(pc.box); // the first time: from the open box
			onEnter = this::start;
		}

		MassMove.Plan plan() {
			long now = System.currentTimeMillis();
			if (plan == null || now - planAt > 700) {
				plan = m.plan(pc);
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

		int rows() {
			return (pc.store.boxes() + 19) / 20;
		}

		/** y of the parts of the left column: from header, to header, which header. */
		int[] ys() {
			int top = contentY() + 2, rh = rows() * 13;
			int fromY = top, toY = fromY + 12 + 18 + rh + 8, whichY = toY + 12 + 18 + rh + 8;
			return new int[] {fromY, toY, whichY};
		}

		@Override
		protected void build(int sw, int sh) {
			int w = Math.min(sw - 12, 680), h = Math.min(sh - 10, 300);
			center(sw, sh, w, h);
			int lx = x + 8, lw = lw(), rx = lx + lw + 10, rw = x + w - 8 - rx, rh = rows() * 13;
			int[] ys = ys();
			int n = pc.store.boxes();
			// from
			int by = ys[0] + 12;
			int bx = lx;
			bx = quick(bx, by, "This box", "Only the open box", () -> pick(m.from, m.to, List.of(pc.box)));
			bx = quick(bx, by, "All", "Every box (not those picked below)", () -> pick(m.from, m.to, all(n, m.to)));
			quick(bx, by, "None", "No box", () -> {
				m.from.clear();
				changed();
			});
			add(new BoxPick(m.from, m.to, Theme.ACCENT)).bounds(lx, by + 18, lw, rh);
			// to
			by = ys[1] + 12;
			bx = lx;
			bx = quick(bx, by, "This box", "Only the open box", () -> pick(m.to, m.from, List.of(pc.box)));
			bx = quick(bx, by, "Empty boxes", "Every empty box (not those picked above)", () -> {
				List<Integer> empty = new ArrayList<>();
				for (int b = 0; b < n; b++) if (!m.from.contains(b) && count(b) == 0) empty.add(b);
				pick(m.to, m.from, empty);
			});
			bx = quick(bx, by, "After them", "The boxes right after the last one picked above, as many as needed", this::after);
			quick(bx, by, "None", "No box", () -> {
				m.to.clear();
				changed();
			});
			add(new BoxPick(m.to, m.from, Theme.GOOD)).bounds(lx, by + 18, lw, rh);
			// which
			int wy = ys[2] + 12, cw = (lw - 4 * 3) / 5;
			MassMove.Which[] ws = MassMove.Which.values();
			for (int i = 0; i < ws.length; i++) {
				MassMove.Which wh = ws[i];
				add(new Button(wh.label, () -> {
					m.which = wh;
					changed();
				}).activeWhen(() -> m.which == wh).tip(wh.label + ": " + wh.sub)).bounds(lx + i * (cw + 3), wy, i == ws.length - 1 ? lw - i * (cw + 3) : cw, 16);
			}
			// right: options
			int y2 = contentY() + 2 + 12;
			add(new SortUi.Toggle("Box by box", "1st box into the 1st box ..., same places", () -> m.samePlaces, v -> {
				m.samePlaces = v;
				changed();
			})).bounds(rx, y2, rw, 14);
			var cfg = Config.get();
			add(new TeamsUi.Drop(() -> "Speed: " + Config.SORT_SPEED[Math.max(0, Math.min(3, cfg.sortSpeed))] + " (" + cfg.sortBatch()
				+ (cfg.sortBatch() == 1 ? " at a time)" : " at once)"), () -> {
				cfg.sortSpeed = (Math.max(0, cfg.sortSpeed) + 1) % Config.SORT_BATCH.length;
				cfg.save();
			}).tip("How many moves are on the way at once (also in Settings › PC › Sort speed)\nLower it if the server is slow or kicks you for sending too much"))
				.bounds(rx, y2 + 18, Math.min(rw, 180), 16);
			// buttons
			int bb = y + h - 24;
			add(new Button("Cancel", this::close)).bounds(rx, bb, 56, 18);
			add(new Button("", this::start) {
				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					MassMove.Plan p = plan();
					label = p.moves == 0 ? "Move" : p.moves < p.wanted ? "Move " + p.moves + " of " + p.wanted : "Move " + p.moves + " Pokemon";
					super.render(g, mx, my, delta);
				}
			}.style(Button.Style.ACCENT).enabledWhen(() -> plan().moves > 0 && !pc.queueRunning())
				.tip("Moves the Pokemon for real, one after the other  [Enter]")).bounds(x + w - 8 - 140, bb, 140, 18);
		}

		int quick(int bx, int by, String label, String tip, Runnable r) {
			Button b = new Button(label, r).tip(tip);
			int bw = b.preferredWidth();
			add(b).bounds(bx, by, bw, 14);
			return bx + bw + 3;
		}

		/** Puts these boxes into a set (and out of the other one). */
		void pick(TreeSet<Integer> set, TreeSet<Integer> other, List<Integer> boxes) {
			set.clear();
			set.addAll(boxes);
			other.removeAll(boxes);
			changed();
		}

		static List<Integer> all(int n, TreeSet<Integer> except) {
			List<Integer> l = new ArrayList<>();
			for (int b = 0; b < n; b++) if (!except.contains(b)) l.add(b);
			return l;
		}

		/** The boxes after the last "from" box, until the Pokemon fit. */
		void after() {
			int n = pc.store.boxes();
			if (m.from.isEmpty()) return;
			int need = m.plan(pc).wanted, got = 0;
			List<Integer> l = new ArrayList<>();
			for (int b = m.from.last() + 1; b < n && got < need; b++) {
				if (m.from.contains(b)) continue;
				int free = pc.store.boxSize(b) - count(b);
				if (free <= 0) continue;
				l.add(b);
				got += free;
			}
			pick(m.to, m.from, l);
		}

		int count(int box) {
			int c = 0;
			for (int s = 0; s < pc.store.boxSize(box); s++) if (pc.store.at(new dev.pox.poxmon.cobble.PcStore.Pos(box, s)) != null) c++;
			return c;
		}

		void start() {
			MassMove.Plan p = plan = m.plan(pc);
			if (p.moves == 0 || pc.queueRunning()) return;
			pc.startQueue(new MoveQueue("Moving " + p.moves + " Pokemon from " + MassMove.boxes(m.from) + " to " + MassMove.boxes(m.to), p.target, pc.store));
			close();
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			Gfx.textRight(g, Gfx.trim("The Pokemon really move: Cobblemon's PC shows the same", w - 110), x + w - 8, y + 7, Theme.TEXT_MUTED);
			int lx = x + 8, lw = lw(), rx = lx + lw + 10, rw = x + w - 8 - rx;
			int[] ys = ys();
			MassMove.Plan p = plan();
			int inFrom = 0, freeTo = 0;
			for (int b : m.from) inFrom += p.now[b];
			for (int b : m.to) freeTo += pc.store.boxSize(b) - p.now[b];
			Gfx.header(g, "FROM", lx, ys[0], lw);
			Gfx.textRight(g, Gfx.trim(MassMove.boxes(m.from) + " · " + inFrom + " Pokemon", lw - 50), lx + lw, ys[0], Theme.TEXT_DIM);
			Gfx.header(g, "TO", lx, ys[1], lw);
			Gfx.textRight(g, Gfx.trim(MassMove.boxes(m.to) + " · " + freeTo + " free places", lw - 40), lx + lw, ys[1], Theme.TEXT_DIM);
			Gfx.header(g, "WHICH", lx, ys[2], lw);
			Gfx.textRight(g, p.wanted + " of " + inFrom + " Pokemon", lx + lw, ys[2], Theme.TEXT_DIM);
			int hy = ys[2] + 12 + 16 + 5;
			Gfx.text(g, Gfx.trim("Click boxes to pick them, drag over more, Shift-click for a range", lw), lx, hy, Theme.TEXT_MUTED);
			// right column
			int y2 = contentY() + 2;
			Gfx.header(g, "OPTIONS", rx, y2, rw);
			int sy = y2 + 12 + 38 + 8;
			Gfx.header(g, "SPACE · NOW → AFTER", rx, sy, rw);
			Gfx.textRight(g, p.moves + (p.moves == 1 ? " move" : " moves"), rx + rw, sy, Theme.TEXT_DIM);
			int bb = y + h - 24, cardsH = 22, listTop = sy + 12, listBottom = bb - 6 - 10 - 4 - cardsH - 4;
			int lineH = 11, fit = Math.max(1, (listBottom - listTop) / lineH);
			int bw = Math.max(30, (rw - 54 - 46 - 10 - 46) / 2);
			List<Integer> shown = new ArrayList<>(m.from);
			shown.addAll(m.to);
			for (int i = 0; i < shown.size() && i < fit; i++) {
				int yy = listTop + i * lineH;
				if (i == fit - 1 && shown.size() > fit) {
					Gfx.text(g, "+" + (shown.size() - i) + " more boxes", rx, yy, Theme.TEXT_MUTED);
					break;
				}
				int b = shown.get(i), size = Math.max(1, pc.store.boxSize(b)), nw = p.now[b], af = p.after[b];
				boolean isTo = m.to.contains(b);
				Gfx.fill(g, rx, yy + 1, 2, 7, isTo ? Theme.GOOD : Theme.ACCENT);
				Gfx.text(g, "Box " + (b + 1), rx + 5, yy, Theme.TEXT_DIM);
				int bx = rx + 48;
				SortUi.SortPopup.bar(g, bx, yy + 2, bw, nw, size, Theme.LINE_A);
				Gfx.text(g, nw + "/" + size, bx + bw + 3, yy, Theme.TEXT_DIM);
				int ax = bx + bw + 3 + 40;
				Gfx.text(g, "→", ax - 8, yy, Theme.TEXT_MUTED);
				int ac = af >= size ? Theme.GOOD : af == 0 ? Theme.ACCENT_LIGHT : Theme.TEXT;
				SortUi.SortPopup.bar(g, ax, yy + 2, bw, af, size, ac);
				Gfx.text(g, af == 0 ? "empty" : af + "/" + size, ax + bw + 3, yy, ac);
			}
			// cards
			int cy = bb - 6 - 10 - 4 - cardsH, cw = (rw - 8) / 3;
			int emptied = 0;
			for (int b : m.from) if (p.now[b] > 0 && p.after[b] == 0) emptied++;
			SortUi.SortPopup.card(g, rx, cy, cw, "MOVING", p.moves + " of " + p.wanted, p.moves < p.wanted ? Theme.CONFLICT : Theme.PANEL_BORDER,
				p.moves < p.wanted ? Theme.CONFLICT : Theme.TEXT_DIM);
			SortUi.SortPopup.card(g, rx + cw + 4, cy, cw, "EMPTY AFTER", emptied + (emptied == 1 ? " box" : " boxes"), emptied > 0 ? Theme.GOOD : Theme.PANEL_BORDER,
				emptied > 0 ? Theme.GOOD : Theme.TEXT_DIM);
			SortUi.SortPopup.card(g, rx + 2 * (cw + 4), cy, rw - 2 * (cw + 4), "FREE LEFT", String.valueOf(Math.max(0, p.free - p.moves)), Theme.PANEL_BORDER, Theme.TEXT_DIM);
			int batch = Config.get().sortBatch();
			String est = p.problem != null ? p.problem
				: p.moves < p.wanted ? "Only " + p.moves + " of " + p.wanted + " fit: pick more boxes to put them into, or move these first."
				: "About " + p.moves + " moves, roughly " + Math.max(1, Math.round((p.moves + batch - 1) / batch * 0.2)) + " s ("
					+ Config.SORT_SPEED[Math.max(0, Math.min(3, Config.get().sortSpeed))] + ").";
			Gfx.text(g, Gfx.trim(est, rw), rx, bb - 6 - 10, p.problem != null || p.moves < p.wanted ? Theme.CONFLICT : Theme.TEXT_MUTED);
		}

		/**
		 * All boxes as small numbered chips (with a thin line for how full each is); the picked ones are lit in their colour,
		 * those picked in the other list are dim. Click: pick / unpick, drag: the same for more, Shift-click: a range.
		 */
		final class BoxPick extends Comp {
			final TreeSet<Integer> set, other;
			final int color;
			boolean dragging, dragOn;
			int lastClick = -1;

			BoxPick(TreeSet<Integer> set, TreeSet<Integer> other, int color) {
				this.set = set;
				this.other = other;
				this.color = color;
			}

			int at(double mx, double my) {
				int n = pc.store.boxes(), cw = (w + 2) / 20;
				int c = (int) ((mx - x) / cw), r = (int) ((my - y) / 13);
				int i = r * 20 + c;
				return mx >= x && c >= 0 && c < 20 && my >= y && r >= 0 && i < n ? i : -1;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				int n = pc.store.boxes(), cw = (w + 2) / 20;
				MassMove.Plan p = plan();
				int hover = over(mx, my) ? at(mx, my) : -1;
				for (int i = 0; i < n; i++) {
					int cx = x + (i % 20) * cw, cy = y + (i / 20) * 13;
					boolean on = set.contains(i), taken = other.contains(i);
					int fill = on ? (color == Theme.GOOD ? 0xFF163A2C : Theme.SELECTED) : i == hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
					Gfx.fill(g, cx, cy, cw - 2, 11, fill);
					Gfx.outline(g, cx, cy, cw - 2, 11, on ? color : i == pc.box ? Theme.LINE_A : Theme.PANEL_BORDER);
					int size = Math.max(1, pc.store.boxSize(i));
					int fw = (cw - 4) * Math.min(size, p.now[i]) / size;
					if (fw > 0) Gfx.fill(g, cx + 1, cy + 9, fw, 1, taken ? Theme.LINE_A : on ? color : Theme.TEXT_MUTED);
					var ms = g.getMatrices();
					ms.push();
					ms.translate(cx + (cw - 2) / 2f, cy + 2f, 0);
					ms.scale(0.75f, 0.75f, 1);
					Gfx.textCentered(g, String.valueOf(i + 1), 0, 0, on ? Theme.WHITE : taken ? Theme.LINE_A : Theme.TEXT_MUTED);
					ms.pop();
				}
			}

			@Override
			public String tooltipAt(double mx, double my) {
				int i = at(mx, my);
				if (i < 0) return null;
				String name = pc.store.boxName(i);
				int size = pc.store.boxSize(i), c = plan().now[i];
				return (name == null || name.isBlank() ? "Box " + (i + 1) : name + " (box " + (i + 1) + ")") + ": " + c + " / " + size
					+ (other.contains(i) ? "\nPicked in the other list: a click moves it here" : "");
			}

			void set(int i, boolean on) {
				if (on) {
					set.add(i);
					other.remove(i);
				} else set.remove(i);
			}

			@Override
			public boolean click(double mx, double my, int button) {
				int i = at(mx, my);
				if (i < 0 || button != 0) return true;
				if (Screen.hasShiftDown() && lastClick >= 0) {
					for (int b = Math.min(lastClick, i); b <= Math.max(lastClick, i); b++) set(b, true);
				} else {
					dragOn = !set.contains(i);
					set(i, dragOn);
					dragging = true;
				}
				lastClick = i;
				changed();
				return true;
			}

			@Override
			public void drag(double mx, double my, int button, double dx, double dy) {
				int i = at(mx, my);
				if (dragging && i >= 0 && set.contains(i) != dragOn) {
					set(i, dragOn);
					changed();
				}
			}

			@Override
			public void release(double mx, double my, int button) {
				dragging = false;
			}

			@Override
			public boolean interactive() {
				return true;
			}
		}
	}
}
