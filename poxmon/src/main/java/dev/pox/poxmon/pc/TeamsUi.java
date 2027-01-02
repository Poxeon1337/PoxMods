package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;
import dev.pox.poxmon.cobble.Showdown;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Teams in the PC (1.21.0, owner 2026-12-21). The Team button opens a list with only the names; pointing at a name for
 * half a second opens that team next to the list (six places, Swap with party, Rename, Copy, Delete). Hold a Pokemon
 * (click it, or drag it onto the Team button) and click a place to put it in: only its id is kept, nothing moves.
 */
public final class TeamsUi {
	private TeamsUi() {}

	static final int ROW = 14, HOVER_MS = 500;

	/** Label of the Team button. */
	static String buttonLabel() {
		Teams.Team t = Teams.current();
		return t == null ? "Teams" : "Team: " + t.name;
	}

	/** A button that opens a list: its text and a small arrow on the right (the font has no ▾). */
	public static class Drop extends Button {
		final java.util.function.Supplier<String> text;

		public Drop(java.util.function.Supplier<String> text, Runnable action) {
			super("", action);
			this.text = text;
		}

		@Override
		public int preferredWidth() {
			return Gfx.width(text.get()) + 12 + 12;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			label = Gfx.trim(text.get(), w - 24) + "   ";
			super.render(g, mx, my, delta);
			boolean low = !isEnabled() || held;
			Gfx.icon(g, Icon.ARROW_DOWN, x + w - 13, y + (h - 2 - 9) / 2 + (low ? 2 : 0), 9, isEnabled() ? Theme.TEXT_DIM : Theme.TEXT_MUTED, Theme.ACCENT);
		}
	}

	/** What a member is right now: its place and Pokemon, or why it is missing. */
	record Member(UUID id, Pos at, Mon mon, Teams.Seen seen) {
		boolean missing() {
			return id != null && at == null;
		}
	}

	static List<Member> members(GlassPc pc, Teams.Team t, Map<UUID, Pos> where) {
		List<Member> l = new ArrayList<>();
		for (int i = 0; i < Teams.SIZE; i++) {
			UUID u = t.member(i);
			Pos p = u == null ? null : where.get(u);
			l.add(new Member(u, p, p == null ? null : pc.monAt(p), u == null ? null : t.seen.get(u.toString())));
		}
		return l;
	}

	static String missingWhy(Member m) {
		Teams.Seen s = m.seen;
		String what = s == null ? "This Pokemon" : s.name + (s.species.isEmpty() || s.species.equals(s.name) ? "" : " (" + s.species + ")");
		StringBuilder b = new StringBuilder(what + " is not in your PC or party any more:\nreleased, traded, sold or in another PC.");
		if (s != null) {
			b.append("\nLast seen: ").append(s.where).append(" · Lv. ").append(s.level);
			if (!s.item.isEmpty()) b.append(" · ").append(s.item);
			if (!s.date.isEmpty()) b.append(" · ").append(s.date);
		}
		b.append("\nIt stays in the team until you take it out (right click).");
		return b.toString();
	}

	// ------------------------------------------------------------------ the list + the open team

	public static final class TeamMenu extends Popup {
		final GlassPc pc;
		Teams.Team preview;
		boolean pinned;
		int hoverRow = -2;
		long hoverSince, outsideSince;
		int px, py, pw, ph, cols, slotW, slotH, scroll;
		Map<UUID, Pos> where = Map.of();
		long whereAt;

		/** Where the list opens: under the Team button, or over the pinned team list. */
		Comp anchor;

		public TeamMenu(GlassPc pc, Teams.Team open, Comp anchor) {
			this(pc, open);
			this.anchor = anchor;
		}

		public TeamMenu(GlassPc pc, Teams.Team open) {
			super(null);
			this.pc = pc;
			modal = false;
			closeOnOutside = true;
			if (open != null) {
				preview = open;
				pinned = true;
			}
		}

		List<Teams.Team> teams() {
			return Teams.all();
		}

		int visibleRows(int sh) {
			return Math.max(3, Math.min(teams().size(), (sh - y - 30) / ROW));
		}

