package dev.pox.poxchat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** PoxChat settings, stored in config/poxchat/config.json. Every part can be switched off. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static Config instance = new Config();

	/** Version of the default tab set; raised when the defaults change (only new installs get them). */
	public int defaultsVersion = 0;

	// tabs
	public boolean tabs = true;
	/** In the panel: tabs side by side under the lines (owner 2026-12-11; was on top) instead of a side bar on the left. */
	public boolean tabsTop = false;
	public List<ChatTab> tabList = new ArrayList<>();
	/** Name of the tab that was open last. */
	public String activeTab = ChatTab.ALL;
	/** What the closed chat (on the HUD) shows: the open tab or everything. */
	public boolean closedChatShowsTab = true;
	/** Small number of new lines on tabs that are not open. */
	public boolean unreadCounts = true;
	/** Time (HH:mm, PC clock) in front of every new line. */
	public boolean timestamps = true;
	/** A tab for every player you have private messages with (right after "Private"), writes with "/msg name". */
	public boolean partnerTabs = true;
	public int maxPartnerTabs = 5;

	// look (1.3.0, owner's choice of the design drafts)
	/** The open chat as a PoxUI panel with the tabs in a side bar (off: vanilla chat with the tab row). */
	public boolean panelStyle = true;
	/** The closed chat shows new messages as cards, newest at the bottom (off: vanilla lines). */
	public boolean cards = true;
	/** PoxChat's panel and cards stay where they are, whatever other chat mods move (animations, offsets). */
	public boolean ignoreOtherChatMods = true;
	public int maxCards = 5;
	public int cardSeconds = 10;
	/** Card size in percent of the chat text (50-200). */
	public int cardScale = 100;
	/** Card background opacity in percent (0-100). */
	public int cardOpacity = 92;
	/** Cards as wide as the chat (off: as wide as their text). */
	public boolean cardFullWidth = false;
	/** The open tab and tabs with new lines shown above the closed chat. */
	public boolean hudTabs = false;
	/** Tabs on the HUD: only tabs with new lines (and the open one). */
	public boolean hudTabsOnlyNew = true;
	/** Tabs on the HUD: "All" among them. */
	public boolean hudShowAll = true;
	/** Tabs on the HUD: at most this many, the rest as "+N". */
	public int hudTabsMax = 10;
	/** Command buttons in the panel's side bar (owner: none by default, made by the player). */
	public List<QuickCommand> commands = new ArrayList<>();
	/** The row of command buttons under the input field. */
	public boolean quickBar = true;
	/** Left / Right in the empty input field switch tabs. */
	public boolean arrowTabs = true;
	/** Ctrl + Up / Down switch tabs. */
	public boolean ctrlArrowTabs = false;
	/** Cards move up calmly when a new one comes (off: they jump to their place). */
	public boolean animations = true;

	// highlight
	public boolean highlight = true;
	/** Your Minecraft name counts as a keyword. */
	public boolean highlightName = true;
	/** Extra words or names, one per entry (whole words, any case). */
	public List<String> keywords = new ArrayList<>();
	public int highlightColor = 0xFFD54F;
	/** Very dark text colours (dark green, dark blue, purple ...) are lifted so they read on the dark chat. */
	public boolean brighten = true;
	/** Colour bar left of the line (the game's own message marker). */
	public boolean highlightBar = true;
	public boolean highlightSound = true;
	public int soundVolume = 70;

	// spam
	public boolean collapse = true;
	/** An identical line within this many minutes is merged with the earlier one ("x3"). */
	public int collapseMinutes = 5;
	public boolean hide = true;
	/** Lines matching one of these rules are not shown (still kept in the history). */
	public List<Rule> hideRules = new ArrayList<>();

	// history
	public boolean history = true;
	public int historyDays = 30;
	public boolean historyKeepHidden = true;

	// notifications (only while Minecraft is in the background)
	public boolean notify = true;
	public boolean notifyName = true;
	public boolean notifyPrivate = true;
	public boolean notifyKeywords = true;
	/** Flash the taskbar button too. */
	public boolean notifyFlash = true;
	/** The Windows pop-up (a PowerShell toast); off: only the taskbar flash. */
	public boolean notifyToast = true;
	/** Right click on a chat line opens a small menu to copy it. */
	public boolean copyMenu = true;
	public boolean notifyShowText = true;

	// interface
	public boolean tooltips = true;
	public boolean sounds = true;
	public boolean hoverSounds = true;

	public static Config get() {
		return instance;
	}

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxchat");
	}

	private static Path file() {
		return dir().resolve("config.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				Config c = GSON.fromJson(Files.readString(f), Config.class);
				if (c != null) instance = c;
			}
		} catch (Exception e) {
			PoxChat.LOG.warn("Could not read poxchat config, using defaults: " + e);
		}
		instance.clamp();
		if (instance.defaultsVersion < 3) {
			// 1.0.0: Party, Private, Mentions. 1.1.0 (owner): Chat (players only), Server and /ad, in this order.
			// 1.2.0 (owner): no join / leave lines in Server and Chat, Private answers with /r.
			if (instance.defaultsVersion < 2) ChatTab.addMissingDefaults(instance.tabList);
			ChatTab.update3(instance.tabList);
			instance.defaultsVersion = 3;
			instance.save();
		}
		if (instance.defaultsVersion < 4) {
			ChatTab.update4(instance.tabList);
			instance.defaultsVersion = 4;
			instance.save();
		}
	}

	public void save() {
		clamp();
		try {
			Files.createDirectories(dir());
			Files.writeString(file(), GSON.toJson(this));
		} catch (Exception e) {
			PoxChat.LOG.warn("Could not save poxchat config: " + e);
		}
	}

	private void clamp() {
		if (tabList == null) tabList = new ArrayList<>();
		tabList.removeIf(t -> t == null || t.name == null || t.name.isBlank());
		for (ChatTab t : tabList) t.clamp();
		if (keywords == null) keywords = new ArrayList<>();
		if (commands == null) commands = new ArrayList<>();
		commands.removeIf(q -> q == null || q.command == null || q.command.isBlank());
		keywords.removeIf(k -> k == null || k.isBlank());
		if (hideRules == null) hideRules = new ArrayList<>();
		hideRules.removeIf(r -> r == null);
		for (Rule r : hideRules) r.clamp();
		if (activeTab == null) activeTab = ChatTab.ALL;
		collapseMinutes = Math.max(1, Math.min(60, collapseMinutes));
		historyDays = Math.max(1, Math.min(30, historyDays));
		soundVolume = Math.max(0, Math.min(100, soundVolume));
		maxPartnerTabs = Math.max(1, Math.min(10, maxPartnerTabs));
		maxCards = Math.max(1, Math.min(10, maxCards));
		cardSeconds = Math.max(3, Math.min(60, cardSeconds));
		cardScale = Math.max(50, Math.min(200, cardScale == 0 ? 100 : cardScale));
		cardOpacity = Math.max(0, Math.min(100, cardOpacity));
		hudTabsMax = Math.max(1, Math.min(30, hudTabsMax == 0 ? 10 : hudTabsMax));
		highlightColor &= 0xFFFFFF;
	}
}
