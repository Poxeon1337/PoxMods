package dev.pox.poxmon.pc;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.breed.Breeding;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Theme;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Extras on Cobblemon's own PC screen (owner's choice: drafts A + B): a side panel with the hovered (else the
 * selected) Pokemon, small badges on every box slot and a highlight bar that fades out what does not match.
 * Cobblemon's screen itself is not changed; everything is drawn after it.
 */
public final class PcOverlay {
	private PcOverlay() {}

	static final String PCGUI = "com.cobblemon.mod.common.client.gui.pc.PCGUI";
	static final String BOX_SLOT = "com.cobblemon.mod.common.client.gui.pc.BoxStorageSlot";
	static final int BASE_W = 349, BASE_H = 205, PANEL_W = 150;

	enum Filter {
		PERFECT("6 IVs", "All six IVs are 31"),
		HIDDEN("Hidden ability", "Has its hidden ability"),
		TARGET("Fits target", "Can be a parent for the breeding planner's target"),
		BIG("Size 1.2+", "Size 1.20 or bigger"),
		SMALL("Size 0.8-", "Size 0.80 or smaller"),
		SKIN("Skin", "Has a skin / variant aspect"),
		CLEANUP("Clean-up", "Weaker copies: another of the same species is at least as good");

		final String label, tip;

		Filter(String label, String tip) {
			this.label = label;
			this.tip = tip;
		}

		boolean test(Mon m) {
			return switch (this) {
				case PERFECT -> m.perfectCount() == 6;
				case HIDDEN -> m.hiddenAbility;
				case TARGET -> Breeding.fitsTarget(m);
				case BIG -> m.scale >= 1.2f - 1e-4f;
				case SMALL -> m.scale <= 0.8f + 1e-4f;
				case SKIN -> !m.skins().isEmpty();
				case CLEANUP -> PcSearch.betterCopy(m) != null;
			};
		}
	}

	static Filter active;
	private static final List<int[]> buttons = new ArrayList<>(); // x, y, w, h, filter ordinal
	private static final Map<Object, Mon> cache = new IdentityHashMap<>();
	private static Mon lastShown;

