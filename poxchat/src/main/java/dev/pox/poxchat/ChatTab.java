package dev.pox.poxchat;

import java.util.ArrayList;
import java.util.List;

/** A chat tab: which lines it shows and, optionally, what it puts in front of what you type there. */
public final class ChatTab {
	/** The fixed first tab that shows everything (it is not stored in the list). */
	public static final String ALL = "All";
	/** Replaced by the name of the last private message partner in {@link #sendPrefix}. */
	public static final String PARTNER = "{partner}";

	/** CobblemonDelta's party chat badge (a character of the server font). */
	public static final String PARTY_BADGE = "\uD81B\uDF5B";
	/** CobblemonDelta's advertisement badge. */
	public static final String AD_BADGE = "\uD822\uDC40";
	/** CobblemonDelta's join / leave line badges. */
	public static final String JOIN_BADGE = "\u0E35", LEAVE_BADGE = "\u0E36";
	/** CobblemonDelta's "Prof" rank badge (Professor Rowan's server tips). */
	public static final String PROF_BADGE = "\u67CF";
	/** Order of the default tabs (others follow). */
	public static final List<String> DEFAULT_ORDER = List.of("Chat", "Party", "Private", "Server", "/ad", "Raids", "Mentions");

	public String name = "Tab";
	/** A line goes into this tab when ANY rule matches. */
	public List<Rule> rules = new ArrayList<>();
	/**
	 * Put in front of what you type while the tab is open, e.g. "/p" sends "Hello" as "/p Hello". Text that starts
	 * with "/" is sent unchanged, empty text is never sent. May contain {partner}.
	 */
	public String sendPrefix = "";
	/** The lines of this tab also show in "All". */
	public boolean alsoInAll = true;
	/** Shown among the tabs on the HUD (off: left out there, the tab works as before). */
	public boolean onHud = true;
	public boolean enabled = true;

	public transient int unread;
	/** A tab PoxChat opened for one private chat partner (not saved, can be closed on the bar). */
	public transient boolean partnerTab;

	public ChatTab() {}

	public ChatTab(String name) {
		this.name = name;
	}

	void clamp() {
		if (rules == null) rules = new ArrayList<>();
		rules.removeIf(r -> r == null);
		for (Rule r : rules) r.clamp();
		if (sendPrefix == null) sendPrefix = "";
		name = name.strip();
		if (name.length() > 24) name = name.substring(0, 24);
	}

	/**
	 * A line is in the tab when one of its normal rules matches and none of its "Not" rules. A tab with only "Not"
	 * rules shows everything else.
	 */
	public boolean matches(Line line) {
		return matches(line, 0);
	}

	boolean matches(Line line, int depth) {
		if (!enabled || rules.isEmpty()) return false;
		boolean anyNormal = false, hit = false;
		for (Rule r : rules) {
			if (r.not) {
				if (r.matches(line, depth)) return false;
			} else {
				anyNormal = true;
				if (!hit && r.matches(line, depth)) hit = true;
			}
		}
		return !anyNormal || hit;
	}

	public boolean hasPrefix() {
		return !sendPrefix.isBlank();
	}

	public ChatTab copy() {
		ChatTab t = new ChatTab(name);
		for (Rule r : rules) t.rules.add(r.copy());
		t.sendPrefix = sendPrefix;
		t.alsoInAll = alsoInAll;
		t.onHud = onHud;
		t.enabled = enabled;
		return t;
	}

