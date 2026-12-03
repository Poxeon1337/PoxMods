package dev.pox.poxmon.screen;

import dev.pox.poxmon.battle.RaidStrat;
import dev.pox.poxmon.cobble.SpeciesList;
import dev.pox.poxmon.pc.Models;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.ListView;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Editor for the Tera raid strat (owner 2026-12-02). Tab "Turns": the rounds and turns as text in the owner's own
 * format, line by line (pick a line, change it below, Enter saves; add, delete, move; paste a whole strat). Tab "Boss
 * lists" (owner 2026-12-03, like PoxBattle's picker): the lists for the acid round / bosses that cannot be flinched,
 * each Pokemon added by searching Cobblemon's own species (so the boss is recognised exactly), shown with its model;
 * names that match no species are marked red. Saved on every change.
 */
public final class RaidStratScreen extends Base {
	private final List<String> lines = new ArrayList<>();
	private int sel = 0;
	private ListView list;
	private TextBox edit;
	private int sx, sy, sw, sh;
	/** 0 = turns, 1 = boss lists (stays for the next time). */
	static int tab = 1;
	private static int listSel = 0;
	private TextBox nameBox;

	public RaidStratScreen(Screen parent) {
		super(parent, Icon.EDIT, "Raid strats");
		loadLines();
	}

	private void loadLines() {
		lines.clear();
		lines.addAll(Arrays.asList(RaidStrat.get().plan.replace("\r", "").split("\n", -1)));
		while (lines.size() > 1 && lines.get(lines.size() - 1).isBlank()) lines.remove(lines.size() - 1);
	}

	private void save() {
		RaidStrat.savePlan(String.join("\n", lines));
	}

	private static String kind(String l) {
		String t = l.trim(), low = t.toLowerCase(Locale.ROOT);
		if (t.isEmpty()) return "empty";
		if (low.matches("turn\\s*\\d+\\s*:?.*")) return "turn";
		if (t.contains(" - ")) return "move";
		if (t.contains(":")) return "list";
		if (low.endsWith("mons")) return "lists";
		if (t.equals(t.toUpperCase(Locale.ROOT))) return "round";
		return "note";
	}

