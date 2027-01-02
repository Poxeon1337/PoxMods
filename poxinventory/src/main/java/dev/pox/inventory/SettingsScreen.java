package dev.pox.inventory;

import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Opts;
import dev.pox.inventory.ui.SettingsView;
import net.minecraft.client.gui.screen.Screen;
import dev.pox.inventory.ui.Dialogs;
import dev.pox.inventory.ui.TextBox;

/** PoxInventory settings (PoxUI settings window, Stage or Pause menu look). Every change is saved immediately. */
public class SettingsScreen extends SettingsView {
	public SettingsScreen(Screen parent) {
		super("PoxInventory", "poxinventory", Icon.CHEST, parent);
	}

	@Override
	protected void save() {
		Config.save();
	}

	/** A long list in a text field over the whole width (junk, rare items). */
	private Opts.Custom longText(java.util.function.Supplier<String> get, java.util.function.Consumer<String> set) {
		return (v, c, x, y, w) -> {
			TextBox t = c.add(new TextBox(this, get.get(), 2000));
			t.onChange(s -> {
				set.accept(s);
				Config.save();
			});
			t.bounds(x, y, w, 14);
			return 14;
		};
	}

	@Override
	protected void define(Opts o) {
		Opts.Preview lockPreview = (g, x, y, w, h) -> {
			float s = Math.min(3f, (h - 8) / 18f);
			g.getMatrices().push();
			g.getMatrices().translate(x + w / 2f - 9 * s, y + h / 2f - 9 * s, 0);
			g.getMatrices().scale(s, s, 1);
			dev.pox.inventory.ui.Gfx.box(g, 0, 0, 18, 18, dev.pox.inventory.ui.Theme.INPUT_BG, dev.pox.inventory.ui.Theme.PANEL_BORDER);
			if (Config.lockTint) dev.pox.inventory.ui.Gfx.fill(g, 1, 1, 16, 16, (Config.lockColor() & 0xFFFFFF) | 0x33000000);
			InventoryUi.drawLock(g, 1, 1, Config.lockColor());
			g.getMatrices().pop();
		};
		// ---------------------------------------------------------------- general
		o.cat("General", Icon.GEAR, "The buttons at inventories.");
		o.toggle("Inventory buttons", () -> Config.inventoryButtons, v -> Config.inventoryButtons = v, true).tip("Show the lock and search buttons at inventories.");
		o.choice("Button position", Config.BUTTON_POSITIONS, () -> Config.buttonPosition, v -> Config.buttonPosition = v, 0)
			.enabledIf(() -> Config.inventoryButtons).tip("Where the buttons sit next to the inventory.");
		// ---------------------------------------------------------------- locking
		o.cat("Slot locking", Icon.LOCK, "Locked slots cannot be moved, dropped, swapped or sorted.");
		o.toggle("Slot locking", () -> Config.lockEnabled, v -> Config.lockEnabled = v, true).tip("Locked slots cannot be moved, dropped, swapped, sorted or used for crafting.");
		o.choice("Lock icon", Config.LOCK_STYLES, () -> Config.lockStyle, v -> Config.lockStyle = v, 0).preview(lockPreview).tip("How a locked slot is marked.");
		o.color("Lock colour", Config.LOCK_COLOR_VALUES, Config.LOCK_COLORS, () -> Config.lockColor, v -> Config.lockColor = v, 0)
			.preview(lockPreview).tip("Colour of the lock marker.");
		o.toggle("Tint locked slots", () -> Config.lockTint, v -> Config.lockTint = v, false).preview(lockPreview).tip("Fill locked slots with a light colour.");
		o.toggle("Lock pop-up", () -> Config.lockPopups, v -> Config.lockPopups = v, true).tip("Pop-up and sound when a slot is locked or unlocked.");
		o.toggle("Lock in recipe book", () -> Config.lockRecipes, v -> Config.lockRecipes = v, true)
			.tip("The recipe book shows a lock on recipes you could only craft with items from locked slots.")
			.details("Crafting never takes items from locked slots, also with this switched off.", "Turn it off if you do not want the small lock in the recipe book.").fresh();
		o.toggle("Protect from pick block", () -> Config.lockPickGuard, v -> Config.lockPickGuard = v, true)
			.tip("Middle click on a block never swaps the item of a locked hotbar slot out.")
			.details("A slot that is not locked is used, or a pop-up says that all are locked.", "Leave it on so pick block cannot take your locked items away.").adv();
		o.toggle("Tooltip hint", () -> Config.lockTooltip, v -> Config.lockTooltip = v, true).tip("Item tooltips of locked slots say \"Locked slot\".").adv();
		o.toggle("Show on hotbar", () -> Config.lockHud != 2, v -> Config.lockHud = v ? 0 : 2, true)
			.tip("Lock markers on the hotbar while playing (vanilla hotbar positions).");
		o.button("Unlock all slots in this world", "Unlock", () -> openPopup(Dialogs.confirm("Unlock all", "All " + LockManager.count()
			+ " locked slots of this world will be unlocked.", null, "Unlock", LockManager::clearWorld))).danger().adv()
			.tip("Unlocks every locked slot of this world (asks first).");
		// ---------------------------------------------------------------- moving
		o.cat("Moving items", Icon.MOVE, "Buttons and shortcuts to move, craft and store items.");
		o.toggle("Store / restock buttons", () -> Config.transferButtons, v -> Config.transferButtons = v, true)
			.tip("Buttons at chests: store matching items, refill your stacks.");
		o.toggle("Shift + drag", () -> Config.shiftDrag, v -> Config.shiftDrag = v, true)
			.tip("Hold Shift and the left mouse button and move over slots to shift-click them all. Off when Mouse Tweaks is installed.");
		o.toggle("Shulker box preview", () -> Config.shulkerPreview, v -> Config.shulkerPreview = v, true)
			.tip("Show the contents of shulker boxes as a grid when you hover them.");
		o.toggle("Fast crafting", () -> Config.fastRecipe, v -> Config.fastRecipe = v, true)
			.tip("Ctrl + click a recipe in the recipe book to craft it at once (Ctrl + Shift: as many as possible).");
		o.toggle("Bulk crafting", () -> Config.bulkCraft, v -> Config.bulkCraft = v, true)
			.tip("Ctrl + Shift + Alt + click a recipe: crafts it again and again until no ingredients are left or the inventory is full.").adv();
		o.toggle("Compress button", () -> Config.compress, v -> Config.compress = v, true)
			.tip("Button in crafting tables: crafts nuggets, ingots, redstone, wheat ... into their blocks.");
		o.toggle("Auto compress", () -> Config.compressAuto, v -> Config.compressAuto = v, false).enabledIf(() -> Config.compress)
			.tip("Compresses by itself when you open a crafting table with a (nearly) full inventory.").adv();
		o.toggle("Nearby containers", () -> Config.nearbyChests, v -> Config.nearbyChests = v, false)
			.tip("Opens remembered containers in reach by itself to store (key \"" + PoxInventoryClient.keyName(PoxInventoryClient.nearbyKey)
				+ "\") or fetch items (storage window, collection list).")
			.details("Servers see the containers being opened quickly.", "Turn it on if you often store or fetch at a wall of chests.").adv();
		o.toggle("Stack totals", () -> Config.stackTotals, v -> Config.stackTotals = v, true).tip("Small number on stacks: how many of this item you carry in total.");
		o.toggle("Auto-store rules", () -> Config.autoStore, v -> Config.autoStore = v, true)
			.tip("Containers with rules (container settings) take matching items when opened.").adv();
		// ---------------------------------------------------------------- sorting
		o.cat("Sorting", Icon.LIST, "Middle click sorts an inventory.");
		o.toggle("Middle-click sorting", () -> Config.sortEnabled, v -> Config.sortEnabled = v, true)
			.tip("Middle click on an empty slot or the border of an inventory sorts it.");
		o.choice("Sort by", Config.SORT_ORDERS, () -> Config.sortOrder, v -> Config.sortOrder = v, 0).enabledIf(() -> Config.sortEnabled)
			.tip("Order of the items after sorting.");
		o.toggle("Include hotbar", () -> Config.sortHotbar, v -> Config.sortHotbar = v, false).enabledIf(() -> Config.sortEnabled)
			.tip("Also sort the hotbar when sorting your own inventory.");
		o.slider("Click delay", 0, 250, 5, () -> Config.sortDelay, v -> Config.sortDelay = (int) Math.round(v), 30)
			.fmt(v -> (int) Math.round(v) == 0 ? "instant" : (int) Math.round(v) + " ms").adv()
			.tip("Pause between the clicks of a sort. Raise it if a server kicks you for clicking too fast.");
		// ---------------------------------------------------------------- junk + assignments + tools + farming
		o.cat("Junk & tools", Icon.TRASH, "Junk that is dropped again, slot assignments, worn tools and ripe crops.");
		o.toggle("Drop junk", () -> Config.junkEnabled, v -> Config.junkEnabled = v, false)
			.tip("Picked up junk items are dropped again. Lock a slot to keep some.");
		o.custom("Junk items", longText(() -> Config.junkItems, t -> Config.junkItems = t)).enabledIf(() -> Config.junkEnabled)
			.tip("Junk items: IDs separated by commas, * as wildcard, @mod.");
		o.toggle("Stock warnings", () -> Config.stockWarnings, v -> Config.stockWarnings = v, true)
			.tip("Pop-up when an assigned slot runs low (a quarter of its target or empty).");
		o.button("Remove all assignments in this world", "Remove", () -> openPopup(Dialogs.confirm("Remove assignments",
			"All slot assignments of this world will be removed.", null, "Remove", SlotPlan::clearWorld))).danger().adv()
			.tip("Removes every slot assignment of this world (asks first).");
		o.toggle("Protect worn tools", () -> Config.toolGuard, v -> Config.toolGuard = v, true)
			.tip("Tools and weapons with little durability left cannot be used. Hold Alt to use them anyway.");
		o.slider("Protect below", 1, 50, 1, () -> Config.toolGuardPercent, v -> Config.toolGuardPercent = (int) Math.round(v), 5)
			.fmt(v -> (int) Math.round(v) + " %").enabledIf(() -> Config.toolGuard).tip("Durability left at which a tool is protected.");
		o.toggle("Durability in %", () -> Config.durabilityPercent, v -> Config.durabilityPercent = v, true).tip("Percentage on damaged items in inventories.");
		o.toggle("Allow talking to NPCs", () -> Config.toolGuardEntities, v -> Config.toolGuardEntities = v, true).enabledIf(() -> Config.toolGuard)
			.tip("Right click on villagers, traders and server NPCs still works with a protected item.").adv();
		o.toggle("Warning sound", () -> Config.toolGuardSound, v -> Config.toolGuardSound = v, true).enabledIf(() -> Config.toolGuard)
			.tip("Sound when a tool becomes protected or is blocked.");
		o.toggle("Ripe crops", () -> Config.ripeCrops, v -> Config.ripeCrops = v, false)
			.tip("Ripe plants around you get a green frame on top, a small box counts them (also plants from other mods).");
		o.slider("Crop range", 4, 48, 1, () -> Config.ripeCropsRadius, v -> Config.ripeCropsRadius = (int) Math.round(v), 16)
			.fmt(v -> (int) Math.round(v) + " blocks").enabledIf(() -> Config.ripeCrops).tip("How far around you ripe crops are found.");
		// ---------------------------------------------------------------- storage
		o.cat("Storage memory", Icon.SEARCH, "Remembered containers, the search and markers in the world.");
		o.toggle("Remember containers", () -> Config.storageEnabled, v -> Config.storageEnabled = v, true)
			.tip("Save the contents of chests, barrels, shulker boxes and ender chests you open.");
		o.toggle("Look inside shulker boxes", () -> Config.storageShulkers, v -> Config.storageShulkers = v, true).enabledIf(() -> Config.storageEnabled)
			.tip("Also remember items inside shulker boxes stored in containers.");
		o.toggle("Unmark taken items", () -> Config.autoUnmark, v -> Config.autoUnmark = v, true)
			.tip("Marked items you take out lose their mark (and the container its marker) when no other container holds them.").adv();
		o.toggle("Container preview", () -> Config.lookPreview, v -> Config.lookPreview = v, true)
			.tip("Shows what is inside a remembered container while you look at it.");
		o.toggle("Item notes", () -> Config.itemNotes, v -> Config.itemNotes = v, true)
			.tip("Own notes on items (key \"" + PoxInventoryClient.keyName(PoxInventoryClient.noteKey) + "\" over an item): in the tooltip and found by the search.");
		o.toggle("Type to search", () -> Config.typeToSearch, v -> Config.typeToSearch = v, false)
			.tip("In the storage window, typing anywhere writes into the search field. Off: click the field first.");
		o.toggle("Mark through walls", () -> Config.markThroughWalls, v -> Config.markThroughWalls = v, true).tip("Found containers are visible through blocks.");
		o.slider("Mark duration", 5, 300, 5, () -> Config.markSeconds, v -> Config.markSeconds = (int) Math.round(v), 30)
			.fmt(v -> (int) Math.round(v) + " s").tip("How long a found container stays marked.");
		o.toggle("Marker on the HUD", () -> Config.markHud, v -> Config.markHud = v, true)
			.tip("Name and distance on the marked container, arrow at the screen edge when it is off screen.");
		o.toggle("Glowing box in the world", () -> Config.markBox, v -> Config.markBox = v, true)
			.tip("Coloured box around the container. Can be invisible with some shader packs.").adv();
		o.toggle("Particles", () -> Config.markParticles, v -> Config.markParticles = v, true).tip("Coloured particles along the edges of the marked container.").adv();
		o.toggle("Changes since last visit", () -> Config.chestHistory, v -> Config.chestHistory = v, true)
			.tip("Panel next to a container: what was added or taken since you last opened it.");
		o.toggle("Item history", () -> Config.traceEnabled, v -> Config.traceEnabled = v, true)
			.tip("Record where items were seen, stored and taken (History in the storage window).").adv();
		o.toggle("Remember trades", () -> Config.tradesEnabled, v -> Config.tradesEnabled = v, true).tip("Save the offers of villagers you trade with (Trades tab).");
		o.toggle("Forget broken containers", () -> Config.autoForget, v -> Config.autoForget = v, true)
			.tip("Remove containers from the memory when their block is gone.").adv();
		o.button("Forget all containers of this world", "Forget", () -> openPopup(Dialogs.confirm("Forget all",
			"All remembered container contents of this world will be deleted.", null, "Forget", StorageMemory::forgetAll))).danger().adv()
			.tip("Deletes every remembered container of this world (asks first).");
		// ---------------------------------------------------------------- pickups
		o.cat("Item pickups", Icon.BELL, "Pop-ups for items that arrive, rare finds and losses.");
		o.toggle("Pickup pop-ups", () -> Config.popups, v -> Config.popups = v, true).tip("Show a small pop-up for items that arrive in your inventory.");
		o.choice("Pop-up place", Config.POPUP_PLACES, () -> Config.popupPlace, v -> Config.popupPlace = v, 0).enabledIf(() -> Config.popups)
			.tip("Where the icon strip starts (2 rows of 5 items). With \"Move HUD\" it can be moved anywhere.");
		o.toggle("Pop-up animations", () -> Config.popupAnimations, v -> Config.popupAnimations = v, true).enabledIf(() -> Config.popups)
			.tip("Fade in / out, white flash on new items, older items darken slowly.");
		o.slider("Pop-up duration", 1, 15, 1, () -> Config.popupSeconds, v -> Config.popupSeconds = (int) Math.round(v), 4)
			.fmt(v -> (int) Math.round(v) + " s").enabledIf(() -> Config.popups).tip("How long a pop-up stays.");
		o.toggle("Slots in pop-ups", () -> Config.slotPopups, v -> Config.slotPopups = v, true).tip("Show \"-1 slot\" when an item takes a new inventory slot.").adv();
		o.toggle("Rare finds", () -> Config.rarePopups, v -> Config.rarePopups = v, true).tip("Golden pop-up and a sound for rare items.");
		o.toggle("Enchanted items are rare", () -> Config.rareEnchanted, v -> Config.rareEnchanted = v, true).enabledIf(() -> Config.rarePopups)
			.tip("Every enchanted item counts as a rare find.").adv();
		o.custom("Rare items", longText(() -> Config.rareItems, t -> Config.rareItems = t)).enabledIf(() -> Config.rarePopups).adv()
			.tip("Rare items: item IDs separated by commas, e.g. minecraft:diamond, elytra.");
		o.toggle("Lost items", () -> Config.lossPopups, v -> Config.lossPopups = v, true)
			.tip("Red pop-up when items break, are lost on death or vanish without your action.");
		o.toggle("Inventory full warning", () -> Config.fullWarning, v -> Config.fullWarning = v, true).tip("Pop-up and sound when your inventory becomes full.");
		o.toggle("Ignore items from containers", () -> Config.popupIgnoreContainers, v -> Config.popupIgnoreContainers = v, true)
			.tip("No pop-up for items you take out of chests, furnaces, crafting tables ...").adv();
		// ---------------------------------------------------------------- interface
		o.interfaceCat(() -> Config.tooltips, v -> Config.tooltips = v, () -> Config.sounds, v -> Config.sounds = v, () -> Config.hoverSounds, v -> Config.hoverSounds = v);
	}
}
