package dev.pox.poxhotbar.party;

import dev.pox.poxhotbar.BossBars;
import dev.pox.poxhotbar.Config;
import dev.pox.poxhotbar.Tint;
import dev.pox.poxhotbar.skin.SkinProcessor;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cobblemon's battle screen in the hotbar style (owner's picks "Duel" and "Versus", setting "Battle screen").
 * Cobblemon still runs the battle; this only draws: the cards of the Pokemon on the field (portrait in the style's
 * slot, name, level, HP, types, status), the own party as model portraits, the battle log (move it by its title, size
 * it by the corner, scroll it), a details panel on mouse-over and the four commands (their place and look; Cobblemon's
 * own buttons are moved there and keep working). Off: Cobblemon draws everything as before.
 */
public final class BattleHud {
	private BattleHud() {}

	public static final int DUEL = 1, VERSUS = 2;
	static final int CARD_H = 40, OPT_W = 90, OPT_H = 26;   // option size = Cobblemon's (its mouse areas)
	static final int TEXT = 0xFFFFFFFF, MUTED = 0xFFC8C8D2;

	record Hit(int x, int y, int w, int h, BattleView.Card card, Object pokemon) {
		boolean in(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	static final List<Hit> hits = new ArrayList<>();
	static final Map<UUID, Float> shownHp = new HashMap<>();
	static int[] logRect = new int[4];
	static int drag;          // 0 none, 1 move, 2 size
	static double dragDx, dragDy;
	static int scroll;        // lines scrolled up from the newest
	static Object lastBattle;

	public static boolean on() {
		return Config.battleLayout > 0 && Cobble.usable();
	}

	/** in a battle (not minimised, Cobblemon's own rule for its HUD): hotbar and party tiles step aside */
	public static boolean hidesHud() {
		if (!on()) return false;
		Object b = BattleView.battle();
		if (b == null) return false;
		try {
			return !(boolean) Cobble.call(b, "getMinimised");
		} catch (Throwable t) {
			return false;
		}
	}

	static int layout() {
		return Config.battleLayout;
	}

	// ------------------------------------------------------------------ HUD (called after Cobblemon's battle overlay)
	public static void render(DrawContext g, float delta) {
		hits.clear();
		if (!on()) return;
		Object battle = BattleView.battle();
		if (battle != lastBattle) {
			lastBattle = battle;
			scroll = 0;
			shownHp.clear();
		}
		if (battle == null) return;
		SkinProcessor.Params p = BossBars.params();
		if (p == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		List<BattleView.Card> mine = BattleView.cards(battle, true), foes = BattleView.cards(battle, false);
		String me = mc.player == null ? "" : mc.player.getName().getString();
		String foe = BattleView.foeName(battle);
		if (layout() == VERSUS) {
			int w = 210;
			for (int i = 0; i < mine.size(); i++) card(g, p, mine.get(i), sw / 2 - 22 - w, 6 + i * (CARD_H + 4), w, false, delta);
			for (int i = 0; i < foes.size(); i++) card(g, p, foes.get(i), sw / 2 + 22, 6 + i * (CARD_H + 4), w, true, delta);
			vs(g, p, sw / 2, 6 + CARD_H / 2);
			int ly = 6 + Math.max(mine.size(), foes.size()) * (CARD_H + 4);
			small(g, me.toUpperCase(), sw / 2 - 22 - w + 2, ly - 2, MUTED);
			small(g, foe.toUpperCase(), sw / 2 + 22 + w - 2 - Math.round(width(foe.toUpperCase()) * 0.6f), ly - 2, MUTED);
			partyColumn(g, p, 6, 60, delta);
		} else {
			int w = 196;
			for (int i = 0; i < foes.size(); i++) card(g, p, foes.get(i), sw - 8 - w, 8 + i * (CARD_H + 4), w, true, delta);
			small(g, foe.toUpperCase(), sw - 8 - Math.round(width(foe.toUpperCase()) * 0.6f), 8 + foes.size() * (CARD_H + 4), MUTED);
			// Cobblemon's move / switch / target choice sits bottom left: the own card and party step up above it
			int py = subMenu(mc) ? sh - 92 - 22 : sh - 8 - 22;
			for (int i = 0; i < mine.size(); i++) card(g, p, mine.get(i), 8, py - 4 - (mine.size() - i) * (CARD_H + 4) + 4, w, false, delta);
			partyRow(g, p, 8, py, delta);
		}
		log(g, p, battle, sw, sh);
	}

	/** Cobblemon's battle screen shows a choice other than the four commands (moves, switch, target, bag) */
	static boolean subMenu(MinecraftClient mc) {
		if (mc.currentScreen == null || !mc.currentScreen.getClass().getName().endsWith("BattleGUI")) return false;
		try {
			Object sel = Cobble.call(mc.currentScreen, "getCurrentActionSelection");
			return sel != null && !sel.getClass().getSimpleName().equals("BattleGeneralActionSelection");
		} catch (Throwable t) {
			return false;
		}
	}

	static void vs(DrawContext g, SkinProcessor.Params p, int cx, int cy) {
		int r = 16;
		BossBARS_disc(g, p, cx, cy, r);
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(cx - tr.getWidth("VS") * 1.25f / 2f, cy - 5, 0);
		ms.scale(1.25f, 1.25f, 1f);
		g.drawText(tr, "VS", 0, 0, p.label | 0xFF000000, true);
		ms.pop();
	}

	/** round plate for the VS emblem (rings of fills) */
	static void BossBARS_disc(DrawContext g, SkinProcessor.Params p, int cx, int cy, int r) {
		for (int dy = -r; dy < r; dy++) {
			double yy = dy + 0.5;
			int half = (int) Math.round(Math.sqrt(Math.max(0, r * r - yy * yy)));
			float t = (dy + r) / (2f * r);
			int col = mix(BossBars.opaque(p.plateTop, 0xF0), BossBars.opaque(p.plateBottom, 0xF0), t);
			int rim = t < 0.5f ? p.rimLight | 0xFF000000 : p.rimDark | 0xFF000000;
			g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, rim);
			if (half > 1) g.fill(cx - half + 1, cy + dy, cx + half - 1, cy + dy + 1, col);
		}
	}

	static int mix(int a, int b, float t) {
		int r = 0;
		for (int s = 0; s < 32; s += 8) {
			int x = a >>> s & 255, y = b >>> s & 255;
			r |= Math.round(x + (y - x) * t) << s;
		}
		return r;
	}

	// ------------------------------------------------------------------ card of a Pokemon on the field
	static void card(DrawContext g, SkinProcessor.Params p, BattleView.Card c, int x, int y, int w, boolean flip, float delta) {
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		plate(g, p, x, y, w, CARD_H);
		int ps = 34;
		int px = flip ? x + w - ps - 3 : x + 3;
		portraitBox(g, p, px, y + 3, ps, c.species(), c.baseScale(), c.state(), null, delta);
		int tx = flip ? x + 7 : x + ps + 8, rw = w - ps - 15;
		int label = p.label | 0xFF000000;
		String name = c.name().getString();
		String lv = "Lv. " + c.level();
		int lvw = Math.round(width(lv) * 0.75f);
		int maxName = rw - lvw - 12;
		if (tr.getWidth(name) > maxName) name = tr.trimToWidth(name, maxName - tr.getWidth("..")) + "..";
		g.drawText(tr, name, tx, y + 5, label, true);
		gender(g, c.gender(), tx + tr.getWidth(name) + 3, y + 5);
		scaled(g, lv, tx + rw - lvw, y + 6, 0.75f, MUTED);
		// HP: eased towards the real value so it runs down like Cobblemon's
		float f = Math.max(0, Math.min(1, c.fraction()));
		Float shown = shownHp.get(c.uuid());
		float s = shown == null ? f : shown + (f - shown) * 0.15f;
		if (Math.abs(s - f) < 0.002f) s = f;
		shownHp.put(c.uuid(), s);
		hpBar(g, p, tx, y + 17, rw, 6, s);
		String hpText = c.flat() ? Math.round(c.hp()) + " / " + Math.round(c.max()) : Math.round(f * 100) + "%";
		scaled(g, hpText, tx + rw - Math.round(width(hpText) * 0.75f), y + 27, 0.75f, TEXT);
		int xx = types(g, tx, y + 27, c.types());
		if (c.status() != null && !c.status().isEmpty()) pill(g, xx + 1, y + 27, c.status().toUpperCase(), statusColour(c.status()));
		hits.add(new Hit(x, y, w, CARD_H, c, null));
	}

	static DynTex tileTex;
	static SkinProcessor.Params tileFor;

	/** the style's pattern (like on its windows), 1 GUI px = 4 picture px */
	static DynTex tile(SkinProcessor.Params p) {
		if (p.tile == null || p.tileW <= 0) return null;
		if (tileTex == null || tileFor != p) {
			if (tileTex != null) tileTex.close();
			tileTex = new DynTex("battletile");
			tileTex.linear = true;
			tileTex.upload(p.tile, p.tileW, p.tileH);
			tileFor = p;
		}
		return tileTex;
	}

	/**
	 * A plate with proper shading: soft shadow falling down-right, light from above (lighter top, darker bottom),
	 * a bright inner line at the top and a dark one at the bottom, the style's pattern and its rim (light top, dark
	 * bottom).
	 */
	static void plate(DrawContext g, SkinProcessor.Params p, int x, int y, int w, int h) {
		// soft drop shadow: three layers, fading outwards
		g.fill(x + 1, y + 2, x + w + 3, y + h + 3, 0x14000000);
		g.fill(x + 1, y + 2, x + w + 2, y + h + 2, 0x22000000);
		g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x30000000);
		int top = BossBars.opaque(BossBars.lighter(p.plateTop, 0.08f), Math.max(0xE6, p.plateTop >>> 24));
		int bottom = BossBars.opaque(BossBars.scale(p.plateBottom, 0.82f), Math.max(0xE6, p.plateBottom >>> 24));
		BossBars.rbox(g, x, y, w, h, top, bottom, p.rimLight | 0xFF000000, p.rimDark | 0xFF000000);
		DynTex t = tile(p);
		if (t != null) {
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			float tw = p.tileW / 4f, th = p.tileH / 4f;
			for (float ty = y + 1; ty < y + h - 1; ty += th)
				for (float tx = x + 1; tx < x + w - 1; tx += tw) Tint.draw(g, t, 0x55FFFFFF, tx, ty, tw, th);
			g.disableScissor();
		}
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x2CFFFFFF);          // light catching the top edge
		g.fillGradient(x + 1, y + 2, x + w - 1, y + Math.min(h - 1, 8), 0x12FFFFFF, 0x00FFFFFF);
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x38000000);  // shade along the bottom
	}

	static void hpBar(DrawContext g, SkinProcessor.Params p, int x, int y, int w, int h, float f) {
		int well = BossBars.opaque(BossBars.scale(p.plateBottom, 0.45f), 0xFF);
		BossBars.rbox(g, x, y, w, h, well, BossBars.scale(well, 1.3f) | 0xFF000000, BossBars.scale(p.rimDark | 0xFF000000, 0.8f),
			BossBars.scale(p.rimLight | 0xFF000000, 0.9f));
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x50000000);   // the well is sunk in: shade at its top
		int col = hpColour(f);
		int fw = Math.round((w - 2) * f);
		if (fw > 0) {
			g.fillGradient(x + 1, y + 1, x + 1 + fw, y + h - 1, BossBars.lighter(col, 0.35f), BossBars.scale(col, 0.75f));
			g.fill(x + 1, y + 1, x + 1 + fw, y + 2, BossBars.lighter(col, 0.6f));
		}
	}

	static int hpColour(float f) {
		return f > 0.5f ? 0xFF5AD66E : f > 0.2f ? 0xFFF0C440 : 0xFFE5484D;
	}

	static int statusColour(String s) {
		return switch (s.toLowerCase()) {
			case "slp" -> 0xFF9670C8;
			case "par" -> 0xFFD8B420;
			case "brn" -> 0xFFE0662E;
			case "psn", "tox" -> 0xFFA33EA1;
			case "frz" -> 0xFF5AB4E0;
			default -> 0xFF8A8A96;
		};
	}

	/** the style's slot picture with Cobblemon's portrait in it (species + state, or a party Pokemon) */
	static void portraitBox(DrawContext g, SkinProcessor.Params p, int x, int y, int size, net.minecraft.util.Identifier species,
							float baseScale, Object state, Cobble.Mon mon, float delta) {
		DynTex cap = BossBars.cap(p);
		Tint.draw(g, cap, 0xFFFFFFFF, x, y, size, size);
		int in = Math.round(size * 0.18f);
		int bx = x + in, by = y + in, bs = size - 2 * in;
		g.enableScissor(bx, by, bx + bs, by + bs);
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(bx, by, 0);
		float k = bs / 21f;
		ms.scale(k, k, k);
		if (mon != null) Cobble.portrait(ms, mon, delta);
		else if (species != null && state != null) Cobble.portraitOf(ms, species, baseScale, state, delta);
		ms.pop();
		g.disableScissor();
	}

	// ------------------------------------------------------------------ own party
	static void partyRow(DrawContext g, SkinProcessor.Params p, int x, int y, float delta) {
		Cobble.Party party = Cobble.party();
		if (party == null) return;
		int n = party.slots().size();
		plate(g, p, x, y, 6 + n * 24, 22);
		for (int i = 0; i < n; i++) {
			Cobble.Mon m = party.slots().get(i);
			if (m == null) continue;
			int sx = x + 3 + i * 24;
			partyIcon(g, p, m, sx, y + 1, delta);
		}
	}

	static void partyColumn(DrawContext g, SkinProcessor.Params p, int x, int y, float delta) {
		Cobble.Party party = Cobble.party();
		if (party == null) return;
		for (int i = 0; i < party.slots().size(); i++) {
			Cobble.Mon m = party.slots().get(i);
			if (m == null) continue;
			int sy = y + i * 28;
			partyIcon(g, p, m, x, sy, delta);
			float f = m.maxHp() <= 0 ? 0 : m.hp() / (float) m.maxHp();
			if (m.fainted()) scaled(g, "KO", x + 24, sy + 7, 0.75f, 0xFFE5484D);
			else hpBar(g, p, x + 24, sy + 8, 26, 5, f);
		}
	}

	static void partyIcon(DrawContext g, SkinProcessor.Params p, Cobble.Mon m, int x, int y, float delta) {
		portraitBox(g, p, x, y, 22, null, 0, null, m, delta);
		if (m.fainted()) g.fill(x + 4, y + 4, x + 18, y + 18, 0xA0000000);
		else {
			float f = m.maxHp() <= 0 ? 0 : m.hp() / (float) m.maxHp();
			g.fill(x + 4, y + 18, x + 18, y + 19, 0xC0000000);
			g.fill(x + 4, y + 18, x + 4 + Math.round(14 * f), y + 19, hpColour(f));
		}
		hits.add(new Hit(x, y, 22, 22, null, m.pokemon()));
	}

	// ------------------------------------------------------------------ battle log
	static int[] defaultLog(int sw, int sh) {
		if (layout() == VERSUS) {
			int w = 4 * OPT_W + 3 * 6;
			return new int[] {(sw - w) / 2, sh - 12 - OPT_H - 6 - 56, w, 56};
		}
		return new int[] {8, 8, 190, 56};
	}

	static int[] logRect(int sw, int sh) {
		int[] d = defaultLog(sw, sh);
		int w = Config.logW > 0 ? Config.logW : d[2], h = Config.logH > 0 ? Config.logH : d[3];
		w = Math.max(100, Math.min(sw - 4, w));
		h = Math.max(30, Math.min(sh - 4, h));
		int x = Config.logX >= 0 ? Config.logX : d[0], y = Config.logY >= 0 ? Config.logY : d[1];
		x = Math.max(0, Math.min(sw - w, x));
		y = Math.max(0, Math.min(sh - h, y));
		return new int[] {x, y, w, h};
	}

	static void log(DrawContext g, SkinProcessor.Params p, Object battle, int sw, int sh) {
		int[] r = logRect(sw, sh);
		logRect = r;
		int x = r[0], y = r[1], w = r[2], h = r[3];
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		plate(g, p, x, y, w, h);
		small(g, "BATTLE LOG", x + 6, y + 4, p.label | 0xFF000000);
		// grip in the bottom right corner (size)
		for (int i = 0; i < 3; i++) g.fill(x + w - 3 - i * 2, y + h - 3, x + w - 2 - i * 2, y + h - 2, MUTED);
		for (int i = 0; i < 2; i++) g.fill(x + w - 3, y + h - 5 - i * 2, x + w - 2, y + h - 4 - i * 2, MUTED);
		List<OrderedText> all = BattleView.messages(battle);
		int lines = Math.max(1, (h - 16) / 10);
		int maxScroll = Math.max(0, all.size() - lines);
		scroll = Math.max(0, Math.min(maxScroll, scroll));
		int from = Math.max(0, all.size() - lines - scroll);
		g.enableScissor(x + 3, y + 13, x + w - 3, y + h - 2);
		for (int i = 0; i < lines && from + i < all.size(); i++) {
			boolean newest = from + i == all.size() - 1;
			g.drawText(tr, plainFont(all.get(from + i)), x + 6, y + 14 + i * 10, newest ? TEXT : MUTED, true);
		}
		g.disableScissor();
		if (scroll > 0) small(g, "↓ " + scroll, x + w - 22, y + 4, MUTED);
	}

	/** the line in Minecraft's normal font (colours and bold stay), like the rest of the battle screen */
	static OrderedText plainFont(OrderedText t) {
		return visitor -> t.accept((i, style, cp) -> visitor.accept(i, style.withFont(net.minecraft.text.Style.DEFAULT_FONT_ID), cp));
	}

	/** a click in the battle screen: true when the log took it */
	public static boolean mouseClicked(Object screen, double mx, double my, int button) {
		if (!on() || button != 0 || lastBattle == null) return false;
		// the four commands sit outside Cobblemon's own click area now: hand the click to the button under the mouse
		try {
			Object sel = Cobble.call(screen, "getCurrentActionSelection");
			if (sel != null && sel.getClass().getSimpleName().equals("BattleGeneralActionSelection"))
				for (Object t : (List<?>) Cobble.call(sel, "getTiles"))
					if ((boolean) Cobble.call(t, "isHovered", mx, my)) {
						MinecraftClient.getInstance().getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(
							net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1f));
						Cobble.call(t, "mousePrimaryClicked", mx, my);
						return true;
					}
		} catch (Throwable ignored) {
		}
		int[] r = logRect;
		if (r[2] <= 0) return false;
		if (mx >= r[0] + r[2] - 8 && mx < r[0] + r[2] && my >= r[1] + r[3] - 8 && my < r[1] + r[3]) {
			drag = 2;
			dragDx = r[0] + r[2] - mx;
			dragDy = r[1] + r[3] - my;
			return true;
		}
		if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + 13) {
			drag = 1;
			dragDx = mx - r[0];
			dragDy = my - r[1];
			return true;
		}
		return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
	}

	public static boolean mouseScrolled(double mx, double my, double amount) {
		if (!on() || lastBattle == null) return false;
		int[] r = logRect;
		if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
			scroll += amount > 0 ? 1 : -1;
			if (scroll < 0) scroll = 0;
			return true;
		}
		return false;
	}

	/** after the battle screen is drawn: moving / sizing the log, details panel on mouse-over */
	public static void afterScreen(DrawContext g, int mx, int my) {
		if (!on() || lastBattle == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		if (drag != 0) {
			if (GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
				drag = 0;
				Config.save();
			} else if (drag == 1) {
				Config.logX = (int) Math.round(mx - dragDx);
				Config.logY = (int) Math.round(my - dragDy);
				Config.logW = logRect[2];
				Config.logH = logRect[3];
			} else {
				Config.logX = logRect[0];
				Config.logY = logRect[1];
				Config.logW = (int) Math.round(mx + dragDx) - logRect[0];
				Config.logH = (int) Math.round(my + dragDy) - logRect[1];
			}
		}
		if (!Config.battleHover || drag != 0) return;
		for (Hit h : hits) {
			if (!h.in(mx, my)) continue;
			BattleView.Info info = h.card() != null ? BattleView.info(h.card()) : BattleView.info(h.pokemon(), null);
			if (info != null) infoPanel(g, BossBars.params(), info, mx, my, sw, sh);
			return;
		}
	}

	// ------------------------------------------------------------------ details panel (mouse-over)
	static void infoPanel(DrawContext g, SkinProcessor.Params p, BattleView.Info in, int mx, int my, int sw, int sh) {
		if (p == null) return;
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		int w = 160;
		int h = 18 + 11 + 3 * 11 + 9 + Math.max(1, in.moves().size()) * 11 + 11 + (in.changes().isEmpty() ? 0 : 11)
			+ (in.held() != null && !in.held().isEmpty() ? 11 : 0) + 3;
		int x = mx + 12, y = my - 8;
		if (x + w > sw - 2) x = mx - 12 - w;
		if (y + h > sh - 2) y = sh - 2 - h;
		if (y < 2) y = 2;
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(0, 0, 1000);
		plate(g, p, x, y, w, h);
		int label = p.label | 0xFF000000;
		g.drawText(tr, in.name(), x + 6, y + 5, label, true);
		String lv = "Lv. " + in.level();
		scaled(g, lv, x + w - 6 - Math.round(width(lv) * 0.75f), y + 6, 0.75f, MUTED);
		int yy = y + 18;
		types(g, x + 6, yy, in.types());
		if (in.status() != null && !in.status().isEmpty()) pill(g, x + w - 6 - Math.round(width(in.status().toUpperCase()) * 0.6f) - 6, yy, in.status().toUpperCase(), statusColour(in.status()));
		yy += 11;
		row(g, x, yy, w, "Form", in.form());
		yy += 11;
		row(g, x, yy, w, "Ability", in.ability());
		yy += 11;
		small(g, "HP", x + 6, yy + 1, MUTED);
		float f = in.flat() ? (in.max() <= 0 ? 0 : in.hp() / in.max()) : in.hp();
		hpBar(g, p, x + 24, yy, w - 30 - 44, 6, Math.max(0, Math.min(1, f)));
		String hp = in.flat() ? Math.round(in.hp()) + "/" + Math.round(in.max()) : Math.round(f * 100) + "%";
		scaled(g, hp, x + w - 6 - Math.round(width(hp) * 0.75f), yy, 0.75f, TEXT);
		yy += 11;
		small(g, "MOVES", x + 6, yy + 1, MUTED);
		yy += 9;
		if (in.moves().isEmpty()) {
			scaled(g, "Not seen yet", x + 10, yy, 0.75f, MUTED);
			yy += 11;
		} else for (String[] mv : in.moves()) {
			g.fill(x + 6, yy + 1, x + 8, yy + 7, PartyHud.typeColour(mv[2]));
			g.drawText(tr, mv[0], x + 11, yy, TEXT, true);
			scaled(g, mv[1], x + w - 6 - Math.round(width(mv[1]) * 0.75f), yy + 1, 0.75f, MUTED);
			yy += 11;
		}
		row(g, x, yy, w, "Speed", in.speed());
		yy += 11;
		if (!in.changes().isEmpty()) {
			row(g, x, yy, w, "Stats", String.join("  ", in.changes()));
			yy += 11;
		}
		if (in.held() != null && !in.held().isEmpty()) {
			small(g, "ITEM", x + 6, yy + 1, MUTED);
			ms.push();
			ms.translate(x + w - 6 - 10, yy - 1, 0);
			ms.scale(0.62f, 0.62f, 1f);
			g.drawItem(in.held(), 0, 0);
			ms.pop();
			String n = in.held().getName().getString();
			scaled(g, n, x + w - 20 - Math.round(width(n) * 0.75f), yy + 1, 0.75f, TEXT);
		}
		ms.pop();
	}

	static void row(DrawContext g, int x, int y, int w, String key, String value) {
		small(g, key.toUpperCase(), x + 6, y + 1, MUTED);
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		int max = Math.round((w - 50) / 0.75f);
		if (tr.getWidth(value) > max) value = tr.trimToWidth(value, max - tr.getWidth("..")) + "..";
		scaled(g, value, x + w - 6 - Math.round(width(value) * 0.75f), y + 1, 0.75f, TEXT);
	}

	// ------------------------------------------------------------------ commands (Cobblemon's option tiles)
	/** where an option goes: rank 0 Fight, 1 Switch, 2 Catch / Bag, 3 Run / Forfeit */
	public static int[] optionPos(int rank, int sw, int sh) {
		if (layout() == VERSUS) {
			int w = 4 * OPT_W + 3 * 6;
			return new int[] {(sw - w) / 2 + rank * (OPT_W + 6), sh - 12 - OPT_H};
		}
		int x0 = sw - 8 - 2 * OPT_W - 4, y0 = sh - 8 - 2 * OPT_H - 4;
		return new int[] {x0 + (rank % 2) * (OPT_W + 4), y0 + (rank / 2) * (OPT_H + 4)};
	}

	public static int rank(Text text) {
		String k = text.getContent() instanceof net.minecraft.text.TranslatableTextContent t ? t.getKey() : text.getString().toLowerCase();
		if (k.contains("fight")) return 0;
		if (k.contains("switch")) return 1;
		if (k.contains("capture") || k.contains("bag") || k.contains("catch")) return 2;
		if (k.contains("run") || k.contains("forfeit")) return 3;
		return -1;
	}

	static final int[] ACCENT = {0xFFE5484D, 0xFF48C774, 0xFFF0C440, 0xFF50A0F0};
	static final String[][] ICON = {
		{".......XX", "......XXX", ".....XXX.", "....XXX..", ".X.XXX...", "..XXX....", "..XX.....", ".X..X....", "X........"},
		{".....X...", "XXXXXXX..", ".....X...", ".........", ".........", "...X.....", "..XXXXXXX", "...X.....", "........."},
		{"..XXXXX..", ".X.....X.", "X.......X", "X..XXX..X", "XXXX.XXXX", "X..XXX..X", "X.......X", ".X.....X.", "..XXXXX.."},
		{"X...X....", ".X...X...", "..X...X..", "...X...X.", "....X...X", "...X...X.", "..X...X..", ".X...X...", "X...X...."}};

	public static void option(DrawContext g, int x, int y, Text label, int rank, boolean hovered) {
		SkinProcessor.Params p = BossBars.params();
		if (p == null) return;
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		int acc = rank >= 0 && rank < 4 ? ACCENT[rank] : 0xFFB0B0B8;
		plate(g, p, x, y, OPT_W, OPT_H);
		if (hovered) {
			int c = p.label | 0xFF000000;
			g.fill(x, y - 1, x + OPT_W, y, c);
			g.fill(x, y + OPT_H, x + OPT_W, y + OPT_H + 1, c);
			g.fill(x - 1, y, x, y + OPT_H, c);
			g.fill(x + OPT_W, y, x + OPT_W + 1, y + OPT_H, c);
		}
		g.fillGradient(x + 3, y + 3, x + 6, y + OPT_H - 3, BossBars.lighter(acc, 0.2f), BossBars.scale(acc, 0.7f));
		if (rank >= 0 && rank < 4) {
			String[] ic = ICON[rank];
			int ix = x + 11, iy = y + (OPT_H - 9) / 2;
			for (int r = 0; r < 9; r++)
				for (int c = 0; c < 9; c++) if (ic[r].charAt(c) == 'X') g.fill(ix + c, iy + r, ix + c + 1, iy + r + 1, acc);
		}
		g.drawText(tr, label, x + 26, y + (OPT_H - 8) / 2, hovered ? p.label | 0xFF000000 : TEXT, true);
	}

	// ------------------------------------------------------------------ small helpers
	static int width(String s) {
		return MinecraftClient.getInstance().textRenderer.getWidth(s);
	}

	static void scaled(DrawContext g, String s, float x, float y, float k, int col) {
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(k, k, 1f);
		g.drawText(MinecraftClient.getInstance().textRenderer, s, 0, 0, col, true);
		ms.pop();
	}

	static void small(DrawContext g, String s, float x, float y, int col) {
		scaled(g, s, x, y, 0.6f, col);
	}

	static void gender(DrawContext g, String gender, int x, int y) {
		if ("MALE".equals(gender)) g.drawText(MinecraftClient.getInstance().textRenderer, "♂", x, y, 0xFF6EAAFF, true);
		else if ("FEMALE".equals(gender)) g.drawText(MinecraftClient.getInstance().textRenderer, "♀", x, y, 0xFFFF78B4, true);
	}

	static int pill(DrawContext g, int x, int y, String s, int col) {
		int w = Math.round(width(s) * 0.6f) + 6;
		BossBars.rbox(g, x, y, w, 8, col, BossBars.scale(col, 0.75f), BossBars.lighter(col, 0.3f), BossBars.scale(col, 0.6f));
		small(g, s, x + 3, y + 2, TEXT);
		return w;
	}

	static int types(DrawContext g, int x, int y, String[] types) {
		if (types == null) return x;
		for (String t : types) if (t != null) x += pill(g, x, y, t.toUpperCase(), PartyHud.typeColour(t)) + 2;
		return x;
	}
}
