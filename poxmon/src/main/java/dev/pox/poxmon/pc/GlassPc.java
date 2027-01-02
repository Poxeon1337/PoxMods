package dev.pox.poxmon.pc;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.KScreen;
import dev.pox.poxmon.ui.ListView;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import dev.pox.poxmon.look.LayoutEditor;
import dev.pox.poxmon.look.Layouts;
import dev.pox.poxmon.look.St;
import dev.pox.poxmon.pc.PcLayout.Part;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import org.lwjgl.glfw.GLFW;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * PoxMon's own PC (owner's pick 2026-11-30: draft 11, "stage in the glass look"). Replaces Cobblemon's PC screen
 * when it opens normally; Cobblemon's screen stays one key / button away. Left: the stage with the big model and
 * everything about the Pokemon; right: box, search, filters, the big 6 x 5 grid, IVs / EVs and the party. No frame,
 * the world shows through, only the stage and the values lie on darker glass.
 * <p>
 * Moving: click a Pokemon to pick it up and click a place to put it there (swaps when taken), or drag and drop.
 * Shift-click sends it straight to the party / the open box. Right click or Esc puts it back. All moves go through
 * {@link PcStore} (Cobblemon's own packets, one at a time).
 */
public final class GlassPc extends KScreen implements LayoutEditor.Host<Part> {
	// owner 2026-12-01: darker places with frames (empty boxes were hard to read), every text on a dark backing
	static final int SHELL = 0x400E0F12, GLASS = 0xB00E0F12, BACKING = 0xC80E0F12, CELL_EMPTY = 0x8C0E0F12, CELL_FULL = 0xB80E0F12,
		CELL_HOVER = 0xC8272B32, CELL_TARGET = 0xC81B3A6F, FADE = 0xB80E0F12, FRAME = 0x30FFFFFF, BIN_BG = 0x709F2B2B;
	static final int COLS = 6, ROWS = 5;

	/** The open one (for the bench and the key handling); null when closed. */
	public static GlassPc current;
	/** Set while Cobblemon's own PC is opened on purpose, so it is not replaced. */
	static Object classicOpen;

	final Object gui;
	public final PcStore store;
	public int box;

	// layout (GUI px)
	int cell, gap, pcell, stageX, stageY, stageW, stageH, rightX, gridY, gridW, gridH, partyY, ivX, ivW, topY, rightEnd, binX, binW;
	/** ivBlock: the stats column left of the stage (owner's pick 2026-12-01, draft 13); list: the box list right of the grid. */
	boolean ivBlock, list;
	/** partyCol: the party as a column right of the grid with Release under it (1.21.0); else a row under the grid with the bin. */
	boolean partyCol;
	int partyX, partyW, partyRowH, relX, relY, relW, relH;
	/** Sorting or a team swap that is running (real moves, one at a time), or null. */
	MoveQueue queue;
	Button teamButton;
	SortUi.RunPanel runPanel;
	int listX, listY, listW, listH, listScroll;
	static final int ROW = 15, HINT = 12;

	// moving
	public Pos held, pressAt, selected;
	UUID heldId;
	double pressX, pressY;
	boolean dragged;
	String note = "";
	long noteAt;
	Pos hover;

	private final Map<Object, Mon> mons = new IdentityHashMap<>();
	private long monsAt;
	private TextBox search;

	public GlassPc(Object gui, Object pc, Object party, int openOnBox) {
		super("PC");
		this.gui = gui;
		this.store = new PcStore(pc, party);
		this.box = Math.max(0, Math.min(openOnBox, Math.max(0, store.boxes() - 1)));
	}

	/** Called for every opened screen: swaps Cobblemon's normal PC for this one. */
	public static void maybeReplace(MinecraftClient mc, Screen screen) {
		if (!Config.get().glassPc || !R.isInstance(screen, PcOverlay.PCGUI)) return;
		if (PcOverlay.editMode) return; // placing the buttons of Cobblemon's PC: keep that one
		if (classicOpen == screen) return;
		Object conf = R.call(screen, "getConfiguration");
		if (R.call(conf, "getSelectOverride") != null) return; // picking for something else (e.g. a pasture): keep Cobblemon's
		if (dev.pox.poxmon.cobble.Gts.sellFlowActive(screen)) return; // the server picks a Pokemon to sell: keep its PC
		if (!R.b(R.call(conf, "getShowParty"))) return;
		if (!Models.available()) return;
		Object pc = R.call(screen, "getPc"), party = R.call(screen, "getParty");
		if (pc == null || party == null) return;
		int box = R.i(R.call(screen, "getOpenOnBox"), 0);
		mc.setScreen(new GlassPc(screen, pc, party, box));
	}

	// ------------------------------------------------------------------ data

	Mon mon(Object p) {
		if (p == null) return null;
		long now = System.currentTimeMillis();
		if (now - monsAt > 1000) {
			monsAt = now;
			mons.clear();
		}
		return mons.computeIfAbsent(p, Mon::of);
	}

	Mon monAt(Pos p) {
		Mon m = mon(store.at(p));
		if (m != null) { // the snapshot does not know its place; the screen does
			m.box = p.box();
			m.slot = p.slot();
		}
		return m;
	}

	boolean faded(Mon m) {
		if (m == null) return false;
		if (PcSearch.active() && !PcSearch.matches(m)) return true;
		return PcOverlay.active != null && !PcOverlay.active.test(m);
	}

	// ------------------------------------------------------------------ layout

	private boolean hudSaved, hudWas;

	@Override
	protected void build() {
		current = this;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!hudSaved) { // the HUD (hotbar, chat, other panels) would show through the glass
			hudSaved = true;
			hudWas = mc.options.hudHidden;
			mc.options.hudHidden = true;
		}
		EnumMap<Part, int[]> def = defaultRects();
		EnumMap<Part, int[]> own = editor != null ? editor.rects : Layouts.rects(PcLayout.KEY, Part.class, width, height, def);
		rects = own != null ? own : def;
		shownParts = EnumSet.noneOf(Part.class);
		for (Part p : Part.values()) {
			boolean on = editor != null ? !editor.hidden.contains(p) : Layouts.shown(PcLayout.KEY, p.name(), !defHidden.contains(p));
			if (!p.canHide()) on = true;
			if (p == Part.TEAMS && !Config.get().pcTeams) on = false;
			if (on) shownParts.add(p);
		}
		if (own == null && shownParts.contains(Part.TEAMS) && !defHidden.contains(Part.BOXES)) { // the pinned team list under the box list
			int[] b = rects.get(Part.BOXES), t = rects.get(Part.TEAMS);
			b[3] -= t[3] + 4;
		}
		valuesH = editor != null ? editor.turned : PcLayout.valuesHorizontal() || own == null && !ivBlock;
		nested = LayoutEditor.nested(Part.class, rects, this::shown);
		content = LayoutEditor.content(Part.class, rects, nested);
		derive();

		// first, so every other part lies on top of it: the info part's tooltip (1.32.0)
		if (shown(Part.INFO) && editor == null) {
			int[] ir = area(Part.INFO);
			add(new InfoTip()).bounds(ir[0], ir[1], ir[2], ir[3]);
		}

		// box row: < box > hits ... Sort Marks Team Layout; Cobblemon PC and Close on top of the box list when it is there
		int[] tb = rects.get(Part.TOOLBAR);
		topY = tb[1];
		int tx = tb[0], tr = tb[0] + tb[2];
		Button close = new Button(Icon.CLOSE, this::close).tip("Close  [Esc]");
		Button classic = new Button("Cobblemon PC", this::openClassic).withIcon(Icon.EXTERNAL);
		classic.tip("Cobblemon's own PC screen  [C]");
		if (list) {
			add(close).bounds(listX + listW - 18, listY, 18, 18);
			int cw = Math.min(classic.preferredWidth(), listW - 22);
			add(classic).bounds(listX + listW - 18 - 4 - cw, listY, cw, 18);
		}
		teamButton = null;
		nameSpot = null;
		if (shown(Part.TOOLBAR)) {
			add(new Button(Icon.ARROW_LEFT, () -> setBox(box - 1)).tip("Previous box  [Left]")).bounds(tx, topY, 18, 18);
			add(new Button(Icon.ARROW_RIGHT, () -> setBox(box + 1)).tip("Next box  [Right]")).bounds(tx + 120, topY, 18, 18);
			nameSpot = add(new NameSpot()).bounds(tx + 20, topY, 98, 18);
			nameSpot.tip("Rename this box  [F2]");
			if (!list) {
				add(close).bounds(tr - 18, topY, 18, 18);
				Button cl = new Button(Icon.EXTERNAL, this::openClassic).tip("Cobblemon's own PC screen  [C]");
				add(cl).bounds(tr - 18 - 4 - 18, topY, 18, 18);
				tr -= 44;
			}
			Button lay = new Button(Icon.GRID, this::openEditor).tip("Layout: move, resize or hide the parts of this PC,\nand the window style  [L]");
			add(lay).bounds(tr - 18, topY, 18, 18);
			tr -= 22;
			if (Config.get().exportButton) {
				Button ex = new Button(Icon.DOWNLOAD, this::openExport)
					.tip("Export to Excel: this box, chosen boxes, the whole PC,\nthe party or the search hits  [Ctrl+E]");
				add(ex).bounds(tr - 18, topY, 18, 18);
				tr -= 22;
			}
			teamButton = new TeamsUi.Drop(TeamsUi::buttonLabel, this::openTeams).tip("Your teams: point at one to see it, Swap with party, New team ...\nHold a Pokemon over it to put it into a team");
			int tw = Math.max(60, Math.min(124, teamButton.preferredWidth()));
			Button sort = new Button("Sort", this::openSort).withIcon(Icon.LIST).enabledWhen(() -> !queueRunning());
			sort.tip("Sort boxes: name, National Dex, level, IVs, type ...\nThe Pokemon really move");
			Button move = new Button("Move", this::openMove).withIcon(Icon.MOVE).enabledWhen(() -> !queueRunning());
			move.tip("Move Pokemon from chosen boxes into other boxes\n(all of them, the search hits, shiny or marked ones; they really move)");
			Button marks = new Button("Marks", () -> openMarks()).withIcon(Icon.BRUSH);
			marks.tip("Your marks: names, colours, order");
			boolean showMove = Config.get().pcMove;
			boolean small = tr - (tx + 144) - (sort.preferredWidth() + 4 + (showMove ? move.preferredWidth() + 4 : 0) + marks.preferredWidth() + 4 + tw) < 70;
			if (tr - (tx + 142) < 18 + 4 + 18 + 4 + 60) tw = Math.max(30, tr - (tx + 142) - 18 - 4 - 18 - 4); // very narrow: the team name goes first
			if (small) {
				sort = new Button(Icon.LIST, this::openSort).enabledWhen(() -> !queueRunning()).tip("Sort boxes  (the Pokemon really move)");
				move = new Button(Icon.MOVE, this::openMove).enabledWhen(() -> !queueRunning()).tip("Move Pokemon from chosen boxes into others  (they really move)");
				marks = new Button(Icon.BRUSH, () -> openMarks()).tip("Marks: names, colours, order");
			}
			boolean showSort = Config.get().pcSort, showMarks = Config.get().pcMarks, showTeams = Config.get().pcTeams;
			int sw0 = !showSort ? 0 : small ? 18 : sort.preferredWidth(), mw0 = !showMarks ? 0 : small ? 18 : marks.preferredWidth();
			int vw0 = !showMove ? 0 : small ? 18 : move.preferredWidth();
			tw = !showTeams ? 0 : Math.max(30, Math.min(tw, tr - (tx + 142) - sw0 - mw0 - vw0 - (showMove ? 12 : 8) - (small ? 0 : 40)));
			int bx = tr;
			if (showTeams) {
				bx -= tw;
				add(teamButton).bounds(bx, topY, tw, 18);
				bx -= 4;
			} else teamButton = null;
			if (showMarks) {
				bx -= mw0;
				add(marks).bounds(bx, topY, mw0, 18);
				bx -= 4;
			}
			if (showMove) {
				bx -= vw0;
				add(move).bounds(bx, topY, vw0, 18);
				bx -= 4;
			}
			if (showSort) {
				bx -= sw0;
				add(sort).bounds(bx, topY, sw0, 18);
				bx -= 4;
			}
			add(new HitStrip()).bounds(tx + 144, topY, Math.max(0, bx - (tx + 144)), 18);
		}

		// search + filters
		int[] sr = rects.get(Part.SEARCH);
		search = new TextBox(this, PcSearch.query, 30).placeholder("Search: name, mark, nature, move ...");
		search.onChange(s -> PcSearch.query = s);
		search.tip("Every word must match: name, species, mark, team, nature, ability,\nmove, held item, type, skin, \"shiny\", \"hidden\"  [Ctrl+F]");
		if (shown(Part.SEARCH)) {
			int fw = Math.min(170, Math.max(80, sr[2] / 3));
			add(search).bounds(sr[0], sr[1], fw, 16);
			int fx = sr[0] + fw + 6;
			for (PcOverlay.Filter f : PcOverlay.Filter.values()) {
				if (f == PcOverlay.Filter.CLEANUP && !Config.get().cleanupHints) continue;
				Button b = new Button(f.label, () -> PcOverlay.active = PcOverlay.active == f ? null : f).activeWhen(() -> PcOverlay.active == f);
				b.tip(f.tip);
				int bw = b.preferredWidth();
				if (fx + bw > sr[0] + sr[2]) break;
				add(b).bounds(fx, sr[1], bw, 16);
				fx += bw + 4;
			}
		}

		// marks row + Copy (Showdown text, owner 2026-12-03)
		int[] mk = area(Part.MARKS);
		Button copy = new Button("Copy", () -> copyMon(selected)).withIcon(Icon.COPY);
		copy.tip("Copy the selected Pokemon as Showdown text  [Ctrl+C]\n(paste it into PoxBattle's team builder or Showdown)");
		copyButton = null;
		if (shown(Part.MARKS)) {
			int cpw = copy.preferredWidth(), cy = mk[1] + Math.max(0, (mk[3] - 16) / 2);
			add(copy).bounds(mk[0] + mk[2] - 6 - cpw, cy, cpw, 16);
			copyButton = copy;
			if (Config.get().pcMarks) add(new MarksRow()).bounds(mk[0] + 6, cy, Math.max(0, mk[2] - 12 - cpw - 6), 16);
		}
		if (shown(Part.PARTY)) {
			int[] pr = area(Part.PARTY);
			Button cparty = new Button(Icon.COPY, this::copyParty).tip("Copy the whole party as Showdown text");
			add(cparty).bounds(pr[0] + pr[2] - 16, pr[1] + 2, 14, 12);
			Button back = new Button(Icon.UNDO, () -> putBack(null)).enabledWhen(() -> !queueRunning() && Homes.waiting(store) > 0);
			back.tip("Put back: party Pokemon go back to the places in the PC they came from (the grey pictures)"
				+ "\nWhoever lies there now moves to the nearest free place  [B]");
			add(back).bounds(pr[0] + pr[2] - 32, pr[1] + 2, 14, 12);
		}
		// grid + party + box list (one component: clicks, drags, scrolling)
		add(new Board()).bounds(0, 0, width, height);
		if (shown(Part.RELEASE)) add(new Button("Release", this::askRelease).withIcon(Icon.TRASH).style(Button.Style.DANGER)
			.enabledWhen(() -> selected != null && store.canRelease(selected) && !queueRunning())
			.tip("Release the selected Pokemon (asks once)  [Delete]\nOr drop a held Pokemon here")).bounds(relX, relY, relW, relH);
		if (shown(Part.TEAMS)) {
			int[] t = area(Part.TEAMS);
			add(new TeamsUi.Pinned(this)).bounds(t[0], t[1], t[2], t[3]);
		}
		runPanel = null;
		if (queue != null && queue.running()) {
			int[] a = shown(Part.MARKS) ? mk : new int[] {8, height - 50, 260, 42};
			int rw = Math.max(240, a[2]);
			runPanel = add(new SortUi.RunPanel(this));
			runPanel.bounds(Math.min(a[0], width - rw - 4), a[1] + a[3] - 42, rw, 42);
			runPanel.build();
		}
		if (editor != null) editor.attach(root);
	}

	// ------------------------------------------------------------------ parts and their places

	/** Where each part sits: the PC's own layout for this window, or the player's (PcLayout). */
	EnumMap<Part, int[]> rects = new EnumMap<>(Part.class);
	EnumSet<Part> shownParts = EnumSet.allOf(Part.class);
	/** Parts the PC's own layout leaves out (no room). */
	EnumSet<Part> defHidden = EnumSet.noneOf(Part.class);
	boolean valuesH;
	int gridX;
	LayoutEditor<Part> editor;

	boolean shown(Part p) {
		return shownParts.contains(p);
	}

	/** Parts lying in a bigger part of their group (drawn on its panel), and where each part draws its content. */
	EnumMap<Part, Part> nested = new EnumMap<>(Part.class);
	EnumMap<Part, int[]> content = new EnumMap<>(Part.class);

	/** Where a part draws its content: its place, minus the parts lying in it (1.23.1). */
	int[] area(Part p) {
		int[] a = content.get(p);
		return a != null ? a : rects.get(p);
	}

	int[] rect(Part p) {
		return rects.get(p);
	}

	/**
	 * The PC's own layout (1.21.0, owner 2026-12-21, design "Main"): the party is a column right of the grid with Release
	 * under it, the box list runs the full height on the right; small windows fall back step by step (no box list, no
	 * values column, finally the party as a row under the grid with Release beside it).
	 */
	EnumMap<Part, int[]> defaultRects() {
		int m = 8;
		int availH = height - 2 * m, availW = width - 2 * m;
		ivW = 118;
		listW = 124;
		cell = 0;
		for (int pass = 0; pass < 4 && cell == 0; pass++) {
			list = pass == 0;
			ivBlock = pass < 2;
			partyCol = pass < 3;
			int fixedV = 18 + 6 + 16 + 6 + 4 + HINT + (partyCol ? 0 : 10 + 16);
			for (int c = 72; c >= 20; c--) {
				int g = Math.max(3, c / 12), p = Math.round(c * 0.8f);
				int gh = ROWS * c + (ROWS - 1) * g;
				if (fixedV + gh + (partyCol ? 0 : p) > availH) continue;
				if (partyCol && (gh - 22 - 14) / 6 < 18) continue;
				int sw = Math.max(170, Math.min(280, Math.round(c * 4.0f)));
				int gw = COLS * c + (COLS - 1) * g;
				int pw = partyCol ? Math.max(86, Math.min(150, Math.round(c * 1.8f))) : 0;
				int total = (ivBlock ? ivW : 0) + sw + 8 + gw + (partyCol ? 8 + pw : 0) + (list ? 8 + listW : 0);
				if (total > availW) continue;
				cell = c;
				gap = g;
				pcell = p;
				stageW = sw;
				partyW = pw;
				break;
			}
		}
		if (cell == 0) { // very small window: smallest layout, may be cut
			ivBlock = false;
			list = false;
			partyCol = false;
			cell = 20;
			gap = 3;
			pcell = 16;
			stageW = 150;
			partyW = 0;
		}
		gridW = COLS * cell + (COLS - 1) * gap;
		gridH = ROWS * cell + (ROWS - 1) * gap;
		int fixedV = 18 + 6 + 16 + 6 + 4 + HINT + (partyCol ? 0 : 10 + 16);
		int totalW = (ivBlock ? ivW : 0) + stageW + 8 + gridW + (partyCol ? 8 + partyW : 0) + (list ? 8 + listW : 0);
		int totalH = fixedV + gridH + (partyCol ? 0 : pcell);
		ivX = Math.max(m, (width - totalW) / 2);
		stageX = ivX + (ivBlock ? ivW : 0);
		topY = Math.max(m / 2, (height - totalH) / 2);
		stageY = topY;
		stageH = totalH;
		rightX = stageX + stageW + 8;
		gridY = topY + 18 + 6 + 16 + 6;
		partyX = rightX + gridW + 8;
		int areaEnd = partyCol ? partyX + partyW : rightX + gridW;
		listX = areaEnd + 8;
		EnumMap<Part, int[]> r = new EnumMap<>(Part.class);
		defHidden = EnumSet.of(Part.TEAMS);
		if (!list) defHidden.add(Part.BOXES);
		// the Pokemon's column: model, (values when there is no values column), info, moves, marks row; all touching
		int sx = stageX, sy = stageY, sw = stageW, sh = stageH;
		int cols = sw - 16 >= 230 ? 2 : 1, mcols = sw - 16 >= 200 ? 2 : 1;
		int marksH = 24, infoH = (10 + cols - 1) / cols * 10 + 4 + 12, movesH = 12 + (4 + mcols - 1) / mcols * 22 + 12, valH = ivBlock ? 0 : 12 + 6 * 9 + 10;
		int rest = sh - marksH - infoH - valH;
		boolean moves = rest - movesH >= 90;
		if (moves) rest -= movesH;
		else defHidden.add(Part.MOVES);
		r.put(Part.MODEL, new int[] {sx, sy, sw, rest});
		int y = sy + rest;
		if (ivBlock) r.put(Part.VALUES, new int[] {ivX, sy, ivW, sh});
		else {
			r.put(Part.VALUES, new int[] {sx, y, sw, valH});
			y += valH;
		}
		r.put(Part.INFO, new int[] {sx, y, sw, infoH});
		y += infoH;
		r.put(Part.MOVES, new int[] {sx, moves ? y : sy + sh - marksH - movesH, sw, movesH});
		r.put(Part.MARKS, new int[] {sx, sy + sh - marksH, sw, marksH});
		r.put(Part.TOOLBAR, new int[] {rightX, topY, areaEnd - rightX, 18});
		r.put(Part.SEARCH, new int[] {rightX, topY + 24, areaEnd - rightX, 16});
		r.put(Part.GRID, new int[] {rightX, gridY, gridW, gridH});
		if (partyCol) {
			r.put(Part.PARTY, new int[] {partyX, gridY, partyW, gridH - 22});
			r.put(Part.RELEASE, new int[] {partyX, gridY + gridH - 18, partyW, 18});
			r.put(Part.STATUS, new int[] {rightX, gridY + gridH + 4, areaEnd - rightX, 12});
		} else {
			int py = gridY + gridH + 10 + 16, bw = Math.max(20, Math.round(pcell * 1.25f));
			int pw = 6 * pcell + 5 * gap + 12;
			r.put(Part.PARTY, new int[] {rightX - 6, py - 16, pw, pcell + 20});
			r.put(Part.RELEASE, new int[] {rightX - 6 + pw + 4, py, Math.min(bw, Math.max(20, areaEnd + 6 - (rightX - 2 + pw))), pcell});
			r.put(Part.STATUS, new int[] {rightX, py + pcell + 5, gridW, 12});
		}
		r.put(Part.BOXES, new int[] {listX, topY, listW, totalH});
		r.put(Part.TEAMS, list ? new int[] {listX, topY + totalH - 96, listW, 96} : new int[] {ivX, topY + totalH - 96, 120, 96});
		return r;
	}

	/** The fields the drawing works with, from the parts' places. */
	private void derive() {
		int[] g = rects.get(Part.GRID);
		cell = 0;
		for (int c = 72; c >= 10; c--) {
			int gg = Math.max(2, c / 12);
			if (COLS * c + (COLS - 1) * gg <= g[2] && ROWS * c + (ROWS - 1) * gg <= g[3]) {
				cell = c;
				gap = gg;
				break;
			}
		}
		if (cell == 0) {
			cell = 10;
			gap = 2;
		}
		gridW = COLS * cell + (COLS - 1) * gap;
		gridH = ROWS * cell + (ROWS - 1) * gap;
		gridX = g[0];
		gridY = g[1];
		rightX = gridX;
		int[] p = area(Part.PARTY);
		partyCol = p[3] >= p[2];
		if (partyCol) {
			partyX = p[0];
			partyW = p[2];
			partyY = p[1] + 14;
			partyRowH = Math.max(12, (p[3] - 14 - 4) / 6);
		} else {
			pcell = Math.max(10, Math.min(p[3] - 20, (p[2] - 12 - 5 * gap) / 6));
			partyX = p[0] + 6;
			partyY = p[1] + 16;
			partyRowH = pcell;
		}
		int[] re = rects.get(Part.RELEASE);
		relX = re[0];
		relY = re[1];
		relW = re[2];
		relH = re[3];
		list = shown(Part.BOXES);
		int[] b = area(Part.BOXES);
		listX = b[0];
		listY = b[1];
		listW = b[2];
		listH = b[3];
		int[] mo = area(Part.MODEL);
		stageX = mo[0];
		stageY = mo[1];
		stageW = mo[2];
		stageH = mo[3];
		rightEnd = width;
	}

	/** The parts of a group that touch, for one shape: per part its joined sides and how far to widen each side. */
	private EnumMap<Part, int[]> joins = new EnumMap<>(Part.class);

	private void computeJoins() {
		joins = LayoutEditor.joins(Part.class, rects, this::shown);
	}

	/** A part's panel in the window style, joined to its neighbours. */
	void panel(DrawContext g, Part p) {
		if (nested.containsKey(p)) return; // lies in a bigger part: drawn on its panel, one shape
		LayoutEditor.panel(g, rects.get(p), joins.get(p), width, height);
	}

	// ------------------------------------------------------------------ layout editor (LayoutEditor.Host)

	@Override
	public KScreen screen() {
		return this;
	}

	@Override
	public String title() {
		return "LAYOUT · PC";
	}

	@Override
	public EnumMap<Part, int[]> liveRects() {
		return rects;
	}

	@Override
	public boolean shownNow(Part p) {
		return shown(p);
	}

	@Override
	public EnumMap<Part, int[]> defaults() {
		return defaultRects();
	}

	@Override
	public EnumSet<Part> defaultHidden() {
		return defHidden;
	}

	@Override
	public void editorClosed(String note) {
		editor = null;
		rebuild();
		say(note, false);
	}

	@Override
	public void keep(EnumMap<Part, int[]> r, EnumSet<Part> hidden, boolean turned) {
		Layouts.keep(PcLayout.KEY, r, hidden, turned, width, height);
	}

	@Override
	public Part turnPart() {
		return Part.VALUES;
	}

	@Override
	public boolean turned() {
		return valuesH;
	}

	@Override
	public int[] turnedSize(int[] r, boolean turned) { // wide and low, or narrow and high
		r[2] = turned ? Math.max(r[2], 200) : 118;
		r[3] = turned ? 12 + 6 * 10 + 8 : Math.max(r[3], 3 * 65 + 10);
		return r;
	}

	@Override
	public List<LayoutEditor.Extra> extras(LayoutEditor<Part> e) {
		return List.of(
			new LayoutEditor.Extra(() -> "Values: " + (e.turned ? "horizontal" : "vertical") + "  [R]", e::turn,
				"Turn the values: IVs / EVs / base one under the other,\nor one row per stat with IV and EV side by side"),
			new LayoutEditor.Extra(() -> "Team list: " + (e.hidden.contains(Part.TEAMS) ? "dropdown" : "always show"), () -> e.toggle(Part.TEAMS),
				"Dropdown: only the Team button (saves room)\nAlways show: the list as its own part you can move"));
	}

	@Override
	public void afterToggle(LayoutEditor<Part> e, Part p, boolean nowShown) {
		if (p != Part.TEAMS || !nowShown || e.hidden.contains(Part.BOXES)) return;
		int[] t = e.rects.get(Part.TEAMS), b = e.rects.get(Part.BOXES); // shown again: make room under the box list
		boolean overlap = t[0] < b[0] + b[2] && b[0] < t[0] + t[2] && t[1] < b[1] + b[3] && b[1] < t[1] + t[3];
		if (overlap && b[3] - t[3] - 4 >= Part.BOXES.minH) {
			b[3] = Math.max(Part.BOXES.minH, t[1] - 4 - b[1]);
			t[0] = b[0];
			t[2] = b[2];
		}
	}

	/** A Pokemon to show while editing: the open box's first, else the party's first. */
	Mon sampleMon() {
		for (int i = 0; i < store.boxSize(box); i++) {
			Mon m = monAt(new Pos(box, i));
			if (m != null) return m;
		}
		for (int i = 0; i < store.partySize(); i++) {
			Mon m = monAt(new Pos(PcStore.PARTY, i));
			if (m != null) return m;
		}
		return null;
	}

	/** The Release part: drop a Pokemon here to release it (asks once). */
	boolean overBin(double mx, double my) {
		return shown(Part.RELEASE) && mx >= relX && mx < relX + relW && my >= relY && my < relY + relH;
	}

	/** Middle of the Release part (for the bench). */
	public double[] binCenter() {
		return new double[] {relX + relW / 2.0, relY + relH / 2.0};
	}

	void releaseHeld() {
		Pos p = held;
		if (p == null) return;
		if (!store.canRelease(p)) {
			say("The last party Pokemon cannot be released", true);
			cancel();
			return;
		}
		held = null;
		heldId = null;
		pressAt = null;
		selected = p;
		askRelease();
	}

	private <T extends Comp> T add(T c) {
		return root.add(c);
	}

	public void setBox(int b) {
		int n = store.boxes();
		if (n <= 0) return;
		box = ((b % n) + n) % n;
		rememberBox();
		sound("PC_CLICK");
	}

	/** Cobblemon opens its PC on the last box viewed; keep that up to date like its own screen does. */
	void rememberBox() {
		Object c = R.staticField("com.cobblemon.mod.common.client.CobblemonClient", "INSTANCE");
		if (c != null) R.call(c, "setLastPcBoxViewed", box);
	}

	// ------------------------------------------------------------------ places

	/** A place on screen: x, y, the model square's size, and the width / height it reacts to (a party row is wider). */
	public int[] place(Pos p) {
		if (p.party() && partyCol) {
			int y = partyY + p.slot() * partyRowH, s = partyRowH - 2;
			return new int[] {partyX + 4, y, s, partyW - 8, partyRowH - 2};
		}
		if (p.party()) return new int[] {partyX + p.slot() * (pcell + gap), partyY, pcell, pcell, pcell};
		int c = p.slot() % COLS, r = p.slot() / COLS;
		return new int[] {gridX + c * (cell + gap), gridY + r * (cell + gap), cell, cell, cell};
	}

	/** The place under the mouse (open box or party), or null. */
	Pos placeAt(double mx, double my) {
		int n = store.boxSize(box);
		for (int i = 0; i < n && i < COLS * ROWS; i++) {
			int[] q = place(new Pos(box, i));
			if (mx >= q[0] && mx < q[0] + q[3] && my >= q[1] && my < q[1] + q[4]) return new Pos(box, i);
		}
		if (!shown(Part.PARTY)) return null;
		for (int i = 0; i < store.partySize(); i++) {
			int[] q = place(new Pos(PcStore.PARTY, i));
			if (mx >= q[0] && mx < q[0] + q[3] && my >= q[1] && my < q[1] + q[4]) return new Pos(PcStore.PARTY, i);
		}
		return null;
	}

	// ------------------------------------------------------------------ moving

	void pick(Pos p) {
		Object o = store.at(p);
		if (o == null) return;
		held = p;
		heldId = PcStore.uuid(o);
		selected = p;
		sound("PC_GRAB");
	}

	public void cancel() {
		if (held != null) sound("PC_DROP");
		held = null;
		heldId = null;
		pressAt = null;
	}

	/** Puts the held Pokemon at {@code to}. */
	void drop(Pos to) {
		Pos from = held;
		if (from == null) return;
		if (queueRunning()) {
			say("Wait until the sorting is done (or stop it)", true);
			cancel();
			return;
		}
		if (to.equals(from)) {
			cancel();
			return;
		}
		Object o = store.at(from);
		if (o == null || !heldId.equals(PcStore.uuid(o))) { // changed meanwhile (server answer): never move the wrong one
			say("It moved meanwhile, pick it up again", true);
			cancel();
			return;
		}
		String why = store.blockReason(from, to);
		if (why != null) {
			say(why, true);
			cancel();
			return;
		}
		if (store.busy()) {
			say("Wait a moment: the last move is still on its way", true);
			return; // keeps holding, the next click tries again
		}
		if (store.move(from, to)) {
			sound("PC_DROP");
			selected = to;
			held = null;
			heldId = null;
		} else {
			say("That did not work", true);
			cancel();
		}
	}

	/** Shift-click: PC to the party, party to the open box. */
	public void quick(Pos p) {
		if (store.at(p) == null) return;
		if (queueRunning()) {
			say("Wait until the sorting is done (or stop it)", true);
			return;
		}
		Pos to = p.party() ? store.freeIn(box) : store.freeParty();
		if (to == null) {
			say(p.party() ? "This box is full" : "The party is full", true);
			return;
		}
		String why = store.blockReason(p, to);
		if (why != null) {
			say(why, true);
			return;
		}
		if (store.busy()) {
			say("Wait a moment: the last move is still on its way", true);
			return;
		}
		if (store.move(p, to)) {
			sound("PC_DROP");
			selected = to;
		}
	}

	public void askRelease() {
		Pos p = selected;
		Mon m = monAt(p);
		if (p == null || m == null || !store.canRelease(p)) return;
		if (queueRunning()) {
			say("Wait until the sorting is done (or stop it)", true);
			return;
		}
		cancel();
		openPopup(Dialogs.confirm("Release " + m.name, "This cannot be undone.",
			m.name + " (Lv. " + m.level + ", " + m.where() + ") leaves for good.", "Release", () -> {
				if (store.release(p)) {
					sound("PC_RELEASE");
					selected = null;
				} else say("Wait a moment: the last move is still on its way", true);
			}));
	}

	void say(String s, boolean warn) {
		note = s;
		noteAt = System.currentTimeMillis();
		noteWarn = warn;
	}

	boolean noteWarn;

	void sound(String name) {
		if (!Config.get().uiSounds) return;
		Object ev = R.staticField("com.cobblemon.mod.common.CobblemonSounds", name);
		if (ev instanceof SoundEvent se) MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(se, 1f));
	}

	// ------------------------------------------------------------------ open / close

	/** 1.27.0: the export window (Excel / CSV) for this PC. */
	public void openExport() {
		cancel();
		openPopup(new dev.pox.poxmon.export.ExportPopup(exportSource()));
	}

	/** What the export reads: this PC, its party and the box shown. */
	public dev.pox.poxmon.export.Exporter.Source exportSource() {
		return new dev.pox.poxmon.export.Exporter.Source(store.pc, store.party, box);
	}

	public void openClassic() {
		cancel();
		classicOpen = gui;
		current = null;
		MinecraftClient.getInstance().setScreen((Screen) gui);
	}

	@Override
	public void close() {
		current = null;
		Object conf = R.call(gui, "getConfiguration");
		Object exit = R.call(conf, "getExitFunction");
		if (exit != null && R.call(exit, "invoke", gui) != null) return;
		MinecraftClient.getInstance().setScreen(null);
		Object unlink = R.make("com.cobblemon.mod.common.net.messages.server.storage.pc.UnlinkPlayerFromPCPacket");
		if (unlink != null) R.call(unlink, "sendToServer");
	}

	@Override
	public void removed() {
		if (current == this) current = null;
		if (hudSaved) {
			hudSaved = false;
			MinecraftClient.getInstance().options.hudHidden = hudWas;
		}
		super.removed();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public void tick() {
		if (held != null) {
			Object o = store.at(held);
			if (o == null || !heldId.equals(PcStore.uuid(o))) cancel(); // the server moved it (e.g. another screen)
		}
		if (selected != null && store.at(selected) == null) selected = null;
		stepQueue();
		long now = System.currentTimeMillis();
		if (now - homesAt > 500) { // where Pokemon taken out of the PC came from (1.25.2)
			homesAt = now;
			Homes.track(store.where());
		}
		if (now - teamsSeenAt > 3000 && !Teams.all().isEmpty()) { // last-seen details of team members (shown when one goes missing)
			teamsSeenAt = now;
			Teams.remember(store.where(), this::monAt);
		}
		store.busy();
	}

	private long teamsSeenAt, homesAt;

	/**
	 * Puts party Pokemon back where they came from in the PC (1.25.2, owner 2026-12-22), all of them or only {@code
	 * one}. Whoever lies there now moves to the nearest free place (same box first); with no free place anywhere it
	 * swaps into the party instead (owner's choice).
	 */
	public void putBack(UUID one) {
		if (queueRunning()) return;
		Map<UUID, Pos> where = store.where();
		Homes.track(where);
		Map<UUID, Pos> plan = new java.util.LinkedHashMap<>();
		java.util.Set<Pos> taken = new java.util.HashSet<>(), homesNow = new java.util.HashSet<>();
		List<UUID> going = new java.util.ArrayList<>();
		for (int i = 0; i < store.partySize(); i++) {
			UUID u = PcStore.uuid(store.at(new Pos(PcStore.PARTY, i)));
			Pos h = Homes.home(u);
			if (h == null || h.box() >= store.boxes() || h.slot() >= store.boxSize(h.box())) continue;
			homesNow.add(h);
			if (one == null || one.equals(u)) going.add(u);
		}
		int swapped = 0, skipped = 0;
		for (UUID u : going) {
			Pos h = Homes.home(u), from = where.get(u);
			if (from == null || !from.party() || taken.contains(h)) {
				skipped++;
				continue;
			}
			UUID there = PcStore.uuid(store.at(h));
			if (there != null && !plan.containsKey(there)) {
				Pos free = nearestFree(h, where, taken, homesNow);
				if (free == null) free = nearestFree(h, where, taken, java.util.Set.of());
				if (free != null) {
					plan.put(there, free);
					taken.add(free);
				} else { // the PC is full: it swaps into the party
					plan.put(there, from);
					Homes.noHome(there);
					swapped++;
				}
			}
			plan.put(u, h);
			taken.add(h);
		}
		if (plan.isEmpty()) {
			say(one == null ? "Nothing to put back: no party Pokemon came from a place in this PC" : "It has no place to go back to", true);
			return;
		}
		// the server may keep one Pokemon in the party
		int stay = store.partyCount() - going.size() + skipped + swapped;
		if (stay <= 0 && store.keepsOneInParty() && going.size() > 0) {
			UUID last = going.get(going.size() - 1);
			Pos h = plan.remove(last);
			for (Map.Entry<UUID, Pos> e : new java.util.ArrayList<>(plan.entrySet()))
				if (e.getValue() != null && where.get(e.getKey()) != null && where.get(e.getKey()).equals(h)) plan.remove(e.getKey());
			if (plan.isEmpty()) {
				say("The server keeps at least one Pokemon in the party", true);
				return;
			}
		}
		benchLastPlan = new java.util.LinkedHashMap<>(plan);
		long moving = plan.keySet().stream().filter(going::contains).count();
		startQueue(new MoveQueue("Put back " + moving + (moving == 1 ? " Pokemon" : " Pokemon") + " to their places", plan, store));
		if (swapped > 0) say(swapped + " went into the party: the PC has no free place for them", true);
	}

	/** For the bench: the last Put back plan. */
	public static Map<UUID, Pos> benchLastPlan = Map.of();

	/** The free PC place nearest to {@code h}: same box first (closest place), then the boxes beside it. */
	private Pos nearestFree(Pos h, Map<UUID, Pos> where, java.util.Set<Pos> taken, java.util.Set<Pos> avoid) {
		java.util.Set<Pos> used = new java.util.HashSet<>(where.values());
		int boxes = store.boxes();
		for (int d = 0; d < boxes; d++) for (int sign : d == 0 ? new int[] {1} : new int[] {1, -1}) {
			int b = h.box() + sign * d;
			if (b < 0 || b >= boxes) continue;
			int n = store.boxSize(b);
			for (int k = 0; k < n; k++) for (int ks : k == 0 ? new int[] {1} : new int[] {1, -1}) {
				int sl = (b == h.box() ? h.slot() : 0) + ks * k;
				if (b != h.box() && ks < 0) continue;
				if (sl < 0 || sl >= n) continue;
				Pos q = new Pos(b, sl);
				if (store.at(q) == null && !used.contains(q) && !taken.contains(q) && !avoid.contains(q)) return q;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ sorting, marks, teams

	int lastQueueMoves;

	public boolean queueRunning() {
		return queue != null && queue.running();
	}

	/** Starts real moves (sorting, a team swap); the bar with Pause / Stop shows until they are done. */
	public void startQueue(MoveQueue q) {
		if (queueRunning()) return;
		cancel();
		queue = q;
		rebuild();
	}

	void stepQueue() {
		if (queue == null) return;
		boolean was = queue.running();
		queue.step(this);
		if (was && !queue.running()) {
			lastQueueMoves = queue.moves;
			if (queue.stopped) say(queue.title + ": stopped after " + queue.moves + " moves, nothing lost", false);
			queue = null;
			rebuild();
		}
	}

	public void openSort() {
		if (queueRunning()) return;
		cancel();
		openPopup(new SortUi.SortPopup(this));
	}

	/** Toolbar › Move (1.33.0): Pokemon from chosen boxes into other boxes. */
	public void openMove() {
		if (queueRunning()) return;
		cancel();
		openPopup(new MoveUi.MovePopup(this));
	}

	public void openMarks() {
		Mon m = selected == null ? null : monAt(selected);
		openPopup(new MarksUi.MarksWindow(this, m == null ? null : m.uuid, m == null ? null : m.name, null, false));
	}

	public void openTeams() {
		openPopup(new TeamsUi.TeamMenu(this, null));
	}

	/** The layout editor (1.22.0): move, resize, hide the parts; window style. */
	public void openEditor() {
		cancel();
		closeAllPopups();
		editor = new LayoutEditor<>(this, Part.class);
		rebuild();
	}

	/** Builds the parts again without ending a drag (the layout editor moves parts while the mouse is held). */
	@Override
	public void relayout() {
		root.clear();
		root.bounds(0, 0, width, height);
		build();
	}

	/** The Team button's label changed (other team picked): the toolbar is laid out again. */
	void teamLabelChanged() {
		int keep = popups.size();
		if (keep == 0) rebuild();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (editor != null) return editor.key(key, mods) || true;
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
		if (key == GLFW.GLFW_KEY_L && !ctrl) {
			openEditor();
			return true;
		}
		if (key == GLFW.GLFW_KEY_ESCAPE && held != null) {
			cancel();
			return true;
		}
		if (ctrl && key == GLFW.GLFW_KEY_C) {
			copyMon(hover != null && store.at(hover) != null ? hover : selected);
			return true;
		}
		if (ctrl && key == GLFW.GLFW_KEY_F) {
			search.focus();
			return true;
		}
		if (ctrl && key == GLFW.GLFW_KEY_E && Config.get().exportButton) {
			openExport();
			return true;
		}
		switch (key) {
			case GLFW.GLFW_KEY_LEFT -> setBox(box - 1);
			case GLFW.GLFW_KEY_RIGHT -> setBox(box + 1);
			case GLFW.GLFW_KEY_C -> openClassic();
			case GLFW.GLFW_KEY_DELETE -> askRelease();
			case GLFW.GLFW_KEY_F2 -> askRename(box);
			case GLFW.GLFW_KEY_B -> putBack(null);
			default -> {
				if (MinecraftClient.getInstance().options.inventoryKey.matchesKey(key, scan)) {
					close();
					return true;
				}
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void drawBackdrop(DrawContext g, float delta) {
		Gfx.fill(g, 0, 0, width, height, SHELL);
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		hover = editor != null ? null : placeAt(mx, my);
		computeJoins();
		Mon shown = hover != null ? monAt(hover) : null;
		if (shown == null && held != null) shown = monAt(held);
		if (shown == null) shown = monAt(selected);
		if (shown == null && editor != null) shown = sampleMon(); // the editor shows the parts with content
		Object shownRaw = shown == null ? null : shown.raw;
		// panels first (joined parts become one shape), then what is on them
		for (Part p : new Part[] {Part.VALUES, Part.MODEL, Part.INFO, Part.MOVES, Part.MARKS, Part.PARTY, Part.BOXES, Part.TEAMS})
			if (shown(p)) panel(g, p);
		if (shown(Part.TOOLBAR)) {
			int[] tb = rects.get(Part.TOOLBAR);
			// box label (on a dark backing, like every text here)
			St.panel(g, tb[0] + 20, tb[1], 98, 18);
			String label = store.boxName(box);
			boolean naming = nameSpot != null && nameSpot.over(mx, my) && editor == null;
			Gfx.textCentered(g, Gfx.trim(label, naming ? 80 : 92), tb[0] + (naming ? 63 : 69), tb[1] + 1, Theme.WHITE);
			int filled = 0, n0 = store.boxSize(box);
			for (int i = 0; i < n0; i++) if (store.at(new Pos(box, i)) != null) filled++;
			String sub = (box + 1) + " / " + store.boxes() + "  ·  " + filled + "/" + n0 + " · " + Math.round(100f * filled / Math.max(1, n0)) + " %";
			TeamsUi.small(g, sub, tb[0] + 69 - Math.round(Gfx.width(sub) * 0.375f), tb[1] + 11, St.dim(), 96);
		}
		if (list) boxList(g, mx, my);

		// cells
		int n = store.boxSize(box);
		for (int i = 0; i < n && i < COLS * ROWS; i++) cell(g, new Pos(box, i), delta);
		if (copyButton != null) copyButton.visible = selected != null && store.at(selected) != null && runPanel == null;
		if (shown(Part.PARTY)) {
			int[] pr = area(Part.PARTY);
			Draw.header(g, "PARTY", store.partyCount() + "/" + store.partySize(), pr[0] + 4, pr[1] + 3, pr[2] - 8 - 32, St.dim());
			for (int i = 0; i < store.partySize(); i++) cell(g, new Pos(PcStore.PARTY, i), delta);
		}
		if (held != null && overBin(mx, my)) Gfx.outline(g, relX - 1, relY - 1, relW + 2, relH + 2, Theme.WHITE);
		stepQueue();
		// holding a Pokemon over the Team button opens the team list (then point at a team, click a place)
		if (held != null && teamButton != null && popups.isEmpty() && teamButton.over(mx, my)) {
			if (teamHoverSince == 0) teamHoverSince = System.currentTimeMillis();
			else if (System.currentTimeMillis() - teamHoverSince > 350) {
				teamHoverSince = 0;
				openTeams();
			}
		} else teamHoverSince = 0;

		// one line: what is going on, or what the mouse does
		if (shown(Part.STATUS)) {
			int[] st = rects.get(Part.STATUS);
			int nx = st[0], nw = st[2], ny = st[1] + Math.max(0, (st[3] - 8) / 2);
			long age = System.currentTimeMillis() - noteAt;
			if (editor != null) Gfx.text(g, Gfx.trim("Layout editor: drag parts, corners resize  ·  H hide  ·  R turn values  ·  Ctrl+Z undo", nw), nx, ny, St.accent());
			else if (store.busy()) Gfx.text(g, "Moving ...", nx, ny, St.dim());
			else if (!note.isEmpty() && age < 3500) {
				int a = age > 3000 ? (int) (255 * (3500 - age) / 500f) : 255;
				int col = (noteWarn ? Theme.CONFLICT : St.dim()) & 0xFFFFFF | (Math.max(8, a) << 24);
				Gfx.text(g, Gfx.trim(note, nw), nx, ny, col);
			} else Gfx.text(g, Gfx.trim(held != null ? "Click a place, a box in the list, the Team button or Release  ·  Esc: put back"
				: "Click: pick up  ·  Shift-click: send  ·  Right click: marks  ·  Scroll: change box", nw), nx, ny, St.muted());
		}
		if (shown(Part.MODEL)) model(g, shown, shownRaw, delta);
		if (shown(Part.INFO)) info(g, shown);
		if (shown(Part.MOVES)) moves(g, shown);
		if (shown(Part.VALUES)) values(g, shown);
	}

	private long teamHoverSince;

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		if (held != null && !popups.isEmpty()) ghost(g, mx, my, delta); // e.g. while choosing a team place
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		// a team is open: a click on a Pokemon in the PC puts it into the team (the team stays open; 1.24.1)
		if (button == 0 && held == null && !popups.isEmpty() && popups.get(popups.size() - 1) instanceof TeamsUi.TeamMenu tm
			&& tm.benchOpenTeam() != null && !tm.over(mx, my)) {
			Pos p = placeAt(mx, my);
			if (p != null && store.at(p) != null) {
				tm.addFromPc(p);
				return true;
			}
			int row = listRowAt(mx, my); // other boxes: the box list ...
			if (row >= 0) {
				setBox(row);
				return true;
			}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		// ... or scrolling over the grid, while the team stays open
		if (!popups.isEmpty() && popups.get(popups.size() - 1) instanceof TeamsUi.TeamMenu tm && !tm.over(mx, my)) {
			int[] g = rects.get(Part.GRID);
			if (mx >= g[0] && mx < g[0] + g[2] && my >= g[1] && my < g[1] + g[3]) {
				setBox(box + (vertical < 0 ? 1 : -1));
				return true;
			}
		}
		return super.mouseScrolled(mx, my, horizontal, vertical);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (button == 0 && held != null && pressAt != null && dragged && !popups.isEmpty()
			&& popups.get(popups.size() - 1) instanceof TeamsUi.TeamMenu tm) { // dragged onto the Team button, let go over a place
			pressAt = null;
			if (!tm.dropHeld(mx, my) && !tm.over(mx, my)) cancel();
			return true;
		}
		return super.mouseReleased(mx, my, button);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		ghost(g, mx, my, delta);
	}

	private void ghost(DrawContext g, int mx, int my, float delta) {
		if (held == null) return;
		Object o = store.at(held);
		if (o == null) return;
		int s = cell;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 400);
		Gfx.fill(g, mx - s / 2, my - s / 2, s, s, 0x303B82F6);
		g.getMatrices().pop();
		Models.draw(g, o, mx - s / 2, my - s / 2, s, delta, false, 420, 1.3f);
	}

	private void cell(DrawContext g, Pos p, float delta) {
		int[] q = place(p);
		int x = q[0], y = q[1], s = q[2];
		Object o = store.at(p);
		boolean isHeld = held != null && held.equals(p);
		boolean over = hover != null && hover.equals(p);
		int bg = o == null ? CELL_EMPTY : CELL_FULL;
		if (over) bg = held != null && !isHeld ? CELL_TARGET : CELL_HOVER;
		if (q[3] > s) { // a party row: name and level right of the model
			if (over || selected != null && selected.equals(p)) Gfx.fill(g, x - 2, y, q[3] + 4, q[4], over ? bg : 0x401B3A6F);
			Mon pm = o == null ? null : monAt(p);
			int tx = x + s + 4, tw = q[3] - s - 4;
			if (pm != null) {
				var mm = g.getMatrices();
				mm.push();
				mm.translate(0, 0, 120);
				Gfx.text(g, Gfx.trim(pm.name, tw), tx, y + Math.max(1, s / 2 - 9), pm.shiny ? Theme.CONFLICT : St.text());
				TeamsUi.small(g, "Lv " + pm.level + (pm.heldItem.isEmpty() ? "" : " · " + pm.heldItem), tx, y + Math.max(10, s / 2 + 1), St.dim(), tw);
				Pos home = Homes.home(pm.uuid);
				if (home != null && s >= 26 && home.box() < store.boxes())
					TeamsUi.small(g, "from Box " + (home.box() + 1) + " / " + (home.slot() + 1), tx, y + Math.max(18, s / 2 + 9), St.muted(), tw);
				mm.pop();
			} else TeamsUi.small(g, "empty", tx, y + s / 2 - 3, St.muted(), tw);
		}
		St.place(g, x, y, s, bg);
		St.placeOutline(g, x, y, s, FRAME);
		if (o == null) {
			// a grey picture of the party Pokemon that came from here (1.25.2; click it to put it back)
			Object ghost = !p.party() && Config.get().pcGhosts ? Homes.partyMonHome(store, p) : null;
			if (ghost != null) {
				com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.5f, 0.5f, 0.5f, 1f);
				Models.draw(g, ghost, x, y, s, delta, false, 0, 1.3f);
				com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
				var gm = g.getMatrices();
				gm.push();
				gm.translate(0, 0, 400);
				Gfx.fill(g, x + 1, y + 1, s - 2, s - 2, 0x8C1A1D22);
				if (over && held == null) Gfx.textCentered(g, "Put back", x + s / 2, y + s - 10, St.text());
				gm.pop();
			}
			return;
		}
		Mon m = monAt(p);
		if (!isHeld) Models.draw(g, o, x, y, s, delta, false, 0, 1.3f);
		var ms = g.getMatrices();
		ms.push();
		ms.translate(0, 0, 120);
		if (isHeld) Gfx.fill(g, x, y, s, s, 0x60000000);
		else if (faded(m)) Gfx.fill(g, x, y, s, s, FADE);
		else if (Config.get().pcBadges && m != null && q[3] == s) badges(g, m, x, y, s); // not in the party column (name and level stand beside it)
		if (Config.get().pcMarks) MarksUi.stripes(g, m, x, y, s);
		// a search naming a mark lights its Pokemon in the mark's colour (1.21.0)
		int sc = m != null && PcSearch.active() && Config.get().pcMarks ? Marks.searchColor(m.uuid, PcSearch.query) : 0;
		if (sc != 0 && !faded(m)) Gfx.fill(g, x + 1, y + 1, s - 2, s - 2, sc & 0xFFFFFF | 0x30000000);
		if (selected != null && selected.equals(p) && !isHeld) St.placeOutline(g, x, y, s, Theme.ACCENT_LIGHT);
		else if (m != null && PcSearch.active() && PcSearch.matches(m)) St.placeOutline(g, x, y, s, sc != 0 ? sc : Theme.CONFLICT);
		ms.pop();
	}

	private Button copyButton;

	void copyMon(Pos p) {
		Mon m = p == null ? null : monAt(p);
		if (m == null) {
			say("Select a Pokemon first", true);
			return;
		}
		MinecraftClient.getInstance().keyboard.setClipboard(dev.pox.poxmon.cobble.Showdown.of(m));
		say("Copied " + m.name + " as Showdown text", false);
	}

	void copyParty() {
		List<Mon> list = new java.util.ArrayList<>();
		for (int i = 0; i < store.partySize(); i++) {
			Mon m = monAt(new Pos(PcStore.PARTY, i));
			if (m != null) list.add(m);
		}
		if (list.isEmpty()) {
			say("The party is empty", true);
			return;
		}
		MinecraftClient.getInstance().keyboard.setClipboard(dev.pox.poxmon.cobble.Showdown.team(list));
		say("Copied the party (" + list.size() + ") as Showdown text", false);
	}

	static String markText(Mon m) {
		List<Marks.Tag> l = Marks.of(m.uuid);
		if (l.isEmpty()) return "None (right click)";
		StringBuilder b = new StringBuilder();
		for (Marks.Tag t : l) b.append(b.length() == 0 ? "" : ", ").append(t.name);
		return b.toString();
	}

	// ------------------------------------------------------------------ box list

	private int[] fills = new int[0];
	private String[] names = new String[0];
	private long fillsAt;

	private void refreshFills() {
		long now = System.currentTimeMillis();
		int n = store.boxes();
		if (now - fillsAt < 500 && fills.length == n) return;
		fillsAt = now;
		fills = new int[n];
		names = new String[n];
		for (int b = 0; b < n; b++) {
			int size = store.boxSize(b), f = 0;
			for (int i = 0; i < size; i++) if (store.at(new Pos(b, i)) != null) f++;
			fills[b] = f;
			names[b] = store.boxName(b);
		}
	}

	/** The list starts under Cobblemon PC / Close (1.21.0: the list runs the full height). */
	private int listHeadY() {
		return listY + 22;
	}

	private int rowsTop() {
		return listHeadY() + 16;
	}

	private int rowsH() {
		return listY + listH - 4 - rowsTop();
	}

	/** The box under the mouse in the list, or -1. */
	int listRowAt(double mx, double my) {
		if (!list || mx < listX || mx >= listX + listW || my < rowsTop() || my >= rowsTop() + rowsH()) return -1;
		int b = (int) ((my - rowsTop() + listScroll) / ROW);
		return b >= 0 && b < store.boxes() ? b : -1;
	}

	/** Middle of a box's row in the list, or null when it is not shown (for the bench). */
	public double[] listRowCenter(int b) {
		double y = rowsTop() + b * ROW - listScroll + ROW / 2.0;
		if (!list || y < rowsTop() || y > rowsTop() + rowsH()) return null;
		return new double[] {listX + listW / 2.0, y};
	}

	void scrollList(double amount) {
		int max = Math.max(0, store.boxes() * ROW - rowsH());
		listScroll = Math.max(0, Math.min(max, listScroll - (int) Math.signum(amount) * ROW * 2));
	}

	private int shownBox = -1;

	private void boxList(DrawContext g, int mx, int my) {
		refreshFills();
		int hy = listHeadY();
		int all = 0, places = 0;
		for (int b = 0; b < fills.length; b++) {
			all += fills[b];
			places += store.boxSize(b);
		}
		Draw.header(g, "BOXES " + store.boxes(), (places == 0 ? 0 : Math.round(100f * all / places)) + " % full", listX + 6, hy + 4, listW - 12, St.dim());
		int top = rowsTop(), h = rowsH(), n = store.boxes();
		if (shownBox != box) { // keep the open box in view (only when it changes, so the wheel stays free)
			shownBox = box;
			if (box * ROW < listScroll) listScroll = box * ROW;
			else if ((box + 1) * ROW > listScroll + h) listScroll = (box + 1) * ROW - h;
		}
		listScroll = Math.max(0, Math.min(Math.max(0, n * ROW - h), listScroll));
		Map<Integer, Integer> hits = PcSearch.active() ? PcSearch.hits() : Map.of();
		int over = listRowAt(mx, my);
		g.enableScissor(listX + 1, top, listX + listW - 1, top + h);
		for (int b = listScroll / ROW; b < n; b++) {
			int y = top + b * ROW - listScroll;
			if (y > top + h) break;
			int x = listX + 4, w = listW - 8;
			if (b == box) Gfx.fill(g, x, y, w, ROW - 1, Theme.SELECTED);
			else if (b == over) Gfx.fill(g, x, y, w, ROW - 1, held != null ? CELL_TARGET : 0x30FFFFFF);
			String num = String.valueOf(b + 1);
			Gfx.text(g, num, x + 2, y + 2, St.muted());
			String cnt = fills[b] + "/" + store.boxSize(b);
			Integer hc = hits.get(b);
			int right = x + w - 2 - Gfx.width(cnt);
			Gfx.text(g, cnt, right, y + 2, fills[b] == 0 ? St.muted() : St.dim());
			if (hc != null) {
				String hs = String.valueOf(hc);
				right -= Gfx.width(hs) + 4;
				Gfx.text(g, hs, right, y + 2, Theme.CONFLICT);
			}
			int nx = x + 2 + Gfx.width(String.valueOf(n)) + 5;
			Gfx.text(g, Gfx.trim(names[b], right - 4 - nx), nx, y + 2, b == box ? Theme.WHITE : St.text());
			int size = Math.max(1, store.boxSize(b));
			Gfx.fill(g, x + 2, y + ROW - 4, w - 4, 2, 0x18FFFFFF);
			Gfx.fill(g, x + 2, y + ROW - 4, (w - 4) * fills[b] / size, 2, fills[b] >= size ? Theme.GOOD : fills[b] * 5 >= size * 4 ? St.accent() : Theme.LINE_A);
		}
		g.disableScissor();
	}

	private NameSpot nameSpot;

	/** Asks for a new name for box {@code b} (click on the box name, right-click in the box list, F2; 1.25.0). */
	public void askRename(int b) {
		if (b < 0 || b >= store.boxes() || editor != null) return;
		openPopup(Dialogs.prompt(this, "Rename box " + (b + 1), "Up to " + PcStore.BOX_NAME_MAX + " letters (empty: \"Box " + (b + 1) + "\")",
			store.customBoxName(b), "Rename", PcStore.BOX_NAME_MAX, s -> {
				if (store.renameBox(b, s)) {
					fillsAt = 0;
					say(s.isBlank() ? "Box " + (b + 1) + " has its plain name again" : "Box " + (b + 1) + " is now \"" + s.strip() + "\"", false);
				} else say("This PC cannot rename boxes", true);
			}));
	}

	/** The box name in the box row: pointing at it shows a pencil, a click renames the box. */
	final class NameSpot extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (!over(mx, my) || editor != null) return;
			Gfx.fill(g, x + 1, y + 1, w - 2, h - 2, 0x14FFFFFF);
			Gfx.icon(g, Icon.PENCIL, x + w - 13, y + 4, 10, St.text(), St.accent());
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 && button != 1) return false;
			askRename(box);
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Puts the held Pokemon into the first free place of box {@code b}. */
	void dropInBox(int b) {
		Pos to = store.freeIn(b);
		if (to == null) {
			say("Box " + (b + 1) + " is full", true);
			return;
		}
		drop(to);
	}

	private void badges(DrawContext g, Mon m, int x, int y, int s) {
		var ms = g.getMatrices();
		ms.push();
		float k = s >= 54 ? 1f : s >= 36 ? 0.75f : 0.5f;
		ms.translate(x, y, 0);
		ms.scale(k, k, 1f);
		int W = Math.round(s / k), H = Math.round(s / k);
		Gfx.text(g, "Lv" + m.level, 2, 2, St.dim());
		int pct = m.ivPercent();
		String iv = pct + "%";
		Gfx.textRight(g, iv, W - 2, 2, pct == 100 ? Theme.GOOD : pct >= 80 ? Theme.ACCENT_LIGHT : St.dim());
		String size = String.format(Locale.ROOT, "%.2f", m.scale);
		Gfx.text(g, size, 2, H - 10, m.scale >= 1.2f || m.scale <= 0.8f ? Theme.CONFLICT : St.text());
		String mark = (m.shiny ? "★" : "") + (m.hiddenAbility ? "H" : "") + (m.skins().isEmpty() ? "" : "S")
			+ (PcSearch.betterCopy(m) != null ? "C" : "");
		if (!mark.isEmpty()) Gfx.textRight(g, mark, W - 2, H - 10, Theme.CONFLICT);
		ms.pop();
	}

	/**
	 * The model part: big model, name, level, types (and the clean-up hint). With a part lying in it (e.g. the values)
	 * the model stands in the free room beside it; the name line runs across the whole part when nothing lies in its
	 * bottom (1.23.1).
	 */
	private void model(DrawContext g, Mon m, Object raw, float delta) {
		int[] full = rects.get(Part.MODEL), r = area(Part.MODEL);
		if (m == null) {
			Gfx.textCentered(g, "Point at a Pokemon", r[0] + r[2] / 2, r[1] + r[3] / 2 - 4, St.muted());
			return;
		}
		Mon better = PcSearch.betterCopy(m);
		int lineH = 22 + (better != null ? 11 : 0) + 6;
		boolean wide = full != r;
		for (var e : nested.entrySet()) if (e.getValue() == Part.MODEL && LayoutEditor.overlapsArea(rects.get(e.getKey()), full[0], full[1] + full[3] - lineH - 4, full[2], lineH + 4)) wide = false;
		int[] line = wide ? full : r; // where the name line goes
		int x = line[0] + 8, w = line[2] - 16;
		int bottom = Math.min(r[1] + r[3], line[1] + line[3] - lineH) - 2;
		int mw = r[2] - 16, top = r[1] + 8;
		int ms = Math.max(0, Math.min(mw, bottom - top));
		var mx = g.getMatrices();
		if (ms >= 24 && raw != null) Models.draw(g, raw, r[0] + 8 + (mw - ms) / 2, top, ms, delta, true, 0, 1.2f);
		mx.push();
		mx.translate(0, 0, 120);
		int y = line[1] + line[3] - 6 - 22 - (better != null ? 11 : 0);
		Gfx.text(g, Gfx.trim(m.name + " " + m.genderMark(), w - 44), x, y, m.shiny ? Theme.CONFLICT : Theme.WHITE);
		Gfx.textRight(g, "Lv. " + m.level, x + w, y, St.dim());
		int cx = x;
		for (String t : m.types) cx += Draw.chip(g, t, cx, y + 11) + 2;
		if (!m.tera.isEmpty()) Gfx.text(g, Gfx.trim("Tera " + m.tera, x + w - cx - 2), cx + 2, y + 12, St.muted());
		if (better != null) Gfx.text(g, Gfx.trim("Clean-up: better copy in " + better.where(), w), x, line[1] + line[3] - 6 - 9, Theme.CONFLICT);
		mx.pop();
	}

	/** The rows the info part can show, in this order, with what each tells (for the settings). */
	public static final String[][] INFO_ROWS = {
		{"Ability", "The ability (H = hidden) and, in the tooltip, what it does."},
		{"Nature", "The nature with the stat it raises and lowers (a mint's nature when minted)."},
		{"Item", "The held item."},
		{"Form", "The form (Delta, Bond, Galarian ...)."},
		{"Size", "The size (orange: very big or very small)."},
		{"Skin", "The skins the Pokemon wears."},
		{"Friendship", "Friendship out of 255 (green: full)."},
		{"Ball", "The ball it was caught in."},
		{"Minted", "Whether a mint changed the nature, and the nature before."},
		{"Game marks", "Cobblemon's marks the Pokemon has, and the one it shows."},
		{"Trainer", "Its original trainer."},
		{"Eggs", "Its egg groups."},
		{"Mark", "Your own marks on it."},
		{"Where", "The party or the box and place it is in."}};

	/** All info rows of the shown Pokemon (for the part's tooltip) and whether some did not fit. */
	private String infoTip = "";

	/**
	 * The info rows in one or two columns, most important first (1.32.0, owner 2026-12-30: "the abilities are not shown
	 * in the PC": with the Form row of 1.25.1 the Ability row came sixth and a small info part cut it off). Rows go
	 * across the columns; what does not fit is counted in the last place ("+3 more") and the part's tooltip shows every
	 * row and what the ability does.
	 */
	private void info(DrawContext g, Mon m) {
		int[] r = area(Part.INFO);
		infoTip = "";
		if (m == null) return;
		int x = r[0] + 8, w = r[2] - 16, y = r[1] + 6;
		int cols = w >= 230 ? 2 : 1;
		SpeciesData.Info info = m.info();
		int[] nat = Dex.nature(m.effectiveNature());
		List<String> skins = m.skins();
		String eggs = info == null ? "unknown" : String.join(", ", info.eggGroups().stream().map(SpeciesData::eggLabel).toList());
		String marks = m.gameMarks.isEmpty() ? "None" : m.gameMarks.size() == 1 ? m.gameMarks.get(0)
			: m.gameMarks.size() + (m.shownMark.isEmpty() ? "" : ", shows " + m.shownMark);
		List<String[]> rows = new java.util.ArrayList<>(List.of(new String[][] {
			{"Ability", m.ability.isEmpty() ? "-" : m.ability + (m.hiddenAbility ? " (H)" : "")},
			{"Nature", m.effectiveNature() + (nat[0] >= 0 ? " +" + Dex.STATS[nat[0]] + " -" + Dex.STATS[nat[1]] : "")},
			{"Item", m.heldItem.isEmpty() ? "None" : m.heldItem},
			{"Form", m.form().shown()},
			{"Size", String.format(Locale.ROOT, "%.2f", m.scale)},
			{"Skin", skins.isEmpty() ? "None" : String.join(", ", skins)},
			{"Friendship", m.friendship < 0 ? "-" : m.friendship + " / 255"},
			{"Ball", m.ball.isEmpty() ? "-" : m.ball},
			{"Minted", m.mintedNature.isEmpty() ? "No" : "Yes (was " + m.nature + ")"},
			{"Game marks", marks},
			{"Trainer", m.trainer.isEmpty() ? "-" : m.trainer},
			{"Eggs", eggs},
			{"Mark", markText(m)},
			{"Where", m.where()}}));
		rows.removeIf(row -> Config.get().pcInfoHidden.contains(row[0])); // switched off in the settings (PC info)
		if (rows.isEmpty()) return;
		int fit = Math.max(1, (r[3] - 8) / 10);
		int places = fit * cols;
		boolean cut = rows.size() > places;
		int shownRows = cut ? places - 1 : rows.size();
		// the tooltip: every row, the ability's text, the marks one by one
		StringBuilder tip = new StringBuilder();
		for (String[] row : rows) tip.append(tip.length() == 0 ? "" : "\n").append(row[0]).append(": ").append(row[1]);
		List<String> off = Config.get().pcInfoHidden;
		if (!m.abilityDesc.isEmpty() && !off.contains("Ability")) tip.append("\n\n").append(m.ability).append(": ").append(m.abilityDesc);
		if (m.gameMarks.size() > 1 && !off.contains("Game marks")) tip.append("\n\nMarks: ").append(String.join(", ", m.gameMarks));
		infoTip = tip.toString();
		int colW = (w - (cols - 1) * 10) / cols;
		var mx = g.getMatrices();
		mx.push();
		mx.translate(0, 0, 120);
		for (int i = 0; i < shownRows; i++) {
			int c = i % cols, rr = i / cols;
			String label = rows.get(i)[0];
			int vc = St.text();
			switch (label) { // by label (1.25.1: the Form row moved the others down)
				case "Size" -> { if (m.scale >= 1.2f || m.scale <= 0.8f) vc = Theme.CONFLICT; }
				case "Form" -> { if (!m.form().plain()) vc = Theme.ACCENT_LIGHT; }
				case "Skin" -> { if (!skins.isEmpty()) vc = Theme.CONFLICT; }
				case "Ability" -> { if (m.hiddenAbility) vc = Theme.CONFLICT; }
				case "Minted" -> { if (m.mintedNature.isEmpty()) vc = St.muted(); }
				case "Friendship" -> { if (m.friendship >= 255) vc = Theme.GOOD; }
				case "Game marks", "Trainer" -> { if (rows.get(i)[1].equals("None") || rows.get(i)[1].equals("-")) vc = St.muted(); }
				case "Where" -> vc = St.muted();
				case "Mark" -> {
					List<Marks.Tag> mk = Marks.of(m.uuid);
					vc = mk.isEmpty() ? St.muted() : mk.get(0).color;
				}
				default -> {}
			}
			Draw.kv(g, label, rows.get(i)[1], x + c * (colW + 10), y + rr * 10, colW, vc);
		}
		if (cut) {
			int i = shownRows, c = i % cols, rr = i / cols;
			Gfx.text(g, Gfx.trim("+" + (rows.size() - shownRows) + " more (point here)", colW), x + c * (colW + 10), y + rr * 10, St.muted());
		}
		mx.pop();
	}

	/** Over the info part: its tooltip with every row (1.32.0). */
	final class InfoTip extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {}

		@Override
		public String tooltipAt(double mx, double my) {
			return editor != null || infoTip.isEmpty() ? null : infoTip;
		}
	}

	/** The moves part. */
	private void moves(DrawContext g, Mon m) {
		int[] r = area(Part.MOVES);
		int x = r[0] + 8, w = r[2] - 16, y = r[1] + 6;
		var mx = g.getMatrices();
		mx.push();
		mx.translate(0, 0, 120);
		Draw.header(g, "MOVES", null, x, y, w, 0);
		y += 12;
		if (m == null) {
			mx.pop();
			return;
		}
		int mcols = w >= 200 ? 2 : 1;
		int mw = (w - (mcols - 1) * 6) / mcols;
		if (m.moves.isEmpty()) Gfx.text(g, "No moves known", x, y + 4, St.muted());
		for (int i = 0; i < m.moves.size(); i++) {
			int bx = x + (i % mcols) * (mw + 6), by = y + (i / mcols) * 22;
			if (by + 20 > r[1] + r[3] - 2) break;
			move(g, m.moves.get(i), bx, by, mw);
		}
		mx.pop();
	}

	private static void move(DrawContext g, Mon.MoveInfo mv, int x, int y, int w) {
		Gfx.fill(g, x, y, w, 20, 0x08FFFFFF);
		Gfx.fill(g, x, y, 2, 20, Dex.typeColor(mv.type()));
		String pp = mv.maxPp() > 0 ? mv.pp() + "/" + mv.maxPp() : "";
		Gfx.text(g, Gfx.trim(mv.name(), w - 10 - Gfx.width(pp)), x + 5, y + 1, Theme.WHITE);
		if (!pp.isEmpty()) Gfx.textRight(g, pp, x + w - 2, y + 1, mv.pp() == 0 ? Theme.CONFLICT : St.dim());
		int tx = x + 5 + Draw.chip(g, mv.type(), x + 5, y + 10) + 3;
		String cat = mv.category().isEmpty() ? "" : mv.category().startsWith("phys") || mv.category().startsWith("PHYS") ? "Phys."
			: mv.category().toLowerCase(Locale.ROOT).startsWith("spec") ? "Spec." : "Status";
		String num = mv.power() > 0 ? mv.power() + " / " + (mv.accuracy() > 0 ? mv.accuracy() + "%" : "-")
			: mv.accuracy() > 0 ? mv.accuracy() + "%" : "-";
		if (tx + Gfx.width(cat) + 4 < x + w - 2 - Gfx.width(num)) Gfx.text(g, cat, tx, y + 11, St.muted());
		if (x + w - 2 - Gfx.width(num) > tx - 3) Gfx.textRight(g, num, x + w - 2, y + 11, St.text());
	}

	/**
	 * The values part: IVs, EVs and base stats one under the other, or turned (R in the layout editor, owner
	 * 2026-12-21): one row per stat with the IV and EV bars side by side.
	 */
	private void values(DrawContext g, Mon m) {
		int[] r = area(Part.VALUES);
		int x = r[0] + 8, w = r[2] - 16, y = r[1] + 6, bottom = r[1] + r[3] - 4;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 120);
		if (m == null) {
			Draw.header(g, valuesH ? "VALUES" : "IVS", null, x, y, w, 0);
			g.getMatrices().pop();
			return;
		}
		int[] nat = Dex.nature(m.effectiveNature());
		if (valuesH) {
			String right = "IV " + m.ivTotal() + "/186 · EV " + m.evTotal() + "/510";
			Draw.header(g, "VALUES", Gfx.width(right) + 50 <= w ? right : m.ivTotal() + " · " + m.evTotal(), x, y, w, m.ivTotal() == 186 ? Theme.GOOD : St.dim());
			y += 11;
			int rowH = Math.max(8, Math.min(10, (bottom - y) / 6));
			int bx = x + 30, nw = Gfx.width("31 · 252") + 4, bw = Math.max(10, (w - 30 - nw - 4) / 2);
			for (int i = 0; i < 6; i++) {
				int yy = y + i * rowH;
				int lc = i == nat[0] ? Theme.GOOD : i == nat[1] ? 0xFFF87171 : St.dim();
				Gfx.text(g, Dex.STATS[i] + (i == nat[0] ? "+" : i == nat[1] ? "-" : ""), x, yy, lc);
				int iv = m.ivs[i], ev = m.evs[i];
				Gfx.fill(g, bx, yy + 2, bw, 4, 0x30FFFFFF);
				Gfx.fill(g, bx, yy + 2, bw * iv / 31, 4, iv == 31 ? Theme.GOOD : St.accent());
				Gfx.fill(g, bx + bw + 2, yy + 2, bw, 4, 0x30FFFFFF);
				Gfx.fill(g, bx + bw + 2, yy + 2, bw * Math.min(252, ev) / 252, 4, Theme.ACCENT_LIGHT);
				Gfx.textRight(g, iv + " · " + ev, x + w, yy, St.text());
			}
			g.getMatrices().pop();
			return;
		}
		Draw.header(g, "IVS", m.ivTotal() + "/186", x, y, w, m.ivTotal() == 186 ? Theme.GOOD : St.dim());
		if (y + 11 + 54 <= bottom) y = Draw.stats(g, m.ivs, 31, nat, x, y + 11, w, St.accent()) + 6;
		else y += 11;
		if (y + 11 + 54 <= bottom) {
			Draw.header(g, "EVS", m.evTotal() + "/510", x, y, w, St.dim());
			y = Draw.stats(g, m.evs, 252, nat, x, y + 11, w, Theme.ACCENT_LIGHT) + 6;
		}
		SpeciesData.Info info = m.info();
		if (info != null && y + 11 + 54 <= bottom) {
			int sum = 0;
			for (int v : info.base()) sum += v;
			Draw.header(g, "BASE", String.valueOf(sum), x, y, w, St.dim());
			Draw.stats(g, info.base(), 160, nat, x, y + 11, w, St.muted());
		}
		g.getMatrices().pop();
	}

	// ------------------------------------------------------------------ parts

	/** Grid and party: picking up, putting down, dragging, box scrolling. */
	final class Board extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {}

		/** Grid, party, bin and the box list's rows; not the search row above the grid. */
		@Override
		public boolean over(double mx, double my) {
			if (!visible) return false;
			if (list && mx >= listX && mx < listX + listW && my >= rowsTop() && my < listY + listH) return true;
			if (overBin(mx, my)) return false; // the Release button
			int[] g = rects.get(Part.GRID);
			if (mx >= g[0] && mx < g[0] + g[2] && my >= g[1] && my < g[1] + g[3]) return true;
			int[] p = area(Part.PARTY);
			return shown(Part.PARTY) && mx >= p[0] && mx < p[0] + p[2] && my >= p[1] + 14 && my < p[1] + p[3];
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Pos p = placeAt(mx, my);
			if (button == 0 && GlassPc.this.held != null && overBin(mx, my)) {
				releaseHeld();
				return true;
			}
			int row = listRowAt(mx, my);
			if (row >= 0 && button == 0) {
				if (GlassPc.this.held != null) dropInBox(row);
				else setBox(row);
				return true;
			}
			if (row >= 0 && button == 1 && GlassPc.this.held == null) {
				askRename(row);
				return true;
			}
			if (button == 1) {
				if (GlassPc.this.held != null) cancel();
				else if (p != null && store.at(p) != null && Config.get().pcMarks) openPopup(new MarksUi.MarkPopup(GlassPc.this, PcStore.uuid(store.at(p)), monAt(p).name));
				return true;
			}
			if (button != 0) return false;
			if (p == null) return GlassPc.this.held != null;
			if (GlassPc.this.held == null) {
				if (store.at(p) == null) {
					Object ghost = !p.party() && Config.get().pcGhosts ? Homes.partyMonHome(store, p) : null;
					if (ghost != null) putBack(PcStore.uuid(ghost));
					return true;
				}
				if (Screen.hasShiftDown()) {
					quick(p);
					return true;
				}
				pick(p);
				pressAt = p;
				pressX = mx;
				pressY = my;
				dragged = false;
				return true;
			}
			pressAt = null;
			drop(p);
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (pressAt != null && Math.abs(mx - pressX) + Math.abs(my - pressY) > 4) dragged = true;
		}

		@Override
		public void release(double mx, double my, int button) {
			if (button != 0 || pressAt == null) return;
			Pos from = pressAt;
			pressAt = null;
			if (!dragged || GlassPc.this.held == null || !GlassPc.this.held.equals(from)) return; // plain click: keeps holding
			if (overBin(mx, my)) {
				releaseHeld();
				return;
			}
			int row = listRowAt(mx, my);
			if (row >= 0) {
				dropInBox(row);
				return;
			}
			Pos p = placeAt(mx, my);
			if (p == null) cancel();
			else if (!p.equals(from)) drop(p);
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			if (list && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				scrollList(amount);
				return true;
			}
			setBox(box + (amount < 0 ? 1 : -1));
			return true;
		}
	}

	/** The selected Pokemon's marks as chips under the stage, and "+ Mark" (1.21.0). */
	final class MarksRow extends Comp {
		private final java.util.List<int[]> chips = new java.util.ArrayList<>();

		Mon target() {
			Pos p = GlassPc.this.held != null ? GlassPc.this.held : selected;
			Mon m = p == null ? null : monAt(p);
			return m == null && editor != null ? sampleMon() : m;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			chips.clear();
			Mon m = target();
			if (m == null || m.uuid == null || runPanel != null) return; // the bar of a running sort lies over it
			var mm = g.getMatrices();
			mm.push();
			mm.translate(0, 0, 130);
			int cx = x;
			java.util.List<Marks.Tag> tags = Marks.of(m.uuid);
			int aw = Gfx.width("+ Mark") + 8;
			for (int i = 0; i < tags.size(); i++) {
				Marks.Tag t = tags.get(i);
				int cw = Gfx.width(t.name) + 12;
				int rest = tags.size() - i - 1, moreW = rest > 0 ? Gfx.width("+" + rest) + 8 + 3 : 0;
				if (cx + cw + moreW > x + w - aw - 3) { // the rest as "+N" (all names stand in the Mark row above)
					String more = "+" + (tags.size() - i);
					int mw = Gfx.width(more) + 8;
					Gfx.fill(g, cx, y, mw, h, BACKING);
					Gfx.outline(g, cx, y, mw, h, FRAME);
					Gfx.text(g, more, cx + 4, y + 4, St.dim());
					chips.add(new int[] {cx, mw});
					cx += mw + 3;
					break;
				}
				boolean ov = mx >= cx && mx < cx + cw && my >= y && my < y + h;
				Gfx.fill(g, cx, y, cw, h, ov ? 0xE0272B32 : BACKING);
				Gfx.outline(g, cx, y, cw, h, t.color);
				Gfx.fill(g, cx + 3, y + 5, 4, 6, t.color);
				Gfx.text(g, t.name, cx + 9, y + 4, St.text());
				chips.add(new int[] {cx, cw});
				cx += cw + 3;
			}
			boolean ov = mx >= cx && mx < cx + aw && my >= y && my < y + h;
			Gfx.fill(g, cx, y, aw, h, ov ? 0xE0272B32 : BACKING);
			Gfx.outline(g, cx, y, aw, h, ov ? St.accent() : FRAME);
			Gfx.text(g, "+ Mark", cx + 4, y + 4, ov ? Theme.WHITE : St.dim());
			chips.add(new int[] {cx, aw});
			mm.pop();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Mon m = target();
			if (m == null || m.uuid == null) return false;
			for (int[] c : chips) if (mx >= c[0] && mx < c[0] + c[1]) {
				openPopup(new MarksUi.MarkPopup(GlassPc.this, m.uuid, m.name));
				return true;
			}
			return false;
		}

		@Override
		public boolean interactive() {
			return !chips.isEmpty();
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return chips.isEmpty() ? null : "Marks of the selected Pokemon: click to change  (also: right click a Pokemon)";
		}
	}

	/**
	 * Search hits per box as small chips; click one to open that box. When they do not all fit (small window, big GUI
	 * scale, many boxes with hits; owner 2026-12-20), the last chip is "+N" and opens a drop-down with every box that
	 * has hits.
	 */
	final class HitStrip extends Comp {
		private final java.util.List<int[]> chips = new java.util.ArrayList<>();
		private int moreX = -1, moreW;
		String benchInfo = "";

		private String label(Map.Entry<Integer, Integer> e) {
			return (e.getKey() < 0 ? "Party" : String.valueOf(e.getKey() + 1)) + " (" + e.getValue() + ")";
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			chips.clear();
			moreX = -1;
			if (!PcSearch.active()) return;
			Map<Integer, Integer> hits = PcSearch.hits();
			int cx = x;
			if (hits.isEmpty()) {
				Gfx.fill(g, cx, y + 1, Gfx.width("No match") + 8, 16, BACKING);
				Gfx.text(g, "No match", cx + 4, y + 5, St.dim());
				return;
			}
			java.util.List<Map.Entry<Integer, Integer>> list = new java.util.ArrayList<>(hits.entrySet());
			int w = benchStripW > 0 ? benchStripW : this.w;
			int all = 0;
			for (var e : list) all += Gfx.width(label(e)) + 12;
			boolean fits = all - 4 <= w;
			int shown = 0;
			for (int i = 0; i < list.size(); i++) {
				var e = list.get(i);
				String s = label(e);
				int cw = Gfx.width(s) + 8;
				// keep room for the "+N" chip when the rest does not fit
				int rest = list.size() - i - 1;
				int moreRoom = fits ? 0 : Gfx.width("+" + rest) + 8 + 11 + 4;
				if (cx + cw + (rest > 0 ? moreRoom : 0) > x + w) break;
				boolean on = e.getKey() == box;
				boolean ov = mx >= cx && mx < cx + cw && my >= y + 1 && my < y + 17;
				Gfx.fill(g, cx, y + 1, cw, 16, on ? Theme.SELECTED : ov ? 0xD0272B32 : BACKING);
				Gfx.text(g, s, cx + 4, y + 5, Theme.CONFLICT);
				chips.add(new int[] {cx, cw, e.getKey()});
				cx += cw + 4;
				shown++;
			}
			if (shown < list.size()) {
				String t = "+" + (list.size() - shown);
				moreW = Gfx.width(t) + 8 + 11;
				moreX = cx;
				boolean ov = mx >= cx && mx < cx + moreW && my >= y + 1 && my < y + 17;
				Gfx.fill(g, cx, y + 1, moreW, 16, ov ? 0xD0272B32 : BACKING);
				Gfx.outline(g, cx, y + 1, moreW, 16, 0x60F59E0B);
				Gfx.text(g, t, cx + 4, y + 5, Theme.CONFLICT);
				Gfx.icon(g, Icon.ARROW_DOWN, cx + moreW - 13, y + 4, 10, ov ? Theme.WHITE : St.dim(), Theme.CONFLICT);
			}
			benchInfo = "boxes with hits " + list.size() + ", chips " + shown + (moreX >= 0 ? ", +" + (list.size() - shown) : "");
		}

		@Override
		public boolean click(double mx, double my, int button) {
			for (int[] c : chips) if (mx >= c[0] && mx < c[0] + c[1] && c[2] >= 0) {
				setBox(c[2]);
				return true;
			}
			if (moreX >= 0 && mx >= moreX && mx < moreX + moreW && my >= y + 1 && my < y + 17) {
				openPopup(new HitMenu(moreX, y + 18));
				return true;
			}
			return false;
		}
	}

	public static int benchStripW = -1;

	/** Bench: the popup on top, or null. */
	public Popup benchTop() {
		return popups.isEmpty() ? null : popups.get(popups.size() - 1);
	}

	public String benchEditor() {
		return editor == null ? "closed" : "open, selected " + editor.sel;
	}

	public int[] benchRect(String part) {
		Part p = Part.valueOf(part);
		return (editor != null ? editor.rects : rects).get(p).clone();
	}

	public boolean benchValuesH() {
		return editor != null ? editor.turned : valuesH;
	}

	/** For the bench: opens team 1 from the team list part, as pointing at it does; false without that part. */
	public boolean benchOpenPinned() {
		for (Comp c : root.children)
			if (c instanceof TeamsUi.Pinned p && !Teams.all().isEmpty()) {
				openPopup(new TeamsUi.TeamMenu(this, Teams.all().get(0), p));
				return true;
			}
		return false;
	}

	/** For the bench: where the open team is drawn ({x, y, w, h}), or null. */
	public int[] benchTeamBox() {
		if (benchTop() instanceof TeamsUi.TeamMenu tm && tm.pw > 0) return new int[] {tm.px, tm.py, tm.pw, tm.ph};
		return null;
	}

	public String benchHidden() {
		return editor != null ? editor.hidden.toString() : "-";
	}

	public void benchToggle(String part) {
		if (editor != null) editor.toggle(Part.valueOf(part));
	}

	public int benchQueueMoves() {
		return lastQueueMoves;
	}

	/** Bench: picks a Pokemon up (as a click would). */
	public void benchHold(Pos p) {
		cancel();
		pick(p);
	}

	/** Bench: what the hit strip shows; opens the drop-down when there is one. */
	public String benchHits(boolean open) {
		for (Comp c : root.children) if (c instanceof HitStrip hs) {
			if (open && hs.moreX >= 0) openPopup(new HitMenu(hs.moreX, hs.y + 18));
			return hs.benchInfo + (open ? ", menu open " + !popups.isEmpty() : "");
		}
		return "no strip";
	}

	/** Every box with search hits (a list that scrolls when it is long); click one to open it. */
	final class HitMenu extends Popup {
		private final int ax, ay;

		HitMenu(int ax, int ay) {
			super(null);
			this.ax = ax;
			this.ay = ay;
			modal = false;
			closeOnOutside = true;
		}

		@Override
		protected void build(int sw, int sh) {
			java.util.List<ListView.Row> rows = new java.util.ArrayList<>();
			int w = 120;
			for (var e : PcSearch.hits().entrySet()) {
				int b = e.getKey();
				String name = b < 0 ? "Party" : (b + 1) + "  " + (b < names.length ? names[b] : "Box " + (b + 1));
				ListView.Row r = new ListView.Row(name).right(String.valueOf(e.getValue())).data(b);
				if (b == box) r.color(Theme.WHITE);
				rows.add(r);
				w = Math.max(w, Gfx.width(name) + Gfx.width(String.valueOf(e.getValue())) + 30);
			}
			w = Math.min(w, Math.max(120, sw - 8));
			ListView lv = new ListView();
			lv.setRows(rows);
			int want = rows.size() * lv.rowH + 6;
			int room = Math.max(lv.rowH * 3 + 6, sh - ay - 4);
			int h = Math.min(want, room);
			int px = Math.max(4, Math.min(ax, sw - w - 4)), py = ay + h > sh - 2 ? Math.max(2, sh - h - 2) : ay;
			bounds(px, py, w, h);
			lv.onSelect = r -> {
				close();
				if (r.data instanceof Integer b && b >= 0) setBox(b);
			};
			for (int i = 0; i < rows.size(); i++) if (rows.get(i).data instanceof Integer b && b == box) lv.selected = i;
			add(lv).bounds(px, py, w, h);
			if (lv.selected >= 0) lv.scrollTo(lv.selected);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, 0xA0F59E0B);
			for (Comp c : children) c.render(g, mx, my, delta);
		}
	}
}