		@Override
		protected void build(int sw, int sh) {
			Comp b = anchor != null ? anchor : pc.teamButton;
			int bx = b == null ? sw / 2 : b.x, by = b == null ? 30 : anchor != null ? b.y + 12 : b.y + b.h + 2, bw = b == null ? 120 : b.w;
			int lw = Math.max(bw, anchor != null ? 60 : 150);
			if (anchor == null) for (Teams.Team t : teams()) lw = Math.max(lw, Math.min(220, Gfx.width(t.name) + 46));
			int lx = Math.max(4, Math.min(bx + bw - lw, sw - lw - 4));
			y = by;
			int rows = visibleRows(sh);
			int lh = 4 + Math.max(1, Math.min(rows, teams().size())) * ROW + 5 + ROW + 2;
			bounds(lx, by, lw, lh);
			add(new ListArea()).bounds(lx, by, lw, lh);
			if (preview != null && !teams().contains(preview)) preview = null;
			if (preview == null) {
				pw = 0;
				return;
			}
			// the open team: right next to its list (1.25.2, owner: "the team opens far away from its tab"), on the side
			// of the list that faces the grid, never over the grid (1.24.1, owner: Pokemon in the PC must stay
			// clickable to add them); else on the list's other side, else beside the grid on its other side, else below
			cols = 3;
			int[] grid = pc.rects.get(PcLayout.Part.GRID);
			int gl = grid[0], gr = grid[0] + grid[2], minW = 190, maxW = 330;
			boolean listRight = lx + lw / 2 >= (gl + gr) / 2;
			int regL = listRight ? Math.max(4, gr + 4) : 4, regR = listRight ? sw - 4 : Math.min(sw - 4, gl - 4);
			int leftEnd = Math.min(lx - 4, regR), rightStart = Math.max(lx + lw + 4, regL);
			int roomL = leftEnd - regL, roomR = regR - rightStart; // beside the list, inside the list's side of the grid
			int toward = listRight ? roomL : roomR, away = listRight ? roomR : roomL;
			py = by;
			if (toward >= minW || away >= minW) {
				boolean left = toward >= minW ? listRight : !listRight;
				pw = Math.min(maxW, left ? roomL : roomR);
				px = left ? leftEnd - pw : rightStart;
			} else {
				int otherL = listRight ? 4 : gr + 4, otherR = listRight ? gl - 4 : sw - 4; // the grid's other side
				if (otherR - otherL >= minW) {
					pw = Math.min(maxW, otherR - otherL);
					px = listRight ? otherR - pw : otherL;
					py = grid[1];
				} else {
					pw = Math.min(maxW, sw - 8);
					px = Math.max(4, Math.min(lx, sw - pw - 4));
					py = by + lh + 4;
				}
			}
			if (pw < 290) cols = 2;
			slotW = (pw - 16 - (cols - 1) * 4) / cols;
			slotH = 34;
			int rowsN = (Teams.SIZE + cols - 1) / cols;
			ph = 20 + rowsN * (slotH + 4) + 22 + 4;
			if (py + ph > sh - 2) py = Math.max(2, sh - ph - 2);
			add(new SlotArea()).bounds(px + 8, py + 20, pw - 16, rowsN * (slotH + 4));
			Teams.Team t = preview;
			int byy = py + ph - 6 - 16, bxx = px + 8, right = px + pw - 8;
			Button swap = new Button("Swap with party", () -> swapWithParty(t)).withIcon(Icon.SWAP).style(Button.Style.ACCENT)
				.enabledWhen(() -> !pc.queueRunning());
			swap.tip("Moves this team into your party (in this order); the party goes to their places in the PC");
			Button rename = new Button("Rename", () -> rename(t));
			Button copy = new Button("Copy", () -> copy(t)).withIcon(Icon.COPY);
			copy.tip("Copy the team as Showdown text");
			Button del = new Button(Icon.TRASH, () -> delete(t)).style(Button.Style.DANGER);
			del.tip("Delete the team (its Pokemon stay where they are)");
			int sw0 = swap.preferredWidth(), rw = rename.preferredWidth(), cw = copy.preferredWidth();
			if (bxx + sw0 + 4 + rw + 4 + cw + 4 + 18 > right) {
				swap = new Button(Icon.SWAP, () -> swapWithParty(t)).style(Button.Style.ACCENT).enabledWhen(() -> !pc.queueRunning())
					.tip("Swap with party: moves this team into your party, the party goes to their places in the PC");
				sw0 = 22;
			}
			add(swap).bounds(bxx, byy, sw0, 16);
			add(rename).bounds(bxx + sw0 + 4, byy, rw, 16);
			if (bxx + sw0 + 4 + rw + 4 + cw + 4 + 18 <= right) add(copy).bounds(bxx + sw0 + 4 + rw + 4, byy, cw, 16);
			add(del).bounds(right - 18, byy, 18, 16);
		}

		@Override
		public boolean over(double mx, double my) {
			return super.over(mx, my) || pw > 0 && mx >= px && my >= py && mx < px + pw && my < py + ph;
		}

		Map<UUID, Pos> where() {
			long now = System.currentTimeMillis();
			if (now - whereAt > 250) {
				where = pc.store.where();
				whereAt = now;
			}
			return where;
		}

