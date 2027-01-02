package dev.pox.poxmon;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** PoxMon settings, stored in config/poxmon/config.json. Saved immediately on every change. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static Config instance = new Config();

	// PC (owner's choice: drafts A + B)
	/** PoxMon's own PC (owner 2026-11-30: draft 11, stage in the glass look) instead of Cobblemon's screen. */
	public boolean glassPc = true;
	public boolean pcPanel = true;
	/** Panel side: true = right of the PC, false = left. */
	public boolean pcPanelRight = true;
	public boolean pcBadges = true;
	/** Grey pictures of party Pokemon at the PC places they came from, Put back (owner 2026-12-22). */
	public boolean pcGhosts = true;
	public boolean pcHighlightBar = true;
	public boolean pcMoves = true;

	// (1.21.0: breeding planner, its target and the daycare panel are gone - owner 2026-12-21)

	// battle
	public boolean moveTooltips = true;
	public boolean opponentPanel = true;
	public boolean statPanel = true;
	public boolean catchPanel = true;
	/** Damage panel in battle (owner 2026-11-29: on by default, switch in the settings). */
	public boolean damagePanel = true;
	/** Marks the strongest move on Cobblemon's move buttons (owner 2026-12-03). */
	public boolean bestMove = true;
	/** Damage and speed from PoxBattle's battle engine when PoxBattle is installed (owner 2026-12-19). */
	public boolean battleEngine = true;
	/** Sound + note when a shiny or a Pokemon of the watch list is near (owner 2026-12-03). */
	public boolean spawnAlert = true;
	public boolean spawnAlertShiny = true;
	public boolean spawnAlertSound = true;
	/** Species ids for the spawn alert. */
	public java.util.List<String> watchList = new java.util.ArrayList<>();
	/** Marks in the PC (own names and colours, several per Pokemon) shown and searchable. */
	public boolean pcMarks = true;
	/** Sort button in PoxMon's PC (1.21.0). */
	public boolean pcSort = true;
	/** 1.33.0: the Move button in PoxMon's PC (Pokemon from chosen boxes into other boxes). */
	public boolean pcMove = true;
	/** Teams in PoxMon's PC (1.21.0). */
	public boolean pcTeams = true;
	/**
	 * 1.32.0 (owner 2026-12-30: "make it settable which rows one sees in the PC, e.g. Friendship off"): the rows of the
	 * PC's info part that are switched off (their labels, as in {@code GlassPc.INFO_ROWS}).
	 */
	public java.util.List<String> pcInfoHidden = new java.util.ArrayList<>();
	/** Sorting and team swaps: how many moves may be on the way at once (1.24.1, owner: "faster, or a setting"). */
	public int sortSpeed = 1;
	public static final int[] SORT_BATCH = {1, 4, 8, 16};
	public static final String[] SORT_SPEED = {"Safe", "Fast", "Very fast", "Fastest"};

	/** Moves sent at once while sorting. */
	public int sortBatch() {
		return SORT_BATCH[Math.max(0, Math.min(SORT_BATCH.length - 1, sortSpeed))];
	}
	/**
	 * Own places of PoxMon's buttons on Cobblemon's PC (owner 2026-12-11, "Move buttons in PC"): key = filter name or
	 * "search", value = {dx, dy} from the PC's top left corner. Missing = the normal place.
	 */
	public java.util.Map<String, int[]> pcButtonPos = new java.util.HashMap<>();
	/** Tera raid helper (owner 2026-12-02): round + turn plan in wild battles where your Pokemon is in the strat. */
	public boolean raidPanel = true;
	/** Also in wild battles where your Pokemon is not in the strat. */
	public boolean raidAlways = false;
	public boolean switchPreview = true;

	// GTS (owner 2026-12-15): PoxMon's window in place of the server's, and an own picture behind it
	public boolean glassGts = true;
	/**
	 * 1.32.2: off (default) = the server's GTS screen under PoxMon's window does not draw (much faster); on = it draws
	 * every frame and PoxMon paints it away again, as before (only if something of the server's screen goes missing).
	 */
	public boolean gtsServerDraws = false;
	public String gtsBackground = "";
	/** How much the GTS background covers the world behind it, 0-100 (owner 2026-12-16). */
	public int gtsBackgroundOpacity = 100;
	/** Last search of the GTS browse view (text with size filter), its filters and sort; put back on opening. */
	public String gtsQuery = "";
	public java.util.List<Integer> gtsFilters = new java.util.ArrayList<>();
	public int gtsSort = -1;
	public boolean gtsRemember = true;

	// research (owner 2026-12-14: Pokedex with research %, pinned Pokemon with their tasks on the HUD)
	public boolean researchHud = true;
	/** 0 = list (open / close each Pokemon), 1 = compact (names + %), 2 = one Pokemon with all tasks. */
	public int researchStyle = 0;
	/** Pinned species ids, in the order shown on the HUD. */
	public java.util.List<String> researchPinned = new java.util.ArrayList<>();
	/** Species ids opened in the list style. */
	public java.util.Set<String> researchOpen = new java.util.HashSet<>();
	/** The Pokemon shown in the "one Pokemon" style (index into the pinned list). */
	public int researchPage = 0;
	public boolean researchHideDone = false;
	public boolean researchUnpinDone = false;
	/** The Pokedex opened last ("cobblemon:kanto"). */
	public String researchDex = "";

	// over time (owner's picks 2026-11-29)
	public boolean catchRating = true;
	public boolean counterPanel = true;
	public boolean evPanel = true;
	public boolean cleanupHints = true;
	/** PC export (1.27.0): the button in both PCs, and the export window's last choices. */
	public boolean exportButton = true;
	public String exportScope = "BOX";
	public java.util.List<Integer> exportBoxes = new java.util.ArrayList<>();
	public java.util.List<String> exportGroups = new java.util.ArrayList<>(java.util.List.of("BASIC", "BATTLE", "MOVES", "ORIGIN", "LOOKS", "SPECIES", "POXMON"));
	/** Columns switched off one by one in the export window's Advanced tab (their headers). */
	public java.util.List<String> exportHidden = new java.util.ArrayList<>();
	public boolean exportOverview = true, exportBoxView = true, exportPictures = true, exportColors = true, exportCsv = false;
	/** Picture size in the workbook (pixels; drawn at twice that). */
	public int exportPicPx = 48;
	/** Wonder Trade timer on the HUD (owner 2026-12-23: panel, sound when ready, wait settable, 15 minutes default). */
	public boolean wtTimer = true;
	public boolean wtSound = true;
	/** The panel also stays while a trade is possible (on servers where Wonder Trade was seen). */
	public boolean wtShowReady = true;
	/** 1.30.0: keep a list of what lies in the Wonder Trade pool (from the server's trade lines). */
	public boolean wtPool = true;
	/** The server's wait between two Wonder Trades, in seconds. */
	public int wtCooldownSec = 900;
	/**
	 * 1.31.0: pool entries in for longer than this many minutes are shown apart as "maybe gone" (in the owner's logs 9 of
	 * 10 Pokemon were taken within 47 minutes, and some go without a line).
	 */
	public int wtUnsureMin = 60;

	// interface
	public boolean tooltips = true;
	public boolean uiSounds = true;
	public boolean hoverSounds = true;

	public static Config get() {
		return instance;
	}

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon");
	}

	public static void load() {
		Path f = dir().resolve("config.json");
		try {
			if (Files.exists(f)) instance = GSON.fromJson(Files.readString(f), Config.class);
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: could not read {}: {}", f, e.toString());
		}
		if (instance == null) instance = new Config();
	}

	public void save() {
		try {
			Files.createDirectories(dir());
			Files.writeString(dir().resolve("config.json"), GSON.toJson(this));
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: could not save the settings: {}", e.toString());
		}
		PoxMon.applyUiSettings();
	}
}
