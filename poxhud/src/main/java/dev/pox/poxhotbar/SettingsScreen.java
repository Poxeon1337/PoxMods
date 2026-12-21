package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Button;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Icon;
import dev.pox.poxhotbar.ui.Opts;
import dev.pox.poxhotbar.ui.SettingsView;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** PoxHud settings (2.15.0: PoxUI settings window, Stage or Pause menu look; the hotbar is the live preview). */
public class SettingsScreen extends SettingsView {
	public SettingsScreen(Screen parent) {
		super("PoxHud", "poxhud", Icon.HOTBAR, parent);
	}

	@Override
	protected void save() {
		Config.save();
	}

	@Override
	protected List<Action> actions() {
		List<Action> l = new ArrayList<>();
		if (dev.pox.poxhotbar.editor.EditorGuard.ON)
			l.add(new Action("Move HUD", Icon.MOVE, "Move HUD\nMove and scale every HUD element", () -> {
				if (client != null) client.setScreen(new dev.pox.poxhotbar.editor.HudEditorScreen(this));
			}));
		l.add(new Action("To-do list", Icon.LIST, "To-do list\nLists, tasks and item goals of this server", () -> {
			if (client != null) client.setScreen(new dev.pox.poxhotbar.todo.TodoScreen(this));
		}));
		return l;
	}

