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
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import org.lwjgl.glfw.GLFW;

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
public final class GlassPc extends KScreen {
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
		// 1.21.0 (owner 2026-12-21, design "Main"): the party is a column right of the grid with Release under it, the
		// box list runs the full height on the right; Sort, Marks and Team sit in the box row. Small windows fall back
		// step by step: no box list, no values column, finally the party as a row under the grid with the bin.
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
		int areaEnd = partyCol ? partyX + partyW : rightX + gridW; // toolbar, search and status span the grid (+ party)
		if (partyCol) {
			partyY = gridY + 14;
			partyRowH = (gridH - 22 - 14) / 6;
			relX = partyX;
			relW = partyW;
			relH = 18;
			relY = gridY + gridH - 18;
		} else {
			partyY = gridY + gridH + 10 + 16;
			partyRowH = pcell;
		}
		listX = areaEnd + 8;
		listY = topY;
		listH = totalH;
		rightEnd = list ? listX + listW : areaEnd;
		if (!list) listW = 0;

		// box row: < box > hits ... Sort Marks Team ; Cobblemon PC and Close go on top of the box list when it is there
		add(new Button(Icon.ARROW_LEFT, () -> setBox(box - 1)).tip("Previous box  [Left]")).bounds(rightX, topY, 18, 18);
		add(new Button(Icon.ARROW_RIGHT, () -> setBox(box + 1)).tip("Next box  [Right]")).bounds(rightX + 120, topY, 18, 18);
		int tr = areaEnd; // right end of the box row
		Button close = new Button(Icon.CLOSE, this::close).tip("Close  [Esc]");
		Button classic = new Button("Cobblemon PC", this::openClassic).withIcon(Icon.EXTERNAL);
		classic.tip("Cobblemon's own PC screen  [C]");
		if (list) {
			add(close).bounds(listX + listW - 18, topY, 18, 18);
			int cw = Math.min(classic.preferredWidth(), listW - 22);
			add(classic).bounds(listX + listW - 18 - 4 - cw, topY, cw, 18);
		} else {
			add(close).bounds(tr - 18, topY, 18, 18);
			Button cl = new Button(Icon.EXTERNAL, this::openClassic).tip("Cobblemon's own PC screen  [C]");
			add(cl).bounds(tr - 18 - 4 - 18, topY, 18, 18);
			tr -= 44;
		}
		teamButton = new TeamsUi.Drop(TeamsUi::buttonLabel, this::openTeams).tip("Your teams: point at one to see it, Swap with party, New team ...\nHold a Pokemon over it to put it into a team");
		int tw = Math.max(60, Math.min(124, teamButton.preferredWidth()));
		Button sort = new Button("Sort", this::openSort).withIcon(Icon.LIST).enabledWhen(() -> !queueRunning());
		sort.tip("Sort boxes: name, National Dex, level, IVs, type ...\nThe Pokemon really move");
		Button marks = new Button("Marks", () -> openMarks()).withIcon(Icon.BRUSH);
		marks.tip("Your marks: names, colours, order");
		boolean small = tr - (rightX + 144) - (sort.preferredWidth() + 4 + marks.preferredWidth() + 4 + tw) < 70;
		if (small) {
			sort = new Button(Icon.LIST, this::openSort).enabledWhen(() -> !queueRunning()).tip("Sort boxes  (the Pokemon really move)");
			marks = new Button(Icon.BRUSH, () -> openMarks()).tip("Marks: names, colours, order");
		}
		boolean showSort = Config.get().pcSort, showMarks = Config.get().pcMarks, showTeams = Config.get().pcTeams;
		int sw0 = !showSort ? 0 : small ? 18 : sort.preferredWidth(), mw0 = !showMarks ? 0 : small ? 18 : marks.preferredWidth();
		tw = !showTeams ? 0 : Math.max(54, Math.min(tw, tr - (rightX + 144) - sw0 - mw0 - 8 - 40));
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
		if (showSort) {
			bx -= sw0;
			add(sort).bounds(bx, topY, sw0, 18);
			bx -= 4;
		}
		add(new HitStrip()).bounds(rightX + 144, topY, Math.max(0, bx - (rightX + 144)), 18);

