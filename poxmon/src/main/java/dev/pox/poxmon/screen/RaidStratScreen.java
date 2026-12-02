package dev.pox.poxmon.screen;

import dev.pox.poxmon.battle.RaidStrat;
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
 * Editor for the Tera raid strat (owner 2026-12-02): the strat is plain text in the owner's own format, shown line by
 * line. Pick a line and change it in the field below (Enter saves), add, delete or move lines, or paste a whole strat
 * from the clipboard. Right: what PoxMon understood (rounds, turns, boss lists). Saved on every change.
 */
public final class RaidStratScreen extends Base {
	private final List<String> lines = new ArrayList<>();
	private int sel = 0;
	private ListView list;
	private TextBox edit;
	private int sx, sy, sw, sh;

	public RaidStratScreen(Screen parent) {
		super(parent, Icon.EDIT, "Raid strats");
		lines.addAll(Arrays.asList(RaidStrat.text().replace("\r", "").split("\n", -1)));
		while (lines.size() > 1 && lines.get(lines.size() - 1).isBlank()) lines.remove(lines.size() - 1);
	}

	private void save() {
		RaidStrat.save(String.join("\n", lines) + "\n");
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
		int top = TITLE_H + 8, bottom = height - STATUS_H - 8;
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
				MinecraftClient.getInstance().keyboard.setClipboard(String.join("\n", lines));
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
		lines.addAll(Arrays.asList(text.replace("\r", "").split("\n", -1)));
		while (lines.size() > 1 && lines.get(lines.size() - 1).isBlank()) lines.remove(lines.size() - 1);
		sel = 0;
		save();
		rebuild();
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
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
		return "Lines: ROUND NAME · Turn 1: · Pokemon - move · label: boss, boss (after \"... mons\") · saved on every change";
	}
}