	/** The hotbar itself for the options that change it. */
	@Override
	protected boolean preview(DrawContext g, Opts.Opt o, int x, int y, int w, int h) {
		String c = o.cat == null ? "" : o.cat.name;
		if (!(c.equals("General") || c.equals("Style") || c.equals("Layout") || c.equals("Stats"))) return false;
		if (client == null || client.player == null) {
			Gfx.textCentered(g, "Join a world to see the preview", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
			return true;
		}
		if (!Config.enabled) {
			Gfx.textCentered(g, "Off - vanilla hotbar in game", x + w / 2, y + h / 2 - 4, Theme.CONFLICT);
			return true;
		}
		float s = Math.min(1f, w / 250f);
		g.getMatrices().push();
		g.getMatrices().translate(x + w / 2f, y + h - 4, 0);
		g.getMatrices().scale(s, s, 1);
		PoxHud.draw(g, client.player, 0, 0, true);
		g.getMatrices().pop();
		return true;
	}

	@Override
	protected void define(Opts o) {
		// ---------------------------------------------------------------- general
		o.cat("General", Icon.GEAR, "PoxHud on or off, sounds and animations, and the look of all Pox settings windows.");
		o.toggle("Hotbar enabled", () -> Config.enabled, v -> Config.enabled = v, true)
			.tip("Replaces the vanilla hotbar with the PoxHud hotbar. Off: the normal Minecraft hotbar is shown.")
			.details("PoxHud draws slots, health, food, armour and experience in its own style.", "Turn it off to go back to the vanilla hotbar for a while.");
		o.toggle("Animations", () -> Config.animations, v -> Config.animations = v, true)
			.tip("Sliding selection, smooth health, damage ghost and pulsing warning.")
			.details("All movement of the hotbar. Off: everything changes at once.", "Turn it off if movement on the HUD is unpleasant.");
		o.toggle("Tooltips", () -> Config.tooltips, v -> Config.tooltips = v, true)
			.tip("Help texts when the mouse rests on a control in PoxHud's windows.")
			.details("Small boxes with an explanation and the key of a control.", "Turn it off once you know the windows.");
		o.toggle("Click sounds", () -> Config.sounds, v -> Config.sounds = v, true)
			.tip("Click sound on buttons.").details("A quiet click when a control is pressed.", "Turn it off if the clicks bother you.");
		o.toggle("Hover sounds", () -> Config.hoverSounds, v -> Config.hoverSounds = v, true)
			.tip("Quiet tick when the mouse moves onto a button.").details("Helps to feel where the mouse is.", "Turn it off if the ticks are too much.");
		o.toggle("HUD editor", () -> Config.editor, v -> Config.editor = v, true)
			.tip("The \"Move HUD\" editor that moves and scales every HUD element. Needs a restart.")
			.details("Other Pox mods open it for their HUD panels too.", "Turn it off only if another mod conflicts with it.").adv();
		lookOptions(o);

		// ---------------------------------------------------------------- style
		o.cat("Style", Icon.BRUSH, "The look of the hotbar: style, health symbol, colours, other styles by place.");
		o.choice("Style", PoxHud.STYLES, () -> Config.style, v -> {
				Config.style = v;
				Config.customDesign = "";
			}, Config.defaultStyle())
			.tip("PoxUI and Minimal are built-in styles; Royal ... Hologram are designed styles with their own slots, bars and health symbol.")
			.details("Each style draws the whole hotbar its own way. Designed styles also bring a health symbol (crown, crystal ...) and can be recoloured under Colours.",
				"Try a few: the preview shows the hotbar as it will look.");
		o.button("HUD Designer", "Open", () -> { if (client != null) client.setScreen(new dev.pox.poxhotbar.design.DesignerScreen(this)); })
			.tip("Own slot shapes, heart, bars and panel backgrounds (also pictures and GIFs).")
			.details("The designer builds a style of your own from parts and pictures.", "When none of the styles is quite right.");
		o.choice("Centre symbol", PoxHud.SYMBOLS, () -> Config.symbol, v -> Config.symbol = v, 0)
			.enabledIf(() -> Config.style < PoxHud.ART_START)
			.tip("Shape of the health display in the middle (PoxUI and Minimal only). Custom: your own picture.")
			.details("Custom uses config/poxhud/symbol.png (a transparent PNG).", "To give the built-in styles your own look.");
		o.choice("Health colour", PoxHud.HP_COLOURS, () -> Config.hpColour, v -> Config.hpColour = v, 0)
			.tip("Colour of the health liquid (Minimal).").details("Only the Minimal style fills the symbol with a liquid.", "Pick the colour you read best.");
		o.custom("Custom picture", (v, c, x, y, w) -> {
			c.add(new Status()).bounds(x, y, w, 12);
			int bw = (w - 4) / 2;
			c.add(new Button("Open folder", SettingsScreen::openFolder).withIcon(Icon.FOLDER).tip("Open folder\nPut symbol.png (transparent PNG) here")).bounds(x, y + 14, bw, 16);
			c.add(new Button("Reload", CustomSymbol::reload).withIcon(Icon.RESET).tip("Reload\nLoad symbol.png again after changing it")).bounds(x + bw + 4, y + 14, w - bw - 4, 16);
			return 30;
		}).adv().tip("Your own picture as centre symbol (Centre symbol: Custom).");
		o.toggle("Armour & food bars", () -> Config.wings, v -> Config.wings = v, true)
			.tip("Armour (left) and food (right) bars above the slots.").details("Two slim bars beside the health symbol.", "Turn them off for a smaller hotbar.");
		o.toggle("Style by place", () -> Config.placeStyles, v -> Config.placeStyles = v, false)
			.tip("Another hotbar style in the Nether, the End or at night in the Overworld.")
			.details("Windows and party tiles set to \"Same as hotbar\" follow the style of the place.", "For a bit of change while playing.");
		o.choice("Nether", placeNames(), () -> placeIndex(Config.styleNether), v -> Config.styleNether = placeId(v), 0)
			.showIf(() -> Config.placeStyles).tip("Style used in the Nether. Normal style: the one chosen above.");
		o.choice("The End", placeNames(), () -> placeIndex(Config.styleEnd), v -> Config.styleEnd = placeId(v), 0)
			.showIf(() -> Config.placeStyles).tip("Style used in the End. Normal style: the one chosen above.");
		o.choice("Night (Overworld)", placeNames(), () -> placeIndex(Config.styleNight), v -> Config.styleNight = placeId(v), 0)
			.showIf(() -> Config.placeStyles).tip("Style used at night in the Overworld. Normal style: the one chosen above.");
		o.choice("Colours for", ArtStyle.NAMES, SettingsScreen::colourTarget, v -> colourTarget = ArtStyle.IDS[v], -1).adv()
			.tip("The designed style whose colours you change below. Each style keeps its own colours.")
			.details("Hue, saturation and brightness are stored per designed style.", "Pick the style first, then move the sliders.");
		o.slider("Hue", -180, 180, 5, () -> Config.colours(targetId())[0], v -> setColour(0, v), 0).adv()
			.fmt(v -> (v > 0 ? "+" : "") + (int) Math.round(v) + "\u00B0")
			.tip("Turns all colours of the style around the colour wheel.").details("+120 makes red green, -120 makes red blue.", "To give a style another colour.");
		o.slider("Saturation", 0, 200, 5, () -> Config.colours(targetId())[1] * 100, v -> setColour(1, v / 100), 100).adv()
			.fmt(v -> (int) Math.round(v) + " %").tip("How strong the colours are. 0 %: grey.").details("Above 100 % the colours get louder.", "Lower it for a calmer hotbar.");
		o.slider("Brightness", 50, 150, 5, () -> Config.colours(targetId())[2] * 100, v -> setColour(2, v / 100), 100).adv()
			.fmt(v -> (int) Math.round(v) + " %").tip("Darker or brighter colours.").details("100 % is the style as designed.", "Lower it in dark rooms, raise it on bright screens.");
		o.toggle("Health symbol too", () -> Config.colours(targetId())[3] != 0, v -> {
				colours()[3] = v ? 1 : 0;
				Recolor.changed();
			}, false).adv()
			.tip("Also recolour the heart (crown, crystal ...). Off: it keeps its own colour.");
		o.button("Reset colours", "Reset", () -> {
				Config.colours.remove(targetId());
				Config.save();
				Recolor.changed();
			}).adv().tip("This style gets its own colours back.");

		// ---------------------------------------------------------------- layout
		o.cat("Layout", Icon.GRID, "What the hotbar shows around the slots, its size and background.");
		o.toggle("Always show offhand slot", () -> Config.offhandAlways, v -> Config.offhandAlways = v, true)
			.tip("Off: the offhand slot only appears when you hold something in it.");
		o.toggle("Slot numbers", () -> Config.slotNumbers, v -> Config.slotNumbers = v, false)
			.tip("Small 1-9 in the corner of each slot.").details("Helps to learn the number keys.", "Turn it on while you get used to the keys.");
		o.toggle("Item name", () -> Config.itemName, v -> Config.itemName = v, true)
			.tip("Name of the held item above the heart after switching items.");
		o.slider("Size", 50, 150, 5, () -> Config.scale * 100, v -> Config.scale = v / 100.0, 100).fmt(v -> (int) Math.round(v) + " %")
			.tip("Size of the whole hotbar.").details("100 % is the normal size of the GUI scale.", "Smaller on small screens, bigger when it is hard to read.");
		o.slider("Background", 0, 100, 5, () -> Config.opacity * 100, v -> Config.opacity = v / 100.0, 85).fmt(v -> (int) Math.round(v) + " %")
			.tip("How solid the panels behind the slots are. 0 %: see-through.");

		// ---------------------------------------------------------------- stats
		o.cat("Stats", Icon.HEART, "Numbers and bars for health, food, armour, air and the warnings.");
		o.toggle("Armour & food numbers", () -> Config.statNumbers, v -> Config.statNumbers = v, true).tip("Armour and hunger as x/20 below the slots.");
		o.toggle("XP bar & level", () -> Config.xpBar, v -> Config.xpBar = v, true).tip("Split experience bar and LVL text.");
		o.toggle("Absorption & effects", () -> Config.effects, v -> Config.effects = v, true)
			.tip("Gold border and +X for absorption; heart colour for poison, wither and freezing; food colour for hunger.");
		o.toggle("Air timer", () -> Config.air, v -> Config.air = v, true).tip("Seconds of air left while under water.");
		o.toggle("Mount health", () -> Config.mount, v -> Config.mount = v, true).tip("Health of the horse, camel ... you ride.");
		o.toggle("Arrow count", () -> Config.ammoCount, v -> Config.ammoCount = v, true).tip("Arrows (rockets) left, in the corner of bow and crossbow slots.");
		o.toggle("Totem frame", () -> Config.totemMark, v -> Config.totemMark = v, true).tip("Gold frame around the offhand slot while it holds a Totem of Undying.");
		o.toggle("Saturation", () -> Config.saturation, v -> Config.saturation = v, true).tip("Bright part in the food bar: the saturation that keeps hunger away.").adv();
		o.toggle("Food preview", () -> Config.foodPreview, v -> Config.foodPreview = v, true).tip("With food in hand: how much it fills (faint part of the bar and +X).").adv();
		o.toggle("Boss bars in style", () -> Config.bossBars, v -> Config.bossBars = v, true)
			.tip("Boss bars with the hotbar style: name on a ribbon, segments in the boss colour.");
		o.toggle("Low health warning", () -> Config.lowHealth, v -> Config.lowHealth = v, true).tip("The heart border pulses red when health is low.")
			.details("A calm red pulse around the health symbol.", "Turn it off if the pulse distracts you.");
		o.slider("Warn below", 10, 50, 5, () -> Config.lowHealthThreshold * 100, v -> Config.lowHealthThreshold = v / 100.0, 30)
			.fmt(v -> (int) Math.round(v) + " %").enabledIf(() -> Config.lowHealth).tip("Health below this part of the maximum counts as low.");
		o.toggle("Health & hunger message", () -> Config.vitalsWarning, v -> Config.vitalsWarning = v, true)
			.tip("A message above the hotbar and a bell, once, when health drops below the warning or food to 6 or less.");

		// ---------------------------------------------------------------- panels
		o.cat("Panels", Icon.LIST, "Effects, clock and durability as panels on the screen (move them with \"Move HUD\").");
		o.toggle("Effects panel", () -> Config.effectsPanel, v -> Config.effectsPanel = v, true).tip("Active effects with time left and a bar.");
		o.toggle("Hide vanilla effect icons", () -> Config.effectsHideVanilla, v -> Config.effectsHideVanilla = v, true)
			.enabledIf(() -> Config.effectsPanel).tip("The small effect icons top right are left out while the panel is on.");
		o.toggle("Effect ending message", () -> Config.effectsWarn, v -> Config.effectsWarn = v, true).tip("A message and a soft sound once when an effect has 10 seconds left.");
		o.toggle("Clock", () -> Config.clock, v -> Config.clock = v, true).tip("Real time of your computer as a panel. Seconds and date: switch in \"Move HUD\".");
		o.toggle("24-hour clock", () -> Config.clock24, v -> Config.clock24 = v, true).enabledIf(() -> Config.clock).tip("Off: 12-hour clock with AM / PM.");
		o.toggle("Armour gauge", () -> Config.armorGauge, v -> Config.armorGauge = v, true).tip("4 small bars left of the offhand slot: helmet, chestplate, leggings, boots.");
		o.toggle("Held item durability", () -> Config.heldDurability, v -> Config.heldDurability = v, true).tip("Remaining uses next to the item name.");
		o.toggle("Durability panel", () -> Config.durabilityPanel, v -> Config.durabilityPanel = v, true)
			.tip("Panel with the held tools: bar, % and uses left. With PoxInventory also where its tool protection starts.");
		o.toggle("Armour in the panel", () -> Config.durabilityArmor, v -> Config.durabilityArmor = v, false)
			.enabledIf(() -> Config.durabilityPanel).tip("Also list helmet, chestplate, leggings and boots.");
		o.choice("Panel corner", new String[] {"Top left", "Top right", "Bottom left", "Bottom right"}, () -> Config.durabilityCorner,
				v -> Config.durabilityCorner = v, 0).enabledIf(() -> Config.durabilityPanel).adv()
			.tip("Where the durability panel sits until you move it.");

		// ---------------------------------------------------------------- to-do
		o.cat("To-do list", Icon.CHECK, "Your lists, tasks and item goals as a checklist on the screen.");
		o.button("To-do list", "Open", () -> { if (client != null) client.setScreen(new dev.pox.poxhotbar.todo.TodoScreen(this)); })
			.tip("Lists, tasks and item goals of this server.");
		o.toggle("To-do list on the HUD", () -> Config.todoHud, v -> Config.todoHud = v, true)
			.tip("Your lists as a checklist on the screen. Per list: \"On HUD\" in the to-do window.");
		o.toggle("Ingredients on the HUD", () -> Config.todoIngredients, v -> Config.todoIngredients = v, true).tip("Lines below an item goal with what is still missing.");
		o.toggle("Count chest contents", () -> Config.todoChests, v -> {
				Config.todoChests = v;
				dev.pox.poxhotbar.todo.Counts.invalidate();
			}, true).tip("Also count what PoxInventory remembers in your chests (needs PoxInventory).");
		o.toggle("Lists of other Pox mods", () -> Config.todoOtherMods, v -> Config.todoOtherMods = v, true)
			.tip("Show lists other Pox mods offer, e.g. PoxShapes projects with their materials.");
		o.toggle("Hide finished tasks", () -> Config.todoHideDone, v -> Config.todoHideDone = v, false).tip("Ticked tasks are left out on the HUD.");
		o.toggle("Goal message", () -> Config.todoNotify, v -> Config.todoNotify = v, true).tip("A message and a sound when an item goal is reached.");
		o.slider("HUD lines", 3, 40, 1, () -> Config.todoLines, v -> Config.todoLines = (int) Math.round(v), 14).adv()
			.tip("At most this many lines of the list on the HUD.");

		// ---------------------------------------------------------------- windows
		o.cat("Windows", Icon.CUBE, "Chests, furnaces, the inventory and every other vanilla container window.");
		String[] winNames = new String[PoxHud.STYLES.length + 2];
		winNames[0] = "Off";
		winNames[1] = "Same as hotbar";
		System.arraycopy(PoxHud.STYLES, 0, winNames, 2, PoxHud.STYLES.length);
		o.choice("Window style", winNames, SettingsScreen::windowIndex,
				v -> Config.screenStyle = v == 0 ? "off" : v == 1 ? "hotbar" : PoxHud.STYLE_IDS[v - 2], 1)
			.tip("Design of chests, furnaces, the inventory and every other vanilla container window. Screens of other mods stay as they are.");
		o.toggle("Window emblem", () -> Config.screenEmblem, v -> Config.screenEmblem = v, true)
			.tip("The style's symbol on top of the window (designed styles only).");

		// ---------------------------------------------------------------- cobblemon
		if (dev.pox.poxhotbar.party.Cobble.LOADED) {
			o.cat("Cobblemon", Icon.STAR, "Your Pokemon party as tiles in the hotbar style.");
			o.toggle("Cobblemon above other HUD", () -> Config.cobbleOnTop, v -> Config.cobbleOnTop = v, true)
				.tip("Cobblemon's party list, battle overlay and ride controls are drawn on top of the other HUD parts.");
			o.choice("Party HUD", dev.pox.poxhotbar.party.PartyHud.LAYOUT_NAMES, SettingsScreen::partyIndex,
					v -> Config.partyLayout = dev.pox.poxhotbar.party.PartyHud.LAYOUT_IDS[v], 1)
				.tip("Your Pokemon as compact tiles in the hotbar style instead of Cobblemon's list. Move it in \"Move HUD\".");
			String[] partyNames = new String[PoxHud.STYLES.length + 1];
			partyNames[0] = "Same as hotbar";
			System.arraycopy(PoxHud.STYLES, 0, partyNames, 1, PoxHud.STYLES.length);
			o.choice("Party style", partyNames, SettingsScreen::partyStyleIndex,
					v -> Config.partyStyle = v == 0 ? "hotbar" : PoxHud.STYLE_IDS[v - 1], 0).tip("Design of the party tiles.");
			o.toggle("EXP bar on every tile", () -> Config.partyXp, v -> Config.partyXp = v, true).tip("Thin experience bar below the HP bar. Off: only on the first Pokemon.");
			o.toggle("Type colours", () -> Config.partyTypes, v -> Config.partyTypes = v, true).tip("Small marks in the colours of the Pokemon's types on the portrait.");
			o.toggle("Held item", () -> Config.partyHeld, v -> Config.partyHeld = v, true).tip("The held item in the corner of the portrait.");
		}
	}

	private static String[] placeNames() {
		String[] names = new String[PoxHud.STYLES.length + 1];
		names[0] = "Normal style";
		System.arraycopy(PoxHud.STYLES, 0, names, 1, PoxHud.STYLES.length);
		return names;
	}

	private static int placeIndex(String s) {
		for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(s)) return k + 1;
		return 0;
	}

	private static String placeId(int v) {
		return v == 0 ? "same" : PoxHud.STYLE_IDS[v - 1];
	}

	private static void setColour(int k, double nv) {
		if (colours()[k] != nv) {
			colours()[k] = nv;
			Recolor.changed();
		}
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

	private static int windowIndex() {
		String s = Config.screenStyle;
		if (s == null || s.equals("off")) return 0;
		if (s.equals("hotbar")) return 1;
		for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(s)) return k + 2;
		return 1;
	}

}
