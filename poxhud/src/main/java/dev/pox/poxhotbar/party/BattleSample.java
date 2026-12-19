package dev.pox.poxhotbar.party;

import dev.pox.poxhotbar.editor.HudSlots;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/**
 * 2.14.0 (owner 2026-12-19): in "Move HUD" outside a battle, a sample battle stands in for Cobblemon's battle overlay
 * (its tiles of both sides, the battle log, the hint text; with the Cobblemon Delta client also its turn counter and
 * field effects), at the places Cobblemon puts them, so they can be placed before the next battle.
 */
public final class BattleSample {
	private BattleSample() {}

	private static final boolean DELTA = FabricLoader.getInstance().isModLoaded("deltaclient");

	public static void draw(DrawContext g) {
		if (!HudSlots.editorOpen || !Cobble.LOADED || Cobble.inBattle()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		TextRenderer tr = mc.textRenderer;
		int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
		int top = DELTA ? 22 : 10;
		HudSlots.wrap(g, HudSlots.battleElement(HudSlots.BATTLE_OWN), () -> tile(g, tr, 12, top, false, "Pikachu", 25, 0.8f));
		HudSlots.wrap(g, HudSlots.battleElement(HudSlots.BATTLE_FOE), () -> tile(g, tr, w - 12 - 140, top, true, "Eevee", 24, 0.45f));
		int[] log = logRect(w, h);
		HudSlots.wrap(g, HudSlots.battleElement(HudSlots.BATTLE_LOG), () -> {
			panel(g, log[0], log[1], log[2], log[3]);
			int y = log[1] + 6;
			for (String line : new String[] {"Pikachu used Thunderbolt!", "It's super effective!", "Eevee used Quick Attack!"}) {
				if (y + 9 > log[1] + log[3] - 4) break;
				g.drawText(tr, line, log[0] + 7, y, 0xFFE6E8EB, false);
				y += 11;
			}
		});
		HudSlots.wrap(g, HudSlots.battleElement(HudSlots.BATTLE_HINT), () -> {
			String t = "Press R to choose an action";
			g.drawText(tr, t, w / 2 - tr.getWidth(t) / 2, h / 5, 0xFFFFFFFF, true);
		});
		if (DELTA) {
			HudSlots.wrap(g, HudSlots.battleElement(HudSlots.BATTLE_TURN), () -> {
				int x = w / 2 - 41;
				panel(g, x, 4, 83, 9);
				String t = "Turn 3";
				g.drawText(tr, t, x + 42 - tr.getWidth(t) / 2, 5, 0xFFE6E8EB, false);
			});
			HudSlots.wrap(g, HudSlots.battleElement(HudSlots.BATTLE_FIELD), () -> {
				int x = (int) (w / 2 - 11.7 * 3 / 2);
				int[] col = {0xFFF59E0B, 0xFF3B82F6, 0xFF34D399};
				for (int i = 0; i < 3; i++) {
					int ix = (int) (x + 11.7 * i);
					g.fill(ix, 16, ix + 11, 27, 0xFF30343B);
					g.fill(ix + 1, 17, ix + 10, 26, col[i]);
				}
			});
		}
	}

	/** Where the battle log is: Cobblemon's place, the Delta client's own (the player can move and size it there). */
	private static int[] logRect(int w, int h) {
		if (DELTA) {
			try {
				Class<?> c = Class.forName("com.symstudios.deltaclient.gui.battle.update.battle.widgets.BattleMessagePane");
				java.lang.reflect.Field f = c.getDeclaredField("standardLayoutState");
				f.setAccessible(true);
				Object st = f.get(null);
				Object comp = c.getField("Companion").get(null);
				int lw = (int) Cobble.call(st, "getWidth"), lh = (int) Cobble.call(st, "getHeight");
				double x = (double) Cobble.call(st, "getX"), y = (double) Cobble.call(st, "getY");
				if (Double.isNaN(x)) x = (double) Cobble.call(comp, "getDefaultLogX");
				if (Double.isNaN(y)) y = (double) Cobble.call(comp, "getDefaultLogY");
				if (lw <= 0) lw = 169;
				if (lh <= 0) lh = 55;
				x = Math.max(Math.min(x, w - lw - 20), 4);
				y = Math.max(Math.min(y, h - lh - 20), 4);
				return new int[] {(int) x, (int) y, lw, lh};
			} catch (Throwable ignored) {
				// fall back to Cobblemon's place
			}
		}
		return new int[] {w - 181, h - 85, 169, 55};
	}

	private static void panel(DrawContext g, int x, int y, int w, int h) {
		g.fill(x + 1, y, x + w - 1, y + h, 0xFF30343B);
		g.fill(x, y + 1, x + w, y + h - 1, 0xFF30343B);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xE017191D);
	}

	/** One battle tile (140 x 40): portrait, name, level, HP bar; the opponent's mirrored. */
	private static void tile(DrawContext g, TextRenderer tr, int x, int y, boolean foe, String name, int level, float hp) {
		panel(g, x, y, 140, 40);
		int px = foe ? x + 140 - 5 - 28 : x + 5;
		g.fill(px, y + 6, px + 28, y + 34, 0xFF1F2227);
		g.fill(px + 9, y + 13, px + 19, y + 27, 0xFF6B717B);
		int tx = foe ? x + 6 : x + 38;
		g.drawText(tr, name, tx, y + 7, 0xFFFFFFFF, false);
		String lv = "Lv. " + level;
		g.drawText(tr, lv, tx + 96 - tr.getWidth(lv), y + 7, 0xFFA3A9B2, false);
		int bx = tx, by = y + 22, bw = 96;
		g.fill(bx, by, bx + bw, by + 5, 0xFF101114);
		int col = hp > 0.5f ? 0xFF34D399 : hp > 0.2f ? 0xFFF59E0B : 0xFFEF4444;
		g.fill(bx + 1, by + 1, bx + 1 + Math.round((bw - 2) * hp), by + 4, col);
	}
}