		// search + filters
		int sy = topY + 24;
		int fw = Math.min(170, Math.max(90, (areaEnd - rightX) / 3));
		search = new TextBox(this, PcSearch.query, 30).placeholder("Search: name, mark, nature, move ...");
		search.onChange(s -> PcSearch.query = s);
		search.tip("Every word must match: name, species, mark, nature, ability,\nmove, held item, type, skin, \"shiny\", \"hidden\"  [Ctrl+F]");
		add(search).bounds(rightX, sy, fw, 16);
		int fx = rightX + fw + 6;
		for (PcOverlay.Filter f : PcOverlay.Filter.values()) {
			if (f == PcOverlay.Filter.CLEANUP && !Config.get().cleanupHints) continue;
			Button b = new Button(f.label, () -> PcOverlay.active = PcOverlay.active == f ? null : f).activeWhen(() -> PcOverlay.active == f);
			b.tip(f.tip);
			int bw = b.preferredWidth();
			if (fx + bw > areaEnd) break;
			add(b).bounds(fx, sy, bw, 16);
			fx += bw + 4;
		}

		// Showdown text (owner 2026-12-03): the selected Pokemon and the whole party
		Button copy = new Button("Copy", () -> copyMon(selected)).withIcon(Icon.COPY);
		copy.tip("Copy the selected Pokemon as Showdown text  [Ctrl+C]\n(paste it into PoxBattle's team builder or Showdown)");
		int cpw = copy.preferredWidth();
		add(copy).bounds(stageX + stageW - 8 - cpw, stageY + stageH - 8 - 16, cpw, 16);
		copyButton = copy;
		if (Config.get().pcMarks) add(new MarksRow()).bounds(stageX + 8, stageY + stageH - 8 - 16, Math.max(0, stageW - 16 - cpw - 6), 16);
		Button cparty = new Button(partyCol ? "" : "Copy party", this::copyParty).withIcon(Icon.COPY);
		cparty.tip("Copy the whole party as Showdown text");
		if (partyCol) add(cparty).bounds(partyX + partyW - 14, gridY, 14, 12);
		else {
			int cpp = cparty.preferredWidth();
			add(cparty).bounds(rightX + gridW - cpp, partyY - 15, cpp, 12);
		}
		if (!partyCol) {
			binX = rightX + 6 * (pcell + gap);
			binW = Math.max(20, Math.min(Math.round(pcell * 1.25f), rightX + gridW - binX));
		} else {
			binX = relX;
			binW = relW;
		}
		// grid + party + box list (one component: clicks, drags, scrolling)
		add(new Board()).bounds(rightX, topY + 18 + 6 + 16 + 6, rightEnd - rightX, stageY + stageH - (topY + 18 + 6 + 16 + 6));
		if (partyCol) add(new Button("Release", this::askRelease).withIcon(Icon.TRASH).style(Button.Style.DANGER)
			.enabledWhen(() -> selected != null && store.canRelease(selected) && !queueRunning())
			.tip("Release the selected Pokemon (asks once)  [Delete]\nOr drop a held Pokemon here")).bounds(relX, relY, relW, relH);
		runPanel = null;
		if (queue != null && queue.running()) {
			int rw = stageX + stageW - ivX;
			runPanel = add(new SortUi.RunPanel(this));
			runPanel.bounds(ivX, stageY + stageH - 42, rw, 42);
			runPanel.build();
		}
	}

	/** The bin right of the party row, or the Release button under the party column: drop a Pokemon here to release it (asks once). */
	boolean overBin(double mx, double my) {
		if (partyCol) return mx >= relX && mx < relX + relW && my >= relY && my < relY + relH;
		return mx >= binX && mx < binX + binW && my >= partyY && my < partyY + pcell;
	}

	/** Middle of the bin (for the bench). */
	public double[] binCenter() {
		if (partyCol) return new double[] {relX + relW / 2.0, relY + relH / 2.0};
		return new double[] {binX + binW / 2.0, partyY + pcell / 2.0};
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
		if (p.party()) return new int[] {rightX + p.slot() * (pcell + gap), partyY, pcell, pcell, pcell};
		int c = p.slot() % COLS, r = p.slot() / COLS;
		return new int[] {rightX + c * (cell + gap), gridY + r * (cell + gap), cell, cell, cell};
	}

	/** The place under the mouse (open box or party), or null. */
	Pos placeAt(double mx, double my) {
		int n = store.boxSize(box);
		for (int i = 0; i < n && i < COLS * ROWS; i++) {
			int[] q = place(new Pos(box, i));
			if (mx >= q[0] && mx < q[0] + q[3] && my >= q[1] && my < q[1] + q[4]) return new Pos(box, i);
		}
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
		if (now - teamsSeenAt > 3000 && !Teams.all().isEmpty()) { // last-seen details of team members (shown when one goes missing)
			teamsSeenAt = now;
			Teams.remember(store.where(), this::monAt);
		}
		store.busy();
	}

	private long teamsSeenAt;

	// ------------------------------------------------------------------ sorting, marks, teams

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

	public void openMarks() {
		Mon m = selected == null ? null : monAt(selected);
		openPopup(new MarksUi.MarksWindow(this, m == null ? null : m.uuid, m == null ? null : m.name, null, false));
	}

	public void openTeams() {
		openPopup(new TeamsUi.TeamMenu(this, null));
	}

	/** The Team button's label changed (other team picked): the toolbar is laid out again. */
	void teamLabelChanged() {
		int keep = popups.size();
		if (keep == 0) rebuild();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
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
		switch (key) {
			case GLFW.GLFW_KEY_LEFT -> setBox(box - 1);
			case GLFW.GLFW_KEY_RIGHT -> setBox(box + 1);
			case GLFW.GLFW_KEY_C -> openClassic();
			case GLFW.GLFW_KEY_DELETE -> askRelease();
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
		hover = placeAt(mx, my);
		Gfx.fill(g, stageX, stageY, stageW, stageH, GLASS);
		if (ivBlock) Gfx.fill(g, ivX, stageY, ivW, stageH, GLASS);
		if (list) boxList(g, mx, my);

		// box label (on a dark backing, like every text here)
		Gfx.fill(g, rightX + 20, topY, 98, 18, BACKING);
		String label = store.boxName(box);
		Gfx.textCentered(g, Gfx.trim(label, 92), rightX + 69, topY + 1, Theme.WHITE);
		int filled = 0, n = store.boxSize(box);
		for (int i = 0; i < n; i++) if (store.at(new Pos(box, i)) != null) filled++;
		TeamsUi.small(g, (box + 1) + " / " + store.boxes() + "  ·  " + filled + "/" + n + " · " + Math.round(100f * filled / Math.max(1, n)) + " %",
			rightX + 69 - (int) (Gfx.width((box + 1) + " / " + store.boxes() + "  ·  " + filled + "/" + n + " · " + Math.round(100f * filled / Math.max(1, n)) + " %") * 0.375f),
			topY + 11, Theme.TEXT_DIM, 96);

		// cells
		for (int i = 0; i < n && i < COLS * ROWS; i++) cell(g, new Pos(box, i), delta);
		if (copyButton != null) copyButton.visible = selected != null && store.at(selected) != null && runPanel == null;
		int nx = rightX, nw = gridW, ny;
		if (partyCol) { // the party as a column on its own dark panel, Release under it
			int ph = relY - 4 - gridY;
			Gfx.fill(g, partyX, gridY, partyW, ph, BACKING);
			Gfx.outline(g, partyX, gridY, partyW, ph, FRAME);
			Draw.header(g, "PARTY", store.partyCount() + "/" + store.partySize(), partyX + 4, gridY + 2, partyW - 8 - 16, Theme.TEXT_DIM);
			if (held != null && overBin(mx, my)) Gfx.outline(g, relX - 1, relY - 1, relW + 2, relH + 2, Theme.WHITE);
			for (int i = 0; i < store.partySize(); i++) cell(g, new Pos(PcStore.PARTY, i), delta);
			nw = partyX + partyW - rightX;
			ny = gridY + gridH + 4;
		} else { // the party as a row on its own dark panel
			Gfx.fill(g, rightX - 6, partyY - 16, gridW + 12, pcell + 22 + HINT, BACKING);
			Gfx.outline(g, rightX - 6, partyY - 16, gridW + 12, pcell + 22 + HINT, FRAME);
			Draw.header(g, "PARTY", store.partyCount() + "/" + store.partySize(), rightX, partyY - 12, 6 * pcell + 5 * gap - 70, Theme.TEXT_DIM);
			bin(g, held != null && overBin(mx, my));
			for (int i = 0; i < store.partySize(); i++) cell(g, new Pos(PcStore.PARTY, i), delta);
			ny = partyY + pcell + 3;
		}
		stepQueue();
		// holding a Pokemon over the Team button opens the team list (then point at a team, click a place)
		if (held != null && teamButton != null && popups.isEmpty() && teamButton.over(mx, my)) {
			if (teamHoverSince == 0) teamHoverSince = System.currentTimeMillis();
			else if (System.currentTimeMillis() - teamHoverSince > 350) {
				teamHoverSince = 0;
				openTeams();
			}
		} else teamHoverSince = 0;

		// one line under the grid: what is going on, or what the mouse does
		long age = System.currentTimeMillis() - noteAt;
		if (store.busy()) Gfx.text(g, "Moving ...", nx, ny, Theme.TEXT_DIM);
		else if (!note.isEmpty() && age < 3500) {
			int a = age > 3000 ? (int) (255 * (3500 - age) / 500f) : 255;
			int col = (noteWarn ? Theme.CONFLICT : Theme.TEXT_DIM) & 0xFFFFFF | (Math.max(8, a) << 24);
			Gfx.text(g, Gfx.trim(note, nw), nx, ny, col);
		} else Gfx.text(g, Gfx.trim(held != null ? "Click a place, a box in the list, the Team button or Release  ·  Esc: put back"
			: "Click: pick up  ·  Shift-click: send  ·  Right click: marks  ·  Scroll: change box", nw), nx, ny, Theme.TEXT_MUTED);

		Mon shown = hover != null ? monAt(hover) : null;
		if (shown == null && held != null) shown = monAt(held);
		if (shown == null) shown = monAt(selected);
		Object shownRaw = shown == null ? null : shown.raw;
		stage(g, shown, shownRaw, delta);
		if (ivBlock) values(g, shown);
	}

	private long teamHoverSince;

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		if (held != null && !popups.isEmpty()) ghost(g, mx, my, delta); // e.g. while choosing a team place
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
				Gfx.text(g, Gfx.trim(pm.name, tw), tx, y + Math.max(1, s / 2 - 9), pm.shiny ? Theme.CONFLICT : Theme.TEXT);
				TeamsUi.small(g, "Lv " + pm.level + (pm.heldItem.isEmpty() ? "" : " · " + pm.heldItem), tx, y + Math.max(10, s / 2 + 1), Theme.TEXT_DIM, tw);
				mm.pop();
			} else TeamsUi.small(g, "empty", tx, y + s / 2 - 3, Theme.TEXT_MUTED, tw);
		}
		Gfx.fill(g, x, y, s, s, bg);
		Gfx.outline(g, x, y, s, s, FRAME);
		if (o == null) return;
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
		if (selected != null && selected.equals(p) && !isHeld) Gfx.outline(g, x, y, s, s, Theme.ACCENT_LIGHT);
		else if (m != null && PcSearch.active() && PcSearch.matches(m)) Gfx.outline(g, x, y, s, s, sc != 0 ? sc : Theme.CONFLICT);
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
		Gfx.fill(g, listX, hy, listW, listY + listH - hy, BACKING);
		Gfx.outline(g, listX, hy, listW, listY + listH - hy, FRAME);
		int all = 0, places = 0;
		for (int b = 0; b < fills.length; b++) {
			all += fills[b];
			places += store.boxSize(b);
		}
		Draw.header(g, "BOXES " + store.boxes(), (places == 0 ? 0 : Math.round(100f * all / places)) + " % full", listX + 6, hy + 4, listW - 12, Theme.TEXT_DIM);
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
			Gfx.text(g, num, x + 2, y + 2, Theme.TEXT_MUTED);
			String cnt = fills[b] + "/" + store.boxSize(b);
			Integer hc = hits.get(b);
			int right = x + w - 2 - Gfx.width(cnt);
			Gfx.text(g, cnt, right, y + 2, fills[b] == 0 ? Theme.TEXT_MUTED : Theme.TEXT_DIM);
			if (hc != null) {
				String hs = String.valueOf(hc);
				right -= Gfx.width(hs) + 4;
				Gfx.text(g, hs, right, y + 2, Theme.CONFLICT);
			}
			int nx = x + 2 + Gfx.width(String.valueOf(n)) + 5;
			Gfx.text(g, Gfx.trim(names[b], right - 4 - nx), nx, y + 2, b == box ? Theme.WHITE : Theme.TEXT);
			int size = Math.max(1, store.boxSize(b));
			Gfx.fill(g, x + 2, y + ROW - 4, w - 4, 2, 0x18FFFFFF);
			Gfx.fill(g, x + 2, y + ROW - 4, (w - 4) * fills[b] / size, 2, fills[b] >= size ? Theme.GOOD : fills[b] * 5 >= size * 4 ? Theme.ACCENT : Theme.LINE_A);
		}
		g.disableScissor();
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

	private void bin(DrawContext g, boolean hot) {
		int y = partyY, h = pcell;
		Gfx.fill(g, binX, y, binW, h, hot ? 0xC09F2B2B : BIN_BG);
		Gfx.outline(g, binX, y, binW, h, hot ? Theme.DANGER : 0xA0EF4444);
		int is = Math.min(16, h - 16);
		Gfx.icon(g, Icon.TRASH, binX + (binW - is) / 2, y + Math.max(2, h / 2 - is + 1), is, hot ? Theme.WHITE : 0xFFF3B0B0, Theme.DANGER);
		if (h >= 30) Gfx.textCentered(g, "Release", binX + binW / 2, y + h / 2 + 4, hot ? Theme.WHITE : 0xFFF3B0B0);
	}

	private void badges(DrawContext g, Mon m, int x, int y, int s) {
		var ms = g.getMatrices();
		ms.push();
		float k = s >= 54 ? 1f : s >= 36 ? 0.75f : 0.5f;
		ms.translate(x, y, 0);
		ms.scale(k, k, 1f);
		int W = Math.round(s / k), H = Math.round(s / k);
		Gfx.text(g, "Lv" + m.level, 2, 2, Theme.TEXT_DIM);
		int pct = m.ivPercent();
		String iv = pct + "%";
		Gfx.textRight(g, iv, W - 2, 2, pct == 100 ? Theme.GOOD : pct >= 80 ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM);
		String size = String.format(Locale.ROOT, "%.2f", m.scale);
		Gfx.text(g, size, 2, H - 10, m.scale >= 1.2f || m.scale <= 0.8f ? Theme.CONFLICT : Theme.TEXT);
		String mark = (m.shiny ? "★" : "") + (m.hiddenAbility ? "H" : "") + (m.skins().isEmpty() ? "" : "S")
			+ (PcSearch.betterCopy(m) != null ? "C" : "");
		if (!mark.isEmpty()) Gfx.textRight(g, mark, W - 2, H - 10, Theme.CONFLICT);
		ms.pop();
	}

	/** The stage: big model, name, types, details, moves (and IVs / EVs when the side block has no room). */
	private void stage(DrawContext g, Mon m, Object raw, float delta) {
		Mon better = m == null ? null : PcSearch.betterCopy(m);
		int x = stageX + 8, w = stageW - 16, top = stageY + 8, bottom = stageY + stageH - 8 - 20 - (better != null ? 12 : 0);
		if (m == null) {
			Gfx.textCentered(g, "Point at a Pokemon", stageX + stageW / 2, stageY + stageH / 2 - 4, Theme.TEXT_MUTED);
			return;
		}
		int cols = w >= 230 ? 2 : 1;
		int infoRows = (10 + cols - 1) / cols;
		int mcols = w >= 200 ? 2 : 1;
		int moveRows = (Math.max(1, m.moves.size()) + mcols - 1) / mcols;
		int headH = 24, infoH = infoRows * 10 + 4, movesH = 12 + moveRows * 22, ivH = ivBlock ? 0 : 2 * (10 + 54 + 4);
		int rest = bottom - top - headH - infoH - ivH;
		boolean showMoves = rest - movesH >= 50;
		if (showMoves) rest -= movesH;
		int ms = Math.max(0, Math.min(w, rest - 4));
		var mx = g.getMatrices();
		if (ms >= 30 && raw != null) Models.draw(g, raw, x + (w - ms) / 2, top, ms, delta, true, 0, 1f);
		mx.push();
		mx.translate(0, 0, 120);
		int y = top + Math.max(ms, 30) + 4;
		// name, level, types
		Gfx.text(g, Gfx.trim(m.name + " " + m.genderMark(), w - 44), x, y, m.shiny ? Theme.CONFLICT : Theme.WHITE);
		Gfx.textRight(g, "Lv. " + m.level, x + w, y, Theme.TEXT_DIM);
		int cx = x;
		for (String t : m.types) cx += Draw.chip(g, t, cx, y + 11) + 2;
		if (!m.tera.isEmpty()) Gfx.text(g, Gfx.trim("Tera " + m.tera, x + w - cx - 2), cx + 2, y + 12, Theme.TEXT_MUTED);
		y += headH;
		// details
		SpeciesData.Info info = m.info();
		int[] nat = Dex.nature(m.effectiveNature());
		List<String> skins = m.skins();
		String eggs = info == null ? "unknown" : String.join(", ", info.eggGroups().stream().map(SpeciesData::eggLabel).toList());
		String[][] rows = {
			{"Size", String.format(Locale.ROOT, "%.2f", m.scale)},
			{"Skin", skins.isEmpty() ? "None" : String.join(", ", skins)},
			{"Nature", m.effectiveNature() + (nat[0] >= 0 ? " +" + Dex.STATS[nat[0]] + " -" + Dex.STATS[nat[1]] : "")},
			{"Minted", m.mintedNature.isEmpty() ? "No" : "Yes (was " + m.nature + ")"},
			{"Ability", m.ability + (m.hiddenAbility ? " (H)" : "")},
			{"Item", m.heldItem.isEmpty() ? "None" : m.heldItem},
			{"Eggs", eggs},
			{"Ball", m.ball.isEmpty() ? "-" : m.ball},
			{"Where", m.where()},
			{"Mark", markText(m)}};
		int colW = (w - (cols - 1) * 10) / cols;
		for (int i = 0; i < rows.length; i++) {
			int c = i / infoRows, r = i % infoRows;
			int vc = Theme.TEXT;
			if (i == 1 && !skins.isEmpty() || i == 4 && m.hiddenAbility) vc = Theme.CONFLICT;
			if (i == 0 && (m.scale >= 1.2f || m.scale <= 0.8f)) vc = Theme.CONFLICT;
			if (i == 3 && m.mintedNature.isEmpty() || i == 8) vc = Theme.TEXT_MUTED;
			if (i == 9) {
				List<Marks.Tag> mk = Marks.of(m.uuid);
				vc = mk.isEmpty() ? Theme.TEXT_MUTED : mk.get(0).color;
			}
			Draw.kv(g, rows[i][0], rows[i][1], x + c * (colW + 10), y + r * 10, colW, vc);
		}
		y += infoH;
		if (!ivBlock) {
			Draw.header(g, "IVS", m.ivTotal() + "/186 " + m.ivPercent() + "%", x, y, w, m.ivTotal() == 186 ? Theme.GOOD : Theme.TEXT_DIM);
			y = Draw.stats(g, m.ivs, 31, nat, x, y + 10, w, Theme.ACCENT) + 4;
			Draw.header(g, "EVS", m.evTotal() + "/510", x, y, w, Theme.TEXT_DIM);
			y = Draw.stats(g, m.evs, 252, nat, x, y + 10, w, Theme.ACCENT_LIGHT) + 4;
		}
		if (showMoves) {
			Draw.header(g, "MOVES", null, x, y, w, 0);
			y += 12;
			int mw = (w - (mcols - 1) * 6) / mcols;
			if (m.moves.isEmpty()) Gfx.text(g, "No moves known", x, y + 4, Theme.TEXT_MUTED);
			for (int i = 0; i < m.moves.size(); i++) {
				Mon.MoveInfo mv = m.moves.get(i);
				int bx = x + (i % mcols) * (mw + 6), by = y + (i / mcols) * 22;
				move(g, mv, bx, by, mw);
			}
		}
		if (better != null) Gfx.text(g, Gfx.trim("Clean-up: better copy in " + better.where(), w), x, stageY + stageH - 8 - 16 - 12, Theme.CONFLICT);
		mx.pop();
	}

	private static void move(DrawContext g, Mon.MoveInfo mv, int x, int y, int w) {
		Gfx.fill(g, x, y, w, 20, 0x08FFFFFF);
		Gfx.fill(g, x, y, 2, 20, Dex.typeColor(mv.type()));
		String pp = mv.maxPp() > 0 ? mv.pp() + "/" + mv.maxPp() : "";
		Gfx.text(g, Gfx.trim(mv.name(), w - 10 - Gfx.width(pp)), x + 5, y + 1, Theme.WHITE);
		if (!pp.isEmpty()) Gfx.textRight(g, pp, x + w - 2, y + 1, mv.pp() == 0 ? Theme.CONFLICT : Theme.TEXT_DIM);
		int tx = x + 5 + Draw.chip(g, mv.type(), x + 5, y + 10) + 3;
		String cat = mv.category().isEmpty() ? "" : mv.category().startsWith("phys") || mv.category().startsWith("PHYS") ? "Phys."
			: mv.category().toLowerCase(Locale.ROOT).startsWith("spec") ? "Spec." : "Status";
		String num = mv.power() > 0 ? mv.power() + " / " + (mv.accuracy() > 0 ? mv.accuracy() + "%" : "-")
			: mv.accuracy() > 0 ? mv.accuracy() + "%" : "-";
		if (tx + Gfx.width(cat) + 4 < x + w - 2 - Gfx.width(num)) Gfx.text(g, cat, tx, y + 11, Theme.TEXT_MUTED);
		if (x + w - 2 - Gfx.width(num) > tx - 3) Gfx.textRight(g, num, x + w - 2, y + 11, Theme.TEXT);
	}

	/** The glass block right of the grid: IVs, EVs, base stats. */
	private void values(DrawContext g, Mon m) {
		int x = ivX + 8, w = ivW - 16, y = stageY + 8;
		if (m == null) {
			Draw.header(g, "IVS", null, x, y, w, 0);
			return;
		}
		int[] nat = Dex.nature(m.effectiveNature());
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 120);
		Draw.header(g, "IVS", m.ivTotal() + "/186", x, y, w, m.ivTotal() == 186 ? Theme.GOOD : Theme.TEXT_DIM);
		y = Draw.stats(g, m.ivs, 31, nat, x, y + 11, w, Theme.ACCENT) + 6;
		Draw.header(g, "EVS", m.evTotal() + "/510", x, y, w, Theme.TEXT_DIM);
		y = Draw.stats(g, m.evs, 252, nat, x, y + 11, w, Theme.ACCENT_LIGHT) + 6;
		SpeciesData.Info info = m.info();
		if (info != null && y + 11 + 54 <= stageY + stageH - 4) {
			int sum = 0;
			for (int v : info.base()) sum += v;
			Draw.header(g, "BASE", String.valueOf(sum), x, y, w, Theme.TEXT_DIM);
			Draw.stats(g, info.base(), 160, nat, x, y + 11, w, Theme.TEXT_MUTED);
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
			if (listRowAt(mx, my) >= 0 || list && mx >= listX && mx < listX + listW && my >= rowsTop() && my < listY + listH) return true;
			if (partyCol && overBin(mx, my)) return false; // the Release button
			return mx >= rightX && mx < (list ? listX : rightEnd) && my >= gridY && my < stageY + stageH;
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
			if (button == 1) {
				if (GlassPc.this.held != null) cancel();
				else if (p != null && store.at(p) != null && Config.get().pcMarks) openPopup(new MarksUi.MarkPopup(GlassPc.this, PcStore.uuid(store.at(p)), monAt(p).name));
				return true;
			}
			if (button != 0) return false;
			if (p == null) return GlassPc.this.held != null;
			if (GlassPc.this.held == null) {
				if (store.at(p) == null) return true;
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
			if (list && mx >= listX) {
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
			return p == null ? null : monAt(p);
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
					Gfx.text(g, more, cx + 4, y + 4, Theme.TEXT_DIM);
					chips.add(new int[] {cx, mw});
					cx += mw + 3;
					break;
				}
				boolean ov = mx >= cx && mx < cx + cw && my >= y && my < y + h;
				Gfx.fill(g, cx, y, cw, h, ov ? 0xE0272B32 : BACKING);
				Gfx.outline(g, cx, y, cw, h, t.color);
				Gfx.fill(g, cx + 3, y + 5, 4, 6, t.color);
				Gfx.text(g, t.name, cx + 9, y + 4, Theme.TEXT);
				chips.add(new int[] {cx, cw});
				cx += cw + 3;
			}
			boolean ov = mx >= cx && mx < cx + aw && my >= y && my < y + h;
			Gfx.fill(g, cx, y, aw, h, ov ? 0xE0272B32 : BACKING);
			Gfx.outline(g, cx, y, aw, h, ov ? Theme.ACCENT : FRAME);
			Gfx.text(g, "+ Mark", cx + 4, y + 4, ov ? Theme.WHITE : Theme.TEXT_DIM);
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
				Gfx.text(g, "No match", cx + 4, y + 5, Theme.TEXT_DIM);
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
				Gfx.icon(g, Icon.ARROW_DOWN, cx + moreW - 13, y + 4, 10, ov ? Theme.WHITE : Theme.TEXT_DIM, Theme.CONFLICT);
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
