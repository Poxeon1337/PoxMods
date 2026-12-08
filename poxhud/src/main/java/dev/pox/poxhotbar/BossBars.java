package dev.pox.poxhotbar;

import dev.pox.poxhotbar.skin.ScreenSkins;
import dev.pox.poxhotbar.skin.SkinProcessor;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ClientBossBar;
import net.minecraft.entity.boss.BossBar;

import java.util.Collection;

/**
 * Boss bars in the hotbar style (owner's pick "Ribbon + segments"): the name on a small ribbon plate, the bar split
 * into segments (10, or the boss bar's own notches 6 / 12 / 20) in the boss colour, the style's slot picture as end
 * caps with a gem in the boss colour, the percentage small on the right. Colours come from the window skin data of
 * the hotbar style in use (own colours included).
 */
public final class BossBars {
	private BossBars() {}

	static final int W = 198, CAP = 13, RAIL_H = 9, STEP = 25;
	private static DynTex cap;
	private static SkinProcessor.Params capFor;

	public static boolean on() {
		return Config.bossBars && PoxHud.active();
	}

	public static SkinProcessor.Params params() {
		SkinProcessor.Params p = ScreenSkins.params(Config.activeStyleId());
		return p != null ? p : ScreenSkins.params("poxui");
	}

	public static int colour(BossBar.Color c) {
		return switch (c) {
			case PINK -> 0xFFEC3CC8;
			case BLUE -> 0xFF2E9BFF;
			case RED -> 0xFFE53935;
			case GREEN -> 0xFF3FD14A;
			case YELLOW -> 0xFFF5D33A;
			case PURPLE -> 0xFF9646E6;
			default -> 0xFFE8E8E8;
		};
	}

	static int segments(BossBar.Style s) {
		return switch (s) {
			case NOTCHED_6 -> 6;
			case NOTCHED_12 -> 12;
			case NOTCHED_20 -> 20;
			default -> 10;
		};
	}

	/** Draws all boss bars; false = style data missing, vanilla draws them. */
	public static boolean render(DrawContext g, Collection<ClientBossBar> bars) {
		SkinProcessor.Params p = params();
		if (p == null) return false;
		if (bars.isEmpty()) return true;
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		int y = 6;
		for (ClientBossBar b : bars) {
			draw(g, p, b, (sw - W) / 2, y);
			y += STEP;
			if (y >= sh / 3) break;
		}
		return true;
	}

	public static int scale(int c, float f) {
		int a = c >>> 24, r = Math.min(255, Math.round((c >> 16 & 255) * f)), gg = Math.min(255, Math.round((c >> 8 & 255) * f)),
			b = Math.min(255, Math.round((c & 255) * f));
		return a << 24 | r << 16 | gg << 8 | b;
	}

	public static int lighter(int c, float t) {
		int r = c >> 16 & 255, gg = c >> 8 & 255, b = c & 255;
		return (c & 0xFF000000) | Math.round(r + (255 - r) * t) << 16 | Math.round(gg + (255 - gg) * t) << 8 | Math.round(b + (255 - b) * t);
	}

	public static int opaque(int c, int a) {
		return (c & 0xFFFFFF) | a << 24;
	}

	/** Box with 1 px rounded corners, vertical gradient and a light-to-dark rim. */
	public static void rbox(DrawContext g, int x, int y, int w, int h, int top, int bottom, int rimLight, int rimDark) {
		g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, top, bottom);
		g.fill(x + 1, y, x + w - 1, y + 1, rimLight);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, rimDark);
		g.fillGradient(x, y + 1, x + 1, y + h - 1, rimLight, rimDark);
		g.fillGradient(x + w - 1, y + 1, x + w, y + h - 1, rimLight, rimDark);
	}

	public static DynTex cap(SkinProcessor.Params p) {
		if (cap == null || capFor != p) {
			if (cap != null) cap.close();
			cap = new DynTex("bosscap");
			cap.linear = true;
			cap.upload(p.socket, p.socketW, p.socketH);
			capFor = p;
		}
		return cap;
	}

	static void draw(DrawContext g, SkinProcessor.Params p, ClientBossBar b, int x, int y) {
		TextRenderer tr = MinecraftClient.getInstance().textRenderer;
		int col = colour(b.getColor());
		float f = Math.max(0f, Math.min(1f, b.getPercent()));
		int label = p.label | 0xFF000000;
		// rail with the segments
		int rx = x + CAP + 2, rw = W - 2 * (CAP + 2), ry = y + 12;
		rbox(g, rx, ry, rw, RAIL_H, opaque(scale(p.plateBottom, 0.7f), 0xE6), opaque(p.plateBottom, 0xF0), p.rimLight | 0xFF000000, p.rimDark | 0xFF000000);
		int n = segments(b.getStyle());
		int ix = rx + 2, iw = rw - 4, cy = ry + 2, ch = RAIL_H - 4;
		int track = opaque(scale(p.plateBottom, 0.45f), 0xFF);
		for (int k = 0; k < n; k++) {
			int x0 = ix + Math.round(k * (iw + 1) / (float) n), x1 = ix + Math.round((k + 1) * (iw + 1) / (float) n) - 1;
			g.fill(x0, cy, x1, cy + ch, track);
			float part = Math.max(0f, Math.min(1f, f * n - k));
			if (part > 0) {
				int fx = x0 + Math.max(1, Math.round((x1 - x0) * part));
				g.fillGradient(x0, cy, fx, cy + ch, lighter(col, 0.35f), scale(col, 0.75f));
				g.fill(x0, cy, fx, cy + 1, lighter(col, 0.6f));
			}
		}
		// end caps: the style's slot picture with a gem in the boss colour
		DynTex t = cap(p);
		float s = CAP + 2;
		float ccy = ry + RAIL_H / 2f;
		for (float ccx : new float[] {x + CAP / 2f, x + W - CAP / 2f}) {
			Tint.draw(g, t, 0xFFFFFFFF, ccx - s / 2f, ccy - s / 2f, s, s);
			HudArt.disc(g, ccx, ccy, 3.2f, scale(col, 0.45f));
			HudArt.disc(g, ccx, ccy, 2.4f, col);
		}
		// ribbon with the name
		int nw = Math.min(W - 40, tr.getWidth(b.getName()));
		int bw = nw + 12, bx = x + (W - bw) / 2;
		rbox(g, bx, y, bw, 12, opaque(p.plateTop, Math.max(0xE0, p.plateTop >>> 24)), opaque(p.plateBottom, Math.max(0xE0, p.plateBottom >>> 24)),
			p.rimLight | 0xFF000000, p.rimDark | 0xFF000000);
		net.minecraft.text.OrderedText name = tr.getWidth(b.getName()) <= nw ? b.getName().asOrderedText()
			: net.minecraft.text.Text.literal(tr.trimToWidth(b.getName().getString(), nw - tr.getWidth("..")) + "..").asOrderedText();
		g.drawText(tr, name, bx + 6, y + 2, label, true);
		// percentage, small, right above the rail
		String pc = Math.round(f * 100) + "%";
		g.getMatrices().push();
		g.getMatrices().translate(rx + rw - tr.getWidth(pc) * 0.6f, y + 5, 0);
		g.getMatrices().scale(0.6f, 0.6f, 1f);
		g.drawText(tr, pc, 0, 0, 0xDDFFFFFF, true);
		g.getMatrices().pop();
	}
}
