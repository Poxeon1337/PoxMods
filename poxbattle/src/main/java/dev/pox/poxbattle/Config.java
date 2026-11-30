package dev.pox.poxbattle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.ui.UiSettings;

import java.nio.file.Files;
import java.nio.file.Path;

/** Settings of PoxBattle (config/poxbattle/config.json). Saved right after every change. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Config c = new Config();

	// --- general
	public boolean offline = false;          // only use the saved copy of the Delta data, never download
	public boolean tooltips = true;
	public boolean sounds = true;
	public boolean hoverSounds = true;
	public boolean light = false;           // light mode (dark is the default); also the sun / moon button on Home
	public boolean modelAnimations = true;  // Pokemon models move: idle in the battle and the big views, attack / hit / faint / cry in the battle
	public boolean animations = true;        // calm fades of HP bars and log lines (never camera moves)
	public boolean confirmForfeit = true;
	public boolean calc = true;             // damage calculator in the battle screen
	/** Named trainers that use a rolled ranked team ("New team") instead of their own team. */
	public java.util.Set<String> rolledTrainers = new java.util.HashSet<>();
	public boolean replays = true;          // save every finished battle to watch again
	public boolean preload = true;          // load the Pokemon data in the background right after the game started
	public boolean leadHint = true;         // team preview: which of your Pokemon leads best against the opponent's team
	public boolean speedCheck = true;       // battle: tag under the opponent's plate, who is faster
	public boolean speedLine = true;        // team builder: one line under the stats, what the Pokemon outspeeds
	public boolean coach = true;            // "Coach review" button when a battle is over
	public boolean bestOf3 = false;         // matches are Best of 3
	public boolean models = true;           // Cobblemon's Pokemon models in the battle (standing still)

	// --- data sources
	/** Where the Delta data files are; this address (the Delta Showdown website) = the usual way, see Data.dataUrls(). */
	public String dataUrl = "https://deltashowdown.net/data/";
	public String rankedUrl = "http://ranked.cobblemondelta.com/";
	/** Folder address of usage files for seasons the ranked website does not have ("usage-1500.json" ...); empty = the usual one, "off" = none. */
	public String usageUrl = "";
	public String smogonUrl = "https://data.pkmn.cc/sets/gen9.json";   // Smogon's sets (pkmn project)
	public String rankedElo = "1500";        // 1000, 1300 or 1500
	public String tierSheet = "https://docs.google.com/spreadsheets/d/1btNIcp3mrFtN-ttTh6nfpQwLn4dm08hubUDoPi8NouY/gviz/tq?tqx=out:csv&gid=0";

	// --- match setup (remembered)
	public String rules = "Ranked";
	public String team = "";
	public String opponent = "luisa";
	public int thinkMs = 3000;
	public boolean seesTeam = true;          // team preview: the opponent sees which Pokemon you brought
	public boolean seesMoves = false;
	public boolean seesItems = false;        // items and abilities
	public boolean seesStats = false;        // nature, EVs and IVs

	public static Config get() { return c; }

	private static Path file() { return PoxBattle.dir().resolve("config.json"); }

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				Config loaded = GSON.fromJson(Files.readString(f), Config.class);
				if (loaded != null) c = loaded;
			}
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: config unreadable, using defaults ({})", e.toString());
		}
	}

	public static void save() {
		try {
			Files.createDirectories(PoxBattle.dir());
			Files.writeString(file(), GSON.toJson(c));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save config ({})", e.toString());
		}
		applyUi();
	}

	public static void applyUi() {
		UiSettings.tooltips = c.tooltips;
		UiSettings.sounds = c.sounds;
		UiSettings.hoverSounds = c.hoverSounds;
	}
}
