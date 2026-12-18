package dev.pox.poxmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** PoxMap settings, stored in config/poxmap/config.json. Saved right after every change. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static Config instance = new Config();

	// ------------------------------------------------------------------ map
	/** Look of the map: -1 = not chosen yet (asked when the map opens the first time), 0 = colours, 1 = block textures. */
	public int style = -1;
	/** Light and shadow from the slope of the ground. */
	public boolean relief = true;
	/** Detail at a distance: 0 = less (faster), 1 = normal, 2 = more. */
	public int detail = 1;
	/** Memory for the map data in RAM and for the map pictures on the graphics card (MB, each). */
	public int memoryMb = 64;
	/** Pitch of the camera when the map opens (degrees, 30 = flat, 90 = straight from above). */
	public int startPitch = 55;
	/** The map opens centred on the player (otherwise where it was closed). */
	public boolean openOnPlayer = true;

	// ------------------------------------------------------------------ the map window (1.7.0)
	/** 0 = old scroll, painted; 1 = old scroll, pixel look; 2 = plain window (PoxUI). */
	public int look = 0;
	/** Scroll and book move (opening, closing, the book coming in); off: they are just there. */
	public boolean scrollAnimations = true;
	/** Speed of those animations (0.5 - 2). */
	public float scrollSpeed = 1f;
	/** Your own arms open the scroll, bring the book and put the pins in. */
	public boolean hands = true;
	/** The scroll is open at once (no rolled scroll first). */
	public boolean startOpen = false;
	/** Quiet paper and wood sounds. */
	public boolean scrollSounds = true;
	/** The scroll shows the map drawn in ink (old style); off: the map as it looks in the game (colours / textures). */
	public boolean inkMap = true;
	/**
	 * 1.12.0: buildings and terrain you saw are recorded block by block with their full state (stairs, fences,
	 * windows, overhangs ...) and drawn with the real block models near the middle of the map.
	 */
	public boolean recordDetail = true;
	/** 1.13.0 seed: take a seed another mod knows for this world. */
	public boolean seedFromMods = true;
	/** Biomes from the seed on the map. */
	public boolean seedBiomes = true;
	/** How biomes are shown on the plain map: 0 names, 1 colours, 2 both. */
	public int seedBiomeLook = 2;
	/** Structures from the seed on the map. */
	public boolean seedStructures = true;
	/** Compare the biomes the server sends with the ones worked out from the seed. */
	public boolean seedCheck = true;
	/** Structure kinds chosen in the search (names). */
	public java.util.List<String> seedFind = new java.util.ArrayList<>(java.util.List.of("Village"));
	/** How far from the middle of the map blocks are drawn one by one: 0 off, 1 small, 2 medium, 3 large, 4 huge. */
	public int detailRange = 2;
	/** Glass is see-through on the map (colour look and ink map): what is under or behind it is shown. */
	public boolean seeThroughGlass = true;

	// ------------------------------------------------------------------ camera (motion sickness: calm by default)
	/** 0 = smooth (moves at a limited speed, no overshoot), 1 = fade (dark fade instead of flying), 2 = off (jumps). */
	public int cameraMode = 0;
	/** Speed of smooth camera moves, 1-10. */
	public int cameraSpeed = 4;
	/** Mouse drag turns the view with a little smoothing (off: follows the mouse exactly). */
	public boolean smoothDrag = true;

	// ------------------------------------------------------------------ caves
	/** Underground, the walls you can see from where you stand are recorded (only blocks with a free line to you). */
	public boolean caves = true;
	/** How far from you cave walls are recorded (blocks). */
	public int caveRange = 20;
	/** The map shows the cave layer by itself when you are underground. */
	public boolean autoCaves = true;

	// ------------------------------------------------------------------ waypoints
	public boolean beams = true;
	public boolean beamsThroughWalls = true;
	public int beamHeight = 64;
	/** Name and distance next to the beam. */
	public boolean labels = true;
	/** Beams and labels of waypoints closer than this fade out (blocks). */
	public int fadeNear = 6;
	/** Waypoints further away than this are not shown in the world (blocks, 0 = no limit). */
	public int maxDistance = 0;
	/** A waypoint where you died. */
	public boolean deathPoints = true;
	/** How many death points are kept (the oldest goes). */
	public int keepDeaths = 3;
	/** Overworld waypoints are shown in the Nether at x/8 and the other way round. */
	public boolean otherDimension = true;

	// ------------------------------------------------------------------ zoom: moved to PoxPhoto 1.1.0 (kept here so it can take them over)
	public boolean zoom = true;
	/** Zoom factor while the key is held (2-10). */
	public double zoomFactor = 4;
	/** Zoom in and out smoothly (follows the camera setting "Off" = instant). */
	public boolean smoothZoom = true;
	/** Mouse turns slower while zoomed. */
	public boolean zoomMouse = true;
	/** Mouse wheel changes the factor while the key is held. */
	public boolean zoomWheel = true;

	// ------------------------------------------------------------------ worlds
	/** Folder name of a server: 0 = server address (like Xaero's maps), 1 = name in the server list, 2 = base domain. */
	public int folderName = 0;
	/** Worlds on the same server address (lobby, farm world ...) get their own map, told apart by their spawn point. */
	public boolean worldsBySpawn = true;

	/** Use full detail when an add-on offers it (PoxMapApi). */
	public boolean addonDetail = true;

	// ------------------------------------------------------------------ interface
	public boolean tooltips = true;
	public boolean sounds = true;
	public boolean hoverSounds = true;

	public static Config get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmap").resolve("config.json");
	}

	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				Config c = GSON.fromJson(Files.readString(f), Config.class);
				if (c != null) instance = c;
			}
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] settings could not be read, defaults are used: " + e);
		}
		instance.clamp();
	}

	public void save() {
		clamp();
		try {
			Path f = file();
			Files.createDirectories(f.getParent());
			Files.writeString(f, GSON.toJson(this));
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] settings could not be saved: " + e);
		}
	}

	private void clamp() {
		style = Math.max(-1, Math.min(1, style));
		look = Math.max(0, Math.min(2, look));
		detailRange = Math.max(0, Math.min(4, detailRange));
		seedBiomeLook = Math.max(0, Math.min(2, seedBiomeLook));
		if (seedFind == null) seedFind = new java.util.ArrayList<>(java.util.List.of("Village"));
		scrollSpeed = Math.max(0.5f, Math.min(2f, scrollSpeed));
		detail = Math.max(0, Math.min(2, detail));
		memoryMb = Math.max(16, Math.min(512, memoryMb));
		startPitch = Math.max(30, Math.min(90, startPitch));
		cameraMode = Math.max(0, Math.min(2, cameraMode));
		cameraSpeed = Math.max(1, Math.min(10, cameraSpeed));
		caveRange = Math.max(8, Math.min(32, caveRange));
		beamHeight = Math.max(8, Math.min(256, beamHeight));
		fadeNear = Math.max(0, Math.min(32, fadeNear));
		maxDistance = Math.max(0, maxDistance);
		keepDeaths = Math.max(1, Math.min(20, keepDeaths));
		zoomFactor = Math.max(1.5, Math.min(10, zoomFactor));
		folderName = Math.max(0, Math.min(2, folderName));
	}

	/** Full detail is on: asked for by an add-on and allowed here. */
	public boolean fullDetail() {
		return addonDetail && dev.pox.poxmap.api.PoxMapApi.fullDetailRequested();
	}

	/** Camera moves animated (smooth or fade) or instant. */
	public boolean animated() {
		return cameraMode != 2;
	}
}
