package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;

import java.util.List;

/** Shared drawing of a Pokemon's details (PC panel, planner). All sizes in GUI pixels. */
public final class Draw {
	private Draw() {}

	public static final int RED = 0xFFE88B8B;

	/** Type chip; returns its width. */
	public static int chip(DrawContext g, String type, int x, int y) {
		String label = Dex.typeLabel(type);
		int w = Gfx.width(label) + 6;
		int c = Dex.typeColor(type);
		Gfx.fill(g, x, y, w, 10, c);
		boolean dark = (((c >> 16) & 0xFF) * 299 + ((c >> 8) & 0xFF) * 587 + (c & 0xFF) * 114) / 1000 > 150;
		Gfx.text(g, label, x + 3, y + 1, dark ? Theme.BG : Theme.WHITE);
		return w;
	}

	public static void kv(DrawContext g, String k, String v, int x, int y, int w, int vc) {
		Gfx.text(g, k, x, y, Theme.TEXT_DIM);
		Gfx.textRight(g, Gfx.trim(v, w - Gfx.width(k) - 8), x + w, y, vc);
	}

	public static void header(DrawContext g, String label, String right, int x, int y, int w, int rc) {
		int lw = Gfx.width(label), rw = right == null ? 0 : Gfx.width(right) + 4, avail = w - rw;
		int lx = dev.pox.poxmon.look.St.titleX(x, avail, lw); // 1.22.0: title alignment of the window style
		Gfx.text(g, label, lx, y, dev.pox.poxmon.look.St.muted());
		if (lx - 4 > x) Gfx.fill(g, x, y + 4, lx - 4 - x, 1, Theme.PANEL_BORDER);
		if (x + avail > lx + lw + 4) Gfx.fill(g, lx + lw + 4, y + 4, x + avail - (lx + lw + 4), 1, Theme.PANEL_BORDER);
		if (right != null) Gfx.textRight(g, right, x + w, y, rc);
	}

	/** Six stat rows with bars. nature: {raised, lowered}. Returns the new y. */
	public static int stats(DrawContext g, int[] vals, int max, int[] nature, int x, int y, int w, int barColor) {
		for (int i = 0; i < 6; i++) {
			int lc = i == nature[0] ? Theme.GOOD : i == nature[1] ? RED : Theme.TEXT_DIM;
			String l = Dex.STATS[i] + (i == nature[0] ? "+" : i == nature[1] ? "-" : "");
			Gfx.text(g, l, x, y, lc);
			int bx = x + 30, bw = w - 30 - 22;
			Gfx.fill(g, bx, y + 2, bw, 4, Theme.INPUT_BG);
			int fw = Math.round(bw * Math.min(1f, vals[i] / (float) max));
			int bc = max == 31 && vals[i] == 31 ? Theme.GOOD : barColor;
			if (fw > 0) Gfx.fill(g, bx, y + 2, fw, 4, bc);
			Gfx.textRight(g, String.valueOf(vals[i]), x + w, y, Theme.TEXT);
			y += 9;
		}
		return y;
	}

	public static final int MOVES_W = 150;

	/** Height of {@link #moves}. */
	public static int movesHeight(Mon m) {
		return 22 + Math.max(1, m.moves.size()) * 22;
	}

	/** The extra window with the current moves: name, type, category, power / accuracy, PP. */
	public static void moves(DrawContext g, Mon m, int x, int y) {
		int w = MOVES_W, h = movesHeight(m);
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		int cx = x + 6, iw = w - 12, cy = y + 6;
		header(g, "MOVES", null, cx, cy, iw, 0);
		cy += 13;
		if (m.moves.isEmpty()) {
			Gfx.text(g, "No moves known", cx, cy + 4, Theme.TEXT_MUTED);
			return;
		}
		for (Mon.MoveInfo mv : m.moves) {
			Gfx.fill(g, cx, cy, 2, 19, Dex.typeColor(mv.type()));
			Gfx.text(g, Gfx.trim(mv.name(), iw - 44), cx + 5, cy + 1, Theme.WHITE);
			if (mv.maxPp() > 0) Gfx.textRight(g, mv.pp() + "/" + mv.maxPp(), cx + iw, cy + 1, mv.pp() == 0 ? Theme.CONFLICT : Theme.TEXT_DIM);
			int tx = cx + 5 + chip(g, mv.type(), cx + 5, cy + 10) + 3;
			String cat = mv.category().isEmpty() ? "" : Character.toUpperCase(mv.category().charAt(0)) + mv.category().substring(1).toLowerCase(java.util.Locale.ROOT);
			String num = mv.power() > 0 ? mv.power() + " / " + (mv.accuracy() > 0 ? mv.accuracy() + "%" : "-")
				: mv.accuracy() > 0 ? mv.accuracy() + "%" : "-";
			int room = cx + iw - Gfx.width(num) - 4 - tx;
			if (Gfx.width(cat) > room) cat = cat.startsWith("Phys") ? "Phys." : cat.startsWith("Spec") ? "Spec." : cat;
			if (Gfx.width(cat) <= room) Gfx.text(g, cat, tx, cy + 11, Theme.TEXT_MUTED);
			Gfx.textRight(g, num, cx + iw, cy + 11, Theme.TEXT);
			cy += 22;
		}
	}