		int rowAt(double mx, double my) {
			if (mx < x || mx >= x + w) return -2;
			int ry = (int) (my - y - 4);
			int n = Math.min(visibleRows(screen.height), teams().size());
			if (ry >= 0 && ry < n * ROW) {
				int i = ry / ROW + scroll;
				return i < teams().size() ? i : -2;
			}
			int ny = y + h - 2 - ROW;
			if (my < ny || my >= ny + ROW) return -2;
			return binAt(x, w, mx) ? -3 : -1; // -1: "+ New team", -3: the bin (delete several)
		}

		void setPreview(Teams.Team t, boolean pin) {
			if (preview == t && pinned == pin) return;
			preview = t;
			pinned = pin;
			if (screen != null) layout(screen.width, screen.height);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			long now = System.currentTimeMillis();
			int row = rowAt(mx, my);
			if (row != hoverRow) {
				hoverRow = row;
				hoverSince = now;
			}
			if (row >= 0 && now - hoverSince >= HOVER_MS && preview != teams().get(row)) setPreview(teams().get(row), false);
			boolean inside = over(mx, my);
			// pointing at the open team keeps it open (also when the mouse goes on into the PC to pick Pokemon)
			if (pw > 0 && mx >= px && my >= py && mx < px + pw && my < py + ph) pinned = true;
			if (inside) outsideSince = now;
			else if (preview != null && !pinned && now - outsideSince > 600) setPreview(null, false);

			// the list
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.ACCENT);
			List<Teams.Team> ts = teams();
			int n = Math.min(visibleRows(screen.height), ts.size());
			scroll = Math.max(0, Math.min(scroll, ts.size() - n));
			if (ts.isEmpty()) Gfx.text(g, "No teams yet", x + 6, y + 4 + 3, Theme.TEXT_MUTED);
			Teams.Team cur = Teams.current();
			for (int i = 0; i < n; i++) {
				Teams.Team t = ts.get(i + scroll);
				int ry = y + 4 + i * ROW;
				boolean on = t == preview, ov = row == i + scroll;
				if (on || ov) Gfx.fill(g, x + 2, ry, w - 4, ROW - 1, on ? Theme.SELECTED : Theme.ROW_HOVER);
				Gfx.fill(g, x + 4, ry + 2, 2, ROW - 5, t.color);
				String cnt = t.filled() + "/6";
				Gfx.text(g, Gfx.trim(t.name, w - 26 - Gfx.width(cnt)), x + 10, ry + 3, t == cur ? Theme.WHITE : Theme.TEXT);
				Gfx.textRight(g, cnt, x + w - 6, ry + 3, Theme.TEXT_DIM);
				if (ov && !on) { // the half second until the team opens
					int p = (int) Math.min(w - 8, (now - hoverSince) * (w - 8) / HOVER_MS);
					Gfx.fill(g, x + 4, ry + ROW - 2, p, 1, 0x803B82F6);
				}
			}
			if (ts.size() > n) Gfx.textRight(g, (scroll + n) + "/" + ts.size(), x + w - 6, y + 4 + n * ROW - 9, Theme.TEXT_MUTED);
			int ny = y + h - 2 - ROW;
			Gfx.fill(g, x + 4, ny - 3, w - 8, 1, Theme.PANEL_BORDER);
			newRow(g, x, w, ny, row);

			if (preview != null && pw > 0) drawPreview(g, mx, my, delta);
			for (Comp c : children) if (c.visible) c.render(g, mx, my, delta);
		}

		void drawPreview(DrawContext g, int mx, int my, float delta) {
			Teams.Team t = preview;
			Gfx.box(g, px, py, pw, ph, Theme.PANEL, Theme.PANEL_BORDER);
			Gfx.fill(g, px + 1, py + 1, pw - 2, 2, t.color);
			List<Member> ms = members(pc, t, where());
			int miss = 0, have = 0;
			for (Member m : ms) {
				if (m.missing()) miss++;
				else if (m.id != null) have++;
			}
			String info = have + " of 6" + (miss > 0 ? " · " + miss + " missing" : "");
			Gfx.text(g, Gfx.trim(t.name, pw - 24 - Gfx.width(info)), px + 8, py + 7, Theme.WHITE);
			Gfx.textRight(g, info, px + pw - 8, py + 7, miss > 0 ? Theme.DANGER : Theme.TEXT_DIM);
		}

