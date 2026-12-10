package dev.pox.poxmon.track;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.breed.RankedSets;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ServerInfo;
import dev.pox.poxmon.core.PoxHud;
import dev.pox.poxmon.core.PoxPanel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Things PoxMon notices over time (owner's picks 2026-11-29): a short rating when a new Pokemon lands in party / PC
 * (caught or hatched), counters since the last shiny (wild encounters, catches, hatches; saved per server), and an EV
 * panel for the first party Pokemon (current EVs, what the last fight gave, what is missing for the ranked spread).
 */
public final class Tracker {
	private Tracker() {}

	public static final String P_COUNT = "poxmon:counter", P_EV = "poxmon:evs";

	private static Set<UUID> known;
	private static int lastCount = -1, stable, ticks;
	private static Object lastBattle;

	// EV panel
	private static UUID evUuid;
	private static int[] evBefore;
	private static int[] evGain = new int[6];
	private static long evGainAt;

	// toast
	private record Toast(String title, String line, int color, long until) {}

	private static final List<Toast> toasts = new ArrayList<>();

	/** Counters since the last shiny, per server. */
	static final class Counts {
		int encounters, catches, hatches;
		String lastShiny = "";
	}

	private static Map<String, Counts> counts;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static void declarePanels() {
		PoxPanel.declare(P_COUNT, "PoxMon shiny counter");
		PoxPanel.declare(P_EV, "PoxMon EVs");
	}

	private static String server() {
		MinecraftClient mc = MinecraftClient.getInstance();
		ServerInfo s = mc.getCurrentServerEntry();
		if (s != null) return s.address.toLowerCase(Locale.ROOT);
		return mc.isInSingleplayer() ? "singleplayer" : "unknown";
	}

	private static Counts counts() {
		if (counts == null) {
			counts = new HashMap<>();
			try {
				Path f = Config.dir().resolve("counter.json");
				if (Files.exists(f)) {
					var t = new com.google.gson.reflect.TypeToken<Map<String, Counts>>() {}.getType();
					Map<String, Counts> m = GSON.fromJson(Files.readString(f), t);
					if (m != null) counts.putAll(m);
				}
			} catch (Exception e) {
				PoxMon.LOG.warn("PoxMon: counter.json: {}", e.toString());
			}
		}
		return counts.computeIfAbsent(server(), k -> new Counts());
	}

	private static void saveCounts() {
		try {
			Files.createDirectories(Config.dir());
			Files.writeString(Config.dir().resolve("counter.json"), GSON.toJson(counts));
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: counter.json: {}", e.toString());
		}
	}

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) {
			known = null;
			lastCount = -1;
			stable = 0;
			lastBattle = null;
			return;
		}
		// wild encounters: a new battle against a wild Pokemon
		Object b = Cobble.battle();
		if (b != null && b != lastBattle && R.b(R.call(b, "isPvW"))) {
			counts().encounters++;
			saveCounts();
		}
		lastBattle = b;
		if (++ticks % 20 != 0) return;
		// 1.10.3: only the party becomes snapshots; the PC is checked by UUID (snapshots only for new arrivals)
		evTick(Cobble.party());
		List<Object> all = Cobble.allRaw();
		if (known == null) {
			// wait until the PC sent at login stops growing
			if (all.size() == lastCount) stable++;
			else stable = 0;
			lastCount = all.size();
			if (stable >= 3) {
				known = new HashSet<>();
				for (Object p : all) if (R.call(p, "getUuid") instanceof java.util.UUID u) known.add(u);
			}
			return;
		}
		for (Object p : all) {
			if (!(R.call(p, "getUuid") instanceof java.util.UUID u) || known.contains(u)) continue;
			known.add(u);
			Mon m = Mon.of(p);
			if (m != null) arrived(m);
		}
	}

	private static void arrived(Mon m) {
		Counts c = counts();
		boolean hatched = m.level <= 1;
		if (hatched) c.hatches++;
		else c.catches++;
		if (m.shiny) {
			c.lastShiny = m.speciesName + " after " + c.encounters + " encounters, " + c.catches + " catches, " + c.hatches + " eggs";
			c.encounters = 0;
			c.catches = 0;
			c.hatches = 0;
		}
		saveCounts();
		if (!Config.get().catchRating) return;
		List<String> parts = new ArrayList<>();
		parts.add(m.perfectCount() + "x31 (" + m.ivPercent() + "%)");
		parts.add("Size " + String.format(Locale.ROOT, "%.2f", m.scale));
		if (m.hiddenAbility) parts.add("Hidden ability");
		if (!m.skins().isEmpty()) parts.add("Skin " + String.join(", ", m.skins()));
		if (m.shiny) parts.add("Shiny!");
		boolean notable = m.shiny || m.perfectCount() >= 4 || m.hiddenAbility || !m.skins().isEmpty() || m.scale >= 1.2f || m.scale <= 0.8f;
		String title = (hatched ? "Hatched: " : "New: ") + m.name + " " + m.genderMark() + " Lv. " + m.level + " - " + m.effectiveNature();
		toasts.add(new Toast(title, String.join(" - ", parts), notable ? Theme.GOOD : Theme.TEXT_DIM, System.currentTimeMillis() + 7000));
		while (toasts.size() > 3) toasts.remove(0);
	}

	private static void evTick(List<Mon> all) {
		Mon lead = null;
		for (Mon m : all) if (m.box < 0) {
			lead = m;
			break;
		}
		if (lead == null) return;
		if (!lead.uuid.equals(evUuid)) {
			evUuid = lead.uuid;
			evBefore = lead.evs.clone();
			evGain = new int[6];
			return;
		}
		boolean changed = false;
		int[] gain = new int[6];
		for (int i = 0; i < 6; i++) {
			gain[i] = lead.evs[i] - evBefore[i];
			if (gain[i] != 0) changed = true;
		}
		if (changed) {
			evGain = gain;
			evGainAt = System.currentTimeMillis();
			evBefore = lead.evs.clone();
		}
	}

	// ------------------------------------------------------------------ drawing

	private static Mon hudLead;
	private static long hudLeadAt;

	public static void hud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden || mc.player == null) return;
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		Config c = Config.get();
		if (c.counterPanel) PoxHud.draw(g, P_COUNT, "PoxMon shiny counter", () -> counterPanel(g, sw - 166, sh - 110));
		if (c.evPanel) {
			// 1.10.3: the lead's snapshot is made twice a second, not every frame (and only for the lead)
			long now = System.currentTimeMillis();
			if (now - hudLeadAt > 500) {
				hudLeadAt = now;
				hudLead = Mon.of(Cobble.leadRaw());
			}
			Mon l = hudLead;
			if (l != null && (l.evTotal() > 0 && l.evTotal() < 510 || System.currentTimeMillis() - evGainAt < 15000))
				PoxHud.draw(g, P_EV, "PoxMon EVs", () -> evPanel(g, l, 6, sh - 140));
		}
		toasts(g, sw);
	}

	private static void counterPanel(DrawContext g, int x, int y) {
		Counts c = counts();
		PoxPanel.Builder p = PoxPanel.begin(P_COUNT, 160);
		p.header("SINCE LAST SHINY", null);
		p.row("enc", "Wild encounters", String.valueOf(c.encounters), PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		p.row("catch", "Catches", String.valueOf(c.catches), PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		p.row("eggs", "Eggs hatched", String.valueOf(c.hatches), PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		if (!c.lastShiny.isEmpty()) p.text("last", "Last: " + c.lastShiny, PoxPanel.TEXT_DIM);
		p.draw(g, x, y);
	}

	private static void evPanel(DrawContext g, Mon m, int x, int y) {
		Map<String, Object> set = RankedSets.installed() ? RankedSets.set(m.speciesName) : null;
		int[] goal = set != null && set.get("evs") instanceof int[] e ? e : null;
		PoxPanel.Builder p = PoxPanel.begin(P_EV, 170);
		p.header("EVS - " + m.name, m.evTotal() + "/510");
		boolean recent = System.currentTimeMillis() - evGainAt < 15000;
		for (int i = 0; i < 6; i++) {
			String right = String.valueOf(m.evs[i]);
			if (goal != null) right += " / " + goal[i];
			if (recent && evGain[i] != 0) right += "  " + (evGain[i] > 0 ? "+" : "") + evGain[i];
			int col = goal != null && m.evs[i] >= goal[i] && goal[i] > 0 ? Theme.GOOD : goal != null && m.evs[i] > goal[i] ? Theme.CONFLICT : PoxPanel.TEXT;
			p.row("ev", Dex.STATS[i], right, PoxPanel.TEXT_DIM, col);
		}
		if (goal != null) p.text("goal", "Goal: ranked " + set.get("nature") + " spread", PoxPanel.TEXT_DIM);
		p.draw(g, x, y);
	}

	private static void toasts(DrawContext g, int sw) {
		long now = System.currentTimeMillis();
		toasts.removeIf(t -> t.until < now);
		int y = 30;
		for (Toast t : toasts) {
			int w = Math.max(Gfx.width(t.title), Gfx.width(t.line)) + 16;
			int x = (sw - w) / 2;
			// fades out in the last second, never moves (calm on screen)
			float a = Math.min(1f, (t.until - now) / 1000f);
			if (a < 0.05f) continue;
			int alpha = (int) (a * 255) << 24;
			Gfx.box(g, x, y, w, 28, (Theme.PANEL & 0xFFFFFF) | alpha, (Theme.PANEL_BORDER & 0xFFFFFF) | alpha);
			Gfx.text(g, t.title, x + 8, y + 5, (Theme.WHITE & 0xFFFFFF) | alpha);
			Gfx.text(g, t.line, x + 8, y + 16, (t.color & 0xFFFFFF) | alpha);
			y += 32;
		}
	}

	/** Test bench only: as if this Pokemon had just arrived. */
	public static void testToast(Mon m) {
		arrived(m);
	}

}
