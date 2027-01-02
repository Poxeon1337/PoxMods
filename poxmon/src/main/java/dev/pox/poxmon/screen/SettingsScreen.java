package dev.pox.poxmon.screen;

import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Opts;
import dev.pox.poxmon.ui.SettingsView;
import net.minecraft.client.gui.screen.Screen;
import dev.pox.poxmon.Config;
import dev.pox.poxmon.core.PoxHud;

/** PoxMon settings (1.24.0: PoxUI settings window, Stage or Pause menu look); every part can be switched off, changes are saved at once. */
public final class SettingsScreen extends SettingsView {
	public SettingsScreen(Screen parent) {
		super("PoxMon", "poxmon", Icon.GEAR, parent);
	}

	@Override
	protected void save() {
		Config.get().save();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	protected java.util.List<Action> actions() {
		java.util.List<Action> l = new java.util.ArrayList<>();
		l.add(new Action("Window style", Icon.BRUSH, "Window style\nBackground, frame, corners, colours of every PoxMon window",
			() -> openPopup(new dev.pox.poxmon.look.StyleWindow(this))));
		if (PoxHud.editorAvailable()) l.add(new Action("Move HUD", Icon.MOVE, "Move HUD\nMove or resize the battle panels", () -> PoxHud.openEditor(this)));
		return l;
	}

	@Override
	protected void define(Opts o) {
		Config c = Config.get();
		// ---------------------------------------------------------------- PC
		o.cat("PC", Icon.GRID, "PoxMon's own PC and the extras on Cobblemon's PC.");
		o.toggle("PoxMon PC", () -> c.glassPc, v -> c.glassPc = v, true)
			.tip("Opens PoxMon's own PC (big model, big slots, glass look) instead of Cobblemon's; Cobblemon's PC stays one key away [C].");
		o.toggle("Side panel", () -> c.pcPanel, v -> c.pcPanel = v, true)
			.tip("Panel beside Cobblemon's own PC: size, skin, nature, ability, IVs / EVs, egg groups of the hovered Pokemon.");
		o.toggle("Moves window", () -> c.pcMoves, v -> c.pcMoves = v, true).enabledIf(() -> c.pcPanel)
			.tip("Extra window beside the panel with the current moves: type, category, power / accuracy, PP.");
		o.toggle("Panel on the right", () -> c.pcPanelRight, v -> c.pcPanelRight = v, true).enabledIf(() -> c.pcPanel)
			.tip("Off: the panel sits left of the PC.").adv();
		o.toggle("Slot badges", () -> c.pcBadges, v -> c.pcBadges = v, true)
			.tip("IV % (top right), size (bottom left), H = hidden ability (bottom right) on every box slot.");
		o.toggle("Clean-up hints", () -> c.cleanupHints, v -> c.cleanupHints = v, true)
			.tip("Marks weaker copies of the same species (only a hint, nothing is released).");
		o.toggle("Marks", () -> c.pcMarks, v -> c.pcMarks = v, true)
			.tip("Your own marks with any name and colour, several per Pokemon (e.g. Raid, Sell, Ranked).")
			.details("Searching a mark's name lights its Pokemon.", "Turn it off if you never mark Pokemon.");
		o.toggle("Sort", () -> c.pcSort, v -> c.pcSort = v, true)
			.tip("Sort button in PoxMon's PC: a range of boxes by name, National Dex, level, IVs, type ... (the Pokemon really move).");
		o.toggle("Move", () -> c.pcMove, v -> c.pcMove = v, true)
			.tip("Move button in PoxMon's PC: Pokemon from chosen boxes into other boxes (all, search hits, shiny or marked ones; they really move).");
		o.toggle("Teams", () -> c.pcTeams, v -> c.pcTeams = v, true).tip("Team button in PoxMon's PC: your teams, Swap with party.");
		o.toggle("Old places", () -> c.pcGhosts, v -> c.pcGhosts = v, true)
			.tip("A grey picture of each party Pokemon at the PC place it came from; click it, or Put back [B], to move it there again.");
		o.toggle("Export button", () -> c.exportButton, v -> c.exportButton = v, true)
			.tip("Export to Excel in PoxMon's PC and in Cobblemon's PC [Ctrl+E]: this box, chosen boxes, the whole PC, party or search hits.")
			.details("The file has an overview, one row per Pokemon with a picture and a sheet per box like the PC.",
				"Files go to the folder poxmon/exports in your game folder.");
		o.slider("Export picture size", 24, 96, 8, () -> c.exportPicPx, v -> c.exportPicPx = (int) Math.round(v), 48)
			.fmt(v -> Math.round(v) + " px").enabledIf(() -> c.exportButton)
			.tip("How big the Pokemon pictures are in the Excel file (bigger = sharper, but a bigger file).");
		o.choice("Sort speed", new String[] {"Safe (1 at a time)", "Fast (4 at once)", "Very fast (8 at once)", "Fastest (16 at once)"},
			() -> c.sortSpeed, v -> c.sortSpeed = v, 1)
			.tip("How many moves are on the way at once while sorting or swapping a team.")
			.details("Safe waits for the server after every Pokemon; the others send several and then wait.",
				"Lower it if the server is slow or kicks you for sending too much; nothing is lost, a refused move is tried again.");
		o.toggle("Highlight bar", () -> c.pcHighlightBar, v -> c.pcHighlightBar = v, true)
			.tip("Buttons above the PC: 6 IVs, hidden ability, size ... Pokemon that do not match fade out.");
		o.button("Move buttons in PC", "Move", () -> {
				dev.pox.poxmon.pc.PcOverlay.editMode = true;
				client.setScreen(null);
				if (client.player != null) client.player.sendMessage(net.minecraft.text.Text.literal(
					"[PoxMon] Open Cobblemon's PC and drag the buttons and the search field where you want them, then press Done."), false);
			}).adv()
			.tip("Place the filter buttons and the search field on Cobblemon's PC yourself (Reset in the PC puts them back).");
		o.button("Reset PC layout", "Reset", () -> dev.pox.poxmon.pc.PcLayout.benchReset()).adv()
			.tip("The PC lays itself out for the window again.");
		// ---------------------------------------------------------------- battle
		// ---------------------------------------------------------------- PC info (1.32.0)
		o.cat("PC info", Icon.LIST, "Which rows the info part of PoxMon's PC shows (most important first).");
		for (String[] row : dev.pox.poxmon.pc.GlassPc.INFO_ROWS) {
			String label = row[0];
			o.toggle(label, () -> !c.pcInfoHidden.contains(label), v -> {
				c.pcInfoHidden.remove(label);
				if (!v) c.pcInfoHidden.add(label);
			}, true).tip(row[1] + "\nOff: not in the PC's info part (also not in its tooltip).");
		}
		o.cat("Battle", Icon.BOLT, "Panels and hints during battles.");
		o.toggle("Move tooltips", () -> c.moveTooltips, v -> c.moveTooltips = v, true)
			.tip("Power, accuracy, PP, priority, effectiveness and damage range when you point at a move.");
		o.toggle("Opponent panel", () -> c.opponentPanel, v -> c.opponentPanel = v, true).tip("Types, what hits it hard, possible abilities, speed.");
		o.toggle("Stat changes panel", () -> c.statPanel, v -> c.statPanel = v, true).tip("Stat stages of both active Pokemon.");
		o.toggle("Damage panel", () -> c.damagePanel, v -> c.damagePanel = v, true)
			.tip("Damage of your moves on the opponent (% and KO) and what its types do to you; also a key in Controls.");
		o.toggle("Switch preview", () -> c.switchPreview, v -> c.switchPreview = v, true)
			.tip("On Cobblemon's switch screen: how each party Pokemon fares against the opponent.");
		o.toggle("Best move mark", () -> c.bestMove, v -> c.bestMove = v, true)
			.tip("Marks the move that does the most damage (on average, with its accuracy) on the move buttons.");
		o.toggle("Battle engine numbers", () -> c.battleEngine, v -> c.battleEngine = v, true)
			.tip("With PoxBattle installed: damage and speed from its battle engine. Without it, PoxMon's own estimate.")
			.details("PoxBattle's engine knows abilities, items, boosts and every move's own rules.", "Turn it off to compare with PoxMon's own estimate.").adv();
		o.toggle("Catch rate panel", () -> c.catchPanel, v -> c.catchPanel = v, true).tip("Chance per ball in wild battles.");
		o.toggle("Tera raid helper", () -> c.raidPanel, v -> c.raidPanel = v, true)
			.tip("Which round to play against the boss (normal / acid / stat reset) and this turn's moves; your line is highlighted.");
		o.toggle("Raid helper in every wild battle", () -> c.raidAlways, v -> c.raidAlways = v, false).enabledIf(() -> c.raidPanel)
			.tip("Off: only when your active Pokemon is part of the strat.").adv();
		o.button("Raid strats", "Edit", () -> client.setScreen(new RaidStratScreen(this)))
			.tip("Rounds, turns and boss lists; paste a strat from the clipboard.");
		// ---------------------------------------------------------------- over time
		o.cat("Over time", Icon.CLOCK, "Ratings, counters and alerts while you play.");
		o.toggle("Rate new Pokemon", () -> c.catchRating, v -> c.catchRating = v, true)
			.tip("Short note when a caught or hatched Pokemon arrives: perfect IVs, size, hidden ability, skin, shiny.");
		o.toggle("Shiny counter", () -> c.counterPanel, v -> c.counterPanel = v, true).tip("Wild encounters, catches and eggs since the last shiny (per server).");
		o.toggle("EV panel", () -> c.evPanel, v -> c.evPanel = v, true)
			.tip("EVs of your first party Pokemon, what the last fight gave and the ranked spread as goal.");
		o.toggle("Wonder Trade timer", () -> c.wtTimer, v -> c.wtTimer = v, true)
			.tip("Time until your next Wonder Trade on the HUD; starts when the server says you traded.")
			.details("When /wt says \"You are on cooldown for N minutes\", the timer sets itself right.",
				"The time keeps running while the game is closed (per server).");
		o.slider("Wonder Trade wait", 1, 30, 0.5, () -> c.wtCooldownSec / 60.0, v -> c.wtCooldownSec = (int) Math.round(v * 60), 15)
			.fmt(v -> dev.pox.poxmon.track.WonderTrade.clock(Math.round(v * 60) * 1000L) + " min").enabledIf(() -> c.wtTimer)
			.tip("How long the server makes you wait between two Wonder Trades (it depends on your rank, e.g. 7:30 with a supporter rank).");
		o.toggle("Wonder Trade ready sound", () -> c.wtSound, v -> c.wtSound = v, true).enabledIf(() -> c.wtTimer)
			.tip("A short chime when you can trade again.");
		o.toggle("Show when ready", () -> c.wtShowReady, v -> c.wtShowReady = v, true).enabledIf(() -> c.wtTimer)
			.tip("Off: the panel only shows while you have to wait.").adv();
		o.toggle("Wonder Trade pool list", () -> c.wtPool, v -> c.wtPool = v, true)
			.tip("Keeps a list of the shiny, legendary and mythical Pokemon in the Wonder Trade pool, from the server's lines.")
			.details("The server writes a line only for those. The window also has a search and a history of",
				"everything put in and taken out. Open it with the key \"Open the Wonder Trade list\" (Controls, PoxMon) or here.");
		o.slider("Pool: maybe gone after", 15, 240, 15, () -> c.wtUnsureMin, v -> c.wtUnsureMin = (int) Math.round(v), 60)
			.fmt(v -> Math.round(v) + " min").enabledIf(() -> c.wtPool)
			.tip("Pokemon in the pool for longer than this are listed apart as \"maybe gone\": the server takes some out without a line.");
		o.button("Wonder Trade list", "Open", () -> client.setScreen(new WonderTradeScreen(this)))
			.tip("What lies in the Wonder Trade pool (picture, name, sender, how long), a search and the history.");
		o.toggle("Spawn alert", () -> c.spawnAlert, v -> c.spawnAlert = v, true)
			.tip("A bell and a chat line when a shiny or a Pokemon of your watch list is near (distance, direction, position).");
		o.toggle("Alert for shinies", () -> c.spawnAlertShiny, v -> c.spawnAlertShiny = v, true).enabledIf(() -> c.spawnAlert).tip("Off: only the watch list.");
		o.toggle("Alert sound", () -> c.spawnAlertSound, v -> c.spawnAlertSound = v, true).enabledIf(() -> c.spawnAlert).tip("The quiet bell.");
		o.button("Watch list (" + c.watchList.size() + ")", "Edit", () -> {
				SpeciesPicker sp = new SpeciesPicker(this, "Watch list", c.watchList::contains, e -> {
					if (c.watchList.contains(e.id())) c.watchList.remove(e.id());
					else c.watchList.add(e.id());
					c.save();
				});
				sp.onClosed = this::rebuild;
				openPopup(sp);
			}).tip("Pokemon that give a spawn alert; search and click to add or remove.");
		// ---------------------------------------------------------------- GTS
		o.cat("GTS", Icon.SERVER, "PoxMon's window in place of the server's GTS.");
		o.toggle("PoxMon GTS", () -> c.glassGts, v -> c.glassGts = v, true)
			.tip("PoxMon's window in place of the server's GTS: turnable Pokemon, IVs and EVs, your own background.");
		o.toggle("Remember search", () -> c.gtsRemember, v -> c.gtsRemember = v, true).tip("Opens the GTS with your last search, filters and sort.");
		o.toggle("Server's screen draws too", () -> c.gtsServerDraws, v -> c.gtsServerDraws = v, false).adv()
			.tip("Off (faster): the server's own GTS screen under PoxMon's window does not draw at all.\nOn: it draws every frame and PoxMon paints over it, as before 1.32.2. Only turn it on if something is missing.");
		o.button("Background", dev.pox.poxmon.gts.Backgrounds.label().equals("None") ? "No background" : dev.pox.poxmon.gts.Backgrounds.label(), () -> {
				dev.pox.poxmon.gts.Backgrounds.next();
				rebuild();
			})
			.tip("Your own picture behind the GTS (PNG or GIF files in config/poxmon/backgrounds; GIFs play). Click: next picture.");
		o.button("Background folder", "Open", dev.pox.poxmon.gts.Backgrounds::openFolder)
			.tip("Put PNG or GIF pictures here, then pick one with the button above.");
		o.slider("Background opacity", 0, 100, 5, () -> c.gtsBackgroundOpacity, v -> c.gtsBackgroundOpacity = (int) Math.round(v), 100)
			.fmt(v -> Math.round(v) + " %").tip("Lower it to see the world behind the GTS; the panels stay darkened.");
		// ---------------------------------------------------------------- research
		o.cat("Research", Icon.GLOBE, "Pokedex research and the pinned Pokemon on the HUD.");
		o.toggle("Research HUD", () -> c.researchHud, v -> c.researchHud = v, true).tip("Pinned Pokemon with their research tasks on the HUD.");
		o.choice("HUD style", new String[] {"List", "Compact", "One"}, () -> c.researchStyle, v -> c.researchStyle = v, 0).enabledIf(() -> c.researchHud)
			.tip("List: each Pokemon opens and closes (click it while the chat is open). Compact: only names and research %. One: one Pokemon with all its tasks.");
		o.toggle("Hide done tasks", () -> c.researchHideDone, v -> c.researchHideDone = v, false).tip("A task that is done lights up green for a moment, then hides.");
		o.toggle("Unpin at 100%", () -> c.researchUnpinDone, v -> c.researchUnpinDone = v, false).tip("A Pokemon leaves the HUD when all its research is done.");
		o.button("Research", "Open", () -> client.setScreen(new ResearchScreen(this)))
			.tip("Pokedexes with research %, pin Pokemon to the HUD (also a key in Controls).");
		// ---------------------------------------------------------------- interface
		o.interfaceCat(() -> c.tooltips, v -> c.tooltips = v, () -> c.uiSounds, v -> c.uiSounds = v, () -> c.hoverSounds, v -> c.hoverSounds = v);
	}
}
