package dev.pox.poxmon.screen;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Slider;
import dev.pox.poxmon.ui.Panel;
import dev.pox.poxmon.ui.Switch;
import net.minecraft.client.gui.screen.Screen;
import dev.pox.poxmon.core.PoxHud;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** PoxMon settings: every part can be switched off; changes are saved at once. */
public final class SettingsScreen extends Base {
	private static final int ROW = 16;
	private int scroll, contentH;

	public SettingsScreen(Screen parent) {
		super(parent, Icon.GEAR, "Settings");
	}

	@Override
	protected void build() {
		titleBar();
		Config c = Config.get();
		int top = TITLE_H + 8, bottom = height - STATUS_H - 8;
		int cols = width >= 640 ? 3 : width >= 430 ? 2 : 1;
		int colW = Math.min(260, (width - 16 - (cols - 1) * 8) / cols);
		int left = (width - cols * colW - (cols - 1) * 8) / 2;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - (bottom - top))));
		int[] ys = new int[cols];
		for (int i = 0; i < cols; i++) ys[i] = top - scroll;
		int[] col = {0};

		Section s = new Section("PC", left, colW, cols, ys, col);
		s.sw("PoxMon PC", () -> c.glassPc, v -> c.glassPc = v, "Opens PoxMon's own PC (big model, big slots, glass look)\ninstead of Cobblemon's; Cobblemon's PC stays one key away [C]");
		s.sw("Side panel", () -> c.pcPanel, v -> c.pcPanel = v, "Panel beside Cobblemon's own PC: size, skin, nature, ability,\nIVs / EVs, egg groups of the hovered Pokemon");
		s.sw("Moves window", () -> c.pcMoves, v -> c.pcMoves = v, "Extra window beside the panel with the current moves:\ntype, category, power / accuracy, PP");
		s.sw("Panel on the right", () -> c.pcPanelRight, v -> c.pcPanelRight = v, "Off: the panel sits left of the PC");
		s.sw("Slot badges", () -> c.pcBadges, v -> c.pcBadges = v, "IV % (top right), size (bottom left),\nH = hidden ability (bottom right) on every box slot");
		s.sw("Clean-up hints", () -> c.cleanupHints, v -> c.cleanupHints = v, "Marks weaker copies of the same species (only a hint,\nnothing is released)");
		s.sw("Marks", () -> c.pcMarks, v -> c.pcMarks = v, "Your own marks with any name and colour, several per Pokemon\n(e.g. Raid, Sell, Ranked); searching a mark's name lights its Pokemon");
		s.sw("Sort", () -> c.pcSort, v -> c.pcSort = v, "Sort button in PoxMon's PC: a range of boxes by name, National Dex,\nlevel, IVs, type ... (the Pokemon really move)");
		s.sw("Teams", () -> c.pcTeams, v -> c.pcTeams = v, "Team button in PoxMon's PC: your teams, Swap with party");
		s.sw("Highlight bar", () -> c.pcHighlightBar, v -> c.pcHighlightBar = v, "Buttons above the PC: 6 IVs, hidden ability, size ...\nPokemon that do not match fade out");
		root.add(new Button("Move buttons in PC", () -> {
			dev.pox.poxmon.pc.PcOverlay.editMode = true;
			client.setScreen(null);
			if (client.player != null) client.player.sendMessage(net.minecraft.text.Text.literal(
				"[PoxMon] Open Cobblemon's PC and drag the buttons and the search field where you want them, then press Done."), false);
		}).withIcon(Icon.MOVE).tip("Place the filter buttons and the search field on Cobblemon's PC yourself\n(each one on its own; Reset in the PC puts them back)"))
			.bounds(s.x + 8, s.cy + 2, 140, 16);
		s.cy += 22;
		root.add(new Button("Window style", () -> openPopup(new dev.pox.poxmon.look.StyleWindow(this))).withIcon(Icon.BRUSH)
			.tip("Background, frame, corners, colours of every PoxMon window\n(PC layout: the Layout button in the PC, or L)")).bounds(s.x + 8, s.cy + 2, 100, 16);
		root.add(new Button("Reset PC layout", () -> dev.pox.poxmon.pc.PcLayout.benchReset())
			.tip("The PC lays itself out for the window again")).bounds(s.x + 8 + 104, s.cy + 2, 100, 16);
		s.cy += 22;
		s.end();

		s = new Section("Battle", left, colW, cols, ys, col);
		s.sw("Move tooltips", () -> c.moveTooltips, v -> c.moveTooltips = v, "Power, accuracy, PP, priority, effectiveness and\ndamage range when you point at a move");
		s.sw("Opponent panel", () -> c.opponentPanel, v -> c.opponentPanel = v, "Types, what hits it hard, possible abilities, speed");
		s.sw("Stat changes panel", () -> c.statPanel, v -> c.statPanel = v, "Stat stages of both active Pokemon");
		s.sw("Damage panel", () -> c.damagePanel, v -> c.damagePanel = v, "Damage of your moves on the opponent (% and KO) and\nwhat its types do to you; also a key in Controls");
		s.sw("Switch preview", () -> c.switchPreview, v -> c.switchPreview = v, "On Cobblemon's switch screen: how each party Pokemon\nfares against the opponent");
		s.sw("Best move mark", () -> c.bestMove, v -> c.bestMove = v, "Marks the move that does the most damage\n(on average, with its accuracy) on the move buttons");
		s.sw("Battle engine numbers", () -> c.battleEngine, v -> c.battleEngine = v,
			"With PoxBattle installed: damage and speed from its battle engine\n(abilities, items, boosts, every move's own rules).\nWithout it, PoxMon's own estimate");
		s.sw("Catch rate panel", () -> c.catchPanel, v -> c.catchPanel = v, "Chance per ball in wild battles");
		s.sw("Tera raid helper", () -> c.raidPanel, v -> c.raidPanel = v, "Which round to play against the boss (normal / acid / stat reset)\nand this turn's moves; your line is highlighted");
		s.sw("Raid helper in every wild battle", () -> c.raidAlways, v -> c.raidAlways = v, "Off: only when your active Pokemon is part of the strat");
		root.add(new Button("Edit raid strats", () -> client.setScreen(new RaidStratScreen(this))).withIcon(Icon.EDIT)
			.tip("Rounds, turns and boss lists; paste a strat from the clipboard"))
			.bounds(s.x + 8, s.cy + 2, 120, 16);
		s.cy += 22;
		s.end();

		s = new Section("Over time", left, colW, cols, ys, col);
		s.sw("Rate new Pokemon", () -> c.catchRating, v -> c.catchRating = v, "Short note when a caught or hatched Pokemon arrives:\nperfect IVs, size, hidden ability, skin, shiny");
		s.sw("Shiny counter", () -> c.counterPanel, v -> c.counterPanel = v, "Wild encounters, catches and eggs since the last shiny\n(per server)");
		s.sw("EV panel", () -> c.evPanel, v -> c.evPanel = v, "EVs of your first party Pokemon, what the last fight gave\nand the ranked spread as goal");
		s.sw("Spawn alert", () -> c.spawnAlert, v -> c.spawnAlert = v, "A bell and a chat line when a shiny or a Pokemon of your\nwatch list is near (distance, direction, position)");
		s.sw("Alert for shinies", () -> c.spawnAlertShiny, v -> c.spawnAlertShiny = v, "Off: only the watch list");
		s.sw("Alert sound", () -> c.spawnAlertSound, v -> c.spawnAlertSound = v, "The quiet bell");
		root.add(new Button("Watch list (" + c.watchList.size() + ")", () -> {
			SpeciesPicker sp = new SpeciesPicker(this, "Watch list", c.watchList::contains, e -> {
				if (c.watchList.contains(e.id())) c.watchList.remove(e.id());
				else c.watchList.add(e.id());
				c.save();
			});
			sp.onClosed = this::rebuild;
			openPopup(sp);
		}).withIcon(Icon.SEARCH).tip("Pokemon that give a spawn alert; search and click to add or remove"))
			.bounds(s.x + 8, s.cy + 2, 120, 16);
		s.cy += 22;
		s.end();

		s = new Section("GTS", left, colW, cols, ys, col);
		s.sw("PoxMon GTS", () -> c.glassGts, v -> c.glassGts = v, "PoxMon's window in place of the server's GTS:\nturnable Pokemon, IVs and EVs, your own background");
		s.sw("Remember search", () -> c.gtsRemember, v -> c.gtsRemember = v, "Opens the GTS with your last search, filters and sort");
		{
			int bx = s.x + 8, bw = colW - 16;
			// (owner 2026-12-18: on small screens the chosen picture was cut off; 1.17.2): the picture's name gets a row of its
			// own (only the name, the full name in the tip), the folder button the next row
			String bgName = dev.pox.poxmon.gts.Backgrounds.label();
			if (bgName.equals("None")) bgName = "No background";
			root.add(new Button(bgName, () -> {
				dev.pox.poxmon.gts.Backgrounds.next();
				rebuild();
			}).withIcon(Icon.SUN).tip("Background: " + bgName + "\nYour own picture behind the GTS (PNG or GIF files in config/poxmon/backgrounds; GIFs play).\nClick: next picture. Panels keep their dark backing."))
				.bounds(bx, s.cy + 2, bw - 4, 16);
			s.cy += 22;
			root.add(new Button("Open folder", dev.pox.poxmon.gts.Backgrounds::openFolder).withIcon(Icon.FOLDER)
				.tip("Put PNG or GIF pictures here, then pick one with the button above")).bounds(bx, s.cy + 2, bw - 4, 16);
			s.cy += 22;
			Slider op = root.add(new Slider("Background opacity", 0, 100, 5, () -> c.gtsBackgroundOpacity, v -> c.gtsBackgroundOpacity = (int) Math.round(v))
				.fmt(v -> Math.round(v) + "%"));
			op.onRelease = c::save;
			op.tip("Lower it to see the world behind the GTS; the panels stay darkened");
			op.bounds(bx, s.cy + 2, bw - 4, 16);
			s.cy += 22;
		}
		s.end();

		s = new Section("Research", left, colW, cols, ys, col);
		s.sw("Research HUD", () -> c.researchHud, v -> c.researchHud = v, "Pinned Pokemon with their research tasks on the HUD");
		{
			String[] names = {"List", "Compact", "One"};
			String[] tips = {"Each Pokemon opens and closes: click it while the chat is open",
				"Only names and research %", "One Pokemon with all its tasks; click its name in the chat\n(or the key in Controls) for the next one"};
			int bx = s.x + 8, bw = (colW - 16 - 8) / 3;
			for (int i = 0; i < 3; i++) {
				int k = i;
				root.add(new Button(names[i], () -> {
					c.researchStyle = k;
					c.save();
				}).activeWhen(() -> c.researchStyle == k).tip("HUD style: " + tips[i])).bounds(bx + i * (bw + 4), s.cy + 2, bw, 16);
			}
			s.cy += 22;
		}
		s.sw("Hide done tasks", () -> c.researchHideDone, v -> c.researchHideDone = v, "A task that is done lights up green for a moment, then hides");
		s.sw("Unpin at 100%", () -> c.researchUnpinDone, v -> c.researchUnpinDone = v, "A Pokemon leaves the HUD when all its research is done");
		root.add(new Button("Open research", () -> client.setScreen(new ResearchScreen(this))).withIcon(Icon.GLOBE)
			.tip("Pokedexes with research %, pin Pokemon to the HUD\n(also a key in Controls)"))
			.bounds(s.x + 8, s.cy + 2, 120, 16);
		s.cy += 22;
		s.end();

		s = new Section("Interface", left, colW, cols, ys, col);
		s.sw("Tooltips", () -> c.tooltips, v -> c.tooltips = v, null);
		s.sw("Click sounds", () -> c.uiSounds, v -> c.uiSounds = v, null);
		s.sw("Hover sounds", () -> c.hoverSounds, v -> c.hoverSounds = v, null);
		if (PoxHud.editorAvailable()) {
			root.add(new Button("Move HUD", () -> PoxHud.openEditor(this)).withIcon(Icon.MOVE).tip("Move or resize the battle panels"))
				.bounds(s.x + 8, s.cy + 2, 90, 16);
			s.cy += 22;
		}
		s.end();

		int max = 0;
		for (int y : ys) max = Math.max(max, y + scroll - top);
		contentH = max;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (!hasPopup()) {
			scroll -= (int) Math.signum(v) * 20;
			rebuild();
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	@Override
	protected String status() {
		return "Changes are saved immediately";
	}

	/** One panel with switch rows, put into the shortest column. */
	private final class Section {
		final Panel panel;
		final int x, w, y;
		int cy;
		final int[] ys;
		final int colIndex;

		Section(String title, int left, int colW, int cols, int[] ys, int[] col) {
			int best = 0;
			for (int i = 1; i < cols; i++) if (ys[i] < ys[best]) best = i;
			colIndex = best;
			this.ys = ys;
			x = left + best * (colW + 8);
			w = colW;
			y = ys[best];
			cy = y + 22;
			panel = root.add(new Panel(title));
		}

		void sw(String label, BooleanSupplier get, Consumer<Boolean> set, String tip) {
			Switch s = root.add(new Switch(label, get, v -> {
				set.accept(v);
				Config.get().save();
			}));
			if (tip != null) s.desc(tip);
			s.bounds(x + 4, cy, w - 8, ROW);
			cy += ROW;
		}

		void end() {
			cy += 4;
			panel.bounds(x, y, w, cy - y);
			root.children.remove(panel);
			root.children.add(1, panel);
			ys[colIndex] = cy + 8;
		}
	}
}
