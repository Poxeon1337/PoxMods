package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Button;
import dev.pox.poxhotbar.ui.Choice;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Dialogs;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Icon;
import dev.pox.poxhotbar.ui.KScreen;
import dev.pox.poxhotbar.ui.ScrollBox;
import dev.pox.poxhotbar.ui.Slider;
import dev.pox.poxhotbar.ui.Switch;
import dev.pox.poxhotbar.ui.Theme;
import dev.pox.poxhotbar.ui.TitleBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** PoxHud settings: switch rows in CAPS sections, live preview of the hotbar at the bottom. */
public class SettingsScreen extends KScreen {
	private final Screen parent;
	private static final int PREVIEW_H = 100;

	public SettingsScreen(Screen parent) {
		super("PoxHud");
		this.parent = parent;
	}

	private static Switch sw(String label, String desc, BooleanSupplier get, Consumer<Boolean> set) {
		return new Switch(label, get, v -> {
			set.accept(v);
			Config.save();
		}).desc(desc);
	}

	/** Status line of the custom symbol picture. */
	private static class Status extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean ok = CustomSymbol.available();
			Gfx.text(g, Gfx.trim("Custom picture: " + CustomSymbol.status(), w - 8), x + 4, y + 2, ok ? Theme.GOOD : Theme.TEXT_MUTED);
		}
	}

	private static void openFolder() {
		try {
			java.nio.file.Files.createDirectories(CustomSymbol.folder());
			net.minecraft.util.Util.getOperatingSystem().open(CustomSymbol.folder().toFile());
		} catch (Exception ignored) {
		}
	}

	private static int partyIndex() {
		String[] ids = dev.pox.poxhotbar.party.PartyHud.LAYOUT_IDS;
		for (int k = 0; k < ids.length; k++) if (ids[k].equals(Config.partyLayout)) return k;
		return 1;
	}

	private static int partyStyleIndex() {
		String s = Config.partyStyle;
		for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(s)) return k + 1;
		return 0;
	}

	/** designed style whose colours are edited (null: the chosen one, else Royal) */
	private static String colourTarget;

	private static String targetId() {
		if (colourTarget == null) {
			String id = PoxHud.STYLE_IDS[Math.max(0, Math.min(PoxHud.STYLE_IDS.length - 1, Config.style))];
			colourTarget = Config.style >= PoxHud.ART_START ? id : ArtStyle.IDS[0];
		}
		return colourTarget;
	}

	private static int colourTarget() {
		String id = targetId();
		for (int k = 0; k < ArtStyle.IDS.length; k++) if (ArtStyle.IDS[k].equals(id)) return k;
		return 0;
	}

	private static double[] colours() {
		return Config.colours.computeIfAbsent(targetId(), k -> new double[] {0, 1, 1, 0});
	}

	private static Slider colourSlider(String label, double min, double max, double step, int k, java.util.function.DoubleFunction<String> fmt) {
		double f = k == 0 ? 1 : 100;
		Slider s = new Slider(label, min, max, step, () -> Config.colours(targetId())[k] * f, v -> {
			double nv = v / f;
			if (colours()[k] != nv) {
				colours()[k] = nv;
				Recolor.changed();
			}
		}).fmt(fmt::apply);
		s.onRelease = Config::save;
		return s;
	}

	private static Choice placeChoice(String label, java.util.function.Supplier<String> get, Consumer<String> set) {
		String[] names = new String[PoxHud.STYLES.length + 1];
		names[0] = "Normal style";
		System.arraycopy(PoxHud.STYLES, 0, names, 1, PoxHud.STYLES.length);
		return new Choice(label, names, () -> {
			String s = get.get();
			for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(s)) return k + 1;
			return 0;
		}, v -> {
			set.accept(v == 0 ? "same" : PoxHud.STYLE_IDS[v - 1]);
			Config.save();
		}).desc("Style used there.\nNormal style: the one chosen above");
	}

	private static int windowIndex() {
		String s = Config.screenStyle;
		if (s == null || s.equals("off")) return 0;
		if (s.equals("hotbar")) return 1;
		for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(s)) return k + 2;
		return 1;
	}

	private static class Header extends Comp {
		final String text;

		Header(String text) {
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.header(g, text, x + 4, y + 4, w - 4);
		}
	}

	/** Centre panel (everything else stays transparent so the game is visible). */
	private int px0, pw;
	private boolean two;
	private int colW, totalW;

	@Override
	protected void build() {
		two = width >= 440;
		colW = two ? Math.min(260, (width - 16 - 12 - 24) / 2) : Math.min(300, width - 16 - 4);
		totalW = two ? colW * 2 + 12 : colW;
		pw = Math.min(width, Math.max(totalW + 24, 340));
		px0 = (width - pw) / 2;
		int pr = px0 + pw;
		root.add(new TitleBar(Icon.HOTBAR, "PoxHud", "Settings")).bounds(px0, 0, pw, 24);
		root.add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(pr - 8 - 54, 3, 54, 18);
		int tb = pr - 8 - 54 - 4 - 62;
		tb -= 4 + 72;
		root.add(new Button("To-do list", () -> { if (client != null) client.setScreen(new dev.pox.poxhotbar.todo.TodoScreen(this)); })
			.withIcon(Icon.LIST).tip("To-do list\nLists, tasks and item goals of this server")).bounds(tb, 3, 72, 18);
		if (dev.pox.poxhotbar.editor.EditorGuard.ON) {
			tb -= 4 + 72;
			root.add(new Button("Move HUD", () -> { if (client != null) client.setScreen(new dev.pox.poxhotbar.editor.HudEditorScreen(this)); })
				.withIcon(Icon.MOVE).tip("Move HUD\nMove and scale every HUD element")).bounds(tb, 3, 72, 18);
		}
		root.add(new Button("Reset", () -> openPopup(Dialogs.confirm("Reset settings?",
			"All PoxHud settings go back to their defaults.", "This cannot be undone.", "Reset", () -> {
				Config.resetDefaults();
				rebuild();
			}))).withIcon(Icon.RESET).tip("Reset\nSets every option back to its default")).bounds(pr - 8 - 54 - 4 - 62, 3, 62, 18);

		List<Object> colA = new ArrayList<>(), colB = new ArrayList<>();
		colA.add("Style");
		colA.add(new Choice("Style", PoxHud.STYLES, () -> Config.style, v -> { Config.style = v; Config.save(); })
			.desc("PoxUI, Minimal: built-in styles\nRoyal ... Hologram: designed styles with their own\nslots, bars and health symbol.\nClick: next, right click: previous"));
		colA.add(new Choice("Centre symbol", PoxHud.SYMBOLS, () -> Config.symbol, v -> { Config.symbol = v; Config.save(); })
			.desc("Only for PoxUI and Minimal.\nShape of the health display in the middle.\nCustom: your own picture from\nconfig/poxhud/symbol.png"));
		colA.add(new Choice("Health colour", PoxHud.HP_COLOURS, () -> Config.hpColour, v -> { Config.hpColour = v; Config.save(); })
			.desc("Colour of the health liquid (Minimal)"));
		colA.add(new Comp[] {
			new Button("Open folder", () -> openFolder()).withIcon(Icon.FOLDER).tip("Open folder\nPut symbol.png (transparent PNG) here"),
			new Button("Reload", CustomSymbol::reload).withIcon(Icon.RESET).tip("Reload\nLoad symbol.png again after changing it")});
		colA.add(new Status());
		colA.add(sw("Armour & food bars", "Armour (left) and food (right) bars\nabove the slots", () -> Config.wings, v -> Config.wings = v));
		colA.add("Style by place");
		colA.add(sw("Style by place", "Another hotbar style in the Nether, the End\nor at night in the Overworld.\nWindows and party tiles set to \"Same as hotbar\" follow", () -> Config.placeStyles, v -> Config.placeStyles = v));
		colA.add(placeChoice("Nether", () -> Config.styleNether, v -> Config.styleNether = v));
		colA.add(placeChoice("The End", () -> Config.styleEnd, v -> Config.styleEnd = v));
		colA.add(placeChoice("Night (Overworld)", () -> Config.styleNight, v -> Config.styleNight = v));
		colA.add("Colours");
		colA.add(new Choice("Colours for", ArtStyle.NAMES, SettingsScreen::colourTarget, v -> {
			colourTarget = ArtStyle.IDS[v];
			rebuild();
		}).desc("Designed style whose colours you change.\nEach style keeps its own colours"));
		colA.add(colourSlider("Hue", -180, 180, 5, 0, v -> (v > 0 ? "+" : "") + (int) Math.round(v) + "\u00B0"));
		colA.add(colourSlider("Saturation", 0, 200, 5, 1, v -> (int) Math.round(v) + "%"));
		colA.add(colourSlider("Brightness", 50, 150, 5, 2, v -> (int) Math.round(v) + "%"));
		colA.add(sw("Health symbol too", "Also recolour the heart (crown, crystal ...).\nOff: it keeps its own colour", () -> Config.colours(targetId())[3] != 0, v -> {
			colours()[3] = v ? 1 : 0;
			Recolor.changed();
		}));
		colA.add(new Comp[] {new Button("Reset colours", () -> {
			Config.colours.remove(targetId());
			Config.save();
			Recolor.changed();
		}).withIcon(Icon.RESET).tip("Reset colours\nThis style gets its own colours back")});
		colA.add("General");
		colA.add(sw("Hotbar enabled", "Replace the vanilla hotbar.\nOff: the normal Minecraft hotbar is shown", () -> Config.enabled, v -> Config.enabled = v));
		colA.add(sw("Animations", "Sliding selection, smooth health,\ndamage ghost and pulsing warning", () -> Config.animations, v -> Config.animations = v));
		colA.add(sw("Tooltips", "Show tooltips in this screen", () -> Config.tooltips, v -> Config.tooltips = v));
		colA.add(sw("Click sounds", "Click sound on buttons", () -> Config.sounds, v -> Config.sounds = v));
		colA.add(sw("Hover sounds", "Quiet tick when hovering buttons", () -> Config.hoverSounds, v -> Config.hoverSounds = v));
		colA.add("Layout");
		colA.add(sw("Always show offhand slot", "Off: the offhand slot only appears\nwhen you hold something in it", () -> Config.offhandAlways, v -> Config.offhandAlways = v));
		colA.add(sw("Slot numbers", "Small 1-9 in the corner of each slot", () -> Config.slotNumbers, v -> Config.slotNumbers = v));
		colA.add(sw("Item name", "Name of the held item above the heart\nafter switching items", () -> Config.itemName, v -> Config.itemName = v));
		colA.add(slider("Size", 50, 150, 5, () -> Config.scale * 100, v -> Config.scale = v / 100.0, "%"));
		colA.add(slider("Background", 0, 100, 5, () -> Config.opacity * 100, v -> Config.opacity = v / 100.0, "%"));

		colB.add("Windows");
		String[] winNames = new String[PoxHud.STYLES.length + 2];
		winNames[0] = "Off";
		winNames[1] = "Same as hotbar";
		System.arraycopy(PoxHud.STYLES, 0, winNames, 2, PoxHud.STYLES.length);
		colB.add(new Choice("Window style", winNames, SettingsScreen::windowIndex, v -> {
			Config.screenStyle = v == 0 ? "off" : v == 1 ? "hotbar" : PoxHud.STYLE_IDS[v - 2];
			Config.save();
		}).desc("Design of chests, furnaces, the inventory\nand every other vanilla container window.\nScreens of other mods stay as they are"));
		colB.add(sw("Window emblem", "The style's symbol on top of the window\n(designed styles only)", () -> Config.screenEmblem, v -> Config.screenEmblem = v));
		if (dev.pox.poxhotbar.party.Cobble.LOADED) {
			colB.add("Cobblemon party");
			colB.add(new Choice("Party HUD", dev.pox.poxhotbar.party.PartyHud.LAYOUT_NAMES, SettingsScreen::partyIndex, v -> {
				Config.partyLayout = dev.pox.poxhotbar.party.PartyHud.LAYOUT_IDS[v];
				Config.save();
			}).desc("Your Pokemon as compact tiles in the hotbar style\ninstead of Cobblemon's list. Move it in\n\"Move HUD\" (Pokemon party)"));
			String[] partyNames = new String[PoxHud.STYLES.length + 1];
			partyNames[0] = "Same as hotbar";
			System.arraycopy(PoxHud.STYLES, 0, partyNames, 1, PoxHud.STYLES.length);
			colB.add(new Choice("Party style", partyNames, SettingsScreen::partyStyleIndex, v -> {
				Config.partyStyle = v == 0 ? "hotbar" : PoxHud.STYLE_IDS[v - 1];
				Config.save();
			}).desc("Design of the party tiles"));
			colB.add(sw("EXP bar on every tile", "Thin experience bar below the HP bar.\nOff: only on the first Pokemon", () -> Config.partyXp, v -> Config.partyXp = v));
			colB.add(sw("Type colours", "Small marks in the colours of the\nPokemon's types on the portrait", () -> Config.partyTypes, v -> Config.partyTypes = v));
			colB.add(sw("Held item", "The held item in the corner of the portrait", () -> Config.partyHeld, v -> Config.partyHeld = v));
			colB.add("Cobblemon battle");
			colB.add(new Choice("Battle screen", new String[] {"Cobblemon", "Duel", "Versus"}, () -> Config.battleLayout, v -> {
				Config.battleLayout = v;
				Config.save();
			}).desc("Battle screen in the hotbar style.\nDuel: foe top right, you bottom left,\ncommands bottom right.\nVersus: both on a banner at the top,\ncommands in a row at the bottom.\nCobblemon: its own look"));
			colB.add(sw("Details on mouse-over", "Form, ability, HP, moves, speed and\nitem when the mouse is over a Pokemon", () -> Config.battleHover, v -> Config.battleHover = v));
			colB.add(new Comp[] {new Button("Reset battle log", () -> {
				Config.logX = Config.logY = Config.logW = Config.logH = -1;
				Config.save();
			}).withIcon(Icon.RESET).tip("Reset battle log\nBack to its first place and size.\nMove it by its title, size it by the\nbottom right corner, scroll it with the wheel")});
		}
		colB.add("Stats");
		colB.add(sw("Armour & food numbers", "Armour and hunger as x/20 below the slots", () -> Config.statNumbers, v -> Config.statNumbers = v));
		colB.add(sw("XP bar & level", "Split experience bar and LVL text", () -> Config.xpBar, v -> Config.xpBar = v));
		colB.add(sw("Absorption & effects", "Gold border and +X for absorption,\nheart colour for poison, wither and freezing,\nfood icon colour for hunger", () -> Config.effects, v -> Config.effects = v));
		colB.add(sw("Air timer", "Seconds of air left while under water", () -> Config.air, v -> Config.air = v));
		colB.add(sw("Mount health", "Health of the horse, camel ... you ride", () -> Config.mount, v -> Config.mount = v));
		colB.add(sw("Arrow count", "Arrows (rockets) left, in the corner\nof bow and crossbow slots", () -> Config.ammoCount, v -> Config.ammoCount = v));
		colB.add(sw("Totem frame", "Gold frame around the offhand slot\nwhile it holds a Totem of Undying", () -> Config.totemMark, v -> Config.totemMark = v));
		colB.add(sw("Saturation", "Bright part in the food bar: the\nsaturation that keeps hunger away", () -> Config.saturation, v -> Config.saturation = v));
		colB.add(sw("Food preview", "With food in hand: how much it fills\n(faint part of the bar and +X)", () -> Config.foodPreview, v -> Config.foodPreview = v));
		colB.add(sw("Boss bars in style", "Boss bars with the hotbar style: name on a ribbon,\nsegments in the boss colour, style slots as end caps", () -> Config.bossBars, v -> Config.bossBars = v));
		colB.add("Effects & clock");
		colB.add(sw("Effects panel", "Active effects with time left and a bar.\nMovable with \"Move HUD\"", () -> Config.effectsPanel, v -> Config.effectsPanel = v));
		colB.add(sw("Hide vanilla effect icons", "The small effect icons top right\nare left out while the panel is on", () -> Config.effectsHideVanilla, v -> Config.effectsHideVanilla = v));
		colB.add(sw("Effect ending message", "A message and a soft sound once\nwhen an effect has 10 seconds left", () -> Config.effectsWarn, v -> Config.effectsWarn = v));
		colB.add(sw("Clock", "Real time of your computer as a panel.\nSeconds and date: switch in \"Move HUD\"", () -> Config.clock, v -> Config.clock = v));
		colB.add(sw("24-hour clock", "Off: 12-hour clock with AM / PM", () -> Config.clock24, v -> Config.clock24 = v));
		colB.add("Durability");
		colB.add(sw("Armour gauge", "4 small bars left of the offhand slot:\nhelmet, chestplate, leggings, boots", () -> Config.armorGauge, v -> Config.armorGauge = v));
		colB.add(sw("Held item durability", "Remaining uses next to the item name", () -> Config.heldDurability, v -> Config.heldDurability = v));
		colB.add(sw("Durability panel", "Panel with the held tools: bar, % and uses left.\nWith PoxInventory it also shows where its tool protection starts.\nMovable with \"Move HUD\".", () -> Config.durabilityPanel, v -> Config.durabilityPanel = v));
		colB.add(sw("Armour in the panel", "Also list helmet, chestplate, leggings and boots", () -> Config.durabilityArmor, v -> Config.durabilityArmor = v));
		Slider corner = new Slider("Panel corner", 0, 3, 1, () -> Config.durabilityCorner, v -> Config.durabilityCorner = (int) Math.round(v))
			.fmt(v -> new String[] {"Top left", "Top right", "Bottom left", "Bottom right"}[(int) Math.round(v)]);
		corner.onRelease = Config::save;
		colB.add(corner);
		colB.add("To-do list");
		colB.add(sw("To-do list on the HUD", "Your lists as a checklist on the screen.\nPer list: \"On HUD\" in the to-do window.\nMovable with \"Move HUD\"", () -> Config.todoHud, v -> Config.todoHud = v));
		colB.add(sw("Ingredients on the HUD", "Lines below an item goal with what\nis still missing", () -> Config.todoIngredients, v -> Config.todoIngredients = v));
		colB.add(sw("Count chest contents", "Also count what PoxInventory remembers\nin your chests (needs PoxInventory)", () -> Config.todoChests, v -> { Config.todoChests = v; dev.pox.poxhotbar.todo.Counts.invalidate(); }));
		colB.add(sw("Lists of other Pox mods", "Show lists other Pox mods offer,\ne.g. PoxShapes projects with their materials", () -> Config.todoOtherMods, v -> Config.todoOtherMods = v));
		colB.add(sw("Hide finished tasks", "Ticked tasks are left out on the HUD", () -> Config.todoHideDone, v -> Config.todoHideDone = v));
		colB.add(sw("Goal message", "A message and a sound when an\nitem goal is reached", () -> Config.todoNotify, v -> Config.todoNotify = v));
		Slider tl = new Slider("HUD lines", 3, 40, 1, () -> Config.todoLines, v -> Config.todoLines = (int) Math.round(v)).fmt(v -> String.valueOf((int) Math.round(v)));
		tl.onRelease = Config::save;
		colB.add(tl);
		colB.add("Move HUD");
		colB.add(sw("HUD editor", "The \"Move HUD\" editor that moves and scales\nevery HUD element. Needs a restart", () -> Config.editor, v -> Config.editor = v));
		colB.add("Warning");
		colB.add(sw("Low health warning", "Heart border pulses red when health is low", () -> Config.lowHealth, v -> Config.lowHealth = v));
		colB.add(slider("Warn below", 10, 50, 5, () -> Config.lowHealthThreshold * 100, v -> Config.lowHealthThreshold = v / 100.0, "%"));
		colB.add(sw("Health & hunger message", "A message above the hotbar and a bell, once,\nwhen health drops below the warning or food to 6 or less", () -> Config.vitalsWarning, v -> Config.vitalsWarning = v));

		int top = 24 + 8, bottom = height - PREVIEW_H - 8 - 4;
		ScrollBox box = root.add(new ScrollBox());
		box.bounds(px0 + 4, top, pw - 8, Math.max(40, bottom - top));
		int x0 = px0 + (pw - totalW) / 2;
		if (two) {
			layoutColumn(box, colA, x0, top, colW);
			layoutColumn(box, colB, x0 + colW + 12, top, colW);
		} else {
			List<Object> all = new ArrayList<>(colA);
			all.addAll(colB);
			layoutColumn(box, all, x0, top, colW);
		}
		box.contentH += 4;
	}

	private static Slider slider(String label, double min, double max, double step, java.util.function.DoubleSupplier get, java.util.function.DoubleConsumer set, String unit) {
		Slider s = new Slider(label, min, max, step, get, set).fmt(v -> (int) Math.round(v) + unit);
		s.onRelease = Config::save;
		return s;
	}

	private void layoutColumn(ScrollBox box, List<Object> items, int x, int y, int w) {
		boolean first = true;
		for (Object o : items) {
			if (o instanceof String s) {
				if (!first) y += 6;
				box.put(new Header(s).bounds(x, y, w, 16));
				y += 18;
			} else if (o instanceof Slider sl) {
				box.put(sl.bounds(x + 4, y + 1, w - 4, 16));
				y += 20;
			} else if (o instanceof Comp[] row) {
				int bw = (w - 8 - 4 * (row.length - 1)) / row.length;
				for (int i = 0; i < row.length; i++) box.put(row[i].bounds(x + 4 + i * (bw + 4), y + 1, bw, 16));
				y += 20;
			} else if (o instanceof Status st) {
				box.put(st.bounds(x, y, w, 12));
				y += 14;
			} else if (o instanceof Choice ch) {
				box.put(ch.bounds(x, y, w, 18));
				y += 18;
			} else if (o instanceof Comp c) {
				box.put(c.bounds(x, y, w, 18));
				y += 18;
			}
			first = false;
		}
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		int py = height - PREVIEW_H - 8;
		Gfx.box(g, px0 + 4, py, pw - 8, PREVIEW_H, Theme.PANEL, Theme.PANEL_BORDER);
		Gfx.text(g, "PREVIEW", px0 + 12, py + 6, Theme.TEXT_MUTED);
		if (client != null && client.player != null) {
			g.enableScissor(px0 + 5, py + 1, px0 + pw - 5, py + PREVIEW_H - 1);
			// checker-free dark viewport like an editor canvas
			Gfx.fill(g, px0 + 5, py + 16, pw - 10, PREVIEW_H - 17, Theme.INPUT_BG);
			PoxHud.draw(g, client.player, width / 2, py + PREVIEW_H - 3, true);
			g.disableScissor();
		} else {
			Gfx.textCentered(g, "Join a world to see the preview", width / 2, py + PREVIEW_H / 2, Theme.TEXT_MUTED);
		}
		if (!Config.enabled) Gfx.textRight(g, "Disabled - vanilla hotbar in game", px0 + pw - 12, py + 6, Theme.CONFLICT);
	}

	@Override
	protected void paintBackground(DrawContext g) {
		Gfx.fill(g, px0, 0, pw, height, Theme.BG);
		Gfx.fill(g, px0 - 1, 0, 1, height, Theme.PANEL_BORDER);
		Gfx.fill(g, px0 + pw, 0, 1, height, Theme.PANEL_BORDER);
	}

	@Override
	public void close() {
		Config.save();
		if (client != null) client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