		void swapWithParty(Teams.Team t) {
			if (pc.queueRunning()) return;
			PcStore st = pc.store;
			Map<UUID, Pos> where = st.where();
			Map<UUID, Pos> plan = new LinkedHashMap<>();
			List<UUID> in = new ArrayList<>();
			int k = 0;
			for (int i = 0; i < Teams.SIZE; i++) {
				UUID u = t.member(i);
				if (u == null || !where.containsKey(u)) continue;
				plan.put(u, new Pos(PcStore.PARTY, k++));
				in.add(u);
			}
			if (k == 0) {
				pc.say("Nothing to swap: the team is empty or all its Pokemon are missing", true);
				return;
			}
			// party members that are not in the team and keep a party place nobody swaps out: into free PC places
			List<Pos> taken = new ArrayList<>(plan.values());
			int stuck = 0;
			for (int i = k; i < st.partySize(); i++) {
				Object o = st.at(new Pos(PcStore.PARTY, i));
				UUID u = PcStore.uuid(o);
				if (u == null || in.contains(u)) continue;
				Pos free = null;
				for (int b = 0; b < st.boxes() && free == null; b++) for (int s = 0; s < st.boxSize(b); s++) {
					Pos p = new Pos(b, s);
					if (st.at(p) == null && !taken.contains(p) && !where.containsValue(p)) {
						free = p;
						break;
					}
				}
				if (free == null) {
					stuck++;
					continue;
				}
				plan.put(u, free);
				taken.add(free);
			}
			close();
			pc.startQueue(new MoveQueue("Team " + t.name + " into the party", plan, st));
			Teams.select(t);
			if (stuck > 0) pc.say("The PC is full: " + stuck + " of the party stay in it", true);
		}

		void rename(Teams.Team t) {
			pc.openPopup(Dialogs.prompt(pc, "Rename team", "Name", t.name, "Rename", v -> {
				if (v.isBlank()) return;
				t.name = v.strip();
				Teams.save();
				pc.rebuild();
				pc.openPopup(new TeamMenu(pc, t));
			}));
		}

		void copy(Teams.Team t) {
			List<Mon> l = new ArrayList<>();
			for (Member m : members(pc, t, pc.store.where())) if (m.mon != null) l.add(m.mon);
			if (l.isEmpty()) {
				pc.say("Nothing to copy: the team has no Pokemon in the PC", true);
				return;
			}
			MinecraftClient.getInstance().keyboard.setClipboard(Showdown.team(l));
			pc.say("Copied " + t.name + " (" + l.size() + ") as Showdown text", false);
		}

		void delete(Teams.Team t) {
			pc.openPopup(Dialogs.confirm("Delete " + t.name, "The team is gone for good.",
				"Its Pokemon stay where they are; only the team (" + t.filled() + " places) is deleted.", "Delete", () -> {
					Teams.delete(t);
					pc.rebuild();
				}));
		}

		/** Bench: opens a team next to the list. */
		public void benchOpen(Teams.Team t) {
			setPreview(t, true);
		}

		public String benchPreview() {
			return preview == null ? "none" : preview.name + (pinned ? " (pinned)" : "");
		}

		/** Bench: middle of a place of the open team. */
		public double[] benchSlot(int i) {
			for (Comp c : children) if (c instanceof SlotArea sa)
				return new double[] {sa.x + (i % cols) * (slotW + 4) + slotW / 2.0, sa.y + (i / cols) * (slotH + 4) + slotH / 2.0};
			return new double[] {0, 0};
		}

		public void benchSwap() {
			if (preview != null) swapWithParty(preview);
		}

		/** Puts the held Pokemon into a place (nothing moves; it goes back to where it was). */
		/**
		 * A click on a Pokemon in the PC while a team is open (owner 2026-12-21: the window closed when he clicked a
		 * Pokemon to add it): it goes into the team's first free place, nothing moves, the team stays open.
		 */
		public void addFromPc(Pos p) {
			if (preview == null) return;
			UUID u = PcStore.uuid(pc.store.at(p));
			Mon m = pc.monAt(p);
			String name = m == null ? "It" : m.name;
			if (u == null) return;
			if (preview.members.contains(u.toString())) {
				pc.say(name + " is already in " + preview.name, true);
				return;
			}
			int slot = Teams.freeSlot(preview);
			if (slot < 0) {
				pc.say(preview.name + " is full: right click a place to take one out", true);
				return;
			}
			Teams.put(preview, slot, u);
			pinned = true;
			pc.say(name + " is now in " + preview.name + " (place " + (slot + 1) + ")", false);
		}

		public Teams.Team benchOpenTeam() {
			return preview;
		}

		public boolean dropHeld(double mx, double my) {
			for (Comp c : children) if (c instanceof SlotArea sa) {
				int i = sa.slotAt(mx, my);
				if (i < 0 || pc.heldId == null) return false;
				Mon m = pc.monAt(pc.held);
				Teams.put(preview, i, pc.heldId);
				pc.cancel();
				pc.say((m == null ? "It" : m.name) + " is now in " + preview.name + " (place " + (i + 1) + ")", false);
				return true;
			}
			return false;
		}

