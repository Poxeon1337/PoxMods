package dev.pox.poxprinter.ui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * PoxUI settings window (2026-12, owner's designs B5 "Stage" and E5 "Pause menu"). A mod lists its options in
 * {@link #define(Opts)}; this screen draws them in the look chosen in the shared (for all mods) or for this mod alone:
 * categories, search, Simple / Advanced, info about the option under the mouse, "?" for the full explanation, reset
 * per option and for all (asks once), a mark on every changed option, keys (arrows, Space, R, ?, Tab, Q / E).
 */
public abstract class SettingsView extends KScreen {
	public static final int STAGE = 0, PAUSE = 1;

	protected final Screen parent;
	protected final String modId, modName;
	protected final Icon modIcon;
	protected Opts model;
	protected int look;

	private String query = "";
	private boolean advanced, explainTab, searchWasFocused, quiet;
	private int catIdx, scroll, contentH;
	private Opts.Opt sel;
	private TextBox search;
	private Clip clip;
	private final List<Opts.Opt> listed = new ArrayList<>();
	private final List<Opts.Cat> shownCats = new ArrayList<>();
	private int hiddenAdv;
	private double lastMx = -1, lastMy = -1;
	private String shape = "";
	private boolean needRebuild;

	// layout
	private int wx, wy, ww, wh, railW, listX, listY, listW, listH, infoX, infoY, infoW, infoH, footY;

	protected SettingsView(String modName, String modId, Icon icon, Screen parent) {
		super(modName + " - Settings");
		this.modName = modName;
		this.modId = modId;
		this.modIcon = icon;
		this.parent = parent;
	}

	/** Lists the mod's options: o.cat(...), then o.toggle / choice / slider / text / color / button / custom. */
	protected abstract void define(Opts o);

	/** Saves the mod's config (runs after every change). */
	protected abstract void save();

	/** Optional line in the footer (e.g. a status). */
	protected String subtitle() {
		return null;
	}

	/** A button of the mod beside the options (e.g. "Move HUD", "Open editor"): Stage footer, Pause menu rail. */
	public record Action(String label, Icon icon, String tip, Runnable run) {}

	/** The mod's buttons beside the options; none by default. */
	protected java.util.List<Action> actions() {
		return java.util.List.of();
	}

	/**
	 * The mod's own picture of an option in the preview area (e.g. the hotbar for PoxHud's options): return true when
	 * drawn. Default: none (the category's icon with the value).
	 */
	protected boolean preview(DrawContext g, Opts.Opt o, int x, int y, int w, int h) {
		return false;
	}

	// ------------------------------------------------------------------ palette

	private static final class P {
		final int text, dim, white, accent, accentFg, accentLight, changed, rowHover, rowSel, selText, selSub, panel, border, input,
			trackOff, trackBorder, card;

		P(int text, int dim, int white, int accent, int accentFg, int accentLight, int changed, int rowHover, int rowSel, int selText,
			int selSub, int panel, int border, int input, int trackOff, int trackBorder, int card) {
			this.text = text;
			this.dim = dim;
			this.white = white;
			this.accent = accent;
			this.accentFg = accentFg;
			this.accentLight = accentLight;
			this.changed = changed;
			this.rowHover = rowHover;
			this.rowSel = rowSel;
			this.selText = selText;
			this.selSub = selSub;
			this.panel = panel;
			this.border = border;
			this.input = input;
			this.trackOff = trackOff;
			this.trackBorder = trackBorder;
			this.card = card;
		}
	}

	private static final P STAGE_P = new P(Theme.TEXT, Theme.TEXT_DIM, Theme.WHITE, Theme.ACCENT, Theme.WHITE, Theme.ACCENT_LIGHT,
		Theme.CONFLICT, Theme.ROW_HOVER, Theme.ROW_HOVER, Theme.WHITE, Theme.TEXT_DIM, Theme.PANEL, Theme.PANEL_BORDER, Theme.INPUT_BG,
		Theme.INPUT_BG, 0xFF4A4F58, 0xFF131518);
	private static final P PAUSE_P = new P(0xFFEFE8F5, 0xFFB4A9BF, 0xFFFFFFFF, 0xFFC084FC, 0xFF1C1026, 0xFFD8B4FE, 0xFFFFB454,
		0x22FFFFFF, 0xFFF3E8FF, 0xFF1C1026, 0xFF5B4870, 0xF0150F1B, 0xFF2C2236, 0xFF100B15, 0xFF5A4D66, 0xFF5A4D66, 0xF0150F1B);

	private P p() {
		return look == PAUSE ? PAUSE_P : STAGE_P;
	}

	// ------------------------------------------------------------------ building

	@Override
	protected void build() {
		look = dev.pox.poxprinter.core.PoxUi.settingsLook(modId);
		model = new Opts(this::changed);
		define(model);
		shape = shapeNow();
		shownCats.clear();
		for (Opts.Cat c : model.cats) {
			boolean any = false;
			for (Opts.Opt o : c.opts) if (o.shown(advanced)) any = true;
			if (any || (!advanced && hasAdv(c))) shownCats.add(c);
		}
		if (shownCats.isEmpty() && !model.cats.isEmpty()) shownCats.add(model.cats.get(0));
		catIdx = Math.max(0, Math.min(catIdx, shownCats.size() - 1));
		if (search == null) {
			search = new TextBox(this, "", 40).placeholder("Search...");
			search.onChange(s -> {
				if (quiet) return;
				query = s == null ? "" : s.trim();
				scroll = 0;
				searchWasFocused = true;
				rebuild();
			});
		}
		if (look == PAUSE) layoutPause();
		else layoutStage();
		buildList();
		if (searchWasFocused) {
			focusText(search);
			searchWasFocused = false;
		}
	}

	/** After every change: save, and build the list again when options appear or vanish (or the look changed). */
	private void changed() {
		save();
		if (!shapeNow().equals(shape)) needRebuild = true;
	}

	private String shapeNow() {
		StringBuilder b = new StringBuilder().append(dev.pox.poxprinter.core.PoxUi.settingsLook(modId)).append(':');
		for (Opts.Opt o : model.all()) b.append(o.shown(advanced) ? '1' : '0');
		return b.toString();
	}

	/**
	 * The look for all mods: a choice "Settings windows" and a button that drops the
	 * mods' own choices.
	 */
	protected static void lookOptions(Opts o) {
		String[] names = dev.pox.poxprinter.core.PoxUi.LOOK_NAMES;
		o.choice("Settings windows", names, dev.pox.poxprinter.core.PoxUi::settingsLookAll, dev.pox.poxprinter.core.PoxUi::setSettingsLookAll, 0)
			.tip("How the settings of all Pox mods look: Stage (a window with a preview) or Pause menu (full screen, like the game's menu).")
			.details("Every Pox mod's settings window can be drawn in two looks. Stage is a window in the middle with the "
				+ "categories on the left, the options in the middle and a preview with the explanation on the right. Pause menu "
				+ "fills the screen like the game's pause menu: categories on the left, rounded rows, a card with the explanation.",
				"Pick the one you find easier to read. A single mod can still have its own look (the sliders button in its "
				+ "settings), that one wins over this.")
			.example("Pause menu here and Stage only in one mod: that mod keeps Stage, all others use Pause menu.");
		o.button("Mods with their own look", "Use this for all", dev.pox.poxprinter.core.PoxUi::clearSettingsLooks)
			.enabledIf(() -> dev.pox.poxprinter.core.PoxUi.settingsLookOwnCount() > 0)
			.tip("Mods where you picked a look of their own keep it. This drops those choices, so every mod follows the setting above.")
			.details("In each mod's settings the sliders button (top right, or \"Look...\" in the Pause menu look) lets that "
				+ "mod use its own look. This button forgets all of those choices at once.", "When some mods look different and "
				+ "you want them all the same again.");
	}

	private boolean hasAdv(Opts.Cat c) {
		for (Opts.Opt o : c.opts) if (o.adv) return true;
		return false;
	}

	private Opts.Cat currentCat() {
		return shownCats.isEmpty() ? null : shownCats.get(catIdx);
	}

	private void layoutStage() {
		ww = Math.min(width - 12, 680);
		wh = Math.min(height - 12, 390);
		wx = (width - ww) / 2;
		wy = (height - wh) / 2;
		int titleH = 22, footH = 20;
		int lw = 0;
		for (Opts.Cat c : shownCats) lw = Math.max(lw, Gfx.width(c.name));
		railW = Math.max(46, Math.min(72, lw + 10));
		footY = wy + wh - footH;
		infoW = ww >= 500 ? (int) (ww * 0.37) : 0;
		listX = wx + railW + 6;
		listW = ww - railW - infoW - 12 - (infoW > 0 ? 4 : 0);
		listY = wy + titleH + 16;
		listH = footY - listY - 2;
		infoX = wx + ww - infoW;
		infoY = wy + titleH;
		infoH = footY - infoY;

		// title bar: search, Simple / Advanced, look, close
		int right = wx + ww - 4;
		root.add(new Mini(this, "x", null, () -> onEscape()).tip("Close  [Esc]")).bounds(right - 16, wy + 3, 16, 16);
		right -= 20;
		root.add(new Mini(this, null, Icon.SLIDERS, this::lookMenu).tip("Look of this window\nStage or Pause menu, for this mod or like all mods (PoxHub settings)"))
			.bounds(right - 16, wy + 3, 16, 16);
		right -= 22;
		int segA = Gfx.width("Advanced") + 12, segS = Gfx.width("Simple") + 12;
		root.add(new Seg(this, "Advanced", () -> advanced, () -> setAdvanced(true)).tip("All options, also the ones for experts  [Tab]"))
			.bounds(right - segA, wy + 4, segA, 14);
		root.add(new Seg(this, "Simple", () -> !advanced, () -> setAdvanced(false)).tip("Only the options most people need  [Tab]"))
			.bounds(right - segA - segS + 1, wy + 4, segS, 14);
		right -= segA + segS + 6;
		int sw = Math.max(50, Math.min(130, right - (wx + 24 + Gfx.width(modName) + Gfx.width("Settings") + 14)));
		root.add(search).bounds(right - sw, wy + 4, sw, 14);

		// rail
		int ry = wy + titleH + 4;
		int bh = Math.max(16, Math.min(32, (footY - ry - 2) / Math.max(1, shownCats.size()) - 2));
		for (int i = 0; i < shownCats.size(); i++) {
			int idx = i;
			Opts.Cat c = shownCats.get(i);
			root.add(new RailBtn(this, c, () -> idx == catIdx && query.isEmpty(), () -> pickCat(idx))).bounds(wx + 3, ry, railW - 6, bh);
			ry += bh + 2;
		}

		// info tabs + buttons
		if (infoW > 0) {
			int tx = infoX + 8, tw = (infoW - 16) / 2;
			root.add(new Seg(this, "Live preview", () -> !explainTab, () -> explainTab = false)).bounds(tx, infoY + 6, tw, 14);
			root.add(new Seg(this, "Explanation", () -> explainTab, () -> explainTab = true)).bounds(tx + tw - 1, infoY + 6, tw + 1, 14);
			root.add(new Button("? Full explanation", () -> openHelp(sel)).enabledWhen(() -> sel != null))
				.bounds(infoX + 8, footY - 22, infoW - 16, 16);
		}
		root.add(new Button("Reset all", this::resetAll).withIcon(Icon.RESET).enabledWhen(() -> model.changedCount() > 0)
			.tip("Every option of " + modName + " back to its default (asks first)")).bounds(wx + ww - 74, footY + 2, 70, 16);
		int ax = wx + ww - 78;
		footRight = ax;
		for (Action a : actions()) {
			Button b = new Button(a.label(), a.run());
			if (a.icon() != null) b.withIcon(a.icon());
			int bw = b.preferredWidth();
			if (ax - bw < wx + ww / 2) break;
			ax -= bw + 4;
			root.add(b.tip(a.tip())).bounds(ax, footY + 2, bw, 16);
			footRight = ax;
		}
	}

	private int footRight;

	private void layoutPause() {
		railW = Math.max(96, Math.min(150, width / 5));
		int x0 = railW + 12, x1 = width - 12;
		footY = height - 22;
		listY = 44;
		listH = footY - 6 - listY;
		infoW = (x1 - x0) >= 430 ? (int) ((x1 - x0) * 0.38) : 0;
		listX = x0 - 4;
		listW = x1 - x0 + 4 - infoW - (infoW > 0 ? 10 : 0);
		infoX = x1 - infoW;
		infoY = listY;
		infoH = listH;

		// header: search + Simple / Advanced
		int segA = Gfx.width("Advanced") + 16, segS = Gfx.width("Simple") + 16, right = x1;
		root.add(new Seg(this, "Advanced", () -> advanced, () -> setAdvanced(true)).tip("All options, also the ones for experts  [Tab]"))
			.bounds(right - segA, 10, segA, 16);
		root.add(new Seg(this, "Simple", () -> !advanced, () -> setAdvanced(false)).tip("Only the options most people need  [Tab]"))
			.bounds(right - segA - segS + 1, 10, segS, 16);
		right -= segA + segS + 8;
		int sw = Math.max(60, Math.min(130, right - x0 - 140));
		root.add(search).bounds(right - sw, 11, sw, 14);

		// rail: Back, Settings with its categories, look, Done
		int ry = 30;
		root.add(new RailItem(this, "Back", false, () -> onEscape())).bounds(8, ry, railW - 16, 16);
		ry += 20;
		root.add(new RailItem(this, "Settings", true, null)).bounds(8, ry, railW - 16, 16);
		ry += 19;
		for (int i = 0; i < shownCats.size(); i++) {
			int idx = i;
			Opts.Cat c = shownCats.get(i);
			root.add(new SubItem(this, c, () -> idx == catIdx && query.isEmpty(), () -> pickCat(idx))).bounds(14, ry, railW - 22, 14);
			ry += 15;
		}
		ry += 4;
		root.add(new RailItem(this, "Look...", false, this::lookMenu).tip("Look of this window\nStage or Pause menu, for this mod or like all mods (PoxHub settings)"))
			.bounds(8, ry, railW - 16, 16);
		ry += 18;
		for (Action a : actions()) {
			if (ry > height - 48) break;
			root.add(new RailItem(this, a.label(), false, a.run()).tip(a.tip())).bounds(8, ry, railW - 16, 16);
			ry += 18;
		}
		root.add(new RailItem(this, "Done", false, () -> onEscape())).bounds(8, height - 26, railW - 16, 16);

		if (infoW > 0) {
			root.add(new Pill(this, "Full details", true, () -> openHelp(sel))).bounds(infoX + 10, infoY + infoH - 22, infoW - 20, 16);
		}
		root.add(new Pill(this, "Reset all", false, this::resetAll)).bounds(x1 - 56, footY + 3, 56, 15);
	}

	private void buildList() {
		clip = root.add(new Clip(this));
		clip.bounds(listX, listY, listW, listH);
		listed.clear();
		boolean searching = !query.isEmpty();
		List<Opts.Opt> opts = new ArrayList<>();
		hiddenAdv = 0;
		if (searching) {
			String q = query.toLowerCase();
			for (Opts.Opt o : model.all()) if ((o.showIf == null || o.showIf.getAsBoolean()) && o.haystack().contains(q)) opts.add(o);
		} else if (currentCat() != null) {
			for (Opts.Opt o : currentCat().opts) {
				if (o.shown(advanced)) opts.add(o);
				else if (!advanced && o.adv && (o.showIf == null || o.showIf.getAsBoolean())) hiddenAdv++;
			}
		}
		int rowH = look == PAUSE ? 20 : 18;
		int y = listY + 2 - scroll;
		Opts.Cat lastCat = null;
		for (Opts.Opt o : opts) {
			if (searching && o.cat != lastCat) {
				lastCat = o.cat;
				clip.add(new Header(this, o.cat.name.toUpperCase())).bounds(listX, y, listW, 12);
				y += 13;
			}
			listed.add(o);
			if (o.kind == Opts.Kind.CUSTOM) {
				clip.add(new Row(this, o, true)).bounds(listX, y, listW, 12);
				int h = 0;
				try {
					h = o.custom().build(this, clip, listX + 6, y + 13, listW - 12);
				} catch (RuntimeException e) {
					h = 0;
				}
				y += 13 + Math.max(0, h) + 6;
				continue;
			}
			Row r = clip.add(new Row(this, o, false));
			r.bounds(listX, y, listW, rowH);
			addControls(o, y, rowH);
			y += rowH + 2;
		}
		if (searching && opts.isEmpty()) clip.add(new Header(this, "Nothing found for \"" + query + "\"")).bounds(listX, y + 4, listW, 12);
		if (hiddenAdv > 0) {
			int n = hiddenAdv;
			clip.add(new Pill(this, "+ " + n + (n == 1 ? " more option" : " more options") + " in Advanced", false, () -> setAdvanced(true)))
				.bounds(listX + 6, y + 4, Math.min(listW - 12, Gfx.width("+ 99 more options in Advanced") + 16), 15);
			y += 22;
		}
		contentH = y + scroll - listY;
		int max = Math.max(0, contentH - listH);
		if (scroll > max) {
			scroll = max;
			rebuild();
			return;
		}
		if (sel == null || !listed.contains(sel)) sel = firstSelectable();
	}

	private Opts.Opt firstSelectable() {
		for (Opts.Opt o : listed) return o;
		return null;
	}

	private void addControls(Opts.Opt o, int y, int rowH) {
		int right = listX + listW - 4;
		// reset + ?
		if (o.hasDefault()) clip.add(new Mini(this, null, Icon.RESET, () -> o.reset()).visibleIf(o::changed)
			.tip("Back to default: " + o.defaultText() + "  [R]")).bounds(right - 12, y + (rowH - 12) / 2, 12, 12);
		right -= 15;
		clip.add(new Mini(this, "?", null, () -> openHelp(o)).tip("What " + o.name + " does  [?]")).bounds(right - 12, y + (rowH - 12) / 2, 12, 12);
		right -= 16;
		int cy = y + (rowH - 14) / 2;
		Comp ctl = null;
		switch (o.kind) {
			case TOGGLE -> ctl = clip.add(new Toggle(this, o)).bounds(right - 44, cy, 44, 14);
			case CHOICE -> {
				int w = look == PAUSE ? Choice.pauseWidth(o) : Choice.stageWidth(o);
				ctl = clip.add(new Choice(this, o)).bounds(right - w, look == PAUSE ? y + 1 : cy, w, look == PAUSE ? rowH - 2 : 14);
			}
			case SLIDER -> ctl = clip.add(new SliderC(this, o)).bounds(right - 112, cy, 112, 14);
			case COLOR -> {
				int w = o.palette().length * 12;
				ctl = clip.add(new Swatches(this, o)).bounds(right - w, cy + 1, w, 12);
			}
			case TEXT -> {
				TextBox tb = clip.add(new TextBox(this, o.text(), o.maxLen()));
				if (o.placeholderText() != null) tb.placeholder(o.placeholderText());
				tb.onChange(o::setText);
				tb.enabled = o.enabled();
				ctl = tb.bounds(right - 110, cy, 110, 14);
			}
			case INFO -> ctl = clip.add(new InfoText(this, o)).bounds(listX + listW / 3, cy, right - listX - listW / 3, 14);
			case BUTTON -> {
				int w = Math.max(50, Gfx.width(o.buttonLabel()) + 16);
				Button b = new Button(o.buttonLabel(), o::run);
				if (o.isDanger()) b.style(Button.Style.DANGER);
				if (o.enabledIf != null) b.enabledWhen(o.enabledIf);
				ctl = clip.add(b).bounds(right - w, cy, w, 14);
			}
			default -> {}
		}
		if (ctl != null && infoW == 0 && !o.tip.isEmpty() && !(ctl instanceof Swatches)) ctl.tooltip = o.name + "\n" + o.tip;
	}

	// ------------------------------------------------------------------ actions

	private void setAdvanced(boolean a) {
		advanced = a;
		scroll = 0;
		rebuild();
	}

	private void pickCat(int i) {
		catIdx = i;
		scroll = 0;
		explainTab = false;
		if (!query.isEmpty()) {
			query = "";
			quiet = true;
			search.setText("");
			quiet = false;
		}
		sel = null;
		rebuild();
	}

	private void resetAll() {
		List<Opts.Opt> ch = model.changedList();
		if (ch.isEmpty()) return;
		StringBuilder names = new StringBuilder();
		for (int i = 0; i < ch.size() && i < 8; i++) names.append(i == 0 ? "" : ", ").append(ch.get(i).name);
		if (ch.size() > 8) names.append(" ...");
		openPopup(Dialogs.confirm("Reset all options?", ch.size() + (ch.size() == 1 ? " option goes" : " options go") + " back to default.",
			names.toString(), "Reset all", () -> {
				for (Opts.Opt o : model.changedList()) o.reset();
				rebuild();
			}));
	}

	private void lookMenu() {
		int own = dev.pox.poxprinter.core.PoxUi.settingsLookOwn(modId), all = dev.pox.poxprinter.core.PoxUi.settingsLookAll();
		String[] names = dev.pox.poxprinter.core.PoxUi.LOOK_NAMES;
		Menu m = new Menu(width / 2 - 60, height / 2 - 30);
		m.item((own < 0 ? "> " : "   ") + "Like all mods (" + names[all] + ")", "", () -> setLook(-1));
		for (int i = 0; i < names.length; i++) {
			int li = i;
			m.item((own == i ? "> " : "   ") + names[i] + " (only " + modName + ")", "", () -> setLook(li));
		}
		openPopup(m);
	}

	private void setLook(int l) {
		dev.pox.poxprinter.core.PoxUi.setSettingsLook(modId, l);
		closeAllPopups();
		rebuild();
	}

	/** For tests (the bench): how many categories are listed. */
	public int pages() {
		return shownCats.size();
	}

	/** For tests (the bench): shows category i, with or without Advanced. */
	public void showPage(int i, boolean adv) {
		advanced = adv;
		catIdx = i;
		scroll = 0;
		query = "";
		quiet = true;
		if (search != null) search.setText("");
		quiet = false;
		sel = null;
		rebuild();
	}

	/** For tests (the bench): the explanation of the selected option. */
	public void showHelp() {
		openHelp(sel);
	}

	protected void openHelp(Opts.Opt o) {
		if (o == null) return;
		openPopup(new HelpPopup(this, o));
	}

	@Override
	protected void onEscape() {
		MinecraftClient.getInstance().setScreen(parent);
	}

	/** Closing goes back to the screen it was opened from. */
	@Override
	public void close() {
		MinecraftClient.getInstance().setScreen(parent);
	}

	public Screen parent() {
		return parent;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (popups.isEmpty() && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
			int max = Math.max(0, contentH - listH);
			int ns = Math.max(0, Math.min(max, scroll - (int) Math.round(v * 22)));
			if (ns != scroll) {
				scroll = ns;
				rebuild();
			}
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
		if (ctrl && key == GLFW.GLFW_KEY_F) {
			focusText(search);
			return true;
		}
		if (key == GLFW.GLFW_KEY_TAB) {
			setAdvanced(!advanced);
			return true;
		}
		if (key == GLFW.GLFW_KEY_Q && query.isEmpty() && !shownCats.isEmpty()) {
			pickCat((catIdx + shownCats.size() - 1) % shownCats.size());
			return true;
		}
		if (key == GLFW.GLFW_KEY_E && query.isEmpty() && !shownCats.isEmpty()) {
			pickCat((catIdx + 1) % shownCats.size());
			return true;
		}
		if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
			if (listed.isEmpty()) return true;
			int i = sel == null ? -1 : listed.indexOf(sel);
			i = key == GLFW.GLFW_KEY_UP ? Math.max(0, i - 1) : Math.min(listed.size() - 1, i + 1);
			sel = listed.get(i);
			Fx.hover();
			return true;
		}
		if (sel == null) return false;
		if (key == GLFW.GLFW_KEY_SLASH && shift || key == GLFW.GLFW_KEY_H) {
			openHelp(sel);
			return true;
		}
		if (key == GLFW.GLFW_KEY_R && sel.changed()) {
			sel.reset();
			Fx.press();
			return true;
		}
		if (!sel.enabled()) return false;
		int dir = key == GLFW.GLFW_KEY_LEFT ? -1 : key == GLFW.GLFW_KEY_RIGHT ? 1 : 0;
		boolean act = key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
		if (dir == 0 && !act) return false;
		switch (sel.kind) {
			case TOGGLE -> {
				sel.setBool(!sel.bool());
				Fx.toggle(sel.bool());
			}
			case CHOICE -> {
				int n = sel.labels().length;
				sel.setInt(Math.floorMod(sel.index() + (dir == 0 ? 1 : dir), n));
				Fx.press();
			}
			case COLOR -> {
				int n = sel.palette().length;
				sel.setInt(Math.floorMod(sel.index() + (dir == 0 ? 1 : dir), n));
				Fx.press();
			}
			case SLIDER -> {
				if (dir != 0) {
					sel.setDouble(sel.value() + dir * sel.step());
					Fx.notch((sel.value() - sel.min()) / Math.max(1e-9, sel.max() - sel.min()));
				}
			}
			case BUTTON -> {
				if (act) {
					Fx.press();
					sel.run();
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		if (needRebuild) {
			needRebuild = false;
			rebuild();
		}
		if (mx != lastMx || my != lastMy) {
			lastMx = mx;
			lastMy = my;
			if (popups.isEmpty() && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
				for (Comp c : clip.children)
					if (c instanceof Row r && my >= r.y && my < r.y + r.h + 2) {
						sel = r.opt;
						break;
					}
			}
		}
		if (look == PAUSE) drawPauseBack(g);
		else drawStageBack(g);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		if (infoW > 0) {
			if (look == PAUSE) drawPauseInfo(g);
			else drawStageInfo(g);
		}
		// scroll bar
		if (contentH > listH) {
			int bx = listX + listW + (look == PAUSE ? 2 : 1), bh = Math.max(14, listH * listH / contentH);
			int by = listY + (int) ((long) (listH - bh) * scroll / Math.max(1, contentH - listH));
			Gfx.fill(g, bx, listY, 2, listH, look == PAUSE ? 0x33FFFFFF : Theme.PANEL_BORDER);
			Gfx.fill(g, bx, by, 2, bh, look == PAUSE ? PAUSE_P.accent : Theme.LINE_A);
		}
	}

	private void drawStageBack(DrawContext g) {
		Gfx.box(g, wx + 2, wy + 3, ww, wh, Fx.PLATE_EDGE, Fx.PLATE_EDGE);
		Gfx.box(g, wx, wy, ww, wh, Theme.PANEL, Theme.PANEL_BORDER);
		// title bar
		Gfx.fill(g, wx + 1, wy + 21, ww - 2, 1, Theme.PANEL_BORDER);
		Gfx.box(g, wx + 5, wy + 4, 14, 14, Theme.ACCENT, Theme.ACCENT);
		Gfx.icon(g, modIcon == null ? Icon.GEAR : modIcon, wx + 6, wy + 5, 12, Theme.WHITE, Theme.WHITE);
		Gfx.text(g, modName, wx + 24, wy + 8, Theme.WHITE);
		Gfx.text(g, "Settings", wx + 28 + Gfx.width(modName), wy + 8, Theme.TEXT_DIM);
		// rail
		Gfx.fill(g, wx + 1, wy + 22, railW - 1, footY - wy - 22, 0xFF131518);
		Gfx.fill(g, wx + railW, wy + 22, 1, footY - wy - 22, Theme.PANEL_BORDER);
		// list header
		String head = !query.isEmpty() ? "RESULTS FOR \"" + query.toUpperCase() + "\"" : currentCat() == null ? "" : currentCat().name.toUpperCase();
		int hw = Gfx.width(head);
		Gfx.text(g, Gfx.trim(head, listW - 20), listX + 4, wy + 27, Theme.TEXT_DIM);
		Gfx.fill(g, listX + 8 + Math.min(hw, listW - 20), wy + 31, Math.max(0, listW - hw - 14), 1, Theme.PANEL_BORDER);
		// info column
		if (infoW > 0) {
			Gfx.fill(g, infoX, wy + 22, 1, footY - wy - 22, Theme.PANEL_BORDER);
			Gfx.fill(g, infoX + 1, wy + 22, infoW - 2, footY - wy - 22, 0xFF131518);
		}
		// footer
		Gfx.fill(g, wx + 1, footY, ww - 2, 1, Theme.PANEL_BORDER);
		int n = model.changedCount();
		int fx = wx + 8;
		if (n > 0) {
			Gfx.fill(g, fx, footY + 8, 4, 4, Theme.CONFLICT);
			String t = n + (n == 1 ? " option changed" : " options changed");
			Gfx.text(g, t, fx + 8, footY + 6, Theme.CONFLICT);
			fx += 12 + Gfx.width(t);
		} else {
			Gfx.text(g, "Everything is on default", fx, footY + 6, Theme.TEXT_DIM);
			fx += 4 + Gfx.width("Everything is on default");
		}
		String sub = subtitle();
		Gfx.text(g, Gfx.trim(" · changes save at once" + (sub == null ? "" : "  ·  " + sub), footRight - 6 - fx), fx, footY + 6, Theme.TEXT_DIM);
	}

	private void drawPauseBack(DrawContext g) {
		Gfx.fill(g, 0, 0, width, height, 0xD8070510);
		round(g, -12, 0, railW + 12, height, 10, 0xF2100B15);
		Gfx.text(g, Gfx.trim(modName.toUpperCase(), railW - 16), 12, 12, PAUSE_P.dim);
		// header
		int x0 = railW + 12;
		Opts.Cat c = currentCat();
		String crumb = "Settings  >  ";
		Gfx.text(g, crumb, x0, 14, PAUSE_P.dim);
		String title = !query.isEmpty() ? "Search" : c == null ? "" : c.name;
		g.getMatrices().push();
		g.getMatrices().translate(x0 + Gfx.width(crumb), 10, 0);
		g.getMatrices().scale(1.5f, 1.5f, 1);
		Gfx.text(g, title, 0, 0, PAUSE_P.white);
		g.getMatrices().pop();
		String desc = !query.isEmpty() ? listed.size() + " results for \"" + query + "\"" : c == null ? "" : c.desc;
		Gfx.text(g, Gfx.trim(desc, listW), x0, 30, PAUSE_P.dim);
		// footer: keys + changed
		int fx = x0;
		String[][] keys = {{"Esc", "Back"}, {"Up/Down", "Move"}, {"Left/Right", "Change"}, {"R", "Reset"}, {"?", "Details"}};
		for (String[] k : keys) {
			int kw = Gfx.width(k[0]) + 6;
			if (fx + kw + Gfx.width(k[1]) + 10 > width - 170) break;
			roundOutline(g, fx, footY + 5, kw, 11, 3, 0x88FFFFFF);
			Gfx.text(g, k[0], fx + 3, footY + 7, PAUSE_P.text);
			Gfx.text(g, k[1], fx + kw + 3, footY + 7, PAUSE_P.dim);
			fx += kw + Gfx.width(k[1]) + 12;
		}
		int n = model.changedCount();
		String t = n == 0 ? "All on default" : n + (n == 1 ? " option changed" : " options changed");
		Gfx.textRight(g, t, width - 12 - 62, footY + 7, n == 0 ? PAUSE_P.dim : PAUSE_P.changed);
		if (n > 0) round(g, width - 12 - 62 - Gfx.width(t) - 8, footY + 9, 4, 4, 2, PAUSE_P.changed);
		if (infoW > 0) {
			round(g, infoX, infoY, infoW, infoH, 8, PAUSE_P.card);
			roundOutline(g, infoX, infoY, infoW, infoH, 8, PAUSE_P.border);
		}
	}

	private void drawStageInfo(DrawContext g) {
		Opts.Opt o = sel;
		int x = infoX + 8, w = infoW - 16, y = infoY + 26;
		if (o == null) {
			Gfx.text(g, "Point at an option", x, y + 4, Theme.TEXT_DIM);
			return;
		}
		if (!explainTab) {
			int ph = Math.min((w * 9) / 16, Math.max(40, infoH - 150));
			Gfx.box(g, x, y, w, ph, Theme.INPUT_BG, Theme.PANEL_BORDER);
			drawPreview(g, o, x + 1, y + 1, w - 2, ph - 2);
			y += ph + 6;
			Gfx.text(g, Gfx.trim(o.name, w), x, y, Theme.WHITE);
			y += 10;
			Gfx.text(g, Gfx.trim(o.cat.name + (o.adv ? " · Advanced" : ""), w), x, y, Theme.TEXT_DIM);
			y += 13;
			y = wrap(g, o.tip, x, y, w, Theme.TEXT, footY - 60);
			y += 3;
			y = values(g, o, x, y, w, Theme.TEXT_DIM, Theme.TEXT, Theme.CONFLICT);
			if (o.when != null) wrap(g, "When to change it: " + o.when, x, y + 2, w, Theme.TEXT_DIM, footY - 26);
		} else {
			Gfx.text(g, Gfx.trim(o.name, w), x, y, Theme.WHITE);
			y += 13;
			y = section(g, "WHAT IT DOES", o.what != null ? o.what : o.tip, x, y, w, Theme.TEXT_DIM, Theme.TEXT);
			if (o.when != null) y = section(g, "WHEN TO CHANGE IT", o.when, x, y, w, Theme.TEXT_DIM, Theme.TEXT);
			if (o.example != null) y = section(g, "EXAMPLE", o.example, x, y, w, Theme.TEXT_DIM, Theme.ACCENT_LIGHT);
			values(g, o, x, y, w, Theme.TEXT_DIM, Theme.TEXT, Theme.CONFLICT);
		}
	}

	private void drawPauseInfo(DrawContext g) {
		Opts.Opt o = sel;
		int x = infoX + 10, w = infoW - 20, y = infoY + 10;
		if (o == null) {
			Gfx.text(g, "Point at an option", x, y, PAUSE_P.dim);
			return;
		}
		int ph = Math.min((w * 9) / 16, Math.max(40, infoH - 150));
		round(g, x, y, w, ph, 6, 0xFF0A070D);
		drawPreview(g, o, x + 2, y + 2, w - 4, ph - 4);
		y += ph + 7;
		Gfx.text(g, Gfx.trim(o.cat.name.toUpperCase(), w), x, y, PAUSE_P.accentLight);
		y += 11;
		g.getMatrices().push();
		g.getMatrices().translate(x, y, 0);
		g.getMatrices().scale(1.25f, 1.25f, 1);
		Gfx.text(g, Gfx.trim(o.name, (int) (w / 1.25f)), 0, 0, PAUSE_P.white);
		g.getMatrices().pop();
		y += 14;
		y = wrap(g, o.tip, x, y, w, PAUSE_P.text, infoY + infoH - 60);
		if (o.when != null) y = wrap(g, "When: " + o.when, x, y + 2, w, PAUSE_P.dim, infoY + infoH - 44);
		values(g, o, x, y + 3, w, PAUSE_P.dim, PAUSE_P.text, PAUSE_P.changed);
	}

	private void drawPreview(DrawContext g, Opts.Opt o, int x, int y, int w, int h) {
		g.enableScissor(x, y, x + w, y + h);
		boolean own;
		try {
			own = o.preview == null && preview(g, o, x, y, w, h);
		} catch (RuntimeException e) {
			own = false;
		}
		g.disableScissor();
		if (own) return;
		if (o.preview != null) {
			g.enableScissor(x, y, x + w, y + h);
			try {
				o.preview.draw(g, x, y, w, h);
			} catch (RuntimeException ignored) {
			}
			g.disableScissor();
			return;
		}
		int size = Math.min(28, h / 2);
		Icon ic = o.cat.icon == null ? Icon.GEAR : o.cat.icon;
		String v = o.valueText();
		int total = size + (v != null ? 14 : 0);
		int iy = y + (h - total) / 2;
		Gfx.icon(g, ic, x + (w - size) / 2, iy, size, look == PAUSE ? PAUSE_P.text : Theme.TEXT, look == PAUSE ? PAUSE_P.accent : Theme.ACCENT);
		if (v != null) Gfx.textCentered(g, Gfx.trim(v, w - 8), x + w / 2, iy + size + 5, look == PAUSE ? PAUSE_P.white : Theme.WHITE);
	}

	private int values(DrawContext g, Opts.Opt o, int x, int y, int w, int dim, int text, int changed) {
		String d = o.defaultText(), v = o.valueText();
		if (d == null || v == null) return y;
		Gfx.text(g, "Default", x, y, dim);
		Gfx.text(g, Gfx.trim(d, w / 2 - 44), x + 40, y, text);
		Gfx.text(g, "Now", x + w / 2, y, dim);
		Gfx.text(g, Gfx.trim(v, w / 2 - 24), x + w / 2 + 22, y, o.changed() ? changed : text);
		return y + 12;
	}

	private int section(DrawContext g, String title, String text, int x, int y, int w, int dim, int col) {
		if (text == null || text.isEmpty()) return y;
		Gfx.text(g, title, x, y, dim);
		y += 10;
		y = wrap(g, text, x, y, w, col, footY - 34);
		return y + 5;
	}

	private static int wrap(DrawContext g, String text, int x, int y, int w, int color, int maxY) {
		if (text == null || text.isEmpty()) return y;
		List<String> lines = Dialogs.wrap(text, w);
		for (String l : lines) {
			if (y + 9 > maxY) break;
			Gfx.text(g, l, x, y, color);
			y += 10;
		}
		return y;
	}

	// ------------------------------------------------------------------ round shapes (Pause look)

	/** Filled rectangle with round corners of radius r. */
	public static void round(DrawContext g, int x, int y, int w, int h, int r, int color) {
		if (w <= 0 || h <= 0) return;
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		if (r == 0) {
			Gfx.fill(g, x, y, w, h, color);
			return;
		}
		Gfx.fill(g, x, y + r, w, h - 2 * r, color);
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int in = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
			Gfx.fill(g, x + in, y + i, w - 2 * in, 1, color);
			Gfx.fill(g, x + in, y + h - 1 - i, w - 2 * in, 1, color);
		}
	}

	/** 1 px outline with round corners. */
	public static void roundOutline(DrawContext g, int x, int y, int w, int h, int r, int color) {
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		Gfx.fill(g, x + r, y, w - 2 * r, 1, color);
		Gfx.fill(g, x + r, y + h - 1, w - 2 * r, 1, color);
		Gfx.fill(g, x, y + r, 1, h - 2 * r, color);
		Gfx.fill(g, x + w - 1, y + r, 1, h - 2 * r, color);
		int prev = r;
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int in = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
			int len = Math.max(1, prev - in);
			Gfx.fill(g, x + in, y + i, len, 1, color);
			Gfx.fill(g, x + w - in - len, y + i, len, 1, color);
			Gfx.fill(g, x + in, y + h - 1 - i, len, 1, color);
			Gfx.fill(g, x + w - in - len, y + h - 1 - i, len, 1, color);
			prev = in;
		}
	}

	// ------------------------------------------------------------------ components

	/** List viewport: children outside it are cut off and cannot be clicked. */
	private static final class Clip extends Container {
		private final SettingsView v;

		Clip(SettingsView v) {
			this.v = v;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			g.enableScissor(x, y, x + w, y + h);
			boolean in = mx >= x && mx < x + w && my >= y && my < y + h;
			super.render(g, in ? mx : -10000, in ? my : -10000, delta);
			g.disableScissor();
		}
	}

	private static final class Header extends Comp {
		private final SettingsView v;
		private final String text;

		Header(SettingsView v, String text) {
			this.v = v;
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, Gfx.trim(text, w - 8), x + 4, y + 2, v.p().dim);
		}
	}

	private static final class Row extends Comp {
		private final SettingsView v;
		final Opts.Opt opt;
		private final boolean nameOnly;

		Row(SettingsView v, Opts.Opt opt, boolean nameOnly) {
			this.v = v;
			this.opt = opt;
			this.nameOnly = nameOnly;
			this.tooltip = null;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			P p = v.p();
			boolean on = v.sel == opt;
			boolean pause = v.look == PAUSE;
			boolean inverse = pause && on && !nameOnly;
			if (!nameOnly) {
				if (inverse) round(g, x, y, w, h, 5, p.rowSel);
				else if (on) Gfx.fill(g, x, y, w, h, p.rowHover);
			}
			int tc = inverse ? p.selText : !opt.enabled() ? (pause ? 0xFF6F6479 : Theme.TEXT_MUTED) : opt.changed() ? p.white : p.text;
			int mark = opt.changed() ? (inverse ? 0xFFD97706 : p.changed) : 0;
			if (mark != 0) {
				if (pause) round(g, x + 4, y + h / 2 - 2, 4, 4, 2, mark);
				else Gfx.fill(g, x + 3, y + h / 2 - 2, 4, 4, mark);
			}
			int tx = x + 11;
			String name = opt.name;
			String q = v.query.toLowerCase();
			int ny = nameOnly ? y + 2 : y + (h - 8) / 2;
			int maxW = nameOnly ? w - 20 : w - controlsWidth() - 20;
			String shown = Gfx.trim(name, Math.max(20, maxW));
			if (!q.isEmpty()) {
				int i = shown.toLowerCase().indexOf(q);
				if (i >= 0) {
					int hx = tx + Gfx.width(shown.substring(0, i)), hw = Gfx.width(shown.substring(i, Math.min(shown.length(), i + q.length())));
					Gfx.fill(g, hx - 1, ny - 1, hw + 2, 10, pause ? (inverse ? 0x55C084FC : 0x66C084FC) : Theme.SELECTED);
				}
			}
			Gfx.text(g, shown, tx, ny, nameOnly ? p.dim : tc);
			int ax = tx + Gfx.width(shown) + 5;
			if (opt.isNew && ax + 22 < x + maxW) {
				tag(g, "NEW", ax, ny - 1, pause ? p.accent : Theme.ACCENT, pause ? p.accentFg : Theme.WHITE, true);
				ax += 26;
			}
			if (opt.adv && ax + 22 < x + maxW) tag(g, "ADV", ax, ny - 1, inverse ? p.selSub : pause ? p.dim : 0xFF4A4F58, inverse ? p.selSub : p.dim, false);
		}

		private void tag(DrawContext g, String s, int x, int y, int bg, int fg, boolean filled) {
			int tw = Gfx.width(s) + 4;
			if (filled) {
				if (v.look == PAUSE) round(g, x, y, tw, 10, 3, bg);
				else Gfx.fill(g, x, y, tw, 10, bg);
			} else if (v.look == PAUSE) roundOutline(g, x, y, tw, 10, 3, bg);
			else Gfx.outline(g, x, y, tw, 10, bg);
			Gfx.text(g, s, x + 2, y + 1, fg);
		}

		private int controlsWidth() {
			int base = 32;
			return base + switch (opt.kind) {
				case TOGGLE -> 44;
				case CHOICE -> v.look == PAUSE ? Choice.pauseWidth(opt) : Choice.stageWidth(opt);
				case SLIDER -> 112;
				case COLOR -> opt.palette().length * 12;
				case TEXT -> 110;
				case BUTTON -> Math.max(50, Gfx.width(opt.buttonLabel()) + 16);
				case INFO -> Math.min(w * 2 / 3 - 32, Gfx.width(String.valueOf(opt.valueText())) + 4);
				default -> 0;
			};
		}

		@Override
		public boolean click(double mx, double my, int button) {
			v.sel = opt;
			return false;
		}
	}

	/** Small round or cut button ("?", reset, close, look). */
	private static final class Mini extends Comp {
		private final SettingsView v;
		private final String text;
		private final Icon icon;
		private final Runnable action;
		private java.util.function.BooleanSupplier visibleIf;

		Mini(SettingsView v, String text, Icon icon, Runnable action) {
			this.v = v;
			this.text = text;
			this.icon = icon;
			this.action = action;
		}

		Mini visibleIf(java.util.function.BooleanSupplier s) {
			visibleIf = s;
			return this;
		}

		@Override
		public boolean over(double mx, double my) {
			return (visibleIf == null || visibleIf.getAsBoolean()) && super.over(mx, my);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (visibleIf != null && !visibleIf.getAsBoolean()) return;
			boolean hover = over(mx, my);
			P p = v.p();
			boolean reset = icon == Icon.RESET;
			if (v.look == PAUSE) {
				boolean inverseRow = holder instanceof Clip && v.selRowAt(y);
				int fg = inverseRow ? p.selText : p.text;
				if (reset) round(g, x, y, w, h, w / 2, p.accent);
				else roundOutline(g, x, y, w, h, w / 2, hover ? p.white : fg);
				if (icon != null) Gfx.icon(g, icon, x + (w - 9) / 2, y + (h - 9) / 2, 9, reset ? p.accentFg : fg, reset ? p.accentFg : p.accent);
				else Gfx.textCentered(g, text, x + w / 2 + 1, y + (h - 8) / 2, hover ? p.white : fg);
			} else {
				Gfx.box(g, x, y, w, h, hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, hover ? 0xFF4A4F58 : Theme.PANEL_BORDER);
				if (icon != null) Gfx.icon(g, icon, x + (w - 9) / 2, y + (h - 9) / 2, 9, reset ? Theme.CONFLICT : Theme.TEXT, reset ? Theme.CONFLICT : Theme.ACCENT);
				else Gfx.textCentered(g, text, x + w / 2 + 1, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT_DIM);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private boolean selRowAt(int yy) {
		if (sel == null || clip == null) return false;
		for (Comp c : clip.children) if (c instanceof Row r && r.opt == sel && !r.nameOnly) return yy >= r.y && yy < r.y + r.h;
		return false;
	}

	private static final class Seg extends Comp {
		private final SettingsView v;
		private final String label;
		private final java.util.function.BooleanSupplier on;
		private final Runnable action;

		Seg(SettingsView v, String label, java.util.function.BooleanSupplier on, Runnable action) {
			this.v = v;
			this.label = label;
			this.on = on;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean(), hover = over(mx, my);
			if (v.look == PAUSE) {
				if (sel) round(g, x, y, w, h, h / 2, PAUSE_P.accent);
				else if (hover) round(g, x, y, w, h, h / 2, 0x22FFFFFF);
				Gfx.textCentered(g, Gfx.trim(label, w - 4), x + w / 2, y + (h - 8) / 2, sel ? PAUSE_P.accentFg : PAUSE_P.text);
			} else {
				Gfx.fill(g, x, y, w, h, sel ? Theme.ACCENT : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT);
				Gfx.rectOutline(g, x, y, w, h, sel ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
				Gfx.textCentered(g, Gfx.trim(label, w - 4), x + w / 2, y + (h - 8) / 2, sel ? Theme.WHITE : Theme.TEXT);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private static final class RailBtn extends Comp {
		private final SettingsView v;
		private final Opts.Cat cat;
		private final java.util.function.BooleanSupplier on;
		private final Runnable action;

		RailBtn(SettingsView v, Opts.Cat cat, java.util.function.BooleanSupplier on, Runnable action) {
			this.v = v;
			this.cat = cat;
			this.on = on;
			this.action = action;
			this.tooltip = cat.name + (cat.desc.isEmpty() ? "" : "\n" + cat.desc);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean(), hover = over(mx, my);
			if (sel || hover) Gfx.box(g, x, y, w, h, sel ? Theme.SELECTED : Theme.ROW_HOVER, sel ? Theme.SELECTED : Theme.ROW_HOVER);
			boolean label = h >= 26 || (sel && h >= 22);
			int iy = label ? y + (h >= 30 ? 5 : 3) : y + (h - 12) / 2;
			Gfx.icon(g, cat.icon == null ? Icon.GEAR : cat.icon, x + (w - 12) / 2, iy, 12, sel ? Theme.WHITE : Theme.TEXT_DIM,
				sel ? Theme.ACCENT_LIGHT : Theme.ACCENT);
			if (label) Gfx.textCentered(g, Gfx.trim(cat.name, w - 2), x + w / 2, y + h - 10, sel ? Theme.WHITE : Theme.TEXT_DIM);
			int n = cat.changedCount(v.advanced);
			if (n > 0) {
				String s = String.valueOf(n);
				int bw = Gfx.width(s) + 4;
				Gfx.fill(g, x + w - bw - 1, y + 1, bw, 9, Theme.CONFLICT);
				Gfx.text(g, s, x + w - bw + 1, y + 2, Theme.BG);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private static final class RailItem extends Comp {
		private final SettingsView v;
		private final String label;
		private final boolean current;
		private final Runnable action;

		RailItem(SettingsView v, String label, boolean current, Runnable action) {
			this.v = v;
			this.label = label;
			this.current = current;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = action != null && over(mx, my);
			if (current) round(g, x, y, w, h, 5, PAUSE_P.rowSel);
			else if (hover) round(g, x, y, w, h, 5, 0x22FFFFFF);
			Gfx.text(g, Gfx.trim(label, w - 10), x + 6, y + (h - 8) / 2, current ? PAUSE_P.selText : PAUSE_P.text);
			if (current) Gfx.text(g, "v", x + w - 10, y + (h - 8) / 2, PAUSE_P.selText);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || action == null) return false;
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return action != null;
		}
	}

	private static final class SubItem extends Comp {
		private final SettingsView v;
		private final Opts.Cat cat;
		private final java.util.function.BooleanSupplier on;
		private final Runnable action;

		SubItem(SettingsView v, Opts.Cat cat, java.util.function.BooleanSupplier on, Runnable action) {
			this.v = v;
			this.cat = cat;
			this.on = on;
			this.action = action;
			this.tooltip = cat.desc.isEmpty() ? null : cat.desc;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean(), hover = over(mx, my);
			if (sel) round(g, x, y, w, h, 4, 0x2EC084FC);
			else if (hover) round(g, x, y, w, h, 4, 0x18FFFFFF);
			round(g, x + 5, y + h / 2 - 2, 4, 4, 2, cat.tint);
			Gfx.text(g, Gfx.trim(cat.name, w - 34), x + 13, y + (h - 8) / 2, sel ? PAUSE_P.white : 0xFFCFC4DA);
			int n = cat.changedCount(v.advanced);
			if (n > 0) {
				String s = String.valueOf(n);
				int bw = Math.max(9, Gfx.width(s) + 4);
				round(g, x + w - bw - 2, y + (h - 9) / 2, bw, 9, 4, PAUSE_P.changed);
				Gfx.textCentered(g, s, x + w - bw / 2 - 2, y + (h - 8) / 2 + 1, 0xFF1D1206);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Round button of the Pause look (also used by the Stage look's list for "+ n more"). */
	private static final class Pill extends Comp {
		private final SettingsView v;
		private final String label;
		private final boolean filled;
		private final Runnable action;

		Pill(SettingsView v, String label, boolean filled, Runnable action) {
			this.v = v;
			this.label = label;
			this.filled = filled;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = over(mx, my);
			P p = v.p();
			if (v.look == PAUSE) {
				if (filled) round(g, x, y, w, h, h / 2, hover ? p.accentLight : p.accent);
				else {
					round(g, x, y, w, h, h / 2, hover ? 0x33FFFFFF : 0x1AFFFFFF);
					roundOutline(g, x, y, w, h, h / 2, 0x66FFFFFF);
				}
				Gfx.textCentered(g, Gfx.trim(label, w - 6), x + w / 2, y + (h - 8) / 2, filled ? p.accentFg : p.text);
			} else {
				if (filled) Gfx.box(g, x, y, w, h, hover ? Theme.ACCENT_LIGHT : Theme.ACCENT, Theme.ACCENT_LIGHT);
				else {
					Gfx.box(g, x, y, w, h, hover ? Theme.ROW_HOVER : Theme.PANEL, 0xFF4A4F58);
				}
				Gfx.textCentered(g, Gfx.trim(label, w - 6), x + w / 2, y + (h - 8) / 2, filled ? Theme.WHITE : Theme.TEXT);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** On / off: Stage = sliding switch with On / Off beside it (design B1), Pause = round pill with ON / OFF. */
	private static final class Toggle extends Comp {
		private final SettingsView v;
		private final Opts.Opt o;
		private float shown = -1;

		Toggle(SettingsView v, Opts.Opt o) {
			this.v = v;
			this.o = o;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean on = o.bool(), en = o.enabled();
			float target = on ? 1 : 0;
			if (shown < 0 || !Fx.motion()) shown = target;
			else shown += (target - shown) * Math.min(1, delta * 0.5f);
			P p = v.p();
			int tw = 24, th = 12, tx = x + w - tw, ty = y + (h - th) / 2;
			boolean inverse = v.look == PAUSE && v.sel == o;
			if (v.look == PAUSE) {
				String s = on ? "ON" : "OFF";
				Gfx.textRight(g, s, tx - 5, y + (h - 8) / 2, inverse ? p.selText : en ? p.text : 0xFF6F6479);
				round(g, tx, ty, tw, th, th / 2, on ? p.accent : p.trackOff);
				int kx = tx + 2 + Math.round(shown * (tw - th));
				round(g, kx, ty + 2, th - 4, th - 4, (th - 4) / 2, on ? p.accentFg : 0xFFEFE8F5);
			} else {
				String s = on ? "On" : "Off";
				Gfx.textRight(g, s, tx - 5, y + (h - 8) / 2, en ? (on ? Theme.WHITE : Theme.TEXT_DIM) : Theme.TEXT_MUTED);
				Gfx.box(g, tx, ty, tw, th, on ? Theme.ACCENT : Theme.INPUT_BG, on ? Theme.ACCENT_LIGHT : 0xFF4A4F58);
				int kx = tx + 2 + Math.round(shown * (tw - 4 - 8));
				Gfx.box(g, kx, ty + 2, 8, 8, on ? Theme.WHITE : Theme.TEXT_DIM, on ? Theme.WHITE : Theme.TEXT_DIM);
			}
			if (!en) Gfx.fill(g, x, y, w, h, 0x66000000);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || !o.enabled()) return false;
			v.sel = o;
			o.setBool(!o.bool());
			return true;
		}

		@Override
		public void pressSound() {
			Fx.toggle(o.bool());
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** One of a few: Stage = joined segment buttons, Pause = < value > with dots. */
	private static final class Choice extends Comp {
		private final SettingsView v;
		private final Opts.Opt o;

		Choice(SettingsView v, Opts.Opt o) {
			this.v = v;
			this.o = o;
		}

		static int segWidth(Opts.Opt o) {
			int w = 0;
			for (String s : o.labels()) w += Math.max(24, Gfx.width(s) + 10) - 1;
			return w + 1;
		}

		/** Stage: joined buttons when they fit (up to 5, 200 px), else a box with < value > and a list on click. */
		static boolean segs(Opts.Opt o) {
			return o.labels().length <= 5 && segWidth(o) <= 200;
		}

		static int stageWidth(Opts.Opt o) {
			return segs(o) ? segWidth(o) : pauseWidth(o);
		}

		static int pauseWidth(Opts.Opt o) {
			int m = 0;
			for (String s : o.labels()) m = Math.max(m, Gfx.width(s));
			return Math.min(m, 110) + 34;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			P p = v.p();
			int cur = o.index();
			String[] ls = o.labels();
			boolean en = o.enabled();
			if (v.look != PAUSE && !segs(o)) {
				boolean hover = en && over(mx, my);
				Gfx.box(g, x, y, w, h, hover ? Theme.ROW_HOVER : Theme.INPUT_BG, hover ? 0xFF4A4F58 : Theme.PANEL_BORDER);
				boolean hl = hover && mx < x + 12, hr = hover && mx >= x + w - 12;
				Gfx.text(g, "<", x + 3, y + (h - 8) / 2, hl ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM);
				Gfx.text(g, ">", x + w - 8, y + (h - 8) / 2, hr ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM);
				String s = cur >= 0 && cur < ls.length ? ls[cur] : "?";
				Gfx.textCentered(g, Gfx.trim(s, w - 24), x + w / 2, y + (h - 8) / 2, en ? Theme.WHITE : Theme.TEXT_MUTED);
			} else if (v.look == PAUSE) {
				boolean inverse = v.sel == o;
				int fg = inverse ? p.selText : en ? p.text : 0xFF6F6479;
				boolean hl = over(mx, my) && mx < x + 12, hr = over(mx, my) && mx >= x + w - 12;
				Gfx.text(g, "<", x + 3, y + (h - 8) / 2 - 1, hl ? p.accent : fg);
				Gfx.text(g, ">", x + w - 8, y + (h - 8) / 2 - 1, hr ? p.accent : fg);
				String s = cur >= 0 && cur < ls.length ? ls[cur] : "?";
				Gfx.textCentered(g, Gfx.trim(s, w - 24), x + w / 2, y + 2, fg);
				int dw = Math.max(2, Math.min(8, (w - 28) / Math.max(1, ls.length) - 2));
				int total = ls.length * (dw + 2) - 2, dx = x + (w - total) / 2;
				for (int i = 0; i < ls.length; i++)
					Gfx.fill(g, dx + i * (dw + 2), y + h - 4, dw, 2, i == cur ? p.accent : (inverse ? 0x55000000 : 0x55FFFFFF));
			} else {
				int bx = x;
				for (int i = 0; i < ls.length; i++) {
					int bw = Math.max(24, Gfx.width(ls[i]) + 10);
					if (bx + bw > x + w + 1) bw = x + w - bx;
					if (bw <= 2) break;
					boolean s = i == cur, hover = en && mx >= bx && mx < bx + bw && my >= y && my < y + h;
					Gfx.fill(g, bx, y, bw, h, s ? Theme.ACCENT : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT);
					Gfx.rectOutline(g, bx, y, bw, h, s ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
					Gfx.textCentered(g, Gfx.trim(ls[i], bw - 4), bx + bw / 2, y + (h - 8) / 2, s ? Theme.WHITE : en ? Theme.TEXT : Theme.TEXT_MUTED);
					bx += bw - 1;
				}
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || !o.enabled()) return false;
			v.sel = o;
			String[] ls = o.labels();
			if (v.look == PAUSE || !segs(o)) {
				if (mx < x + 12 || mx >= x + w - 12 || ls.length <= 3) {
					int dir = mx < x + w / 2 ? -1 : 1;
					o.setInt(Math.floorMod(o.index() + dir, ls.length));
				} else {
					Menu m = new Menu(x, y + h);
					for (int i = 0; i < ls.length; i++) {
						int idx = i;
						m.item((i == o.index() ? "> " : "   ") + ls[i], "", () -> o.setInt(idx));
					}
					v.openPopup(m);
				}
				return true;
			}
			int bx = x;
			for (int i = 0; i < ls.length; i++) {
				int bw = Math.max(24, Gfx.width(ls[i]) + 10);
				if (mx >= bx && mx < bx + bw) {
					o.setInt(i);
					return true;
				}
				bx += bw - 1;
			}
			return false;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Text on the right of an info line. */
	private static final class InfoText extends Comp {
		private final SettingsView v;
		private final Opts.Opt o;

		InfoText(SettingsView v, Opts.Opt o) {
			this.v = v;
			this.o = o;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			String t = o.valueText();
			if (t == null) return;
			boolean inverse = v.look == PAUSE && v.sel == o;
			Gfx.textRight(g, Gfx.trim(t, w), x + w, y + (h - 8) / 2, inverse ? v.p().selSub : v.p().dim);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			String t = o.valueText();
			return t != null && Gfx.width(t) > w ? t : null;
		}
	}

	/** Slider with the value beside it and a small mark at the default. */
	private static final class SliderC extends Comp {
		private final SettingsView v;
		private final Opts.Opt o;
		private double lastNotch = Double.NaN;

		SliderC(SettingsView v, Opts.Opt o) {
			this.v = v;
			this.o = o;
		}

		private int trackW() {
			return w - 42;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			P p = v.p();
			int tw = trackW(), ty = y + h / 2;
			double t = (o.value() - o.min()) / Math.max(1e-9, o.max() - o.min());
			int fx = x + (int) Math.round(t * tw);
			boolean inverse = v.look == PAUSE && v.sel == o;
			if (v.look == PAUSE) {
				round(g, x, ty - 2, tw, 4, 2, inverse ? 0x55000000 : p.trackOff);
				round(g, x, ty - 2, Math.max(4, fx - x), 4, 2, p.accent);
				round(g, fx - 4, ty - 4, 8, 8, 4, 0xFFFFFFFF);
				round(g, fx - 2, ty - 2, 4, 4, 2, p.accent);
			} else {
				Gfx.fill(g, x, ty - 1, tw, 3, 0xFF30343B);
				Gfx.fill(g, x, ty - 1, fx - x, 3, Theme.ACCENT);
				Double d = o.hasDefault() ? (o.ddef - o.min()) / Math.max(1e-9, o.max() - o.min()) : null;
				if (d != null) Gfx.fill(g, x + (int) Math.round(d * tw), ty - 4, 1, 9, Theme.TEXT_MUTED);
				Gfx.box(g, fx - 2, ty - 4, 5, 9, Theme.WHITE, Theme.WHITE);
			}
			Gfx.textRight(g, Gfx.trim(o.format(o.value()), 40), x + w, y + (h - 8) / 2, inverse ? p.selText : o.changed() ? p.white : p.text);
		}

		private void setFrom(double mx) {
			double t = Math.max(0, Math.min(1, (mx - x) / trackW()));
			o.setDouble(o.min() + t * (o.max() - o.min()));
			double now = o.value();
			if (now != lastNotch) {
				lastNotch = now;
				Fx.notch((now - o.min()) / Math.max(1e-9, o.max() - o.min()));
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || !o.enabled() || mx > x + trackW() + 4) return false;
			v.sel = o;
			setFrom(mx);
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (o.enabled()) setFrom(mx);
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private static final class Swatches extends Comp {
		private final SettingsView v;
		private final Opts.Opt o;

		Swatches(SettingsView v, Opts.Opt o) {
			this.v = v;
			this.o = o;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int[] pal = o.palette();
			int cur = o.index();
			for (int i = 0; i < pal.length; i++) {
				int sx = x + i * 12;
				int c = 0xFF000000 | pal[i];
				if (v.look == PAUSE) {
					if (i == cur) round(g, sx, y, 11, 11, 5, 0xFFFFFFFF);
					round(g, sx + 2, y + 2, 7, 7, 3, c);
				} else {
					if (i == cur) Gfx.rectOutline(g, sx, y, 11, 11, Theme.WHITE);
					Gfx.fill(g, sx + 2, y + 2, 7, 7, c);
				}
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int i = (int) ((mx - x) / 12);
			String[] ls = o.labels();
			return ls != null && i >= 0 && i < ls.length ? ls[i] : null;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || !o.enabled()) return false;
			int i = (int) ((mx - x) / 12);
			if (i < 0 || i >= o.palette().length) return false;
			v.sel = o;
			o.setInt(i);
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** The full explanation of one option. */
	private static final class HelpPopup extends Popup {
		private final SettingsView v;
		private final Opts.Opt o;

		HelpPopup(SettingsView v, Opts.Opt o) {
			super(o.name);
			this.v = v;
			this.o = o;
			this.titleIcon = Icon.HELP;
			this.closeOnOutside = true;
			this.onEnter = this::close;
		}

		@Override
		protected void build(int sw, int sh) {
			int w = Math.min(320, sw - 16);
			List<Comp> parts = new ArrayList<>();
			int ih = 0;
			ih += addSection(parts, "WHAT IT DOES", o.what != null ? o.what : o.tip, w, Theme.TEXT);
			if (o.when != null) ih += addSection(parts, "WHEN TO CHANGE IT", o.when, w, Theme.TEXT);
			if (o.example != null) ih += addSection(parts, "EXAMPLE", o.example, w, Theme.ACCENT_LIGHT);
			String d = o.defaultText(), now = o.valueText();
			boolean vals = d != null && now != null;
			int hh = 24 + ih + (vals ? 14 : 0) + 30;
			center(sw, sh, w, hh);
			int cy = contentY() + 4;
			for (Comp c : parts) {
				add(c).bounds(x + 8, cy, w - 16, c.h);
				cy += c.h + 2;
			}
			if (vals) {
				Dialogs.Label l = new Dialogs.Label("Default: " + d + "     Now: " + now, w - 16);
				l.color = o.changed() ? Theme.CONFLICT : Theme.TEXT_DIM;
				add(l).bounds(x + 8, cy + 2, w - 16, l.h);
			}
			int by = y + h - 24;
			add(new Button("Got it", this::close).style(Button.Style.ACCENT)).bounds(x + w - 8 - 60, by, 60, 18);
			if (o.changed()) add(new Button("Back to default", () -> {
				o.reset();
				close();
			}).withIcon(Icon.RESET)).bounds(x + w - 8 - 60 - 6 - 100, by, 100, 18);
		}

		private int addSection(List<Comp> parts, String title, String text, int w, int color) {
			if (text == null || text.isEmpty()) return 0;
			Dialogs.Label t = new Dialogs.Label(title, w - 16);
			t.color = Theme.TEXT_DIM;
			Dialogs.Label b = new Dialogs.Label(text, w - 16);
			b.color = color;
			parts.add(t);
			parts.add(b);
			return t.h + b.h + 6;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (v.look != PAUSE) {
				super.render(g, mx, my, delta);
				return;
			}
			if (modal && screen != null) Gfx.fill(g, 0, 0, screen.width, screen.height, 0xAA070510);
			round(g, x, y, w, h, 10, 0xFA150F1B);
			roundOutline(g, x, y, w, h, 10, PAUSE_P.accent);
			Gfx.text(g, title, x + 10, y + 7, PAUSE_P.white);
			Gfx.fill(g, x + 8, y + 18, w - 16, 1, PAUSE_P.border);
			for (Comp c : children) if (c.visible) c.render(g, mx, my, delta);
		}
	}
}
