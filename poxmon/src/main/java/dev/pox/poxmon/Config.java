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
	public boolean pcHighlightBar = true;
	public boolean pcMoves = true;

	// breeding
	public boolean leaveOutNeutered = true;
	/** The planner's target, kept between sessions. */
	public Target target = new Target();

	// daycare
	public boolean daycarePanel = true;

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
	/** Marks in the PC (colour + note per Pokemon) shown and searchable. */
	public boolean pcMarks = true;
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

	// interface
	public boolean tooltips = true;
	public boolean uiSounds = true;
	public boolean hoverSounds = true;

	/** Breeding target. species: Cobblemon id like "cobblemon:eevee"; empty fields mean "any". */
	public static final class Target {
		public String species = "";
		public String nature = "";
		public boolean hiddenAbility = false;
		/** Per stat (HP, Atk, Def, SpA, SpD, Spe): true = wants 31. */
		public boolean[] perfect = {true, true, true, true, true, true};
	}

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
		if (instance.target == null) instance.target = new Target();
		if (instance.target.perfect == null || instance.target.perfect.length != 6) instance.target.perfect = new boolean[] {true, true, true, true, true, true};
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
