package dev.pox.poxmon.track;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Research;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import dev.pox.poxmon.core.PoxHud;
import dev.pox.poxmon.core.PoxPanel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pinned Pokemon with their research tasks (owner 2026-12-14). Three styles in the settings: List (each Pokemon opens
 * and closes with a click while the chat is open), Compact (names + %), One Pokemon (all its tasks; a click on its
 * name in the chat shows the next one). A task that gets done lights up green for a moment (no movement).
 */
public final class ResearchHud {
	private ResearchHud() {}

	public static final String P = "poxmon:research";
	private static final int LINE = PoxPanel.LINE + 1;

	private record Hit(float x0, float y0, float x1, float y1, Runnable action) {}

	private static final List<Hit> HITS = new ArrayList<>();
	private static final List<Hit> NEXT = new ArrayList<>();
	private static final Map<String, Long> DONE_AT = new HashMap<>();
	private static final Map<String, Boolean> WAS_DONE = new HashMap<>();
	private static long lastUnpinCheck;

	public static void declarePanel() {
		PoxPanel.declare(P, "PoxMon research");
	}

	static net.minecraft.client.font.TextRenderer font() {
		return MinecraftClient.getInstance().textRenderer;
	}

	static boolean chatOpen() {
		return MinecraftClient.getInstance().currentScreen instanceof ChatScreen;
	}

	static double[] mouse() {
		MinecraftClient mc = MinecraftClient.getInstance();
		double s = mc.getWindow().getScaleFactor();
		return new double[] {mc.mouse.getX() / s, mc.mouse.getY() / s};
	}