		/** The list: click a name to open and pick that team, "New team ..." for a new one. */
		final class ListArea extends Comp {
			@Override
			public void render(DrawContext g, int mx, int my, float delta) {}

			@Override
			public boolean click(double mx, double my, int button) {
				int r = rowAt(mx, my);
				if (r == -1 && button == 0) {
					close();
					pc.openPopup(new NewTeamWindow(pc));
					return true;
				}
				if (r == -3 && button == 0) {
					close();
					pc.openPopup(new DeleteTeams(pc, null));
					return true;
				}
				if (r < 0) return true;
				Teams.Team t = teams().get(r);
				if (button == 0) {
					Teams.select(t);
					setPreview(t, true);
					pc.teamLabelChanged();
				}
				return true;
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				scroll = Math.max(0, scroll - (int) Math.signum(amount));
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}

			@Override
			public String tooltipAt(double mx, double my) {
				int r = rowAt(mx, my);
				return r >= 0 ? "Point to see the team, click to pick it" : r == -1 ? "Add a team" : r == -3 ? BIN_TIP : null;
			}
		}

		/** The six places of the open team. */
		final class SlotArea extends Comp {
			int slotAt(double mx, double my) {
				if (!over(mx, my)) return -1;
				int c = (int) ((mx - x) / (slotW + 4)), r = (int) ((my - y) / (slotH + 4));
				if (c < 0 || c >= cols || mx - x - c * (slotW + 4) >= slotW || my - y - r * (slotH + 4) >= slotH) return -1;
				int i = r * cols + c;
				return i < Teams.SIZE ? i : -1;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				if (preview == null) return;
				List<Member> ms = members(pc, preview, where());
				int over = slotAt(mx, my);
				for (int i = 0; i < Teams.SIZE; i++) {
					int sx = x + (i % cols) * (slotW + 4), sy = y + (i / cols) * (slotH + 4);
					Member m = ms.get(i);
					boolean ov = over == i, target = ov && pc.held != null;
					int bg = target ? Theme.SELECTED : m.missing() ? 0xFF1A1B1E : ov ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
					Gfx.fill(g, sx, sy, slotW, slotH, bg);
					Gfx.outline(g, sx, sy, slotW, slotH, target ? Theme.ACCENT : m.missing() ? 0xFF4A2626 : Theme.PANEL_BORDER);
					int ms0 = slotH - 4, tx = sx + ms0 + 6, tw = slotW - ms0 - 9;
					var mm = g.getMatrices();
					if (m.id == null) {
						Gfx.text(g, Gfx.trim(pc.held != null ? "Click: put it here" : "Empty: click one in the PC", slotW - 10), sx + 6, sy + slotH / 2 - 4,
							pc.held != null ? Theme.ACCENT_LIGHT : Theme.TEXT_MUTED);
						continue;
					}
					if (m.missing()) {
						Teams.Seen s = m.seen;
						Gfx.fill(g, sx + 2, sy + 2, ms0, ms0, 0xFF25272B);
						Gfx.textCentered(g, "?", sx + 2 + ms0 / 2, sy + slotH / 2 - 4, Theme.TEXT_MUTED);
						Gfx.text(g, Gfx.trim(s == null ? "Missing" : s.name, tw), tx, sy + 4, Theme.TEXT_MUTED);
						small(g, "Missing", tx, sy + 15, Theme.DANGER, tw);
						if (s != null) small(g, "last: " + s.where + " · Lv. " + s.level, tx, sy + 23, Theme.TEXT_MUTED, tw);
						Gfx.fill(g, sx + 1, sy + slotH - 3, slotW - 2, 2, Theme.DANGER);
						continue;
					}
					Mon mon = m.mon;
					Object raw = pc.store.at(m.at);
					if (raw != null) Models.draw(g, raw, sx + 2, sy + 2, ms0, delta, false, 0, 1.3f);
					mm.push();
					mm.translate(0, 0, 150);
					Gfx.text(g, Gfx.trim(mon == null ? "?" : mon.name, tw), tx, sy + 4, mon != null && mon.shiny ? Theme.CONFLICT : Theme.WHITE);
					if (mon != null) {
						small(g, "Lv. " + mon.level + (mon.heldItem.isEmpty() ? "" : " · " + mon.heldItem), tx, sy + 15, Theme.TEXT_DIM, tw);
						small(g, m.at.party() ? "Party " + (m.at.slot() + 1) : "Box " + (m.at.box() + 1), tx, sy + 23, m.at.party() ? Theme.GOOD : Theme.TEXT_MUTED, tw);
					}
					mm.pop();
				}
			}

