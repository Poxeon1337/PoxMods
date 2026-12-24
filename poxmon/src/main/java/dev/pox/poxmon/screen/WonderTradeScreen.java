package dev.pox.poxmon.screen;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.SpeciesList;
import dev.pox.poxmon.pc.Models;
import dev.pox.poxmon.track.WonderTrade;
import dev.pox.poxmon.track.WonderTrade.PoolEntry;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Wonder Trade window (1.30.0, owner 2026-12-24: "a list of which Pokemon lie in the Wonder Trade now, with the name,
 * the sender and a picture"; his pick: a window of its own, opened by a key). The pool as the server's lines tell it:
 * only shiny, legendary and mythical ones get a line, so only those are listed; checked against the server's own count
 * every 10 minutes. On top: the timer and that count. PoxMon Dev adds a column of its own on the right.
 */
public final class WonderTradeScreen extends Base {
	/** PoxMon Dev puts its own column here (the players who received); null in the normal build. */
	public static Supplier<Comp> devColumn;

	public WonderTradeScreen(Screen parent) {
		super(parent, Icon.SWAP, "Wonder Trade");
	}

	@Override
	protected void build() {
		titleBar();
		int top = TITLE_H + 6, bottom = height - STATUS_H - 6;
		Comp dev = devColumn == null ? null : devColumn.get();
		int w = width - 16, gap = 8;
		int poolW = dev == null ? Math.min(w, 460) : Math.max(220, (w - gap) * 11 / 20);
		int px = dev == null ? (width - poolW) / 2 : 8;
		int infoW = dev == null ? poolW : w;
		root.add(new Info()).bounds(px, top, infoW, 30);
		root.add(new PoolList()).bounds(px, top + 36, poolW, bottom - top - 36);
		if (dev != null) root.add(dev).bounds(px + poolW + gap, top + 36, w - poolW - gap, bottom - top - 36);
	}

	@Override
	protected String status() {
		return "Only shiny, legendary and mythical Pokemon show up: the server writes no line for the others.";
	}

	// ------------------------------------------------------------------ shared helpers (also for PoxMon Dev)

	/** "just now", "5 min ago", "2 h 5 min ago", "3 d 4 h ago". */
	public static String ago(long ms) {
		long s = Math.max(0, ms) / 1000;
		if (s < 60) return "just now";
		long m = s / 60;
		if (m < 60) return m + " min ago";
		long h = m / 60;
		if (h < 24) return h + " h " + (m % 60) + " min ago";
		return h / 24 + " d " + h % 24 + " h ago";
	}

	/** "7:41", "1:02:03" (a gap between two times). */
	public static String span(long ms) {
		long s = Math.max(0, ms) / 1000;
		if (s >= 3600) return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
		return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
	}

	/** The species' model (shiny when the sign says so) in a square; a "?" when the name is not a known species. */
	public static void picture(DrawContext g, String species, int signs, String key, int x, int y, int size) {
		SpeciesList.Entry e = SpeciesList.get(species);
		Set<String> aspects = (signs & WonderTrade.SHINY) != 0 ? Set.of("shiny") : Set.of();
		if (e == null || !Models.drawAspects(g, e.id(), aspects, key, x, y, size, 1.3f, 0, false, 0))
			Gfx.textCentered(g, "?", x + size / 2, y + size / 2 - 4, Theme.TEXT_MUTED);
	}

	/** Small coloured tags for the signs; returns the x after them. */
	public static int tags(DrawContext g, int signs, int x, int y) {
		if ((signs & WonderTrade.SHINY) != 0) x = tag(g, "SHINY", 0xFFF2C14E, x, y);
		if ((signs & WonderTrade.LEGENDARY) != 0) x = tag(g, "LEGENDARY", 0xFFB794F4, x, y);
		if ((signs & WonderTrade.MYTHICAL) != 0) x = tag(g, "MYTHICAL", 0xFFF687B3, x, y);
		return x;
	}

	private static int tag(DrawContext g, String t, int color, int x, int y) {
		int w = Gfx.width(t) + 6;
		Gfx.box(g, x, y, w, 10, Theme.PANEL, color);
		Gfx.text(g, t, x + 3, y + 1, color);
		return x + w + 3;
	}

	/** A list that scrolls with the wheel; rows of the given height. */
	public abstract static class Scroller extends Comp {
		protected double scroll;

		protected abstract int contentHeight();

		protected int maxScroll(int viewH) {
			return Math.max(0, contentHeight() - viewH);
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll = Math.max(0, Math.min(maxScroll(h - 16), scroll - amount * 30));
			return true;
		}

		/** Scroll bar on the right of the list area (y0 = top of the list area). */
		protected void bar(DrawContext g, int y0, int viewH) {
			int max = maxScroll(viewH);
			if (max <= 0) return;
			int th = Math.max(16, viewH * viewH / Math.max(1, contentHeight()));
			int ty = y0 + (int) Math.round((viewH - th) * (scroll / max));
			Gfx.fill(g, x + w - 3, y0, 3, viewH, Theme.PANEL);
			Gfx.fill(g, x + w - 3, ty, 3, th, Theme.ACCENT);
		}
	}

	// ------------------------------------------------------------------ parts

	/** Timer and the server's count. */
	private static final class Info extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			int third = w / 3;
			Config c = Config.get();
			long left = WonderTrade.left();
			String timer = !c.wtTimer ? "Timer off" : left > 0 ? WonderTrade.clock(left) : "Ready";
			cell(g, x + 8, "YOUR NEXT TRADE", timer, !c.wtTimer ? Theme.TEXT_MUTED : left > 0 ? Theme.WHITE : Theme.GOOD);
			long[] sc = WonderTrade.serverCount();
			String count = sc[0] < 0 && sc[1] < 0 ? "not said yet" : Math.max(0, sc[0]) + " shiny  \u00b7  " + Math.max(0, sc[1]) + " legendary";
			cell(g, x + 8 + third, "SERVER COUNT" + (sc[2] > 0 ? "  (" + ago(System.currentTimeMillis() - sc[2]) + ")" : ""), count, Theme.TEXT);
			cell(g, x + 8 + 2 * third, "IN THIS LIST", String.valueOf(WonderTrade.pool().size()), Theme.TEXT);
		}

		private void cell(DrawContext g, int cx, String label, String value, int color) {
			Gfx.text(g, Gfx.trim(label, w / 3 - 12), cx, y + 5, Theme.TEXT_MUTED);
			Gfx.text(g, Gfx.trim(value, w / 3 - 12), cx, y + 17, color);
		}
	}

	/** What lies in the pool: newest first, picture, name, signs, sender, how long ago. */
	private static final class PoolList extends Scroller {
		static final int ROW = 36;
		private List<PoolEntry> rows = List.of();

		@Override
		protected int contentHeight() {
			return rows.size() * (ROW + 2);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			rows = new ArrayList<>(WonderTrade.pool());
			Collections.reverse(rows);
			Gfx.header(g, "IN THE POOL", x, y + 2, w);
			int y0 = y + 16, viewH = h - 16;
			scroll = Math.max(0, Math.min(maxScroll(viewH), scroll));
			if (!Config.get().wtPool) {
				Gfx.text(g, Gfx.trim("The pool list is switched off in PoxMon's settings.", w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
				return;
			}
			if (rows.isEmpty()) {
				Gfx.text(g, Gfx.trim("Nothing seen yet. The list fills when the server writes", w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
				Gfx.text(g, Gfx.trim("that someone added a shiny, legendary or mythical Pokemon.", w - 8), x + 4, y0 + 18, Theme.TEXT_MUTED);
				return;
			}
			String me = MinecraftClient.getInstance().getSession() != null ? MinecraftClient.getInstance().getSession().getUsername() : "";
			long now = System.currentTimeMillis();
			g.enableScissor(x, y0, x + w, y0 + viewH);
			for (int i = 0; i < rows.size(); i++) {
				int ry = (int) Math.round(y0 + i * (ROW + 2) - scroll);
				if (ry + ROW < y0 || ry > y0 + viewH) continue;
				PoolEntry p = rows.get(i);
				boolean hover = mx >= x && mx < x + w - 4 && my >= Math.max(ry, y0) && my < Math.min(ry + ROW, y0 + viewH);
				Gfx.box(g, x, ry, w - 5, ROW, hover ? Theme.ROW_HOVER : Theme.PANEL, (p.signs & WonderTrade.SHINY) != 0 ? 0xFF8A6D1F : Theme.PANEL_BORDER);
				picture(g, p.species, p.signs, "wtpool:" + p.at + p.species, x + 3, ry + 2, ROW - 4);
				int tx = x + ROW + 4;
				Gfx.text(g, Gfx.trim(p.species, w - ROW - 120), tx, ry + 6, Theme.WHITE);
				tags(g, p.signs, tx + Math.min(Gfx.width(p.species), w - ROW - 120) + 6, ry + 5);
				String from = p.sender.equalsIgnoreCase(me) ? "from you" : "from " + p.sender;
				Gfx.text(g, Gfx.trim(from, w - ROW - 100), tx, ry + 21, Theme.TEXT_DIM);
				Gfx.textRight(g, "added " + ago(now - p.at), x + w - 12, ry + 21, Theme.TEXT_MUTED);
			}
			g.disableScissor();
			bar(g, y0, viewH);
		}
	}
}
