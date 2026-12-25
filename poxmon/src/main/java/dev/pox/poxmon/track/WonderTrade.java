package dev.pox.poxmon.track;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import dev.pox.poxmon.core.PoxHud;
import dev.pox.poxmon.core.PoxPanel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wonder Trade timer (1.26.0, owner 2026-12-23: "the Wonder Trade timer like DeltaTweaks, in PoxMon"; his picks: HUD
 * panel, a sound when ready, the wait settable with 15 minutes as default).
 * <p>
 * Starts when the server tells you that you traded ("&lt;icon&gt; &lt;you&gt; has received a ... !" or "... has
 * added a ... !"; the icon is the one in front of the server's "... in the WonderTrade pool!" note). The server's
 * "You are on cooldown for N minutes!" after /wt sets the time left right (it lies between N and N+1 minutes). The
 * time to wait is kept per server in config/poxmon/wondertrade.json, so it runs on while the game is closed.
 */
public final class WonderTrade {
	private WonderTrade() {}

	public static final String P = "poxmon:wondertrade";
	private static final String NAME = "PoxMon Wonder Trade";

	private static final Pattern POOL = Pattern.compile("^(\\S+) There are (-?\\d+) shiny Pok[e\u00e9]mon and (-?\\d+) legendary Pok[e\u00e9]mon in the Wonder ?Trade pool!?$",
		Pattern.CASE_INSENSITIVE);
	private static final Pattern TRADE = Pattern.compile("^(\\S+) (\\S+) has (received|added) an? (.+?)!$");
	private static final Pattern COOLDOWN = Pattern.compile("^You are on cooldown for (\\d+) minutes?!$");
	private static final Pattern STAMP = Pattern.compile("^\\[\\d{1,2}:\\d{2}(:\\d{2})?\\]\\s*");
	private static final Pattern REPEAT = Pattern.compile("\\s+x\\d+$");

	/** Time of the last /wt or /wondertrade sent (the cooldown note only counts shortly after one). */
	private static long lastCommand;
	/**
	 * 1.28.0 (owner: an ordinary trade writes nothing in the chat, so the timer did not start): the Wonder Trade window
	 * was open (last seen at this time); the Pokemon the player had then, and when the server last refused a trade.
	 */
	private static long windowSeen, refusedAt;
	private static net.minecraft.client.gui.screen.Screen windowScreen;
	private static java.util.Set<java.util.UUID> before;
	private static int checkIn;
	private static int chimeIn = -1;

	/** Per server: when the last trade was, when the next one is allowed, whether this server has Wonder Trade. */
	static final class Entry {
		long start, ready;
		boolean known;
		transient boolean rung;
		/** 1.30.0: what the server's lines say lies in the pool now (oldest first), and its last own count. */
		List<PoolEntry> pool = new ArrayList<>();
		int srvShiny = -1, srvLegend = -1;
		long srvAt;
		/**
		 * 1.31.0: when this server was left last, and since when we read its lines without a break (a stay away of
		 * more than a minute starts a new one: what was taken meanwhile got no line here).
		 */
		long leftAt, backSince;
	}

	// ------------------------------------------------------------------ pool (1.30.0)

	/** Signs in the server's lines (owner's logs): shiny, legendary, mythical; any other single sign. */
	public static final int SHINY = 1, LEGENDARY = 2, MYTHICAL = 4, OTHER_SIGN = 8;

	/**
	 * A Pokemon someone put into the pool. The server writes "has added / has received" only for shiny, legendary and
	 * mythical ones, so the pool list holds those (owner 2026-12-24: list of what lies in the pool, with sender and
	 * picture).
	 */
	public static final class PoolEntry {
		public String species = "", sender = "";
		public int signs;
		public long at;
	}

	/**
	 * A trade line of the server: someone added (put in) or received (took out) a Pokemon. inFor: for one taken out,
	 * how long the one it took had been in the pool (0 when its "added" line was not seen here).
	 */
	public record Line(boolean added, String player, String species, int signs, long at, long inFor) {}

	/** Who wants to hear every trade line (PoxMon Dev's list of receivers). */
	public static final List<java.util.function.Consumer<Line>> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();

	/** "\u0e39 Dudunsparce" -> signs + "Dudunsparce" (signs: single non-ASCII characters before the name). */
	static Object[] signsAndName(String rest) {
		int signs = 0;
		String[] parts = rest.trim().split("\\s+");
		int i = 0;
		for (; i < parts.length - 1; i++) {
			String t = parts[i];
			if (t.codePointCount(0, t.length()) != 1 || t.codePointAt(0) < 128) break;
			int cp = t.codePointAt(0);
			signs |= cp == 0x0E39 ? SHINY : cp == 0x0E29 ? LEGENDARY : cp == 0x18850 ? MYTHICAL : OTHER_SIGN;
		}
		return new Object[] {signs, String.join(" ", java.util.Arrays.copyOfRange(parts, i, parts.length))};
	}

	/** Entries older than this leave the list for good (1.31.0). */
	static final long DROP_AFTER = 24 * 3600_000L;

	private static void poolLine(boolean added, String player, String rest) {
		Object[] sn = signsAndName(rest);
		int signs = (Integer) sn[0];
		String species = (String) sn[1];
		long now = now();
		Entry e = entry(true);
		e.known = true;
		if (e.backSince == 0) e.backSince = now;
		e.pool.removeIf(p -> now - p.at > DROP_AFTER);
		long inFor = 0;
		if (added) {
			PoolEntry p = new PoolEntry();
			p.species = species;
			p.sender = player;
			p.signs = signs;
			p.at = now;
			e.pool.add(p);
			while (e.pool.size() > 500) e.pool.remove(0);
		} else {
			// taken out: the oldest one of that species with the same signs, else any of that species (the line does not
			// say which one when there are two: owner 2026-12-25, two Dreepy in the pool, one was taken)
			PoolEntry hit = null;
			for (PoolEntry p : e.pool)
				if (p.species.equalsIgnoreCase(species) && p.signs == signs) {
					hit = p;
					break;
				}
			if (hit == null) for (PoolEntry p : e.pool)
				if (p.species.equalsIgnoreCase(species)) {
					hit = p;
					break;
				}
			if (hit != null) {
				e.pool.remove(hit);
				inFor = Math.max(1, now - hit.at);
			}
		}
		dirty = true;
		Line l = new Line(added, player, species, signs, now, inFor);
		TradeLog.add(server(), l);
		for (var c : LISTENERS) {
			try {
				c.accept(l);
			} catch (Throwable t) {
				PoxMon.LOG.warn("PoxMon: Wonder Trade listener failed: {}", t.toString());
			}
		}
	}

	/**
	 * The server's own count ("There are N shiny Pokemon and M legendary Pokemon in the WonderTrade pool!"): only shown.
	 * 1.30.0 dropped the oldest entries above it; the owner's logs of 2026-12-24 show it is no count of the pool the
	 * lines talk about (about 20 in one world of the server, 2 in another, 75 in a third, within the same hour, and it
	 * hardly moves while dozens come and go): its "2" took a Dreepy off the list that was still in the pool.
	 */
	private static void poolCount(int shiny, int legend) {
		Entry e = entry(true);
		e.srvShiny = shiny;
		e.srvLegend = legend;
		e.srvAt = now();
		dirty = true;
	}

	/** Joined a server (also a change between the worlds of one server): a break of over a minute starts anew. */
	public static void joined() {
		Entry e = entry(false);
		if (e == null) return;
		long now = now();
		long last = Math.max(e.leftAt, server().equals(aliveServer) ? aliveAt : 0);
		if (last <= 0 || now - last > 60_000L || e.backSince == 0) e.backSince = now;
		e.leftAt = 0;
		dirty = true;
	}

	/** Left the server (or the game closes). */
	public static void leftServer() {
		Entry e = aliveServer == null ? null : store().servers.get(aliveServer);
		if (e != null) {
			e.leftAt = Math.max(aliveAt, 1);
			dirty = true;
		}
		saveIfDirty();
		TradeLog.flush();
	}

	/** The server we were last in a world of, and when (every tick). */
	private static String aliveServer;
	private static long aliveAt;

	/**
	 * Maybe taken already (1.31.0): seen before the last time away from the server (what was taken meanwhile got no line
	 * here), or in for longer than "Pool: maybe gone after" (the server takes some out without a line: in the owner's
	 * logs more came in than went out while its count stayed the same).
	 */
	public static boolean unsure(PoolEntry p) {
		Entry e = entry(false);
		long now = now();
		return e != null && e.backSince > 0 && p.at < e.backSince || now - p.at > Math.max(5, Config.get().wtUnsureMin) * 60_000L;
	}

	/** Since when this server's lines were read without a break (0 = not yet). */
	public static long backSince() {
		Entry e = entry(false);
		return e == null ? 0 : e.backSince;
	}

	private static boolean dirty;
	private static long lastSave;

	/** The pool changes often (a line every few seconds): saved at most every 10 s. */
	static void saveIfDirty() {
		if (!dirty) return;
		dirty = false;
		lastSave = System.currentTimeMillis();
		save();
	}

	/** Time of the lines (the test bench replays a log with its own times). */
	static long benchNow;

	public static long now() {
		return benchNow > 0 ? benchNow : System.currentTimeMillis();
	}

	/** The pool as far as known on this server (oldest first; a copy). */
	public static List<PoolEntry> pool() {
		Entry e = entry(false);
		return e == null ? List.of() : new ArrayList<>(e.pool);
	}

	/** The server's last count: shiny, legendary, time (ms); -1 when none came yet. */
	public static long[] serverCount() {
		Entry e = entry(false);
		return e == null ? new long[] {-1, -1, 0} : new long[] {e.srvShiny, e.srvLegend, e.srvAt};
	}

	/** The server this is about (key of the lists). */
	public static String serverKey() {
		return server();
	}

	static final class Store {
		String icon = "\u09ae";
		/** Title of the server's Wonder Trade window (a glyph); learnt from the window that opens after /wt. */
		String window = "\uF818" + new String(Character.toChars(0x16F06));
		Map<String, Entry> servers = new HashMap<>();
	}

	private static Store store;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public static void declarePanel() {
		PoxPanel.declare(P, NAME, PoxPanel.row("time", "Time left"), PoxPanel.row("bar", "Progress bar"));
	}

	// ------------------------------------------------------------------ state

	private static Store store() {
		if (store == null) {
			store = new Store();
			try {
				Path f = Config.dir().resolve("wondertrade.json");
				if (Files.exists(f)) {
					Store s = GSON.fromJson(Files.readString(f), Store.class);
					if (s != null) {
						if (s.icon == null || s.icon.isBlank()) s.icon = store.icon;
						if (s.servers == null) s.servers = new HashMap<>();
						store = s;
					}
				}
			} catch (Exception e) {
				PoxMon.LOG.warn("PoxMon: wondertrade.json: {}", e.toString());
			}
			long now = System.currentTimeMillis();
			for (Entry e : store.servers.values()) if (e != null) e.rung = e.ready <= now; // no sound for what ended while away
		}
		return store;
	}

	private static void save() {
		try {
			Files.createDirectories(Config.dir());
			Files.writeString(Config.dir().resolve("wondertrade.json"), GSON.toJson(store()));
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: wondertrade.json: {}", e.toString());
		}
	}

	private static String server() {
		MinecraftClient mc = MinecraftClient.getInstance();
		ServerInfo s = mc.getCurrentServerEntry();
		if (s != null) return s.address.toLowerCase(Locale.ROOT);
		return mc.isInSingleplayer() ? "singleplayer" : "unknown";
	}

	private static Entry entry(boolean create) {
		Map<String, Entry> m = store().servers;
		Entry e = m.get(server());
		if (e == null && create) m.put(server(), e = new Entry());
		return e;
	}

	private static long cooldownMs() {
		return Math.max(10, Config.get().wtCooldownSec) * 1000L;
	}

	/** Milliseconds until the next trade on this server (0 = ready now, -1 = this server has no Wonder Trade seen yet). */
	public static long left() {
		Entry e = entry(false);
		if (e == null) return -1;
		return Math.max(0, e.ready - System.currentTimeMillis());
	}

	// ------------------------------------------------------------------ input

	/** A command the player sent (without the slash). */
	public static void command(String cmd) {
		String c = cmd.trim().toLowerCase(Locale.ROOT);
		if (c.equals("wt") || c.startsWith("wt ") || c.equals("wondertrade") || c.startsWith("wondertrade "))
			lastCommand = System.currentTimeMillis();
	}

	/** A message from the server (never a player's chat line: those start with the player's name, not an icon). */
	public static void message(String raw) {
		Config cfg = Config.get();
		if (!cfg.wtTimer && !cfg.wtPool || raw == null || raw.isEmpty()) return;
		if (raw.contains("on cooldown for")) refusedAt = System.currentTimeMillis();
		String s = REPEAT.matcher(STAMP.matcher(raw.replaceAll("\u00a7.", "").trim()).replaceFirst("")).replaceFirst("").trim();
		if (s.length() > 200) return;
		Matcher m = POOL.matcher(s);
		if (m.matches()) {
			Store st = store();
			Entry e = entry(true);
			st.icon = m.group(1);
			e.known = true;
			if (Config.get().wtPool) poolCount(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
			dirty = true;
			return;
		}
		m = TRADE.matcher(s);
		if (m.matches()) {
			if (!m.group(1).equals(store().icon)) return;
			MinecraftClient mc = MinecraftClient.getInstance();
			String me = mc.getSession() != null ? mc.getSession().getUsername() : null;
			if (Config.get().wtPool) poolLine(m.group(3).equals("added"), m.group(2), m.group(4));
			if (cfg.wtTimer && me != null && m.group(2).equalsIgnoreCase(me)) traded();
			return;
		}
		m = COOLDOWN.matcher(s);
		if (cfg.wtTimer && m.matches()) {
			long now = System.currentTimeMillis();
			Entry e = entry(false);
			boolean running = e != null && e.ready > now;
			if (running || now - lastCommand < 5 * 60_000L || now - windowSeen < 30_000L) cooldown(Integer.parseInt(m.group(1)));
		}
	}

	// ------------------------------------------------------------------ the Wonder Trade window (1.28.0)

	/** Every opened screen: the Wonder Trade window, or Cobblemon's summary the server opens for the Pokemon received. */
	public static void screenOpened(MinecraftClient mc, net.minecraft.client.gui.screen.Screen screen) {
		if (!Config.get().wtTimer || mc.player == null) return;
		long now = System.currentTimeMillis();
		if (screen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>) {
			String title = screen.getTitle().getString();
			boolean afterCommand = now - lastCommand < 5000;
			Store st = store();
			if (afterCommand && !title.isBlank() && !title.equals(st.window)) {
				st.window = title; // the server's window has a new look: remember it
				save();
			}
			if (afterCommand || title.equals(st.window)) {
				windowScreen = screen;
				windowSeen = now;
				before = owned();
				checkIn = 5;
			}
		} else if (dev.pox.poxmon.cobble.R.isInstance(screen, "com.cobblemon.mod.common.client.gui.summary.Summary")) {
			// the server shows the Pokemon just received right after the trade
			if (now - windowSeen < 8000 && now - refusedAt > 8000) traded();
		}
	}

	/** UUIDs of every Pokemon the player has (party and PC) as the client knows them. */
	private static java.util.Set<java.util.UUID> owned() {
		java.util.Set<java.util.UUID> out = new java.util.HashSet<>();
		for (Object p : dev.pox.poxmon.cobble.Cobble.allRaw()) {
			java.util.UUID u = dev.pox.poxmon.cobble.PcStore.uuid(p);
			if (u != null) out.add(u);
		}
		return out;
	}

	/** While the window is open and a few seconds after: a Pokemon the player did not have before = a trade. */
	private static void watchWindow(MinecraftClient mc) {
		long now = System.currentTimeMillis();
		if (windowScreen != null && mc.currentScreen == windowScreen) windowSeen = now;
		if (before == null) return;
		if (now - windowSeen > 15_000L) {
			before = null;
			windowScreen = null;
			return;
		}
		if (--checkIn > 0) return;
		checkIn = 5;
		for (java.util.UUID u : owned()) {
			if (!before.contains(u)) {
				before = null;
				if (now - refusedAt > 8000) traded();
				return;
			}
		}
	}

	private static void traded() {
		long now = System.currentTimeMillis();
		Entry e = entry(true);
		if (e.ready > now && now - e.start < 5000) return; // the same trade's second line
		e.start = now;
		e.ready = now + cooldownMs();
		e.known = true;
		e.rung = false;
		save();
	}

	/** The server says N minutes are left (it rounds down): the real time left is between N and N+1 minutes. */
	private static void cooldown(int minutes) {
		long now = System.currentTimeMillis();
		Entry e = entry(true);
		e.known = true;
		long lo = now + minutes * 60_000L, hi = lo + 60_000L;
		if (e.ready >= lo - 3000 && e.ready <= hi + 3000) {
			save();
			return;
		}
		e.ready = lo + 30_000L;
		// the bar runs from the last trade if it is known and fits, else as if the trade was one cooldown ago
		if (e.start <= 0 || e.start >= now || e.ready - e.start > 3 * 3600_000L) e.start = Math.min(now, e.ready - cooldownMs());
		e.rung = false;
		save();
	}

	public static void tick(MinecraftClient mc) {
		if (chimeIn > 0 && --chimeIn == 0) chime(1.5f);
		if (mc.player != null && mc.world != null) {
			aliveServer = server();
			aliveAt = now();
		}
		if (dirty && System.currentTimeMillis() - lastSave > 10_000L) saveIfDirty();
		TradeLog.flushSoon();
		Config c = Config.get();
		if (!c.wtTimer || mc.player == null) return;
		watchWindow(mc);
		Entry e = entry(false);
		if (e == null || e.rung || e.ready <= 0) return;
		long now = System.currentTimeMillis();
		if (now < e.ready) return;
		e.rung = true;
		if (now - e.ready > 3000) return; // ended while you were away from the server: no sound now
		if (c.wtSound) {
			chime(1.0f);
			chimeIn = 4;
		}
		benchRings++;
	}

	private static void chime(float pitch) {
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), pitch, 0.7f));
	}

	// ------------------------------------------------------------------ drawing

	public static void hud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Config c = Config.get();
		if (!c.wtTimer || mc.player == null || mc.options.hudHidden) return;
		Entry e = entry(false);
		long now = System.currentTimeMillis();
		long left = e == null ? 0 : Math.max(0, e.ready - now);
		boolean counting = left > 0;
		if (!counting && !PoxHud.isEditorOpen() && !(c.wtShowReady && e != null && e.known)) return;
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		PoxHud.draw(g, P, NAME, () -> {
			PoxPanel.Builder p = PoxPanel.begin(P, 160);
			p.accent(counting ? Theme.ACCENT : Theme.GOOD);
			p.header("WONDER TRADE", null);
			if (counting) {
				p.row("time", "Next trade in", clock(left), PoxPanel.TEXT_DIM, PoxPanel.WHITE);
				float total = Math.max(1, e.ready - e.start);
				p.bar("bar", 1f - left / total, Theme.ACCENT);
			} else {
				p.row("time", "Ready to trade", "/wt", Theme.GOOD, PoxPanel.TEXT_MUTED);
			}
			p.draw(g, sw - p.width() - 6, sh - 150);
		});
	}

	/** 7:30, 15:00, 1:02:03. */
	public static String clock(long ms) {
		long s = (ms + 999) / 1000;
		if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
		return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
	}

	// ------------------------------------------------------------------ test bench

	public static int benchRings;

	/** Test bench only: forget everything of this server. */
	public static void benchClear() {
		store().servers.remove(server());
		lastCommand = 0;
		windowSeen = refusedAt = 0;
		before = null;
		windowScreen = null;
		benchRings = 0;
		benchNow = 0;
		TradeLog.benchClear(server());
		save();
	}

	/** Test bench only: the lines that follow happen at this time (0 = the real time). */
	public static void benchAt(long ms) {
		benchNow = ms;
	}

	/** Test bench only: lines read without a break since this time. */
	public static void benchBackSince(long ms) {
		entry(true).backSince = ms;
	}

	/** Test bench only: save now. */
	public static void benchSave() {
		dirty = true;
		saveIfDirty();
		TradeLog.flush();
	}

	/** Test bench only: the next trade is allowed in this many milliseconds. */
	public static void benchReadyIn(long ms) {
		Entry e = entry(true);
		long now = System.currentTimeMillis();
		e.ready = now + ms;
		e.rung = false;
	}
}
