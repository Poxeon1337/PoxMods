package dev.pox.inventory;

import dev.pox.inventory.ui.Button;
import dev.pox.inventory.ui.Choice;
import dev.pox.inventory.ui.Comp;
import dev.pox.inventory.ui.Dialogs;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.KScreen;
import dev.pox.inventory.ui.Slider;
import dev.pox.inventory.ui.Switch;
import dev.pox.inventory.ui.Theme;
import dev.pox.inventory.ui.TitleBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** PoxInventory settings. Every change is saved immediately. */
public class SettingsScreen extends KScreen {
	private final Screen parent;
	private int scroll, contentH, viewTop, viewBottom;
	private int cx, cw, cy;

	public SettingsScreen(Screen parent) {
		super("PoxInventory settings");
		this.parent = parent;
	}

	/** Section header (CAPS, muted, divider line). */
	private static final class Header extends Comp {
		final String text;

		Header(String text) { this.text = text; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.header(g, text, x + 4, y + 1, w - 8);
		}
	}

	/** Preview of the chosen lock marker on a slot. */
	private static final class LockPreview extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, "Preview", x + 4, y + (h - 8) / 2, Theme.TEXT_DIM);
			int sx = x + w - 2 - 20;
			Gfx.fill(g, sx, y + 1, 18, 18, 0xFF8B8B8B);
			Gfx.fill(g, sx + 1, y + 2, 16, 16, 0xFF373737);
			Gfx.fill(g, sx + 2, y + 3, 14, 14, 0xFF8B8B8B);
			InventoryUi.drawLock(g, sx + 1, y + 2, Config.lockColor());
		}
	}

	/** Height of a switch / choice / button row (the kit's controls are 14 high). */
	private static final int ROW = 15;
	/** Gap between two columns. */
	private static final int GAP = 12;

	/** One settings category: its rows are added by {@code body}. */
	private record Sec(String name, Runnable body) {}

	private final java.util.List<Sec> sections = new java.util.ArrayList<>();
	private int panelX, panelW;

	private <T extends Comp> T row(T c, int h) {
		root.add(c).bounds(cx, cy - scroll, cw, h);
		c.visible = cy - scroll >= viewTop && cy - scroll + h <= viewBottom;
		cy += h + 1;
		return c;
	}

	private void header(String s) {
		if (cy > viewTop) cy += 4;
		row(new Header(s), 13);
	}

	/** Places the categories in one or two columns (each category goes into the shorter column). */
	private void layoutSections() {
		int total = Math.min(600, width - 16);
		int cols = total >= 400 ? 2 : 1;
		cw = cols == 2 ? (total - GAP) / 2 : Math.min(340, total);
		int left = (width - (cols * cw + (cols - 1) * GAP)) / 2;
		panelX = left;
		panelW = cols * cw + (cols - 1) * GAP;
		int[] colY = new int[cols];
		java.util.Arrays.fill(colY, viewTop);
		for (Sec sec : sections) {
			int col = 0;
			for (int i = 1; i < cols; i++) if (colY[i] < colY[col]) col = i;
			cx = left + col * (cw + GAP);
			cy = colY[col];
			header(sec.name());
			sec.body().run();
			colY[col] = cy;
		}
		int max = viewTop;
		for (int y : colY) max = Math.max(max, y);
		contentH = max - viewTop;
	}

	private void sw(String label, String desc, BooleanSupplier get, Consumer<Boolean> set) {
		row(new Switch(label, get, v -> {
			set.accept(v);
			Config.save();
		}).desc(desc), ROW);
	}

	private void choice(String label, String desc, String[] opts, java.util.function.IntSupplier get, java.util.function.IntConsumer set) {
		row(new Choice(label, opts, get, v -> {
			set.accept(v);
			Config.save();
		}).desc(desc), ROW);
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.CHEST, "PoxInventory", "Settings")).bounds(0, 0, width, 24);
		viewTop = 28;
		viewBottom = height - 8 - 18 - 6;
		cy = viewTop;
		sections.clear();

		sections.add(new Sec("General", () -> {
			sw("Inventory buttons", "Show the lock and search buttons at inventories.", () -> Config.inventoryButtons, v -> Config.inventoryButtons = v);
			choice("Button position", "Where the buttons sit next to the inventory.", Config.BUTTON_POSITIONS, () -> Config.buttonPosition, v -> Config.buttonPosition = v);
		}));
		sections.add(new Sec("Slot locking", () -> {
			sw("Slot locking", "Locked slots cannot be moved, dropped, swapped or sorted.", () -> Config.lockEnabled, v -> Config.lockEnabled = v);
			choice("Lock icon", "How a locked slot is marked.", Config.LOCK_STYLES, () -> Config.lockStyle, v -> Config.lockStyle = v);
			choice("Lock colour", "Colour of the lock marker.", Config.LOCK_COLORS, () -> Config.lockColor, v -> Config.lockColor = v);
			sw("Tint locked slots", "Fill locked slots with a light colour.", () -> Config.lockTint, v -> Config.lockTint = v);
			row(new LockPreview(), 20);
			sw("Lock pop-up", "Pop-up and sound when a slot is locked or unlocked.", () -> Config.lockPopups, v -> Config.lockPopups = v);
			sw("Protect from pick block", "Middle click on a block never swaps the item of a locked hotbar slot out; a slot that is not locked is used, or a pop-up says that all are locked.", () -> Config.lockPickGuard, v -> Config.lockPickGuard = v);
			sw("Tooltip hint", "Item tooltips of locked slots say \"Locked slot\".", () -> Config.lockTooltip, v -> Config.lockTooltip = v);
			sw("Show on hotbar", "Lock markers on the hotbar while playing (vanilla hotbar positions).", () -> Config.lockHud != 2, v -> Config.lockHud = v ? 0 : 2);
			row(new Button("Unlock all slots in this world", () -> openPopup(Dialogs.confirm("Unlock all", "All " + LockManager.count()
				+ " locked slots of this world will be unlocked.", null, "Unlock", LockManager::clearWorld))).style(Button.Style.DANGER), ROW);
		}));
		sections.add(new Sec("Moving items", () -> {
			sw("Store / restock buttons", "Buttons at chests: store matching items, refill your stacks.", () -> Config.transferButtons, v -> Config.transferButtons = v);
			sw("Shift + drag", "Hold Shift and the left mouse button and move over slots to shift-click them all. Off when Mouse Tweaks is installed.", () -> Config.shiftDrag, v -> Config.shiftDrag = v);

			sw("Shulker box preview", "Show the contents of shulker boxes as a grid when you hover them.", () -> Config.shulkerPreview, v -> Config.shulkerPreview = v);
			sw("Fast crafting", "Ctrl + click a recipe in the recipe book to craft it at once (Ctrl + Shift: as many as possible).", () -> Config.fastRecipe, v -> Config.fastRecipe = v);
			sw("Bulk crafting", "Ctrl + Shift + Alt + click a recipe: crafts it again and again until no ingredients are left or the inventory is full.", () -> Config.bulkCraft, v -> Config.bulkCraft = v);
			sw("Compress button", "Button in crafting tables: crafts nuggets, ingots, redstone, wheat ... into their blocks.", () -> Config.compress, v -> Config.compress = v);
			sw("Auto compress", "Compresses by itself when you open a crafting table with a (nearly) full inventory.", () -> Config.compressAuto, v -> Config.compressAuto = v);
			sw("Nearby containers", "Opens remembered containers in reach by itself to store (key \"" + PoxInventoryClient.keyName(PoxInventoryClient.nearbyKey) + "\") or fetch items (storage window, collection list). Servers see the containers being opened quickly.", () -> Config.nearbyChests, v -> Config.nearbyChests = v);
			sw("Stack totals", "Small number on stacks: how many of this item you carry in total.", () -> Config.stackTotals, v -> Config.stackTotals = v);
			sw("Auto-store rules", "Containers with rules (container settings) take matching items when opened.", () -> Config.autoStore, v -> Config.autoStore = v);
		}));
		sections.add(new Sec("Junk", () -> {
			sw("Drop junk", "Picked up junk items are dropped again. Lock a slot to keep some.", () -> Config.junkEnabled, v -> Config.junkEnabled = v);
			dev.pox.inventory.ui.TextBox junk = row(new dev.pox.inventory.ui.TextBox(this, Config.junkItems, 2000), 14);
			junk.tip("Junk items: IDs separated by commas, * as wildcard, @mod");
			junk.onChange(t -> {
				Config.junkItems = t;
				Config.save();
			});
		}));
		sections.add(new Sec("Slot assignments", () -> {
			sw("Stock warnings", "Pop-up when an assigned slot runs low (a quarter of its target or empty).", () -> Config.stockWarnings, v -> Config.stockWarnings = v);
			row(new Button("Remove all assignments in this world", () -> openPopup(Dialogs.confirm("Remove assignments", "All slot assignments of this world will be removed.", null, "Remove", SlotPlan::clearWorld))).style(Button.Style.DANGER), ROW);
		}));
		sections.add(new Sec("Tool protection", () -> {
			sw("Protect worn tools", "Tools and weapons with little durability left cannot be used. Hold Alt to use them anyway.", () -> Config.toolGuard, v -> Config.toolGuard = v);
			Slider tg = row(new Slider("Protect below", 1, 50, 1, () -> Config.toolGuardPercent, v -> Config.toolGuardPercent = (int) Math.round(v)), 14);
			tg.fmt(v -> (int) Math.round(v) + " %");
			tg.onRelease = Config::save;
			sw("Durability in %", "Percentage on damaged items in inventories.", () -> Config.durabilityPercent, v -> Config.durabilityPercent = v);
			sw("Allow talking to NPCs", "Right click on villagers, traders and server NPCs still works with a protected item. Using shears, flint and steel or a brush on mobs stays blocked.", () -> Config.toolGuardEntities, v -> Config.toolGuardEntities = v);
			sw("Warning sound", "Sound when a tool becomes protected or is blocked.", () -> Config.toolGuardSound, v -> Config.toolGuardSound = v);
		}));
		sections.add(new Sec("Farming", () -> {
			sw("Ripe crops", "Ripe plants around you get a green frame on top, a small box counts them (also plants from other mods).", () -> Config.ripeCrops, v -> Config.ripeCrops = v);
			Slider cr = row(new Slider("Crop range", 4, 48, 1, () -> Config.ripeCropsRadius, v -> Config.ripeCropsRadius = (int) Math.round(v)), 14);
			cr.fmt(v -> (int) Math.round(v) + " blocks");
			cr.onRelease = Config::save;
		}));
		sections.add(new Sec("Sorting", () -> {
			sw("Middle-click sorting", "Middle click on an empty slot or the border of an inventory sorts it.", () -> Config.sortEnabled, v -> Config.sortEnabled = v);
			choice("Sort by", "Order of the items after sorting.", Config.SORT_ORDERS, () -> Config.sortOrder, v -> Config.sortOrder = v);
			sw("Include hotbar", "Also sort the hotbar when sorting your own inventory.", () -> Config.sortHotbar, v -> Config.sortHotbar = v);
			Slider delay = row(new Slider("Click delay", 0, 250, 5, () -> Config.sortDelay, v -> Config.sortDelay = (int) Math.round(v)), 14);
			delay.fmt(v -> (int) Math.round(v) == 0 ? "instant" : (int) Math.round(v) + " ms");
			delay.tip("Pause between the clicks of a sort.\nRaise it if a server kicks you for clicking too fast.");
			delay.onRelease = Config::save;
		}));
		sections.add(new Sec("Storage memory", () -> {
			sw("Remember containers", "Save the contents of chests, barrels, shulker boxes and ender chests you open.", () -> Config.storageEnabled, v -> Config.storageEnabled = v);
			sw("Look inside shulker boxes", "Also remember items inside shulker boxes stored in containers.", () -> Config.storageShulkers, v -> Config.storageShulkers = v);
			sw("Unmark taken items", "Marked items you take out of a container lose their mark (and the container its marker) when no other container holds them.", () -> Config.autoUnmark, v -> Config.autoUnmark = v);
			sw("Container preview", "Shows what is inside a remembered container while you look at it.", () -> Config.lookPreview, v -> Config.lookPreview = v);
			sw("Item notes", "Own notes on items (key \"" + PoxInventoryClient.keyName(PoxInventoryClient.noteKey) + "\" over an item): in the tooltip and found by the search.", () -> Config.itemNotes, v -> Config.itemNotes = v);
			sw("Type to search", "In the storage window, typing anywhere writes into the search field. Off: click the field first.", () -> Config.typeToSearch, v -> Config.typeToSearch = v);
			sw("Mark through walls", "Found containers are visible through blocks.", () -> Config.markThroughWalls, v -> Config.markThroughWalls = v);
			Slider secs = row(new Slider("Mark duration", 5, 300, 5, () -> Config.markSeconds, v -> Config.markSeconds = (int) Math.round(v)), 14);
			secs.fmt(v -> (int) Math.round(v) + " s");
			secs.onRelease = Config::save;
			sw("Marker on the HUD", "Name and distance on the marked container, arrow at the screen edge when it is off screen.", () -> Config.markHud, v -> Config.markHud = v);
			sw("Glowing box in the world", "Coloured box around the container. Can be invisible with some shader packs.", () -> Config.markBox, v -> Config.markBox = v);
			sw("Particles", "Coloured particles along the edges of the marked container.", () -> Config.markParticles, v -> Config.markParticles = v);
			sw("Changes since last visit", "Panel next to a container: what was added or taken since you last opened it.", () -> Config.chestHistory, v -> Config.chestHistory = v);
			sw("Item history", "Record where items were seen, stored and taken (History in the storage window).", () -> Config.traceEnabled, v -> Config.traceEnabled = v);
			sw("Remember trades", "Save the offers of villagers you trade with (Trades tab).", () -> Config.tradesEnabled, v -> Config.tradesEnabled = v);
			sw("Forget broken containers", "Remove containers from the memory when their block is gone.", () -> Config.autoForget, v -> Config.autoForget = v);
			row(new Button("Forget all containers of this world", () -> openPopup(Dialogs.confirm("Forget all", "All remembered container contents of this world will be deleted.",
				null, "Forget", StorageMemory::forgetAll))).style(Button.Style.DANGER), ROW);
		}));
		sections.add(new Sec("Item pickups", () -> {
			sw("Pickup pop-ups", "Show a small pop-up for items that arrive in your inventory.", () -> Config.popups, v -> Config.popups = v);
			choice("Pop-up place", "Where the icon strip starts (2 rows of 5 items; the 11th item goes onto the first cell again). With a HUD editor (\"Move HUD\") it can be moved anywhere.", Config.POPUP_PLACES, () -> Config.popupPlace, v -> Config.popupPlace = v);
			sw("Pop-up animations", "Fade in / out, white flash on new items, older items darken slowly.", () -> Config.popupAnimations, v -> Config.popupAnimations = v);
			Slider pd = row(new Slider("Pop-up duration", 1, 15, 1, () -> Config.popupSeconds, v -> Config.popupSeconds = (int) Math.round(v)), 14);
			pd.fmt(v -> (int) Math.round(v) + " s");
			pd.onRelease = Config::save;
			sw("Slots in pop-ups", "Show \"-1 slot\" when an item takes a new inventory slot.", () -> Config.slotPopups, v -> Config.slotPopups = v);
			sw("Rare finds", "Golden pop-up and a sound for rare items.", () -> Config.rarePopups, v -> Config.rarePopups = v);
			sw("Enchanted items are rare", "Every enchanted item counts as a rare find.", () -> Config.rareEnchanted, v -> Config.rareEnchanted = v);
			dev.pox.inventory.ui.TextBox rare = row(new dev.pox.inventory.ui.TextBox(this, Config.rareItems, 2000), 14);
			rare.tip("Rare items: item IDs separated by commas, e.g. minecraft:diamond, elytra");
			rare.onChange(s -> {
				Config.rareItems = s;
				Config.save();
			});
			sw("Lost items", "Red pop-up when items break, are lost on death or vanish without your action.", () -> Config.lossPopups, v -> Config.lossPopups = v);
			sw("Inventory full warning", "Pop-up and sound when your inventory becomes full.", () -> Config.fullWarning, v -> Config.fullWarning = v);
			sw("Ignore items from containers", "No pop-up for items you take out of chests, furnaces, crafting tables ...", () -> Config.popupIgnoreContainers, v -> Config.popupIgnoreContainers = v);
		}));
		sections.add(new Sec("Interface", () -> {
			sw("Tooltips", "Show tooltips on buttons and settings.", () -> Config.tooltips, v -> Config.tooltips = v);
			sw("Sounds", "Click sound on buttons.", () -> Config.sounds, v -> Config.sounds = v);
			sw("Hover sounds", "Very quiet tick when the mouse moves over a button.", () -> Config.hoverSounds, v -> Config.hoverSounds = v);
		}));
		layoutSections();
		root.add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(width / 2 - 40, height - 8 - 18, 80, 18);
	}

	/** Opaque panel behind the settings column, so the text stays readable over the game (clear backdrop). */
	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		int px = panelX - 6, pw = panelW + 14, py = viewTop - 2, ph = height - 4 - py;
		Gfx.fill(g, px - 1, py - 1, pw + 2, ph + 2, Theme.PANEL_BORDER);
		Gfx.fill(g, px, py, pw, ph, Theme.PANEL);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		int viewH = viewBottom - viewTop;
		if (contentH > viewH) {
			int barH = Math.max(10, viewH * viewH / contentH);
			int barY = viewTop + (int) ((viewH - barH) * (scroll / (double) Math.max(1, contentH - viewH)));
			Gfx.fill(g, panelX + panelW + 3, barY, 2, barH, Theme.LINE_A);
		}
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (!hasPopup()) {
			int max = Math.max(0, contentH - (viewBottom - viewTop));
			int ns = (int) Math.max(0, Math.min(max, scroll - vertical * 20));
			if (ns != scroll) {
				scroll = ns;
				rebuild();
				return true;
			}
		}
		return super.mouseScrolled(mx, my, horizontal, vertical);
	}

	@Override
	public void close() {
		Config.save();
		client.setScreen(parent);
	}
}