	public static void attach(Screen screen) {
		if (!R.isInstance(screen, PCGUI)) return;
		cache.clear();
		ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
			try {
				render(s, g, mx, my);
			} catch (Throwable t) {
				PoxMon.LOG.warn("PoxMon: PC overlay error: {}", t.toString());
			}
		});
		ScreenMouseEvents.allowMouseClick(screen).register((s, mx, my, button) -> !click(mx, my, button));
		ScreenKeyboardEvents.allowKeyPress(screen).register((s, key, scan, mods) -> {
			if (PcSearch.key(key, scan)) return false;
			if (PoxMon.panelKey != null && PoxMon.panelKey.matchesKey(key, scan)) {
				Config c = Config.get();
				c.pcPanel = !c.pcPanel;
				c.save();
				return false;
			}
			return true;
		});
	}

	private static Mon mon(Object pokemon) {
		if (pokemon == null) return null;
		return cache.computeIfAbsent(pokemon, Mon::of);
	}

	/** Box and party slots of the PC with their positions. */
	private static List<ClickableWidget> slots(Screen s) {
		List<ClickableWidget> out = new ArrayList<>();
		Object storage = R.call(s, "getStorage");
		for (String f : new String[] {"boxSlots", "partySlots"}) {
			Object l = R.field(storage, f);
			if (l instanceof List<?> list) for (Object o : list) if (o instanceof ClickableWidget w) out.add(w);
		}
		return out;
	}

	private static void render(Screen s, DrawContext g, int mx, int my) {
		Config c = Config.get();
		int x0 = (s.width - BASE_W) / 2, y0 = (s.height - BASE_H) / 2;
		List<ClickableWidget> slots = slots(s);
		Object storage = R.call(s, "getStorage");
		currentStorage = storage;
		Object boxList = R.field(storage, "boxSlots");
		Mon hovered = null;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 300);
		for (ClickableWidget w : slots) {
			Mon m = mon(R.call(w, "getPokemon"));
			if (m == null) continue;
			Object pos = R.isInstance(w, BOX_SLOT) ? R.call(w, "getPosition") : null;
			if (pos != null && m.box < 0) {
				m.box = R.i(R.call(pos, "getBox"), -1);
				m.slot = R.i(R.call(pos, "getSlot"), -1);
			}
			boolean inBox = boxList instanceof List<?> bl && bl.contains(w);
			if (mx >= w.getX() && my >= w.getY() && mx < w.getX() + w.getWidth() && my < w.getY() + w.getHeight()) hovered = m;
			if (PcSearch.active()) {
				if (PcSearch.matches(m)) Gfx.box(g, w.getX(), w.getY(), w.getWidth(), w.getHeight(), 0x00000000, Theme.CONFLICT);
				else Gfx.fill(g, w.getX(), w.getY(), w.getWidth(), w.getHeight(), 0xB00E0F12);
			} else if (active != null && !active.test(m)) Gfx.fill(g, w.getX(), w.getY(), w.getWidth(), w.getHeight(), 0xB00E0F12);
			if (c.pcBadges && inBox) badges(g, m, w.getX(), w.getY(), w.getWidth(), w.getHeight());
		}
		if (hovered == null) hovered = mon(R.call(s, "getPreviewPokemon$common"));
		if (hovered != null) lastShown = hovered;
		if (c.pcHighlightBar) bar(g, x0, y0, mx, my, s.width);
		else buttons.clear();
		if (c.pcPanel && lastShown != null) panel(g, lastShown, x0, y0, s.width, s.height);
		searchRow(g, x0, y0, mx, my, s.width, s.height);
		g.getMatrices().pop();
	}

	private static void badges(DrawContext g, Mon m, int x, int y, int w, int h) {
		var ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(0.5f, 0.5f, 1f);
		int W = w * 2, H = h * 2;
		int pct = m.ivPercent();
		String iv = pct + "%";
		int ic = pct == 100 ? Theme.GOOD : pct >= 80 ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM;
		int iw = Gfx.width(iv) + 2;
		Gfx.fill(g, W - iw - 1, 1, iw, 9, 0xD00E0F12);
		Gfx.text(g, iv, W - iw, 2, ic);
		String size = String.format(Locale.ROOT, "%.2f", m.scale);
		int sw = Gfx.width(size) + 2;
		Gfx.fill(g, 1, H - 10, sw, 9, 0xD00E0F12);
		Gfx.text(g, size, 2, H - 9, m.scale >= 1.2f || m.scale <= 0.8f ? Theme.CONFLICT : Theme.TEXT);
		String mark = (m.hiddenAbility ? "H" : "") + (m.neutered() ? "N" : "") + (m.skins().isEmpty() ? "" : "S");
		if (!mark.isEmpty()) {
			int mw = Gfx.width(mark) + 2;
			Gfx.fill(g, W - mw - 1, H - 10, mw, 9, 0xD00E0F12);
			Gfx.text(g, mark, W - mw, H - 9, Theme.CONFLICT);
		}
		ms.pop();
	}

	private static void bar(DrawContext g, int x0, int y0, int mx, int my, int sw) {
		buttons.clear();
		int y = y0 - 16;
		if (y < 2) return;
		int x = x0;
		for (Filter f : Filter.values()) {
			if (f == Filter.TARGET && Config.get().target.species.isEmpty()) continue;
			int w = Gfx.width(f.label) + 10;
			if (x + w > x0 + BASE_W + PANEL_W) break;
			boolean on = active == f, hover = mx >= x && my >= y && mx < x + w && my < y + 14;
			int fill = on ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
			Gfx.box(g, x, y, w, 14, fill, on ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
			Gfx.text(g, f.label, x + 5, y + 3, on || hover ? Theme.WHITE : Theme.TEXT);
			buttons.add(new int[] {x, y, w, 14, f.ordinal()});
			x += w + 3;
		}
	}

	private static void panel(DrawContext g, Mon m, int x0, int y0, int sw, int sh) {
		int h = Draw.detailsHeight() + 12;
		boolean right = Config.get().pcPanelRight;
		boolean fitsRight = x0 + BASE_W + 4 + PANEL_W <= sw - 2, fitsLeft = x0 - PANEL_W - 4 >= 2;
		int x;
		if (right && fitsRight || !right && !fitsLeft && fitsRight) x = x0 + BASE_W + 4;
		else if (fitsLeft) x = x0 - PANEL_W - 4;
		else x = right ? sw - PANEL_W - 2 : 2;   // small window: over the edge of the PC
		int y = Math.max(2, Math.min(y0, sh - h - 2));
		Mon better = PcSearch.betterCopy(m);
		if (better != null && y + h + 24 <= sh) {
			Gfx.box(g, x, y + h + 2, PANEL_W, 22, Theme.PANEL, Theme.CONFLICT);
			Gfx.text(g, Gfx.trim("Clean-up: weaker copy", PANEL_W - 12), x + 6, y + h + 5, Theme.CONFLICT);
			Gfx.text(g, Gfx.trim("Better: " + better.where() + " (IV " + better.ivTotal() + " vs " + m.ivTotal() + ")", PANEL_W - 12),
				x + 6, y + h + 14, Theme.TEXT_DIM);
		}
		Gfx.box(g, x, y, PANEL_W, h, Theme.PANEL, Theme.PANEL_BORDER);
		Draw.details(g, m, x + 6, y + 6, PANEL_W - 12);
		if (!Config.get().pcMoves) return;
		// moves window: beside the panel on its outer side, else on the other side of the PC, else under the panel
		int mw = Draw.MOVES_W, mh = Draw.movesHeight(m);
		boolean panelRight = x >= x0 + BASE_W;
		int mx;
		if (panelRight && x + PANEL_W + 4 + mw <= sw - 2) mx = x + PANEL_W + 4;
		else if (!panelRight && x - 4 - mw >= 2) mx = x - 4 - mw;
		else if (panelRight && x0 - 4 - mw >= 2) mx = x0 - 4 - mw;
		else if (!panelRight && x0 + BASE_W + 4 + mw <= sw - 2) mx = x0 + BASE_W + 4;
		else if (y + h + 4 + mh <= sh - 2) {
			Draw.moves(g, m, x, y + h + 4);
			return;
		} else return;
		Draw.moves(g, m, mx, y);
	}

	// ------------------------------------------------------------------ search row under the PC

	private static final List<int[]> boxButtons = new ArrayList<>(); // x, y, w, h, box
	private static int[] field = {0, 0, 0, 0};
	private static Object currentStorage;

	private static void searchRow(DrawContext g, int x0, int y0, int mx, int my, int sw, int sh) {
		boxButtons.clear();
		int y = y0 + BASE_H + 3;
		if (y + 14 > sh - 2) y = Math.max(2, y0 - 32);
		int fw = 130;
		field = new int[] {x0, y, fw, 14};
		boolean hover = mx >= x0 && my >= y && mx < x0 + fw && my < y + 14;
		Gfx.box(g, x0, y, fw, 14, Theme.INPUT_BG, PcSearch.focused ? Theme.ACCENT : hover ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
		String shown = PcSearch.query.isEmpty() && !PcSearch.focused ? "Search name, nature, move..." : PcSearch.query
			+ (PcSearch.focused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		Gfx.text(g, Gfx.trim(shown, fw - 8), x0 + 4, y + 3, PcSearch.query.isEmpty() && !PcSearch.focused ? Theme.TEXT_MUTED : Theme.WHITE);
		int x = x0 + fw + 4;
		if (!PcSearch.active()) return;
		java.util.Map<Integer, Integer> hits = PcSearch.hits();
		if (hits.isEmpty()) {
			Gfx.text(g, "No match", x, y + 3, Theme.CONFLICT);
			return;
		}
		for (var e : hits.entrySet()) {
			String label = (e.getKey() < 0 ? "Party" : "Box " + (e.getKey() + 1)) + ": " + e.getValue();
			int w = Gfx.width(label) + 8;
			if (x + w > Math.min(sw - 2, x0 + BASE_W + PANEL_W)) break;
			boolean h = mx >= x && my >= y && mx < x + w && my < y + 14;
			Gfx.box(g, x, y, w, 14, h ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, Theme.CONFLICT);
			Gfx.text(g, label, x + 4, y + 3, Theme.WHITE);
			if (e.getKey() >= 0) boxButtons.add(new int[] {x, y, w, 14, e.getKey()});
			x += w + 3;
		}
	}

	private static boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		if (mx >= field[0] && my >= field[1] && mx < field[0] + field[2] && my < field[1] + field[3]) {
			PcSearch.focused = true;
			return true;
		}
		PcSearch.focused = false;
		for (int[] b : boxButtons) {
			if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3]) {
				R.call(currentStorage, "setBox", b[4]);
				return true;
			}
		}
		for (int[] b : buttons) {
			if (mx >= b[0] && my >= b[1] && mx < b[0] + b[2] && my < b[1] + b[3]) {
				Filter f = Filter.values()[b[4]];
				active = active == f ? null : f;
				if (Config.get().uiSounds)
					MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), 1f, 0.5f));
				return true;
			}
		}
		return false;
	}
}