	/** Height of {@link #details}. */
	public static int detailsHeight() {
		return 24 + 10 * 10 + 4 + 10 + 54 + 4 + 10 + 54; // 10 rows since 1.25.1 (Form)
	}

	/** The full detail block of one Pokemon. */
	public static void details(DrawContext g, Mon m, int x, int y, int w) {
		String title = m.name + " " + m.genderMark();
		Gfx.text(g, Gfx.trim(title, w - 40), x, y, m.shiny ? Theme.CONFLICT : Theme.WHITE);
		Gfx.textRight(g, "Lv. " + m.level, x + w, y, Theme.TEXT_DIM);
		int cx = x;
		for (String t : m.types) cx += chip(g, t, cx, y + 11) + 2;
		if (!m.tera.isEmpty()) Gfx.text(g, "Tera " + m.tera, cx + 2, y + 12, Theme.TEXT_MUTED);
		y += 24;
		SpeciesData.Info info = m.info();
		// 1.32.0: the rows switched off in the settings (PC info) are left out here too
		List<String> off = dev.pox.poxmon.Config.get().pcInfoHidden;
		if (!off.contains("Size")) {
			kv(g, "Size", String.format(java.util.Locale.ROOT, "%.2f", m.scale), x, y, w, Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Form")) {
			kv(g, "Form", m.form().shown(), x, y, w, m.form().plain() ? Theme.TEXT : Theme.ACCENT_LIGHT);
			y += 10;
		}
		List<String> skins = m.skins();
		if (!off.contains("Skin")) {
			kv(g, "Skin / variant", skins.isEmpty() ? "None" : String.join(", ", skins), x, y, w, skins.isEmpty() ? Theme.TEXT : Theme.CONFLICT);
			y += 10;
		}
		int[] nat = Dex.nature(m.effectiveNature());
		if (!off.contains("Nature")) {
			String nt = m.effectiveNature() + (nat[0] >= 0 ? " +" + Dex.STATS[nat[0]] + " -" + Dex.STATS[nat[1]] : "");
			kv(g, "Nature", nt, x, y, w, Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Minted")) {
			kv(g, "Minted", m.mintedNature.isEmpty() ? "No" : "Yes (was " + m.nature + ")", x, y, w, m.mintedNature.isEmpty() ? Theme.TEXT_MUTED : Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Ability")) {
			kv(g, "Ability", m.ability + (m.hiddenAbility ? " (H)" : ""), x, y, w, m.hiddenAbility ? Theme.CONFLICT : Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Item")) {
			kv(g, "Held item", m.heldItem.isEmpty() ? "None" : m.heldItem, x, y, w, Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Eggs")) {
			String eggs = info == null ? "unknown" : String.join(", ", info.eggGroups().stream().map(SpeciesData::eggLabel).toList());
			kv(g, "Egg groups", eggs, x, y, w, Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Ball")) {
			kv(g, "Ball", m.ball.isEmpty() ? "-" : m.ball, x, y, w, Theme.TEXT);
			y += 10;
		}
		if (!off.contains("Where")) {
			kv(g, "Where", m.where(), x, y, w, Theme.TEXT_MUTED);
			y += 10;
		}
		y += 4;
		header(g, "IVS", m.ivTotal() + "/186 " + m.ivPercent() + "%", x, y, w, m.ivTotal() == 186 ? Theme.GOOD : Theme.TEXT_DIM);
		y += 10;
		y = stats(g, m.ivs, 31, nat, x, y, w, Theme.ACCENT);
		y += 4;
		header(g, "EVS", m.evTotal() + "/510", x, y, w, Theme.TEXT_DIM);
		y += 10;
		stats(g, m.evs, 252, nat, x, y, w, Theme.ACCENT_LIGHT);
	}
}