	@Override
	protected void build() {
		titleBar();
		int tx = 8;
		tx += place(new Button("Turns", () -> {
			tab = 0;
			rebuild();
		}).activeWhen(() -> tab == 0).tip("Rounds and turns: who does what"), tx, TITLE_H + 6) + 4;
		place(new Button("Boss lists", () -> {
			tab = 1;
			rebuild();
		}).activeWhen(() -> tab == 1).tip("Which bosses get the acid round, which cannot be flinched"), tx, TITLE_H + 6);
		if (tab == 1) {
			buildLists();
			return;
		}
		int top = TITLE_H + 28, bottom = height - STATUS_H - 8;
		int leftW = Math.min(360, Math.max(200, width * 55 / 100));
		int x = 8;
		int listBottom = bottom - 16 - 6 - 16 - 6;
		list = root.add(new ListView());
		list.bounds(x, top, leftW, listBottom - top);
		List<ListView.Row> rows = new ArrayList<>();
		for (int i = 0; i < lines.size(); i++) {
			String l = lines.get(i);
			String k = kind(l);
			ListView.Row r = new ListView.Row(l.isBlank() ? "(empty line)" : l).data(i);
			switch (k) {
				case "empty" -> r.color(Theme.TEXT_MUTED);
				case "round" -> r.color(Theme.ACCENT_LIGHT);
				case "turn" -> r.color(Theme.TEXT_DIM);
				case "lists", "list" -> r.color(Theme.CONFLICT);
				case "note" -> r.color(Theme.CONFLICT);
				default -> r.color(Theme.TEXT);
			}
			rows.add(r);
		}
		double keep = list.scroll;
		list.setRows(rows);
		list.scroll = keep;
		sel = Math.max(0, Math.min(sel, lines.size() - 1));
		list.selected = sel;
		list.onSelect = r -> {
			sel = (Integer) r.data;
			if (edit != null) edit.setText(lines.get(sel));
		};

		edit = root.add(new TextBox(this, lines.isEmpty() ? "" : lines.get(sel), 200));
		edit.placeholder("Line text, e.g. \"Deox - nasty plot\"");
		edit.tip("Enter saves the line");
		edit.onEnter = this::apply;
		edit.bounds(x, listBottom + 6, leftW - 60, 16);
		root.add(new Button("Save", this::apply).withIcon(Icon.CHECK)).bounds(x + leftW - 56, listBottom + 6, 56, 16);

		int by = bottom - 16, bx = x;
		bx += place(new Button("Add line", () -> {
			lines.add(sel + 1, "");
			sel++;
			save();
			rebuild();
			edit.focus();
		}).withIcon(Icon.PLUS).tip("New empty line below the selected one"), bx, by) + 4;
		bx += place(new Button("Delete", () -> {
			if (lines.size() <= 1) lines.set(0, "");
			else lines.remove(sel);
			save();
			rebuild();
		}).withIcon(Icon.TRASH).tip("Delete the selected line"), bx, by) + 4;
		bx += place(new Button("Up", () -> move(-1)).tip("Move the line up"), bx, by) + 4;
		bx += place(new Button("Down", () -> move(1)).tip("Move the line down"), bx, by) + 4;

		// right side: paste / copy / reset, then what PoxMon understood
		int rx = x + leftW + 12, rw = Math.min(380, width - rx - 8);
		int ry = top;
		if (rw >= 120) {
			place(new Button("Paste strat", this::askPaste).withIcon(Icon.COPY)
				.tip("Replace everything with the strat in your clipboard\n(the format of the default strat)"), rx, ry);
			ry += 20;
			place(new Button("Copy all", () -> {
				MinecraftClient.getInstance().keyboard.setClipboard(RaidStrat.get().fullText());
			}).withIcon(Icon.COPY).tip("Copy the whole strat to the clipboard"), rx, ry);
			ry += 20;
			place(new Button("Default strat", () -> openPopup(Dialogs.confirm("Back to the default strat", "Your own lines are replaced.",
				"The strat PoxMon came with replaces everything here.", "Replace", () -> setAll(RaidStrat.DEFAULT))))
				.withIcon(Icon.RESET).tip("The strat PoxMon came with"), rx, ry);
			ry += 26;
		}
		sx = rx;
		sy = ry;
		sw = rw;
		sh = bottom - ry;
	}

	private int place(Button b, int x, int y) {
		int w = b.preferredWidth();
		root.add(b).bounds(x, y, w, 16);
		return w;
	}

	private void apply() {
		if (lines.isEmpty()) lines.add("");
		lines.set(sel, edit.text());
		save();
		rebuild();
	}

	private void move(int d) {
		int t = sel + d;
		if (t < 0 || t >= lines.size()) return;
		String a = lines.get(sel);
		lines.set(sel, lines.get(t));
		lines.set(t, a);
		sel = t;
		save();
		rebuild();
	}

	private void askPaste() {
		String clip = MinecraftClient.getInstance().keyboard.getClipboard();
		if (clip == null || clip.isBlank()) {
			openPopup(Dialogs.message("Clipboard is empty", "Copy a strat first (e.g. from a chat), then press Paste strat."));
			return;
		}
		RaidStrat test = RaidStrat.parse(clip);
		openPopup(Dialogs.confirm("Paste strat", "Your current lines are replaced.",
			"Found " + test.rounds.size() + " rounds and " + test.lists.size() + " boss lists in the clipboard.", "Paste",
			() -> setAll(clip)));
	}

	private void setAll(String text) {
		lines.clear();
		RaidStrat.save(text.replace("\r", ""));
		loadLines();
		sel = 0;
		listSel = 0;
		rebuild();
	}

	// ------------------------------------------------------------------ boss lists

	private int gx, gy, gw, gh;

	private RaidStrat.BossList current() {
		List<RaidStrat.BossList> ls = RaidStrat.get().lists;
		if (ls.isEmpty()) return null;
		listSel = Math.max(0, Math.min(listSel, ls.size() - 1));
		return ls.get(listSel);
	}