	/** Chat (players only), Party (writes with /p), Private (answers with /r), Server (no joins), /ad, Mentions. */
	public static List<ChatTab> defaults() {
		List<ChatTab> list = new ArrayList<>();
		ChatTab chat = new ChatTab("Chat");
		chat.rules.add(Rule.not(Rule.Type.TAB, "Server"));
		chat.rules.add(Rule.not(Rule.Type.TAB, "/ad"));
		chat.rules.add(Rule.not(Rule.Type.STARTS, JOIN_BADGE));
		chat.rules.add(Rule.not(Rule.Type.STARTS, LEAVE_BADGE));
		list.add(chat);
		ChatTab party = new ChatTab("Party");
		party.rules.add(new Rule(Rule.Type.STARTS, PARTY_BADGE));
		party.rules.add(new Rule(Rule.Type.TEXT, "You are not in a party"));
		party.sendPrefix = "/p";
		list.add(party);
		ChatTab priv = new ChatTab("Private");
		priv.rules.add(new Rule(Rule.Type.PRIVATE, ""));
		priv.sendPrefix = "/r";
		list.add(priv);
		ChatTab server = new ChatTab("Server");
		server.rules.add(new Rule(Rule.Type.SERVER, ""));
		server.rules.add(new Rule(Rule.Type.STARTS, PROF_BADGE));
		server.rules.add(Rule.not(Rule.Type.STARTS, JOIN_BADGE));
		server.rules.add(Rule.not(Rule.Type.STARTS, LEAVE_BADGE));
		list.add(server);
		ChatTab ad = new ChatTab("/ad");
		ad.rules.add(new Rule(Rule.Type.STARTS, AD_BADGE));
		list.add(ad);
		list.add(raids());
		ChatTab me = new ChatTab("Mentions");
		me.rules.add(new Rule(Rule.Type.MENTION, ""));
		list.add(me);
		return list;
	}

	/** 1.2.0 (owner): join / leave lines out of Server and Chat, Private answers with /r. Only touches the defaults. */
	static void update3(List<ChatTab> tabs) {
		for (ChatTab t : tabs) {
			boolean server = t.name.equals("Server") && t.rules.stream().anyMatch(r -> r.type == Rule.Type.SERVER && !r.not);
			boolean chat = t.name.equals("Chat") && t.rules.stream().anyMatch(r -> r.type == Rule.Type.TAB && r.not);
			if (server || chat) {
				for (String b : List.of(JOIN_BADGE, LEAVE_BADGE)) {
					if (t.rules.stream().noneMatch(r -> r.not && r.type == Rule.Type.STARTS && r.value.equals(b))) t.rules.add(Rule.not(Rule.Type.STARTS, b));
				}
			}
			if (t.name.equals("Private") && t.sendPrefix.strip().equals("/msg " + PARTNER)) t.sendPrefix = "/r";
		}
	}

	/** Dream Raid announcements (they stay in Server too: a line shows in every tab it matches). */
	static ChatTab raids() {
		ChatTab t = new ChatTab("Raids");
		t.rules.add(new Rule(Rule.Type.TEXT, "Dream Raid"));
		return t;
	}

	/** 1.5.0 (owner): the Raids tab, put in after /ad (or at the end). */
	static void update4(List<ChatTab> tabs) {
		if (tabs.stream().anyMatch(t -> t.name.equalsIgnoreCase("Raids"))) return;
		int i = 0;
		for (; i < tabs.size(); i++) if (tabs.get(i).name.equals("/ad")) break;
		tabs.add(i < tabs.size() ? i + 1 : tabs.size(), raids());
	}

	/** A tab for private messages with one player; you write to them with "/msg name". */
	public static ChatTab forPartner(String name) {
		ChatTab t = new ChatTab(name);
		t.rules.add(new Rule(Rule.Type.PARTNER, name));
		t.sendPrefix = "/msg " + name;
		t.partnerTab = true;
		return t;
	}

	/** Adds default tabs that are missing (by name) and puts the default ones in their order, own tabs after. */
	static void addMissingDefaults(List<ChatTab> tabs) {
		for (ChatTab d : defaults()) {
			if (tabs.stream().noneMatch(t -> t.name.equalsIgnoreCase(d.name))) tabs.add(d);
		}
		List<ChatTab> copy = new ArrayList<>(tabs);
		tabs.sort(java.util.Comparator.comparingInt(t -> {
			int i = DEFAULT_ORDER.indexOf(t.name);
			return i >= 0 ? i : 100 + copy.indexOf(t);
		}));
	}
}
