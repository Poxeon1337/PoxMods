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
		c.buildBlocks = Math.max(50, Math.min(2000, c.buildBlocks));
		c.hintSeconds = Math.max(2, Math.min(15, c.hintSeconds));
		c.animSpeed = Math.max(0.5f, Math.min(2f, c.animSpeed));
		if (c.theme == null) c.theme = "PAINTED";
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