	private void buildLists() {
		int top = TITLE_H + 28, bottom = height - STATUS_H - 8;
		int lw = Math.min(190, Math.max(140, width / 4));
		RaidStrat st = RaidStrat.get();
		ListView lv = root.add(new ListView());
		lv.bounds(8, top, lw, bottom - top - 16 - 6 - 16 - 6 - 16 - 6);
		List<ListView.Row> rows = new ArrayList<>();
		for (int i = 0; i < st.lists.size(); i++) {
			RaidStrat.BossList b = st.lists.get(i);
			rows.add(new ListView.Row(b.label + "  (" + b.mons.size() + ")").data(i).color(b.noFlinch ? Theme.ACCENT_LIGHT : Theme.CONFLICT));
		}
		lv.setRows(rows);
		RaidStrat.BossList cur = current();
		lv.selected = cur == null ? -1 : listSel;
		lv.onSelect = r -> {
			listSel = (Integer) r.data;
			rebuild();
		};
		int y = bottom - 16 - 6 - 16 - 6 - 16;
		nameBox = root.add(new TextBox(this, cur == null ? "" : cur.label, 40));
		nameBox.placeholder("List name, e.g. Clear Body");
		nameBox.tip("The name; when it is an ability (Clear Body, Sturdy ...),\nevery boss that can have it counts too. Enter saves.");
		nameBox.onEnter = this::rename;
		nameBox.bounds(8, y, lw, 16);
		y += 22;
		int bx = 8;
		bx += place(new Button("New list", () -> {
			st.lists.add(new RaidStrat.BossList("New list", List.of(), false));
			listSel = st.lists.size() - 1;
			RaidStrat.saveLists();
			rebuild();
			focusText(nameBox);
		}).withIcon(Icon.PLUS), bx, y) + 4;
		if (cur != null) place(new Button("Delete", () -> openPopup(Dialogs.confirm("Delete list", "The list and its Pokemon are removed.",
			"\"" + cur.label + "\" with " + cur.mons.size() + " Pokemon is deleted.", "Delete", () -> {
				st.lists.remove(cur);
				RaidStrat.saveLists();
				rebuild();
			}))).withIcon(Icon.TRASH), bx, y);
		y += 22;
		if (cur != null) {
			Button kind = new Button(cur.noFlinch ? "Cannot be flinched" : "Acid round", () -> {
				cur.noFlinch = !cur.noFlinch;
				RaidStrat.saveLists();
				rebuild();
			});
			kind.tip("Acid round: these bosses get the acid round\nCannot be flinched: normal round, Protect instead of Fake Out\n(click to switch)");
			root.add(kind).bounds(8, y, lw, 16);
		}
		// right: the Pokemon of the list
		gx = 8 + lw + 12;
		gy = top + 30;
		gw = width - gx - 8;
		gh = bottom - gy;
		if (cur != null) {
			Button add = new Button("Add Pokemon", () -> {
				SpeciesPicker sp = new SpeciesPicker(this, "Add to " + cur.label, cur.mons::contains, e -> {
					if (cur.mons.contains(e.id())) cur.mons.remove(e.id());
					else cur.mons.add(e.id());
					RaidStrat.saveLists();
				});
				sp.onClosed = this::rebuild; // the list's count on the left
				openPopup(sp);
			}).withIcon(Icon.SEARCH);
			add.tip("Search Cobblemon's Pokemon (the server's own ones too) and add them");
			int aw = add.preferredWidth();
			root.add(add).bounds(width - 8 - aw, top, aw, 16);
			root.add(new MonGrid(cur)).bounds(gx, gy, gw, gh);
		}
	}

	private void rename() {
		RaidStrat.BossList cur = current();
		if (cur == null || nameBox.text().isBlank()) return;
		cur.label = nameBox.text().replace(":", "").trim();
		RaidStrat.saveLists();
		rebuild();
	}

	/** What to do about a name that is no species: Pokemon whose names start like it, or the nearest name (typo). */
	record Fix(List<SpeciesList.Entry> prefix, SpeciesList.Entry suggest) {}

	private static final java.util.Map<String, Fix> FIXES = new java.util.HashMap<>();

