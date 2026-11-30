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
	static final int SHELL = 0x400E0F12, GLASS = 0x800E0F12, CELL_EMPTY = 0x08FFFFFF, CELL_FULL = 0x0EFFFFFF,
		CELL_HOVER = 0x1CFFFFFF, CELL_TARGET = 0x403B82F6, FADE = 0xB80E0F12;
	static final int COLS = 6, ROWS = 5;

	/** The open one (for the bench and the key handling); null when closed. */
	public static GlassPc current;
	/** Set while Cobblemon's own PC is opened on purpose, so it is not replaced. */
	static Object classicOpen;

	final Object gui;
	public final PcStore store;
	public int box;

	// layout (GUI px)
	int cell, gap, pcell, stageX, stageY, stageW, stageH, rightX, gridY, gridW, gridH, partyY, ivX, ivW, topY;
	boolean ivBlock;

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
		if (classicOpen == screen) return;
		Object conf = R.call(screen, "getConfiguration");
		if (R.call(conf, "getSelectOverride") != null) return; // picking for something else (e.g. a pasture): keep Cobblemon's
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
		int m = 10;
		int availH = height - 2 * m, availW = width - 2 * m;
		int fixedV = 18 + 6 + 16 + 8 + 8 + 12;
		ivW = 120;
		cell = 0;
		for (int pass = 0; pass < 2 && cell == 0; pass++) {
			ivBlock = pass == 0;
			for (int c = 72; c >= 20; c--) {
				int g = Math.max(3, c / 12), p = Math.round(c * 0.8f);
				int gh = ROWS * c + (ROWS - 1) * g;
				if (fixedV + gh + p > availH) continue;
				int sw = Math.max(170, Math.min(300, Math.round(c * 4.6f)));
				int gw = COLS * c + (COLS - 1) * g;
				int total = sw + 14 + gw + (ivBlock ? 12 + ivW : 0);
				if (total > availW) continue;
				cell = c;
				gap = g;
				pcell = p;
				stageW = sw;
				break;
			}
		}
		if (cell == 0) { // very small window: smallest layout, may be cut
			ivBlock = false;
			cell = 20;
			gap = 3;
			pcell = 16;
			stageW = 150;
		}
		gridW = COLS * cell + (COLS - 1) * gap;
		gridH = ROWS * cell + (ROWS - 1) * gap;
		int totalW = stageW + 14 + gridW + (ivBlock ? 12 + ivW : 0);
		int totalH = fixedV + gridH + pcell;
		stageX = Math.max(m, (width - totalW) / 2);
		topY = Math.max(m / 2, (height - totalH) / 2);
		stageY = topY;
		stageH = totalH;
		rightX = stageX + stageW + 14;
		gridY = topY + 18 + 6 + 16 + 8;
		ivX = rightX + gridW + 12;
		partyY = gridY + gridH + 8 + 12;
		int rightEnd = ivBlock ? ivX + ivW : rightX + gridW;

		// box row
		add(new Button(Icon.ARROW_LEFT, () -> setBox(box - 1)).tip("Previous box  [A / Left]")).bounds(rightX, topY, 18, 18);
		add(new Button(Icon.ARROW_RIGHT, () -> setBox(box + 1)).tip("Next box  [D / Right]")).bounds(rightX + 120, topY, 18, 18);
		add(new Button(Icon.CLOSE, this::close).tip("Close  [Esc]")).bounds(rightEnd - 18, topY, 18, 18);
		Button classic = new Button("Cobblemon PC", this::openClassic).withIcon(Icon.EXTERNAL);
		classic.tip("Cobblemon's own PC screen  [C]");
		int cw = classic.preferredWidth();
		add(classic).bounds(rightEnd - 18 - 4 - cw, topY, cw, 18);
		add(new HitStrip()).bounds(rightX + 144, topY, Math.max(0, rightEnd - 18 - 8 - cw - (rightX + 144)), 18);

		// search + filters
		int sy = topY + 24;
		int fw = Math.min(170, Math.max(90, (rightEnd - rightX) / 3));
		search = new TextBox(this, PcSearch.query, 30).placeholder("Search: name, nature, ability, move ...");
		search.onChange(s -> PcSearch.query = s);
		search.tip("Every word must match: name, species, nature, ability,\nmove, held item, type, skin, \"shiny\", \"hidden\"  [Ctrl+F]");
		add(search).bounds(rightX, sy, fw, 16);
		int fx = rightX + fw + 6;
		for (PcOverlay.Filter f : PcOverlay.Filter.values()) {
			if (f == PcOverlay.Filter.CLEANUP && !Config.get().cleanupHints) continue;
			Button b = new Button(f.label, () -> PcOverlay.active = PcOverlay.active == f ? null : f).activeWhen(() -> PcOverlay.active == f);
			b.tip(f.tip);
			int bw = b.preferredWidth();
			if (fx + bw > rightEnd) break;
			add(b).bounds(fx, sy, bw, 16);
			fx += bw + 4;
		}

		// grid + party (one component: clicks, drags, scrolling)
		add(new Board()).bounds(rightX, gridY, Math.max(gridW, 6 * pcell + 5 * gap), partyY + pcell - gridY);

		// release
		Button rel = new Button("Release", this::askRelease).style(Button.Style.DANGER).withIcon(Icon.TRASH);
		rel.tip("Release the selected Pokemon (asks first)  [Del]");
		int rw = rel.preferredWidth();
		add(rel).bounds(stageX + stageW - 8 - rw, stageY + stageH - 8 - 16, rw, 16);
		releaseButton = rel;
	}

	private Button releaseButton;

	private <T extends Comp> T add(T c) {
		return root.add(c);
	}

	public void setBox(int b) {
		int n = store.boxes();
		if (n <= 0) return;
		box = ((b % n) + n) % n;
		sound("PC_CLICK");
	}

	// ------------------------------------------------------------------ places

	/** Top-left of a place on screen. */
	public int[] place(Pos p) {
		if (p.party()) return new int[] {rightX + p.slot() * (pcell + gap), partyY, pcell};
		int c = p.slot() % COLS, r = p.slot() / COLS;
		return new int[] {rightX + c * (cell + gap), gridY + r * (cell + gap), cell};
	}

	/** The place under the mouse (open box or party), or null. */
	Pos placeAt(double mx, double my) {
		int n = store.boxSize(box);
		for (int i = 0; i < n && i < COLS * ROWS; i++) {
			int[] q = place(new Pos(box, i));
			if (mx >= q[0] && mx < q[0] + q[2] && my >= q[1] && my < q[1] + q[2]) return new Pos(box, i);
		}
		for (int i = 0; i < store.partySize(); i++) {
			int[] q = place(new Pos(PcStore.PARTY, i));
			if (mx >= q[0] && mx < q[0] + q[2] && my >= q[1] && my < q[1] + q[2]) return new Pos(PcStore.PARTY, i);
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
		store.busy();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
		if (key == GLFW.GLFW_KEY_ESCAPE && held != null) {
			cancel();
			return true;
		}
		if (ctrl && key == GLFW.GLFW_KEY_F) {
			search.focus();
			return true;
		}
		switch (key) {
			case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_A -> setBox(box - 1);
			case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_D -> setBox(box + 1);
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
		if (ivBlock) Gfx.fill(g, ivX, gridY, ivW, gridH, GLASS);

		// box label
		String label = store.boxName(box);
		Gfx.textCentered(g, Gfx.trim(label, 92), rightX + 69, topY + 2, Theme.WHITE);
		int filled = 0, n = store.boxSize(box);
		for (int i = 0; i < n; i++) if (store.at(new Pos(box, i)) != null) filled++;
		Gfx.textCentered(g, (box + 1) + " / " + store.boxes() + "  ·  " + filled + "/" + n, rightX + 69, topY + 11, Theme.TEXT_MUTED);

		// cells
		for (int i = 0; i < n && i < COLS * ROWS; i++) cell(g, new Pos(box, i), delta);
		Draw.header(g, "PARTY", store.partyCount() + "/" + store.partySize(), rightX, partyY - 12, 6 * pcell + 5 * gap, Theme.TEXT_DIM);
		for (int i = 0; i < store.partySize(); i++) cell(g, new Pos(PcStore.PARTY, i), delta);

		// note right of the party
		int nx = rightX + 6 * pcell + 5 * gap + 12;
		int nw = (ivBlock ? ivX + ivW : rightX + gridW) - nx;
		long age = System.currentTimeMillis() - noteAt;
		if (store.busy()) Gfx.text(g, "Moving ...", nx, partyY + 2, Theme.TEXT_DIM);
		else if (!note.isEmpty() && age < 3500 && nw > 40) {
			int a = age > 3000 ? (int) (255 * (3500 - age) / 500f) : 255;
			int col = (noteWarn ? Theme.CONFLICT : Theme.TEXT_DIM) & 0xFFFFFF | (Math.max(8, a) << 24);
			int yy = partyY + 2;
			for (String line : Dialogs.wrap(note, nw)) {
				Gfx.text(g, line, nx, yy, col);
				yy += 10;
			}
		} else if (nw > 60) {
			Gfx.text(g, Gfx.trim(held != null ? "Click a place (or drop it there)" : "Click to pick up, Shift-click to send", nw), nx, partyY + 2, Theme.TEXT_MUTED);
			Gfx.text(g, Gfx.trim(held != null ? "Right click / Esc: put it back" : "Scroll: change box", nw), nx, partyY + 12, Theme.TEXT_MUTED);
		}

		Mon shown = hover != null ? monAt(hover) : null;
		if (shown == null && held != null) shown = monAt(held);
		if (shown == null) shown = monAt(selected);
		Object shownRaw = shown == null ? null : shown.raw;
		stage(g, shown, shownRaw, delta);
		if (ivBlock) values(g, shown);
		if (releaseButton != null) releaseButton.visible = selected != null && store.canRelease(selected) && held == null;
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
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
		Gfx.fill(g, x, y, s, s, bg);
		if (o == null) return;
		Mon m = monAt(p);
		if (!isHeld) Models.draw(g, o, x, y, s, delta, false, 0, 1.3f);
		var ms = g.getMatrices();
		ms.push();
		ms.translate(0, 0, 120);
		if (isHeld) Gfx.fill(g, x, y, s, s, 0x60000000);
		else if (faded(m)) Gfx.fill(g, x, y, s, s, FADE);
		else if (Config.get().pcBadges && m != null) badges(g, m, x, y, s);
		if (selected != null && selected.equals(p) && !isHeld) Gfx.outline(g, x, y, s, s, Theme.ACCENT_LIGHT);
		else if (m != null && PcSearch.active() && PcSearch.matches(m)) Gfx.outline(g, x, y, s, s, Theme.CONFLICT);
		ms.pop();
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
		int x = stageX + 8, w = stageW - 16, top = stageY + 8, bottom = stageY + stageH - 8 - 20;
		if (m == null) {
			Gfx.textCentered(g, "Point at a Pokemon", stageX + stageW / 2, stageY + stageH / 2 - 4, Theme.TEXT_MUTED);
			return;
		}
		int cols = w >= 230 ? 2 : 1;
		int infoRows = (9 + cols - 1) / cols;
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
			{"Where", m.where()}};
		int colW = (w - (cols - 1) * 10) / cols;
		for (int i = 0; i < rows.length; i++) {
			int c = i / infoRows, r = i % infoRows;
			int vc = Theme.TEXT;
			if (i == 1 && !skins.isEmpty() || i == 4 && m.hiddenAbility) vc = Theme.CONFLICT;
			if (i == 0 && (m.scale >= 1.2f || m.scale <= 0.8f)) vc = Theme.CONFLICT;
			if (i == 3 && m.mintedNature.isEmpty() || i == 8) vc = Theme.TEXT_MUTED;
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
		Mon better = PcSearch.betterCopy(m);
		if (better != null) Gfx.text(g, Gfx.trim("Clean-up: better copy in " + better.where(), w - 70), x, stageY + stageH - 8 - 12, Theme.CONFLICT);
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
		int x = ivX + 8, w = ivW - 16, y = gridY + 8;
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
		if (info != null && y + 11 + 54 <= gridY + gridH - 4) {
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

		@Override
		public boolean click(double mx, double my, int button) {
			Pos p = placeAt(mx, my);
			if (button == 1) {
				cancel();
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
			Pos p = placeAt(mx, my);
			if (p == null) cancel();
			else if (!p.equals(from)) drop(p);
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			setBox(box + (amount < 0 ? 1 : -1));
			return true;
		}
	}

	/** Search hits per box as small chips; click one to open that box. */
	final class HitStrip extends Comp {
		private final java.util.List<int[]> chips = new java.util.ArrayList<>();

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			chips.clear();
			if (!PcSearch.active()) return;
			Map<Integer, Integer> hits = PcSearch.hits();
			int cx = x;
			if (hits.isEmpty()) {
				Gfx.text(g, "No match", cx, y + 5, Theme.TEXT_MUTED);
				return;
			}
			for (Map.Entry<Integer, Integer> e : hits.entrySet()) {
				String s = (e.getKey() < 0 ? "Party" : String.valueOf(e.getKey() + 1)) + " (" + e.getValue() + ")";
				int cw = Gfx.width(s) + 8;
				if (cx + cw > x + w) break;
				boolean on = e.getKey() == box;
				boolean ov = mx >= cx && mx < cx + cw && my >= y + 1 && my < y + 17;
				Gfx.fill(g, cx, y + 1, cw, 16, on ? Theme.SELECTED : ov ? 0x30FFFFFF : 0x14FFFFFF);
				Gfx.text(g, s, cx + 4, y + 5, Theme.CONFLICT);
				chips.add(new int[] {cx, cw, e.getKey()});
				cx += cw + 4;
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			for (int[] c : chips) if (mx >= c[0] && mx < c[0] + c[1] && c[2] >= 0) {
				setBox(c[2]);
				return true;
			}
			return false;
		}
	}
}
