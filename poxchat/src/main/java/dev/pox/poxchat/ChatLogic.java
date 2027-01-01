package dev.pox.poxchat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxchat.mixin.ChatHudAccess;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.util.Formatting;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything PoxChat does with chat lines. The vanilla chat stays in charge (server formats, links, hover texts and
 * other mods keep working): PoxChat only decides which of the game's own lines are visible in the open tab, changes
 * a line before the game stores it (highlight, "x3") and puts the tab's prefix in front of what you send.
 */
public final class ChatLogic {
	private ChatLogic() {}

	private static final MessageIndicator MENTION_MARK = new MessageIndicator(0, null, Text.literal("Mentions you (PoxChat)"), "PoxChat");

	/** Recent plain lines for "x3" merging. */
	private static final Deque<Recent> recent = new ArrayDeque<>();
	/** Lines PoxChat wrote itself: always shown, never processed. */
	private static final Set<String> ownNotes = new HashSet<>();
	private static final Map<String, Line> cache = new LinkedHashMap<>(256, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Line> e) {
			return size() > cacheLimit;
		}
	};
	/** As many analysed lines as the chat keeps (mods can raise vanilla's 100 to many thousands), at least this. */
	private static int cacheLimit = 3000;
	private static int allUnread;
	private static String partner;
	private static boolean writingNote;
	private static long lastSound;
	private static Pattern mentionName, mentionKeywords;
	private static String patternKey;

	private static final class Recent {
		final String base;
		String shown;
		int count = 1;
		long time;
		/** The stored line itself (null: look it up by its text). */
		ChatHudLine line;
		/** While the line is being added: its text with the count (null: as it came). */
		Text text;

		Recent(String base, String shown, long time) {
			this.base = base;
			this.shown = shown;
			this.time = time;
		}
	}

	// ------------------------------------------------------------------ reading lines

	/** The analysed line (cached by its text). */
	public static synchronized Line analyze(String plain) {
		Line l = cache.get(plain);
		if (l != null) return l;
		l = new Line(plain);
		Config c = Config.get();
		String me = myName();
		l.own = l.privateMessage ? !l.privateIncoming : me != null && me.equalsIgnoreCase(l.sender);
		if (!l.own) {
			patterns();
			String where = l.privateMessage ? l.message : l.senderPart != null ? l.message : l.plain;
			l.mentionName = c.highlightName && mentionName != null && mentionName.matcher(where).find();
			l.mentionKeyword = mentionKeywords != null && mentionKeywords.matcher(where).find();
			l.mention = l.mentionName || l.mentionKeyword;
		}
		cache.put(plain, l);
		return l;
	}

	/** Forget analysed lines (after the name, keywords or tabs changed). */
	public static synchronized void settingsChanged() {
		cache.clear();
		patternKey = null;
	}

	private static void patterns() {
		Config c = Config.get();
		String me = myName();
		String key = me + "|" + c.highlightName + "|" + String.join("\u0000", c.keywords);
		if (key.equals(patternKey)) return;
		patternKey = key;
		mentionName = me != null && me.length() >= 2 ? word(List.of(me)) : null;
		mentionKeywords = c.keywords.isEmpty() ? null : word(c.keywords);
	}

	private static Pattern word(List<String> words) {
		StringBuilder b = new StringBuilder();
		for (String w : words) {
			if (w == null || w.isBlank()) continue;
			if (b.length() > 0) b.append('|');
			b.append(Pattern.quote(w.strip()));
		}
		if (b.length() == 0) return null;
		return Pattern.compile("(?<![\\p{L}\\p{N}_])(?:" + b + ")(?![\\p{L}\\p{N}_])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	public static String myName() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.getSession() == null ? null : mc.getSession().getUsername();
	}

	public static String partner() {
		return partner;
	}

	// ------------------------------------------------------------------ incoming

	/** Called for every line the chat gets (wraps ChatHud.addMessage). */
	public static void incoming(ChatHud hud, Text text, MessageSignatureData sig, MessageIndicator indicator,
								Operation<Void> original) {
		if (writingNote || text == null) {
			original.call(text, sig, indicator);
			return;
		}
		Config c = Config.get();
		String plain = text.getString();
		Line line;
		try {
			line = analyze(plain);
		} catch (Exception e) {
			original.call(text, sig, indicator);
			return;
		}
		boolean hidden = c.hide && !line.own && hiddenBy(c.hideRules, line);
		if (c.history && (!hidden || c.historyKeepHidden)) History.add(text, plain, hidden);
		if (hidden) return;

		if (line.privateMessage && line.partner != null) {
			partner = line.partner;
			if (c.tabs && c.partnerTabs) openPartnerTab(line.partner);
		}
		rememberBadge(plain);

		Text shown = text;
		MessageIndicator mark = indicator;
		if (c.highlight && line.mention) {
			shown = highlight(text);
			if (c.highlightBar) mark = new MessageIndicator(0xFF000000 | c.highlightColor, indicator == null ? null : indicator.icon(),
				MENTION_MARK.text(), indicator == null ? "System" : indicator.loggedName());
			if (c.highlightSound) sound();
		}
		notifyIfAway(line);
		countUnread(line);

		if (c.brighten) shown = brighten(shown);
		if (c.timestamps) shown = Text.empty().append(Text.literal("[" + LocalTime.now().format(TIME) + "] ").withColor(TIME_COLOR)).append(shown);
		Recent copy = c.collapse ? collapse(hud, plain, shown) : null;
		if (copy != null && copy.text != null) shown = copy.text;
		List<ChatHudLine> stored = ((ChatHudAccess) hud).poxchat$messages();
		cacheLimit = Math.max(3000, stored.size() + 500);
		ChatHudLine top = stored.isEmpty() ? null : stored.get(0);
		original.call(shown, sig, mark);
		if (copy != null) {
			copy.text = null;
			copy.line = !stored.isEmpty() && stored.get(0) != top ? stored.get(0) : null;
		}
	}

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
	private static final int TIME_COLOR = 0x8A8F98;
	private static final Pattern TIME_PREFIX = Pattern.compile("^\\[\\d{2}:\\d{2}\\] ");

	/** The stored line without PoxChat's time in front (tabs and rules look at the server's text). */
	public static String withoutTime(String shownPlain) {
		Matcher m = TIME_PREFIX.matcher(shownPlain);
		return m.find() ? shownPlain.substring(m.end()) : shownPlain;
	}

	/** The text with very dark colours lifted (same hue, fonts, click and hover kept). */
	public static Text brighten(Text text) {
		boolean[] changed = {false};
		MutableText out = Text.empty();
		text.visit((style, part) -> {
			net.minecraft.text.TextColor col = style.getColor();
			if (col != null) {
				int rgb = col.getRgb(), lifted = lift(rgb);
				if (lifted != rgb) {
					style = style.withColor(lifted);
					changed[0] = true;
				}
			}
			out.append(Text.literal(part).setStyle(style));
			return java.util.Optional.empty();
		}, net.minecraft.text.Style.EMPTY);
		return changed[0] ? out : text;
	}

	/** Mixes a colour towards white until it is light enough to read on the dark panel. */
	public static int lift(int rgb) {
		double r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
		for (int i = 0; i < 12 && 0.299 * r + 0.587 * g + 0.114 * b < 125; i++) {
			r += (255 - r) * 0.12;
			g += (255 - g) * 0.12;
			b += (255 - b) * 0.12;
		}
		return (int) Math.round(r) << 16 | (int) Math.round(g) << 8 | (int) Math.round(b);
	}

	/** Whether a line carries PoxChat's mention marker (the panel paints such rows blue). */
	public static boolean isMentionMark(MessageIndicator indicator) {
		return indicator != null && indicator.text() == MENTION_MARK.text();
	}

	/** Hidden when a normal rule matches and no "Not" rule (exceptions, e.g. ads of a friend). */
	private static boolean hiddenBy(List<Rule> rules, Line line) {
		boolean hit = false;
		for (Rule r : rules) {
			if (r.not) {
				if (r.matches(line)) return false;
			} else if (!hit && r.matches(line)) {
				hit = true;
			}
		}
		return hit;
	}

	private static void sound() {
		long now = System.currentTimeMillis();
		if (now - lastSound < 800) return;
		lastSound = now;
		float vol = Config.get().soundVolume / 100f;
		if (vol <= 0) return;
		MinecraftClient.getInstance().getSoundManager()
			.play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.6f, vol));
	}

	private static void notifyIfAway(Line line) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!c.notify || line.own || mc.isWindowFocused()) return;
		String who = line.sender != null ? line.sender : line.partner;
		String body = c.notifyShowText ? Line.readable(line.message) : "Open Minecraft to read it";
		if (line.privateMessage && line.privateIncoming && c.notifyPrivate) {
			Notifier.show("Private message from " + (who == null ? "someone" : who), body);
		} else if (line.mentionName && c.notifyName && c.highlight) {
			Notifier.show((who == null ? "The server" : who) + " mentioned you", c.notifyShowText ? Line.readable(line.plain) : body);
		} else if (line.mentionKeyword && c.notifyKeywords && c.highlight) {
			Notifier.show("Keyword in the chat" + (who == null ? "" : " (" + who + ")"), c.notifyShowText ? Line.readable(line.plain) : body);
		}
	}

	private static void countUnread(Line line) {
		Config c = Config.get();
		if (!c.tabs) return;
		String view = activeTabName();
		boolean inAll = true;
		for (ChatTab t : allTabs()) {
			if (!t.matches(line)) continue;
			if (!t.alsoInAll) inAll = false;
			if (!t.name.equals(view)) t.unread++;
		}
		if (inAll && !ChatTab.ALL.equals(view)) allUnread++;
	}

	/** Colours the name / keywords in the line, keeping every other style (fonts, links, hover texts). */
	private static Text highlight(Text text) {
		patterns();
		String plain = text.getString();
		List<int[]> ranges = new ArrayList<>();
		for (Pattern p : new Pattern[] {Config.get().highlightName ? mentionName : null, mentionKeywords}) {
			if (p == null) continue;
			Matcher m = p.matcher(plain);
			while (m.find()) ranges.add(new int[] {m.start(), m.end()});
		}
		if (ranges.isEmpty()) return text;
		TextColor color = TextColor.fromRgb(Config.get().highlightColor);
		MutableText out = Text.empty();
		int[] pos = {0};
		text.visit((style, s) -> {
			int start = pos[0], end = start + s.length();
			int i = start;
			while (i < end) {
				boolean in = inRange(ranges, i);
				int j = i + 1;
				while (j < end && inRange(ranges, j) == in) j++;
				Style st = in ? style.withColor(color).withBold(true) : style;
				out.append(Text.literal(s.substring(i - start, j - start)).setStyle(st));
				i = j;
			}
			pos[0] = end;
			return Optional.empty();
		}, Style.EMPTY);
		return out;
	}

	private static boolean inRange(List<int[]> ranges, int i) {
		for (int[] r : ranges) if (i >= r[0] && i < r[1]) return true;
		return false;
	}

	/**
	 * Same line again within the time window: the earlier copy is taken out, the new one gets "x2", "x3" ...
	 * @return the line to watch for more copies, null for lines that are never merged
	 */
	private static Recent collapse(ChatHud hud, String base, Text shown) {
		String key = base.strip();
		if (key.length() < 3 || !key.codePoints().anyMatch(Character::isLetterOrDigit)) return null;
		long now = System.currentTimeMillis();
		long window = Config.get().collapseMinutes * 60_000L;
		Recent hit = null;
		for (Iterator<Recent> it = recent.iterator(); it.hasNext(); ) {
			Recent r = it.next();
			if (now - r.time > window) {
				it.remove();
			} else if (hit == null && r.base.equals(key)) {
				hit = r;
				it.remove();
			}
		}
		if (hit != null && removeLine(hud, hit)) {
			hit.count++;
			Text counted = Text.empty().append(shown).append(Text.literal(" x" + hit.count).formatted(Formatting.GRAY));
			hit.shown = counted.getString();
			hit.text = counted;
			hit.time = now;
			recent.addFirst(hit);
			return hit;
		}
		Recent fresh = new Recent(key, shown.getString(), now);
		recent.addFirst(fresh);
		while (recent.size() > 60) recent.removeLast();
		return fresh;
	}

	/** Takes the stored line out of the chat. */
	private static boolean removeLine(ChatHud hud, Recent old) {
		List<ChatHudLine> messages = ((ChatHudAccess) hud).poxchat$messages();
		int limit = Math.min(messages.size(), 300), at = -1;
		if (old.line != null) {
			for (int i = 0; i < limit && at < 0; i++) if (messages.get(i) == old.line) at = i;
		}
		for (int i = 0; i < limit && at < 0; i++) if (messages.get(i).content().getString().equals(old.shown)) at = i;
		if (at < 0) return false;
		ChatHudLine line = messages.remove(at);
		if (!removeRows(hud, line)) refresh(hud);
		return true;
	}

	// ------------------------------------------------------------------ rows on screen

	/**
	 * The rows the game made of the newest stored lines. Taking one line out used to rebuild the whole chat; with a mod
	 * that keeps thousands of lines every "x3" then cost a tenth of a second, and a spammed chat froze the game.
	 */
	private record Placed(ChatHudLine line, List<ChatHudLine.Visible> rows) {}

	private static final Deque<Placed> placed = new ArrayDeque<>();
	private static final int PLACED_MAX = 400;

	/** Puts a stored line into the visible chat if the open tab shows it (wraps ChatHud.addVisibleMessage). */
	public static void place(ChatHud hud, ChatHudLine line, Operation<Void> original) {
		List<ChatHudLine.Visible> rows = List.of();
		if (shows(line)) {
			List<ChatHudLine.Visible> visible = ((ChatHudAccess) hud).poxchat$visibleMessages();
			ChatHudLine.Visible before = visible.isEmpty() ? null : visible.get(0);
			original.call(line);
			int n = 0;
			while (n < visible.size() && visible.get(n) != before) n++;
			rows = List.copyOf(visible.subList(0, n)); // new rows go in front
		}
		placed.addFirst(new Placed(line, rows));
		if (placed.size() > PLACED_MAX) placed.removeLast();
	}

	/** Takes only this line's rows out of the visible chat; false if they are not where they were put. */
	private static boolean removeRows(ChatHud hud, ChatHudLine line) {
		for (Iterator<Placed> it = placed.iterator(); it.hasNext(); ) {
			Placed p = it.next();
			if (p.line != line) continue;
			it.remove();
			int n = p.rows.size();
			if (n == 0) return true; // not in this tab
			ChatHudAccess a = (ChatHudAccess) hud;
			List<ChatHudLine.Visible> visible = a.poxchat$visibleMessages();
			int at = 0;
			while (at < visible.size() && visible.get(at) != p.rows.get(0)) at++;
			if (at + n > visible.size()) return false;
			for (int i = 1; i < n; i++) if (visible.get(at + i) != p.rows.get(i)) return false;
			visible.subList(at, at + n).clear();
			// scrolled up: what you read stays where it is
			int scrolled = a.poxchat$scrolledLines();
			if (at < scrolled) scrolled -= Math.min(n, scrolled - at);
			a.poxchat$setScrolledLines(Math.max(0, Math.min(scrolled, visible.size() - hud.getVisibleLineCount())));
			return true;
		}
		return false;
	}

	/** Badges (single server-font characters) seen at the start of lines, with an example line, newest first. */
	private static final Map<String, String> badges = new LinkedHashMap<>(32, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, String> e) {
			return size() > 40;
		}
	};

	private static void rememberBadge(String plain) {
		String s = plain.stripLeading();
		int sp = s.indexOf(' ');
		if (sp <= 0 || s.codePointCount(0, sp) != 1) return;
		char c0 = s.charAt(0);
		if (c0 < 128 && Character.isLetterOrDigit(c0)) return;
		badges.put(s.substring(0, sp), s.length() > 80 ? s.substring(0, 80) + "..." : s);
	}

	/** Badge -> example line, newest first (for "Starts with" rules: badges cannot be typed). */
	public static List<Map.Entry<String, String>> badges() {
		List<Map.Entry<String, String>> out = new ArrayList<>(badges.entrySet());
		java.util.Collections.reverse(out);
		return out;
	}

	// ------------------------------------------------------------------ tabs

	/** Name of the tab whose lines the chat shows right now. */
	public static String activeTabName() {
		Config c = Config.get();
		if (!c.tabs) return ChatTab.ALL;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!c.closedChatShowsTab && !(mc.currentScreen instanceof ChatScreen)) return ChatTab.ALL;
		ChatTab t = tab(c.activeTab);
		return t == null ? ChatTab.ALL : t.name;
	}

	/** The open tab (null for "All"). */
	public static ChatTab activeTab() {
		return Config.get().tabs ? tab(Config.get().activeTab) : null;
	}

	public static ChatTab tab(String name) {
		if (name == null) return null;
		for (ChatTab t : Config.get().tabList) if (t.enabled && t.name.equals(name)) return t;
		for (ChatTab t : partnerTabs) if (t.name.equals(name)) return t;
		return null;
	}

	/** Tabs opened for private chat partners this session (newest last). */
	private static final List<ChatTab> partnerTabs = new ArrayList<>();

	/** The tabs in bar order (without "All"): the saved ones, partner tabs right after "Private". */
	public static List<ChatTab> allTabs() {
		List<ChatTab> out = new ArrayList<>();
		boolean placed = false;
		for (ChatTab t : Config.get().tabList) {
			if (!t.enabled) continue;
			out.add(t);
			if (!placed && t.name.equals("Private")) {
				out.addAll(partnerTabs);
				placed = true;
			}
		}
		if (!placed) out.addAll(partnerTabs);
		return out;
	}

	private static void openPartnerTab(String name) {
		for (ChatTab t : Config.get().tabList) if (t.name.equalsIgnoreCase(name)) return;
		for (ChatTab t : partnerTabs) if (t.name.equalsIgnoreCase(name)) return;
		partnerTabs.add(ChatTab.forPartner(name));
		String active = Config.get().activeTab;
		while (partnerTabs.size() > Config.get().maxPartnerTabs) {
			ChatTab old = partnerTabs.get(0).name.equals(active) && partnerTabs.size() > 1 ? partnerTabs.get(1) : partnerTabs.get(0);
			partnerTabs.remove(old);
		}
	}

	/** Closes a partner tab (the "x" on the bar); its lines stay in Private and All. */
	public static void closePartnerTab(String name) {
		partnerTabs.removeIf(t -> t.name.equals(name));
		if (name.equals(Config.get().activeTab)) select(tab("Private") != null ? "Private" : ChatTab.ALL);
	}

	public static void closeAllPartnerTabs() {
		partnerTabs.clear();
	}

	public static int unread(String tab) {
		if (ChatTab.ALL.equals(tab)) return allUnread;
		ChatTab t = tab(tab);
		return t == null ? 0 : t.unread;
	}

	public static int totalUnread() {
		int n = 0;
		for (ChatTab t : allTabs()) n += t.unread;
		return n;
	}

	public static void select(String name) {
		Config c = Config.get();
		ChatTab t = tab(name);
		c.activeTab = t == null ? ChatTab.ALL : t.name;
		if (t != null) t.unread = 0;
		else allUnread = 0;
		c.save();
		refresh(MinecraftClient.getInstance().inGameHud.getChatHud());
	}

	/** Text of the panel's search field (lower case, empty = no search): only matching lines show. */
	private static String search = "";

	public static String search() {
		return search;
	}

	public static void setSearch(String text) {
		String s = text == null ? "" : text.strip().toLowerCase(java.util.Locale.ROOT);
		if (s.equals(search)) return;
		search = s;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.inGameHud != null) refresh(mc.inGameHud.getChatHud());
	}

	/** Whether a stored line is shown in the tab that is open (wraps ChatHud.addVisibleMessage). */
	public static boolean shows(ChatHudLine line) {
		Config c = Config.get();
		if (!c.tabs || line == null || line.content() == null) return true;
		String plain = withoutTime(line.content().getString());
		if (ownNotes.contains(plain)) return true;
		if (!search.isEmpty() && !plain.toLowerCase(java.util.Locale.ROOT).contains(search)) return false;
		String view = activeTabName();
		Line l;
		try {
			l = analyze(plain);
		} catch (Exception e) {
			return true;
		}
		if (ChatTab.ALL.equals(view)) {
			for (ChatTab t : c.tabList) if (t.enabled && !t.alsoInAll && t.matches(l)) return false;
			return true;
		}
		ChatTab t = tab(view);
		return t == null || t.matches(l);
	}

	/** Rebuilds the visible lines from the stored ones, keeping the scroll position. */
	public static void refresh(ChatHud hud) {
		if (hud == null) return;
		ChatHudAccess a = (ChatHudAccess) hud;
		int scrolled = a.poxchat$scrolledLines();
		a.poxchat$refresh();
		int max = Math.max(0, a.poxchat$visibleMessages().size() - hud.getVisibleLineCount());
		a.poxchat$setScrolledLines(Math.min(scrolled, max));
	}

	// ------------------------------------------------------------------ outgoing

	/**
	 * What is really sent for the typed text (wraps ChatScreen.sendMessage): the open tab's prefix in front of normal
	 * text, commands unchanged. null = send nothing.
	 */
	public static String outgoing(String typed) {
		ChatTab t = activeTab();
		if (typed == null || t == null || !t.hasPrefix()) return typed;
		String s = typed.strip();
		if (s.isEmpty() || s.startsWith("/")) return typed;
		String prefix = t.sendPrefix.strip();
		if (prefix.contains(ChatTab.PARTNER)) {
			if (partner == null) {
				note("Nobody to answer yet in \"" + t.name + "\". Write /msg <name> <text> once, then just type here.");
				return null;
			}
			prefix = prefix.replace(ChatTab.PARTNER, partner);
		}
		return prefix + " " + s;
	}

	/** A grey line from PoxChat itself, only on this PC, visible in every tab. */
	public static void note(String text) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Text t = Text.literal("[PoxChat] " + text).formatted(Formatting.GRAY);
		ownNotes.add(t.getString());
		writingNote = true;
		try {
			mc.inGameHud.getChatHud().addMessage(t);
		} finally {
			writingNote = false;
		}
	}

	/** New server or world: forget the private chat partner(s) and the counts. */
	public static void reset() {
		partner = null;
		partnerTabs.clear();
		recent.clear();
		allUnread = 0;
		for (ChatTab t : Config.get().tabList) t.unread = 0;
	}
}