	static Fix fix(String id) {
		return FIXES.computeIfAbsent(id, k -> {
			List<SpeciesList.Entry> pre = new ArrayList<>();
			String stem = k.endsWith("s") && k.length() > 4 ? k.substring(0, k.length() - 1) : k;
			for (SpeciesList.Entry e : SpeciesList.all()) if (e.id().startsWith(k) || k.length() >= 4 && e.id().startsWith(stem)) pre.add(e);
			SpeciesList.Entry best = null;
			int bd = 3;
			if (pre.isEmpty()) for (SpeciesList.Entry e : SpeciesList.all()) {
				if (Math.abs(e.id().length() - k.length()) > 2) continue;
				int d = RaidStrat.distance(k, e.id());
				if (d < bd) {
					bd = d;
					best = e;
				}
			}
			return new Fix(pre, best);
		});
	}

	/** The Pokemon of one list as tiles (model + name); click one to take it out (or fix a typo). */
	final class MonGrid extends Comp {
		final RaidStrat.BossList list;
		static final int TW = 64, TH = 70;
		double scroll;

		MonGrid(RaidStrat.BossList list) {
			this.list = list;
		}

		int cols() {
			return Math.max(1, w / TW);
		}

		int at(double mx, double my) {
			int c = (int) ((mx - x) / TW), r = (int) ((my - y + scroll) / TH), i = r * cols() + c;
			return c >= 0 && c < cols() && i >= 0 && i < list.mons.size() && my >= y && my < y + h ? i : -1;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			if (list.mons.isEmpty()) {
				Gfx.textCentered(g, "No Pokemon yet: press Add Pokemon", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int rowsH = (list.mons.size() + cols() - 1) / cols() * TH;
			scroll = Math.max(0, Math.min(scroll, Math.max(0, rowsH - h + 4)));
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			for (int i = 0; i < list.mons.size(); i++) {
				int tx = x + 2 + (i % cols()) * TW, ty = y + 2 + (i / cols()) * TH - (int) scroll;
				if (ty + TH < y || ty > y + h) continue;
				String id = list.mons.get(i);
				SpeciesList.Entry e = SpeciesList.get(id);
				boolean hover = at(mx, my) == i;
				Gfx.fill(g, tx, ty, TW - 4, TH - 4, hover ? 0xFF3A1F22 : Theme.PANEL);
				if (e != null && !Models.drawSpecies(g, e.species(), tx + 8, ty + 2, TW - 20, 1.1f))
					Gfx.textCentered(g, "?", tx + TW / 2 - 2, ty + 20, Theme.TEXT_MUTED);
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, 150);
				String name = e == null ? id : e.name();
				Fix fix = e == null ? fix(id) : null;
				int nc = e != null ? Theme.TEXT : fix.prefix.isEmpty() && fix.suggest == null ? Theme.DANGER : Theme.CONFLICT;
				Gfx.textCentered(g, Gfx.trim(name, TW - 8), tx + TW / 2 - 2, ty + TH - 16, nc);
				if (e == null) {
					if (fix.suggest != null) {
						Gfx.textCentered(g, "did you mean", tx + TW / 2 - 2, ty + 12, Theme.TEXT_DIM);
						Gfx.textCentered(g, Gfx.trim(fix.suggest.name(), TW - 8), tx + TW / 2 - 2, ty + 24, Theme.GOOD);
					} else if (!fix.prefix.isEmpty()) {
						Gfx.textCentered(g, "name start:", tx + TW / 2 - 2, ty + 12, Theme.TEXT_DIM);
						Gfx.textCentered(g, fix.prefix.size() + " Pokemon", tx + TW / 2 - 2, ty + 24, Theme.CONFLICT);
					} else Gfx.textCentered(g, "not found", tx + TW / 2 - 2, ty + 20, Theme.DANGER);
				}
				if (hover) Gfx.icon(g, e == null && fix.suggest != null ? Icon.CHECK : Icon.CLOSE, tx + TW - 16, ty + 2, 10,
					e == null && fix.suggest != null ? Theme.GOOD : Theme.DANGER, Theme.DANGER);
				g.getMatrices().pop();
			}
			g.disableScissor();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int i = at(mx, my);
			if (i < 0 || button != 0) return false;
			String id = list.mons.get(i);
			Fix fix = SpeciesList.get(id) == null ? fix(id) : null;
			if (fix != null && fix.suggest != null) { // a typo: take the Pokemon it most likely means
				if (list.mons.contains(fix.suggest.id())) list.mons.remove(i);
				else list.mons.set(i, fix.suggest.id());
			} else list.mons.remove(i);
			RaidStrat.saveLists();
			rebuild();
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll -= amount * TH / 2.0;
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int i = at(mx, my);
			if (i < 0) return null;
			String id = list.mons.get(i);
			SpeciesList.Entry e = SpeciesList.get(id);
			if (e != null) return e.name() + "\nClick: remove from this list";
			Fix fix = fix(id);
			if (fix.suggest != null) return "\"" + id + "\" is no Pokemon name.\nClick: change it to " + fix.suggest.name();
			if (!fix.prefix.isEmpty()) return "\"" + id + "\" is no Pokemon name; it counts for every boss whose name starts like it:\n"
				+ String.join(", ", fix.prefix.stream().limit(8).map(SpeciesList.Entry::name).toList()) + (fix.prefix.size() > 8 ? " ..." : "")
				+ "\nClick: remove (add single Pokemon with Add Pokemon)";
			return "\"" + id + "\" matches no Pokemon: this boss is never recognised.\nClick: remove, then add the right one with Add Pokemon";
		}
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		if (tab == 1) {
			RaidStrat.BossList cur = current();
			if (cur == null) {
				Gfx.text(g, "No boss lists: press New list", gx, TITLE_H + 34, Theme.TEXT_MUTED);
				return;
			}
			int y = TITLE_H + 28;
			Gfx.text(g, Gfx.trim(cur.label, gw - 110), gx, y + 1, Theme.WHITE);
			boolean ability = SpeciesList.isAbility(cur.label);
			String info = (cur.noFlinch ? "Cannot be flinched: Protect on turn 1" : "Acid round") + "  ·  " + cur.mons.size() + " Pokemon"
				+ (ability ? "  ·  plus every boss that can have " + cur.label : "");
			Gfx.text(g, Gfx.trim(info, gw - 110), gx, y + 12, ability ? Theme.GOOD : Theme.TEXT_DIM);
			return;
		}
		if (sw < 120) return;
		RaidStrat s = RaidStrat.get();
		int x = sx, y = sy, w = sw;
		Gfx.text(g, "WHAT POXMON READS", x, y, Theme.TEXT_MUTED);
		y += 12;
		for (RaidStrat.Round r : s.rounds) {
			if (y > sy + sh - 20) break;
			String kind = r.acid() ? "against listed bosses" : r.reset() ? "after a stat reset" : "normal";
			Gfx.text(g, Gfx.trim(r.name, w - 110), x, y, Theme.ACCENT_LIGHT);
			Gfx.textRight(g, r.turns.size() + " turns, " + kind, x + w, y, Theme.TEXT_DIM);
			y += 11;
		}
		y += 6;
		for (RaidStrat.BossList b : s.lists) {
			if (y > sy + sh - 10) break;
			String head = b.label() + (b.noFlinch() ? " (no flinch)" : " (acid)") + ": ";
			List<String> wrapped = Dialogs.wrap(head + String.join(", ", b.mons()), w);
			for (int i = 0; i < wrapped.size() && y <= sy + sh - 10; i++) {
				Gfx.text(g, wrapped.get(i), x, y, i == 0 ? Theme.CONFLICT : Theme.TEXT_DIM);
				y += 10;
			}
		}
		if (s.rounds.isEmpty()) Gfx.text(g, "No rounds found", x, y, Theme.CONFLICT);
	}

	@Override
	protected String status() {
		if (tab == 1) return "Click a Pokemon to take it out · Add Pokemon: search, click or Enter to add · red = no Pokemon of that name";
		return "Lines: ROUND NAME · Turn 1: · Pokemon - move · label: boss, boss (after \"... mons\") · saved on every change";
	}
}