			@Override
			public boolean click(double mx, double my, int button) {
				int i = slotAt(mx, my);
				if (i < 0 || preview == null) return true;
				if (button == 1) {
					if (preview.member(i) != null) {
						Teams.put(preview, i, null);
						pc.say("Taken out of " + preview.name, false);
					}
					return true;
				}
				if (button != 0) return true;
				if (pc.held != null) return dropHeld(mx, my) || true;
				UUID u = preview.member(i);
				Pos p = u == null ? null : pc.store.where().get(u);
				if (p != null) { // show it in the PC
					close();
					if (!p.party()) pc.setBox(p.box());
					pc.selected = p;
				}
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}

			@Override
			public String tooltipAt(double mx, double my) {
				int i = slotAt(mx, my);
				if (i < 0 || preview == null) return null;
				Member m = members(pc, preview, where()).get(i);
				if (m.id == null) return "Empty place: hold a Pokemon (click it in the PC) and click here";
				if (m.missing()) return missingWhy(m);
				return "Click: show it in the PC  ·  Right click: take it out of the team\nKept by its id: a new item or level changes nothing";
			}
		}
	}

	/**
	 * The team list as its own part (layout editor: "Team list: always show", owner 2026-12-21): names only, pointing at
	 * one for half a second (or holding a Pokemon over it) opens it next to the list, like the Team button's list.
	 */
	public static final class Pinned extends Comp {
		final GlassPc pc;
		int hoverRow = -2;
		long hoverSince;

		public Pinned(GlassPc pc) {
			this.pc = pc;
		}

		int rowAt(double mx, double my) {
			if (mx < x || mx >= x + w) return -2;
			int ry = (int) (my - y - 16);
			int n = Math.min(Teams.all().size(), Math.max(0, (h - 16 - ROW - 4) / ROW));
			if (ry >= 0 && ry < n * ROW) return ry / ROW;
			int ny = y + h - 2 - ROW;
			if (my < ny || my >= ny + ROW) return -2;
			return binAt(x, w, mx) ? -3 : -1;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			dev.pox.poxmon.pc.Draw.header(g, "TEAMS", String.valueOf(Teams.all().size()), x + 4, y + 3, w - 8, Theme.TEXT_DIM);
			int row = rowAt(mx, my);
			long now = System.currentTimeMillis();
			if (row != hoverRow) {
				hoverRow = row;
				hoverSince = now;
			}
			if (row >= 0 && now - hoverSince >= (pc.held != null ? 350 : HOVER_MS) && pc.benchTop() == null) {
				hoverSince = now + 100000;
				pc.openPopup(new TeamMenu(pc, Teams.all().get(row), this));
			}
			List<Teams.Team> ts = Teams.all();
			int n = Math.min(ts.size(), Math.max(0, (h - 16 - ROW - 4) / ROW));
			Teams.Team cur = Teams.current();
			for (int i = 0; i < n; i++) {
				Teams.Team t = ts.get(i);
				int ry = y + 16 + i * ROW;
				if (row == i) Gfx.fill(g, x + 2, ry, w - 4, ROW - 1, Theme.ROW_HOVER);
				Gfx.fill(g, x + 4, ry + 2, 2, ROW - 5, t.color);
				String cnt = t.filled() + "/6";
				Gfx.text(g, Gfx.trim(t.name, w - 24 - Gfx.width(cnt)), x + 10, ry + 3, t == cur ? Theme.WHITE : Theme.TEXT);
				Gfx.textRight(g, cnt, x + w - 5, ry + 3, Theme.TEXT_DIM);
				if (row == i) Gfx.fill(g, x + 4, ry + ROW - 2, (int) Math.min(w - 8, Math.max(0, now - hoverSince) * (w - 8) / HOVER_MS), 1, 0x803B82F6);
			}
			if (ts.size() > n) small(g, "+" + (ts.size() - n) + " more", x + 6, y + 16 + n * ROW + 2, Theme.TEXT_MUTED, w - 12);
			int ny = y + h - 2 - ROW;
			newRow(g, x, w, ny, row);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int r = rowAt(mx, my);
			if (r == -1) {
				pc.openPopup(new NewTeamWindow(pc));
				return true;
			}
			if (r == -3) {
				pc.openPopup(new DeleteTeams(pc, null));
				return true;
			}
			if (r >= 0) {
				Teams.Team t = Teams.all().get(r);
				Teams.select(t);
				pc.openPopup(new TeamMenu(pc, t, this));
				return true;
			}
			return false;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int r = rowAt(mx, my);
			return r >= 0 ? "Point to see the team, click to pick it" : r == -1 ? "Add a team" : r == -3 ? BIN_TIP : null;
		}
	}

	static final String BIN_TIP = "Delete several teams at once: tick them in a list";

	/** The bin at the end of the "New team ..." row: there with two teams or more and room for it. */
	static boolean binShown(int w) {
		return Teams.all().size() >= 2 && w >= 70;
	}

	static boolean binAt(int x, int w, double mx) {
		return binShown(w) && mx >= x + w - 18;
	}

	/** The list's last row: "New team ..." and, at its end, the bin (row -1 / -3 = pointed at). */
	static void newRow(DrawContext g, int x, int w, int ny, int row) {
		boolean bin = binShown(w);
		int tw = w - (bin ? 20 : 2);
		if (row == -1) Gfx.fill(g, x + 2, ny, tw, ROW - 1, Theme.ROW_HOVER);
		Gfx.icon(g, Icon.PLUS, x + 5, ny + 2, 10, Theme.ACCENT_LIGHT, Theme.ACCENT);
		Gfx.text(g, Gfx.trim("New team ...", tw - 20), x + 18, ny + 3, Theme.ACCENT_LIGHT);
		if (!bin) return;
		int bx = x + w - 18;
		if (row == -3) Gfx.fill(g, bx, ny, 16, ROW - 1, Theme.ROW_HOVER);
		Gfx.icon(g, Icon.TRASH, bx + 3, ny + 2, 10, row == -3 ? Theme.WHITE : Theme.TEXT_DIM, row == -3 ? Theme.DANGER : Theme.TEXT_MUTED);
	}

	static void small(DrawContext g, String s, int x, int y, int col, int w) {
		var ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(0.75f, 0.75f, 1);
		Gfx.text(g, Gfx.trim(s, (int) (w / 0.75f)), 0, 0, col);
		ms.pop();
	}

	// ------------------------------------------------------------------ new team

	enum Start {
		EMPTY("Empty", "Fill it by putting Pokemon in"), PARTY("My party", "The ones you carry now"), COPY("Copy of a team", "Same Pokemon, new name"),
		SHOWDOWN("Showdown text", "From the clipboard: finds your own Pokemon");

		final String label, sub;

		Start(String label, String sub) {
			this.label = label;
			this.sub = sub;
		}
	}

	public static final class NewTeamWindow extends Popup {
		final GlassPc pc;
		TextBox name;
		Start start = Start.EMPTY;
		int copyOf;
		int color = Marks.SWATCHES[(Teams.all().size()) % 8];
		String clip = "";
		List<UUID> found = List.of();

		public NewTeamWindow(GlassPc pc) {
			super("New team");
			this.pc = pc;
			titleIcon = Icon.PLUS;
			onEnter = this::create;
		}

		@Override
		protected void build(int sw, int sh) {
			int w = Math.min(sw - 12, 340), h = Math.min(sh - 10, 214);
			center(sw, sh, w, h);
			int lx = x + 8, cw = w - 16, cy = contentY() + 4;
			String keep = name != null ? name.text() : "Team " + (Teams.all().size() + 1);
			name = add(new TextBox(pc, keep, 40));
			name.bounds(lx + 40, cy, cw - 40, 16);
			name.onEnter = this::create;
			pc.focusText(name);
			int ty = cy + 22 + 12, tw = (cw - 4) / 2;
			Start[] all = Start.values();
			for (int i = 0; i < all.length; i++) {
				Start s = all[i];
				add(new StartTile(s)).bounds(lx + (i % 2) * (tw + 4), ty + (i / 2) * 30, tw, 26);
			}
			int sy = ty + 2 * 30 + 4;
			for (int i = 0; i < 8; i++) {
				int c = Marks.SWATCHES[i];
				add(new Swatch(c)).bounds(lx + 44 + i * 16, sy, 12, 12);
			}
			add(new Button("Cancel", this::close)).bounds(x + w - 8 - 74 - 4 - 56, y + h - 24, 56, 18);
			add(new Button("Create", this::create).style(Button.Style.ACCENT).enabledWhen(this::canCreate).tip("Create the team  [Enter]"))
				.bounds(x + w - 8 - 74, y + h - 24, 74, 18);
		}

		boolean canCreate() {
			String n = name == null ? "" : name.text().strip();
			return !n.isEmpty() && !Teams.nameTaken(n, null) && (start != Start.COPY || !Teams.all().isEmpty());
		}

		void pickShowdown() {
			clip = MinecraftClient.getInstance().keyboard.getClipboard();
			List<Mon> all = new ArrayList<>();
			for (Map.Entry<UUID, Pos> e : pc.store.where().entrySet()) {
				Mon m = pc.monAt(e.getValue());
				if (m != null) all.add(m);
			}
			found = clip == null || clip.isBlank() ? List.of() : Teams.fromShowdown(clip, all);
		}

		List<UUID> members() {
			List<UUID> l = new ArrayList<>();
			switch (start) {
				case PARTY -> {
					for (int i = 0; i < pc.store.partySize(); i++) l.add(PcStore.uuid(pc.store.at(new Pos(PcStore.PARTY, i))));
				}
				case COPY -> {
					if (!Teams.all().isEmpty()) {
						Teams.Team t = Teams.all().get(Math.floorMod(copyOf, Teams.all().size()));
						for (int i = 0; i < Teams.SIZE; i++) l.add(t.member(i));
					}
				}
				case SHOWDOWN -> l.addAll(found);
				default -> {}
			}
			return l;
		}

		void create() {
			if (!canCreate()) return;
			Teams.Team t = Teams.add(name.text(), color, members());
			close();
			pc.rebuild();
			pc.openPopup(new TeamMenu(pc, t));
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			int lx = x + 8, cw = w - 16, cy = contentY() + 4;
			Gfx.text(g, "Name", lx, cy + 4, Theme.TEXT_DIM);
			String n = name == null ? "" : name.text().strip();
			if (!n.isEmpty() && Teams.nameTaken(n, null)) Gfx.textRight(g, "A team with this name exists", x + w - 8, cy + 18, Theme.CONFLICT);
			Gfx.header(g, "START WITH", lx, cy + 22, cw);
			int sy = cy + 22 + 12 + 2 * 30 + 4;
			Gfx.text(g, "Colour", lx, sy + 2, Theme.TEXT_DIM);
			small(g, "colour of the name in the list", lx + 44 + 8 * 16 + 4, sy + 3, Theme.TEXT_MUTED, cw - 44 - 8 * 16 - 4);
			String hint = switch (start) {
				case EMPTY -> "After Create the team opens next to the list to be filled.";
				case PARTY -> pc.store.partyCount() + " Pokemon from your party; they stay where they are.";
				case COPY -> Teams.all().isEmpty() ? "No team to copy yet." : "A copy of " + Teams.all().get(Math.floorMod(copyOf, Teams.all().size())).name
					+ " (click again: next team).";
				case SHOWDOWN -> {
					long hits = found.stream().filter(java.util.Objects::nonNull).count();
					yield clip == null || clip.isBlank() ? "The clipboard is empty: copy a Showdown team first."
						: found.isEmpty() ? "No Showdown team in the clipboard." : found.size() + " in the text, " + hits + " found in your PC.";
				}
			};
			Gfx.text(g, Gfx.trim(hint, cw), lx, sy + 18, start == Start.SHOWDOWN && found.isEmpty() ? Theme.CONFLICT : Theme.TEXT_MUTED);
		}

		final class StartTile extends Comp {
			final Start s;

			StartTile(Start s) {
				this.s = s;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				boolean on = start == s, ov = over(mx, my);
				Gfx.fill(g, x, y, w, h, on ? Theme.SELECTED : ov ? Theme.ROW_HOVER : Theme.PANEL_LIGHT);
				Gfx.outline(g, x, y, w, h, on ? Theme.ACCENT : Theme.PANEL_BORDER);
				String l = s.label;
				boolean more = s == Start.COPY && Teams.all().size() > 1;
				if (s == Start.COPY && !Teams.all().isEmpty()) l = "Copy of " + Teams.all().get(Math.floorMod(copyOf, Teams.all().size())).name;
				Gfx.text(g, Gfx.trim(l, w - (more ? 22 : 10)), x + 5, y + 4, on ? Theme.WHITE : Theme.TEXT);
				if (more) Gfx.icon(g, Icon.ARROW_RIGHT, x + w - 13, y + 3, 9, Theme.TEXT_DIM, Theme.ACCENT);
				small(g, s.sub, x + 5, y + 15, Theme.TEXT_DIM, w - 10);
			}

			@Override
			public boolean click(double mx, double my, int button) {
				if (button != 0) return false;
				if (s == Start.COPY && start == Start.COPY) copyOf++;
				start = s;
				if (s == Start.SHOWDOWN) pickShowdown();
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}
		}

		final class Swatch extends Comp {
			final int c;

			Swatch(int c) {
				this.c = c;
			}

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				Gfx.fill(g, x, y, w, h, c);
				Gfx.outline(g, x - 1, y - 1, w + 2, h + 2, color == c ? Theme.WHITE : over(mx, my) ? Theme.TEXT_DIM : Theme.PANEL_BORDER);
			}

			@Override
			public boolean click(double mx, double my, int button) {
				color = c;
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}
		}
	}
}