	/** Remembers a clickable area (row coordinates in the current matrix) and says whether the mouse is on it. */
	static boolean hit(DrawContext g, int x, int y, int w, int h, Runnable action) {
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		Vector4f a = m.transform(new Vector4f(x, y, 0, 1)), b = m.transform(new Vector4f(x + w, y + h, 0, 1));
		Hit hit = new Hit(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y), action);
		NEXT.add(hit);
		if (!chatOpen()) return false;
		double[] ms = mouse();
		return ms[0] >= hit.x0 && ms[0] < hit.x1 && ms[1] >= hit.y0 && ms[1] < hit.y1;
	}

	/** A click while the chat is open: true when it hit the panel (opens / closes a Pokemon). */
	public static boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		for (Hit h : HITS)
			if (mx >= h.x0 && mx < h.x1 && my >= h.y0 && my < h.y1) {
				h.action.run();
				net.minecraft.client.MinecraftClient.getInstance().getSoundManager().play(
					net.minecraft.client.sound.PositionedSoundInstance.master(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.25f));
				return true;
			}
		return false;
	}

	static void toggleOpen(String id) {
		Config c = Config.get();
		if (!c.researchOpen.remove(id)) c.researchOpen.add(id);
		c.save();
	}

	static void nextPage() {
		Config c = Config.get();
		int n = c.researchPinned.size();
		c.researchPage = n == 0 ? 0 : (c.researchPage + 1) % n;
		c.save();
	}

	/** Key: the next pinned Pokemon in the "one Pokemon" style. */
	public static void keyNext() {
		nextPage();
	}

	private static void unpinDone() {
		Config c = Config.get();
		long now = System.currentTimeMillis();
		if (!c.researchUnpinDone || now - lastUnpinCheck < 2000 || !Research.synced()) return;
		lastUnpinCheck = now;
		boolean changed = false;
		for (Iterator<String> it = c.researchPinned.iterator(); it.hasNext(); ) {
			Research.Mon m = Research.mon(it.next());
			if (m != null && Research.percent(m.dex()) >= 100) {
				it.remove();
				changed = true;
			}
		}
		if (changed) c.save();
	}

	/** 0..1 how strong the "just done" green still is for this task. */
	static float glow(String key, boolean done) {
		long now = System.currentTimeMillis();
		Boolean was = WAS_DONE.put(key, done);
		if (was != null && !was && done) DONE_AT.put(key, now);
		Long at = DONE_AT.get(key);
		if (at == null) return 0;
		float t = (now - at) / 2500f;
		if (t >= 1) {
			DONE_AT.remove(key);
			return 0;
		}
		return 1 - t;
	}

	public static void hud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config c = Config.get();
		HITS.clear();
		HITS.addAll(NEXT);
		NEXT.clear();
		if (!c.researchHud || mc.player == null || mc.options.hudHidden) return;
		unpinDone();
		List<String> pins = c.researchPinned;
		if (pins.isEmpty() && !PoxHud.isEditorOpen()) return;
		int sh = g.getScaledWindowHeight();
		PoxHud.draw(g, P, "PoxMon research", () -> {
			PoxPanel.Builder p = PoxPanel.begin(P, 170);
			p.accent(Theme.ACCENT);
			if (pins.isEmpty()) {
				p.header("RESEARCH", "");
				p.text(null, "Pin Pokemon in PoxMon's Research", PoxPanel.TEXT_MUTED);
			} else if (!Research.available()) {
				p.header("RESEARCH", "");
				p.text(null, "No research data on this server", PoxPanel.TEXT_MUTED);
			} else switch (c.researchStyle) {
				case 1 -> compact(p, pins);
				case 2 -> one(p, pins, c);
				default -> list(p, pins, c);
			}
			p.draw(g, g.getScaledWindowWidth() - p.width() - 4, sh / 3);
		});
	}

	static int pctColor(int p) {
		return p >= 100 ? Theme.GOOD : p > 0 ? Theme.ACCENT_LIGHT : PoxPanel.TEXT_MUTED;
	}

	static String pct(int p) {
		return p < 0 ? "-" : p + "%";
	}

	private static void compact(PoxPanel.Builder p, List<String> pins) {
		p.header("RESEARCH", pins.size() + " pinned");
		for (String id : pins) {
			Research.Mon m = Research.mon(id);
			if (m == null) continue;
			int pc = Research.percent(m.dex());
			p.row(null, m.name(), pct(pc), PoxPanel.TEXT, pctColor(pc));
		}
	}

	private static void list(PoxPanel.Builder p, List<String> pins, Config c) {
		p.header("RESEARCH", chatOpen() ? "click to open" : pins.size() + " pinned");
		for (String id : pins) {
			Research.Mon m = Research.mon(id);
			if (m == null) continue;
			boolean open = c.researchOpen.contains(id);
			int pc = Research.percent(m.dex());
			p.custom(null, LINE, (g, x, y, iw) -> {
				boolean hover = hit(g, x - 3, y - 1, iw + 6, LINE, () -> toggleOpen(id));
				if (hover) g.fill(x - 3, y - 1, x + iw + 3, y + LINE - 1, 0x40FFFFFF);
				else if (open) g.fill(x - 3, y - 1, x + iw + 3, y + LINE - 1, 0x243B82F6);
				arrow(g, x, y + 1, open, hover ? PoxPanel.TEXT : PoxPanel.TEXT_MUTED);
				String ps = pct(pc);
				int pw = font().getWidth(ps);
				g.drawText(font(), ps, x + iw - pw, y, pctColor(pc), false);
				int bw = 24;
				bar(g, x + iw - pw - 4 - bw, y + 3, bw, pc);
				g.drawText(font(), PoxPanel.trim(m.name(), iw - 10 - pw - bw - 8), x + 9, y, PoxPanel.TEXT, false);
			});
			if (open) tasks(p, m, c, 8);
		}
	}

	private static void one(PoxPanel.Builder p, List<String> pins, Config c) {
		int n = pins.size();
		int i = Math.floorMod(c.researchPage, n);
		Research.Mon m = Research.mon(pins.get(i));
		if (m == null) return;
		int pc = Research.percent(m.dex());
		p.custom(null, LINE, (g, x, y, iw) -> {
			boolean hover = hit(g, x - 3, y - 1, iw + 6, LINE, ResearchHud::nextPage);
			if (hover) g.fill(x - 3, y - 1, x + iw + 3, y + LINE - 1, 0x40FFFFFF);
			String r = (i + 1) + "/" + n;
			int rw = font().getWidth(r);
			g.drawText(font(), r, x + iw - rw, y, PoxPanel.TEXT_MUTED, false);
			String ps = pct(pc);
			int pw = font().getWidth(ps);
			g.drawText(font(), ps, x + iw - rw - 6 - pw, y, pctColor(pc), false);
			g.drawText(font(), PoxPanel.trim(m.name(), iw - rw - pw - 12), x, y, PoxPanel.WHITE, false);
		});
		p.custom(null, 5, (g, x, y, iw) -> bar(g, x, y, iw, pc));
		tasks(p, m, c, 0);
	}

	private static void tasks(PoxPanel.Builder p, Research.Mon m, Config c, int indent) {
		if (!Research.synced()) {
			p.text(null, "  Loading research...", PoxPanel.TEXT_MUTED);
			return;
		}
		List<Research.Task> tasks = Research.tasks(m.dex());
		if (tasks.isEmpty()) {
			p.text(null, "  No research tasks", PoxPanel.TEXT_MUTED);
			return;
		}
		int k = 0;
		for (Research.Task t : tasks) {
			float gl = glow(m.id() + "#" + (k++) + t.left(), t.done());
			if (t.done() && c.researchHideDone && gl <= 0) continue;
			p.custom(null, LINE - 1, (g, x, y, iw) -> {
				if (gl > 0) g.fill(x - 3, y - 1, x + iw + 3, y + LINE - 2, ((int) (gl * 0x50) << 24) | 0x34D399);
				int tx = x + indent;
				if (t.done()) {
					g.fill(tx + 1, y + 3, tx + 3, y + 5, Theme.GOOD);
					g.fill(tx + 3, y + 4, tx + 4, y + 6, Theme.GOOD);
					g.fill(tx + 4, y + 1, tx + 6, y + 5, Theme.GOOD);
				} else {
					int o = PoxPanel.TEXT_MUTED;
					g.fill(tx, y, tx + 6, y + 1, o);
					g.fill(tx, y + 5, tx + 6, y + 6, o);
					g.fill(tx, y, tx + 1, y + 6, o);
					g.fill(tx + 5, y, tx + 6, y + 6, o);
				}
				String r = t.right();
				int rw = r.isEmpty() ? 0 : font().getWidth(r);
				g.drawText(font(), PoxPanel.trim(t.left(), iw - indent - 10 - rw - 4), tx + 9, y,
					t.done() ? PoxPanel.TEXT_DIM : PoxPanel.TEXT, false);
				if (rw > 0) g.drawText(font(), r, x + iw - rw, y, t.done() ? Theme.GOOD : pctColor(Math.round(t.fraction() * 100)), false);
			});
		}
	}

	static void bar(DrawContext g, int x, int y, int w, int p) {
		g.fill(x, y, x + w, y + 2, 0xFF24272D);
		if (p > 0) g.fill(x, y, x + Math.max(1, w * Math.min(100, p) / 100), y + 2, p >= 100 ? Theme.GOOD : Theme.ACCENT);
	}

	/** Small triangle: right when closed, down when open. */
	static void arrow(DrawContext g, int x, int y, boolean open, int color) {
		if (open) for (int i = 0; i < 3; i++) g.fill(x + i, y + 2 + i, x + 6 - i, y + 3 + i, color);
		else for (int i = 0; i < 3; i++) g.fill(x + 1 + i, y + i, x + 2 + i, y + 6 - i, color);
	}

	// ------------------------------------------------------------------ bench

	public static int benchHits() {
		return HITS.size();
	}

	public static String benchClickFirst() {
		if (HITS.isEmpty()) return "no hits";
		Hit h = HITS.get(0);
		boolean ok = click((h.x0 + h.x1) / 2, (h.y0 + h.y1) / 2, 0);
		return ok + " open=" + Config.get().researchOpen;
	}

	public static float[] benchHit(int i) {
		if (i >= HITS.size()) return null;
		Hit h = HITS.get(i);
		return new float[] {h.x0, h.y0, h.x1, h.y1};
	}

	static String lower(String s) {
		return s.toLowerCase(Locale.ROOT);
	}
}
