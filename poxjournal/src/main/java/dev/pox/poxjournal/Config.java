package dev.pox.poxjournal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** PoxJournal settings, config/poxjournal/config.json. Saved immediately on every change. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static Config instance = new Config();

	// what is written down by itself
	public boolean deaths = true;
	public boolean biomes = true;
	public boolean dimensions = true;
	/** The first time an item of a kind comes into the inventory in this world. */
	public boolean everyNewItem = true;
	/** Items of the rare list get their own "Rare find" entry. */
	public boolean rareItems = true;
	public List<String> rareList = new ArrayList<>(List.of("minecraft:diamond", "minecraft:ancient_debris",
		"minecraft:netherite_ingot", "minecraft:elytra", "minecraft:nether_star", "minecraft:totem_of_undying",
		"minecraft:enchanted_golden_apple", "minecraft:heart_of_the_sea", "minecraft:trident", "minecraft:dragon_egg",
		"minecraft:emerald", "minecraft:obsidian", "minecraft:heavy_core", "minecraft:trial_key"));
	public boolean advancements = true;
	public boolean pokemon = true;
	public boolean builds = true;
	/** Blocks placed near one place on one day before a build entry appears. */
	public int buildBlocks = 200;
	public boolean pictures = true;
	public boolean waypoints = true;
	public boolean playtime = true;
	/** Bosses met and beaten (Wither, Ender Dragon, Warden). */
	public boolean bosses = true;
	/** Legendary and mythical Pokémon met (with Cobblemon). */
	public boolean legends = true;
	/** Pokémon battles per day (with Cobblemon), else the mobs killed per day. */
	public boolean tally = true;
	/** After a death: what was lost and how long until it is gone (only when the world does not keep the inventory). */
	public boolean deathReport = true;
	/** Way, distance and highest / lowest point per day. */
	public boolean travel = true;
	/** Minecraft days under the date. */
	public boolean mcDays = true;
	/** First flowers are pressed into the day's page. */
	public boolean flowers = true;
	/** Rainy days leave water stains. */
	public boolean rainStains = true;

	// HUD hint "New entry"
	public boolean hint = true;
	public boolean hintBig = false;
	public boolean hintFade = true;
	public boolean hintSound = false;
	public int hintSeconds = 4;
	/** Only things the player did not write himself (notes are never announced). */
	public boolean hintItems = false;

	public boolean confirmDelete = true;

	// the book (owner 2026-11-28: an old leather journal instead of PoxUI)
	/** "PAINTED" or "PIXEL". */
	public String theme = "PAINTED";
	public boolean animOpen = true;
	public boolean animPages = true;
	/** The player's own arm turns the pages. */
	public boolean hand = true;
	public float animSpeed = 1f;
	public boolean startOpen = false;
	public boolean bookSounds = true;
	/** Open the book where it was closed. */
	public boolean rememberPage = false;
	/** "First …" finds are not shown in the days (one click on a day's head line). */
	public boolean hideFirsts = false;
	/** The day's entries as ink marks on the map (needs a map mod that shows marks; off unless switched on). */
	public boolean mapMarks = false;
	/** A short look back at the session after leaving a world. */
	public boolean recap = true;
	/** The Azure Alcove Town Herald: a weekly paper (arrives on the book after a played week). */
	public boolean herald = true;
	/** The paper is tossed onto the book when a new one is there (else it just waits in its tab). */
	public boolean heraldToss = true;
	/** While on an expedition: the brass compass on the HUD, pointing home. */
	public boolean expeditionCompass = true;
	/** Size of the writing: 0 normal, 1 bigger, 2 biggest. */
	public int writing = 0;
	/** Darker ink, lighter paper. */
	public boolean strongInk = false;
	/** One switch for a calm book: no animations, no hand, no flicker. */
	public boolean calm = false;
	/** Each world remembers its own look. */
	public boolean lookPerWorld = false;
	/** In the dark the left hand holds a candle over the book. */
	public boolean candle = true;
	/** Which light is carried (see book.Lights: K1 the brass candlestick, ...). */
	public String light = "K1";
	/** The light falls on the pages without colour (plain warm white) whatever light is carried. */
	public boolean neutralLight = false;
	/** The player moved the light (dragged it); then it stays at lightDx / lightDy (book heights from the left page's top corner). */
	public boolean lightMoved = false;
	public float lightDx, lightDy;
	/** "30 days ago" / "a year ago" when the book opens. */
	public boolean onThisDay = true;
	/** A shelf with the books of all worlds / servers (only when there is more than one). */
	public boolean shelf = true;
	/** Footprints behind the player (off unless switched on; key "Footprints on / off"). */
	public boolean footprints = false;
	/** How long a footprint stays, in minutes (0 = until the world is left). */
	public int footprintMinutes = 5;
	/** Other players' footprints too, in blue ink. */
	public boolean footprintsOthers = true;
	/** Chests opened in this world sparkle (golden dust, old letters). */
	public boolean chestMarks = false;
	/** Only in the chosen places (owner 2026-12-30: e.g. just the dungeons of a server), else everywhere. */
	public boolean chestMarksOnlyChosen = false;
	/**
	 * The chosen places, place -> name to show. A place is "&lt;world key&gt;" (anywhere on that server / world),
	 * "&lt;world key&gt;|&lt;dimension id&gt;" or "&lt;world key&gt;|&lt;namespace&gt;:*" (every dimension of a mod there).
	 */
	public java.util.LinkedHashMap<String, String> chestMarkPlaces = new java.util.LinkedHashMap<>();

	public static Config get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxjournal").resolve("config.json");
	}

	public static void load() {
		try {
			Path p = file();
			if (Files.exists(p)) {
				Config c = GSON.fromJson(Files.readString(p), Config.class);
				if (c != null) instance = c;
			}
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not read the settings", e);
		}
		Config c = instance;
		if (c.rareList == null) c.rareList = new ArrayList<>();
		if (c.chestMarkPlaces == null) c.chestMarkPlaces = new java.util.LinkedHashMap<>();
		c.buildBlocks = Math.max(50, Math.min(2000, c.buildBlocks));
		c.hintSeconds = Math.max(2, Math.min(15, c.hintSeconds));
		c.animSpeed = Math.max(0.5f, Math.min(2f, c.animSpeed));
		if (c.theme == null) c.theme = "PAINTED";
		c.writing = Math.max(0, Math.min(2, c.writing));
	}

	public void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(this));
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not save the settings", e);
		}
	}
}
