package dev.pox.inventory;

import dev.pox.inventory.ui.UiSettings;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** All settings of PoxInventory. Saved immediately when changed (config/poxinventory/settings.json). */
public final class Config {
	private Config() {}

	public static final String[] LOCK_STYLES = {"Lock", "Big lock", "Frame", "Shield", "Pin", "Dot", "Ring", "Ring + ribbon", "Ribbon", "Corners", "Glow", "Ring + lock"};
	public static final String[] LOCK_COLORS = {"Blue", "White", "Orange", "Red", "Green", "Purple"};
	public static final int[] LOCK_COLOR_VALUES = {0xFF3B82F6, 0xFFE6E8EB, 0xFFF59E0B, 0xFFEF4444, 0xFF34D399, 0xFFA855F7};
	public static final String[] SORT_ORDERS = {"Name", "Item ID", "Category", "Amount"};
	public static final String[] SEARCH_SORTS = {"Amount", "Name", "Nearest", "Item ID", "Recently seen"};
	public static final String[] POPUP_PLACES = {"Next to hotbar", "Bottom right", "Right, centre", "Top right", "Top left", "Bottom left"};
	public static final String[] BUTTON_POSITIONS = {"Above, left", "Above, right", "Left side", "Right side"};

	// general
	public static boolean inventoryButtons = true;
	public static int buttonPosition = 0;
	/** Unused since the shared (the mod list replaces the pause-menu button); kept so old config files load. */
	public static boolean pauseButton = true;
	// slot locking
	public static boolean lockEnabled = true;
	public static int lockStyle = 0;
	public static int lockColor = 0;
	public static boolean lockTint = false;
	public static boolean lockPopups = true;
	public static boolean lockRecipes = true; // recipe book: lock on recipes that need items from locked slots
	public static boolean lockPickGuard = true; // pick block never swaps a locked hotbar slot
	public static boolean lockTooltip = true;
	public static int lockHud = 0; // 0 auto, 1 on, 2 off
	public static final String[] LOCK_HUD = {"On", "On", "Off"};
	// sorting
	public static boolean sortEnabled = true;
	public static int sortOrder = 0;
	public static boolean sortHotbar = false;
	public static int sortDelay = 30; // ms between clicks
	// storage memory
	public static boolean storageEnabled = true;
	public static boolean storageShulkers = true;
	public static boolean markThroughWalls = true;
	public static int markSeconds = 30;
	public static boolean autoForget = true;
	public static int searchSort = 0;
	// item pickups
	public static boolean popups = true;
	public static int popupPlace = 0; // icon strip (1.5.18+, replaces the old corner setting)
	public static boolean popupAnimations = true;
	public static int popupSeconds = 4;
	public static boolean popupIgnoreContainers = true;
	// tool protection
	public static boolean toolGuard = true;
	public static int toolGuardPercent = 5;
	public static boolean toolGuardSound = true;
	public static boolean toolGuardEntities = true; // right click on villagers / NPCs stays possible
	public static boolean autoUnmark = true; // taking marked items out of a container removes their mark
	public static boolean typeToSearch = false; // typing in the search window without clicking the field first
	// moving items
	public static boolean shiftDrag = true;
	public static boolean transferButtons = true;
	// pop-ups extras
	public static boolean rarePopups = true;
	public static String rareItems = "minecraft:diamond, minecraft:ancient_debris, minecraft:netherite_ingot, minecraft:netherite_scrap, minecraft:enchanted_golden_apple, minecraft:totem_of_undying, minecraft:elytra, minecraft:nether_star, minecraft:heart_of_the_sea, minecraft:trident, minecraft:shulker_shell";
	public static boolean rareEnchanted = true;
	public static boolean lossPopups = true;
	public static boolean fullWarning = true;
	// marking
	public static boolean markHud = true;
	public static boolean markBox = true;
	public static boolean markParticles = true;
	// v1.5
	public static final String[] HUD_POSITIONS = {"Top left", "Top right", "Bottom left", "Bottom right", "Above hotbar"};
	public static boolean shulkerPreview = true;
	public static boolean junkEnabled = false;
	public static boolean fastRecipe = true;
	public static boolean bulkCraft = true;
	public static boolean nearbyChests = false; // open containers in reach to store / fetch
	public static boolean compressAuto = false; // compress when a crafting table is opened with a full inventory
	public static boolean compress = true; // compress button in crafting tables
	public static boolean lookPreview = true; // contents of a remembered container while looking at it
	public static boolean itemNotes = true; // own notes on items (tooltip, search) // Ctrl + Shift + Alt: craft again and again until nothing is left
	public static boolean stackTotals = true;
	public static boolean slotPopups = true;
	public static boolean durabilityPercent = true;
	public static boolean ripeCrops = false; // ripe crops around the player framed in green
	public static int ripeCropsRadius = 16;
	public static boolean autoStore = true;
	public static boolean chestHistory = true;
	public static boolean stockWarnings = true;
	public static boolean traceEnabled = true;
	public static boolean tradesEnabled = true;
	public static String junkItems = "minecraft:dirt, minecraft:cobblestone, minecraft:cobbled_deepslate, minecraft:granite, minecraft:diorite, minecraft:andesite, minecraft:tuff, minecraft:netherrack, minecraft:gravel";
	// interface
	public static boolean tooltips = true;
	public static boolean sounds = true;
	public static boolean hoverSounds = true;

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxinventory");
	}

	private static Path file() {
		return dir().resolve("settings.json");
	}

	@SuppressWarnings("unchecked")
	public static void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				Map<String, Object> m = (Map<String, Object>) Json.parse(Files.readString(f, StandardCharsets.UTF_8));
				inventoryButtons = Json.b(m, "inventoryButtons", inventoryButtons);
				buttonPosition = clamp(Json.i(m, "buttonPosition", buttonPosition), BUTTON_POSITIONS.length);
				pauseButton = Json.b(m, "pauseButton", pauseButton);
				lockEnabled = Json.b(m, "lockEnabled", lockEnabled);
				lockStyle = clamp(Json.i(m, "lockStyle", lockStyle), LOCK_STYLES.length);
				lockColor = clamp(Json.i(m, "lockColor", lockColor), LOCK_COLORS.length);
				lockTint = Json.b(m, "lockTint", lockTint);
				lockPopups = Json.b(m, "lockPopups", lockPopups);
				lockRecipes = Json.b(m, "lockRecipes", lockRecipes);
				lockPickGuard = Json.b(m, "lockPickGuard", lockPickGuard);
				lockTooltip = Json.b(m, "lockTooltip", lockTooltip);
				lockHud = clamp(Json.i(m, "lockHud", lockHud), LOCK_HUD.length);
				sortEnabled = Json.b(m, "sortEnabled", sortEnabled);
				sortOrder = clamp(Json.i(m, "sortOrder", sortOrder), SORT_ORDERS.length);
				sortHotbar = Json.b(m, "sortHotbar", sortHotbar);
				sortDelay = Math.max(0, Math.min(250, Json.i(m, "sortDelay", sortDelay)));
				storageEnabled = Json.b(m, "storageEnabled", storageEnabled);
				storageShulkers = Json.b(m, "storageShulkers", storageShulkers);
				markThroughWalls = Json.b(m, "markThroughWalls", markThroughWalls);
				markSeconds = Math.max(5, Math.min(300, Json.i(m, "markSeconds", markSeconds)));
				autoForget = Json.b(m, "autoForget", autoForget);
				searchSort = clamp(Json.i(m, "searchSort", searchSort), SEARCH_SORTS.length);
				popups = Json.b(m, "popups", popups);
				popupPlace = clamp(Json.i(m, "popupPlace", popupPlace), POPUP_PLACES.length);
				popupAnimations = Json.b(m, "popupAnimations", popupAnimations);
				popupSeconds = Math.max(1, Math.min(15, Json.i(m, "popupSeconds", popupSeconds)));
				popupIgnoreContainers = Json.b(m, "popupIgnoreContainers", popupIgnoreContainers);
				toolGuard = Json.b(m, "toolGuard", toolGuard);
				toolGuardSound = Json.b(m, "toolGuardSound", toolGuardSound);
				toolGuardEntities = Json.b(m, "toolGuardEntities", toolGuardEntities);
				typeToSearch = Json.b(m, "typeToSearch", typeToSearch);
				autoUnmark = Json.b(m, "autoUnmark", autoUnmark);
				shiftDrag = Json.b(m, "shiftDrag", shiftDrag);
				transferButtons = Json.b(m, "transferButtons", transferButtons);
				rarePopups = Json.b(m, "rarePopups", rarePopups);
				rareEnchanted = Json.b(m, "rareEnchanted", rareEnchanted);
				lossPopups = Json.b(m, "lossPopups", lossPopups);
				fullWarning = Json.b(m, "fullWarning", fullWarning);
				markHud = Json.b(m, "markHud", markHud);
				markBox = Json.b(m, "markBox", markBox);
				markParticles = Json.b(m, "markParticles", markParticles);
				toolGuardPercent = Math.max(1, Math.min(50, Json.i(m, "toolGuardPercent", toolGuardPercent)));
				rareItems = Json.s(m, "rareItems", rareItems);
				shulkerPreview = Json.b(m, "shulkerPreview", shulkerPreview);
				junkEnabled = Json.b(m, "junkEnabled", junkEnabled);
				fastRecipe = Json.b(m, "fastRecipe", fastRecipe);
				bulkCraft = Json.b(m, "bulkCraft", bulkCraft);
				nearbyChests = Json.b(m, "nearbyChests", nearbyChests);
				compressAuto = Json.b(m, "compressAuto", compressAuto);
				compress = Json.b(m, "compress", compress);
				lookPreview = Json.b(m, "lookPreview", lookPreview);
				itemNotes = Json.b(m, "itemNotes", itemNotes);
				stackTotals = Json.b(m, "stackTotals", stackTotals);
				slotPopups = Json.b(m, "slotPopups", slotPopups);
				durabilityPercent = Json.b(m, "durabilityPercent", durabilityPercent);
				ripeCrops = Json.b(m, "ripeCrops", ripeCrops);
				ripeCropsRadius = Math.max(4, Math.min(48, Json.i(m, "ripeCropsRadius", ripeCropsRadius)));
				autoStore = Json.b(m, "autoStore", autoStore);
				chestHistory = Json.b(m, "chestHistory", chestHistory);
				stockWarnings = Json.b(m, "stockWarnings", stockWarnings);
				traceEnabled = Json.b(m, "traceEnabled", traceEnabled);
				tradesEnabled = Json.b(m, "tradesEnabled", tradesEnabled);
				junkItems = Json.s(m, "junkItems", junkItems);
				tooltips = Json.b(m, "tooltips", tooltips);
				sounds = Json.b(m, "sounds", sounds);
				hoverSounds = Json.b(m, "hoverSounds", hoverSounds);
			}
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not read settings: " + e);
		}
		apply();
	}

	private static int clamp(int v, int len) {
		return v < 0 || v >= len ? 0 : v;
	}

	public static void save() {
		apply();
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("inventoryButtons", inventoryButtons);
		m.put("buttonPosition", buttonPosition);
		m.put("pauseButton", pauseButton);
		m.put("lockEnabled", lockEnabled);
		m.put("lockStyle", lockStyle);
		m.put("lockColor", lockColor);
		m.put("lockTint", lockTint);
		m.put("lockPopups", lockPopups);
		m.put("lockRecipes", lockRecipes);
		m.put("lockPickGuard", lockPickGuard);
		m.put("lockTooltip", lockTooltip);
		m.put("lockHud", lockHud);
		m.put("sortEnabled", sortEnabled);
		m.put("sortOrder", sortOrder);
		m.put("sortHotbar", sortHotbar);
		m.put("sortDelay", sortDelay);
		m.put("storageEnabled", storageEnabled);
		m.put("storageShulkers", storageShulkers);
		m.put("markThroughWalls", markThroughWalls);
		m.put("markSeconds", markSeconds);
		m.put("autoForget", autoForget);
		m.put("searchSort", searchSort);
		m.put("popups", popups);
		m.put("popupPlace", popupPlace);
		m.put("popupAnimations", popupAnimations);
		m.put("popupSeconds", popupSeconds);
		m.put("popupIgnoreContainers", popupIgnoreContainers);
		m.put("toolGuard", toolGuard);
		m.put("toolGuardSound", toolGuardSound);
		m.put("toolGuardEntities", toolGuardEntities);
		m.put("typeToSearch", typeToSearch);
		m.put("autoUnmark", autoUnmark);
		m.put("shiftDrag", shiftDrag);
		m.put("transferButtons", transferButtons);
		m.put("rarePopups", rarePopups);
		m.put("rareEnchanted", rareEnchanted);
		m.put("lossPopups", lossPopups);
		m.put("fullWarning", fullWarning);
		m.put("markHud", markHud);
		m.put("markBox", markBox);
		m.put("markParticles", markParticles);
		m.put("toolGuardPercent", toolGuardPercent);
		m.put("rareItems", rareItems);
		m.put("shulkerPreview", shulkerPreview);
		m.put("junkEnabled", junkEnabled);
		m.put("fastRecipe", fastRecipe);
		m.put("bulkCraft", bulkCraft);
		m.put("nearbyChests", nearbyChests);
		m.put("compressAuto", compressAuto);
		m.put("compress", compress);
		m.put("lookPreview", lookPreview);
		m.put("itemNotes", itemNotes);
		m.put("stackTotals", stackTotals);
		m.put("slotPopups", slotPopups);
		m.put("durabilityPercent", durabilityPercent);
		m.put("ripeCrops", ripeCrops);
		m.put("ripeCropsRadius", ripeCropsRadius);
		m.put("autoStore", autoStore);
		m.put("chestHistory", chestHistory);
		m.put("stockWarnings", stockWarnings);
		m.put("traceEnabled", traceEnabled);
		m.put("tradesEnabled", tradesEnabled);
		m.put("junkItems", junkItems);
		m.put("tooltips", tooltips);
		m.put("sounds", sounds);
		m.put("hoverSounds", hoverSounds);
		try {
			Files.createDirectories(dir());
			Files.writeString(file(), Json.write(m), StandardCharsets.UTF_8);
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not save settings: " + e);
		}
	}

	public static void apply() {
		UiSettings.tooltips = tooltips;
		UiSettings.sounds = sounds;
		UiSettings.hoverSounds = hoverSounds;
	}

	private static String rareCache;
	private static java.util.Set<String> rareSet = new java.util.HashSet<>();

	/** Item IDs from the "rare items" list (without "minecraft:" they are completed). */
	public static java.util.Set<String> rareIds() {
		if (!rareItems.equals(rareCache)) {
			rareCache = rareItems;
			rareSet = new java.util.HashSet<>();
			for (String part : rareItems.split("[,; ]+")) {
				String t = part.trim().toLowerCase();
				if (t.isEmpty()) continue;
				rareSet.add(t.contains(":") ? t : "minecraft:" + t);
			}
		}
		return rareSet;
	}

	public static int lockColor() {
		return LOCK_COLOR_VALUES[lockColor];
	}
}
