package dev.pox.poxmon.gts;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Gts;
import dev.pox.poxmon.pc.Draw;
import dev.pox.poxmon.pc.Models;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.look.LayoutEditor;
import dev.pox.poxmon.look.Layouts;
import dev.pox.poxmon.look.St;
import dev.pox.poxmon.gts.GtsLayout.Part;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.KScreen;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;

/**
 * PoxMon's GTS window (owner 2026-12-15, canvas draft 1 "glass market"): in place of the server's GTS screen. Left the
 * listings of the page as cards (model, level, shiny / hidden ability marks, price), right the chosen one on a stage the
 * player can turn with the mouse, IVs and EVs beside it, its details under it and the price with Buy / Take back. Tabs
 * Browse, My listings, Sell (the server's PC candidates + a price) and Recent (sold / bought). Everything the server
 * sends, nothing made up; every text sits on a dark backing, also on an own background picture.
 */
public final class GtsWindow extends KScreen implements LayoutEditor.Host<GtsLayout.Part> {
	static final int SHELL = 0x400E0F12, GLASS = 0xA80E0F12, DARK = 0xD00E0F12, CELL = 0xB80E0F12, CELL_HOVER = 0xD0272B32;
	static final int MONEY = 0xFFF5B342, STAR = 0xFFF59E0B, RADIANT = 0xFFFF7AD9, MALE = 0xFF6AA8FF, FEMALE = 0xFFFF8FB8;
	static final String[] STATS = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};
	static final int TAB_BROWSE = 0, TAB_MINE = 1, TAB_SELL = 2, TAB_RECENT = 3;

	public static GtsWindow current;
	Screen parent;
	int tab = TAB_BROWSE;
	UUID selected;
	UUID selectedPc;
	float yaw;
	float zoom = 1f;
	int skinIdx; // 0 = the look the Pokemon has; 1.. = its stored credit skins
	/** Size filter of the search ("Above 1.5x" = token ">1.5"), like the server's own window; null = none. */
	String sizeToken;
	String lastStateQuery;
	UUID restoredFor; // session whose remembered search was put back
	boolean turned;
	String queryDraft = "";
	String priceDraft = "";
	long pendingRev = -1, pendingAt;
	long sellStartRev = -1;
	int wantView = -1;
	long msgRev = -1, msgAt;
	private boolean hudSaved, hudWas, closing;

	// layout
	int actionsW = 84;
	int m, topY, leftX, leftW, gridY, gridH, rightX, rightW, ivW, stageX, stageW, bodyY, bodyH, cols, rows, cellW, cellH;
	TextBox search, price;

	long openedAt = System.currentTimeMillis();

	private GtsWindow(Screen parent) {
		super("GTS");
		this.parent = parent;
	}

	/** The server's GTS screen PoxMon draws over (null on the bench, where this window is a screen of its own). */
	Screen host;

	/** The window for a (new) server GTS screen: the same one as before, so tab and choice stay. */
	public static GtsWindow forHost(Screen host) {
		GtsWindow w = current != null ? current : new GtsWindow(null);
		w.host = host;
		current = w;
		return w;
	}

	/** Bench / settings preview: opens the window on whatever state there is. */
	public static GtsWindow open(Screen parent) {
		GtsWindow w = current != null ? current : new GtsWindow(parent);
		current = w;
		return w;
	}

	static int tabOf(int view) {
		return switch (view) {
			// 1.20.0: offers live under "My listings" like in the server's window (sent offers a tab, the offers on one
			// listing behind its Manage / Offers buttons); the server has no section of its own for received offers
			case Gts.VIEW_MINE, Gts.VIEW_EXPIRED, Gts.VIEW_SENT, Gts.VIEW_RECEIVED -> TAB_MINE;
			case Gts.VIEW_SOLD, Gts.VIEW_BOUGHT -> TAB_RECENT;
			default -> TAB_BROWSE;
		};
	}

	int view() {
		Gts.State s = st();
		return s == null ? 0 : s.view();
	}

	/** A view whose entries are offers (sent ones, or the ones on one of my listings). */
	boolean offerView() {
		return view() == Gts.VIEW_SENT || view() == Gts.VIEW_RECEIVED;
	}

	Gts.State st() {
		return Gts.state();
	}

	List<Gts.Listing> listings() {
		Gts.State s = st();
		return s == null ? List.of() : s.listings();
	}

	Gts.Listing sel() {
		for (Gts.Listing l : listings()) if (l.id().equals(selected)) return l;
		List<Gts.Listing> ls = listings();
		if (!ls.isEmpty() && tab != TAB_SELL) {
			selected = ls.get(0).id();
			return ls.get(0);
		}
		return null;
	}

	Gts.PcMon selPc() {
		Gts.PcState pc = Gts.pcState();
		if (pc == null) return null;
		for (Gts.PcMon p : pc.candidates()) if (p.id().equals(selectedPc)) return p;
		return null;
	}

	long pendingPcRev = -1;

	boolean pending() {
		if (tab == TAB_SELL) {
			Gts.PcState pc = Gts.pcState();
			if (pendingPcRev == -1) return false;
			if (pc != null && pc.revision() != pendingPcRev || System.currentTimeMillis() - pendingAt > 5000) {
				pendingPcRev = -1;
				return false;
			}
			return true;
		}
		Gts.State s = st();
		if (pendingRev < 0 || s == null) return false;
		if (s.revision() != pendingRev || System.currentTimeMillis() - pendingAt > 5000) {
			pendingRev = -1;
			return false;
		}
		return true;
	}

	void sent() {
		Gts.State s = st();
		pendingRev = s == null ? -1 : s.revision();
		Gts.PcState pc = Gts.pcState();
		pendingPcRev = tab != TAB_SELL ? -1 : pc == null || pc.session() == null || s != null && !pc.session().equals(s.session()) ? -2 : pc.revision();
		pendingAt = System.currentTimeMillis();
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void build() {
		current = this;
		builtBar = barKey();
		offersBtn = null;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!hudSaved && host == null) {
			hudSaved = true;
			hudWas = mc.options.hudHidden;
			mc.options.hudHidden = true;
		}
		Gts.State s = st();
		if (s != null && tab != TAB_SELL) tab = tabOf(s.view());
		EnumMap<Part, int[]> def = defaultRects();
		EnumMap<Part, int[]> own = editor != null ? editor.rects : Layouts.rects(GtsLayout.KEY, Part.class, width, height, def);
		rects = own != null ? own : def;
		shownParts = EnumSet.noneOf(Part.class);
		for (Part p : Part.values()) {
			boolean on = editor != null ? !editor.hidden.contains(p) : Layouts.shown(GtsLayout.KEY, p.name(), !defHidden.contains(p));
			if (on || !p.canHide()) shownParts.add(p);
		}
		nested = LayoutEditor.nested(Part.class, rects, this::shown);
		content = LayoutEditor.content(Part.class, rects, nested);
		int[] tbr = area(Part.TOPBAR), tlr = area(Part.TOOLS), car = area(Part.CARDS), pgr = area(Part.PAGES);
		int[] var = area(Part.VALUES), mor = area(Part.MODEL), prr = area(Part.PRICE);
		topY = tbr[1];
		leftX = car[0];
		leftW = car[2];
		rightX = var[0];
		ivW = shown(Part.VALUES) ? var[2] : 0;
		stageX = mor[0];
		stageW = mor[2];
		bodyY = mor[1];
		bodyH = prr[1] + prr[3] - mor[1];

		// top bar: tabs, balance, Layout, close
		int tx = tbr[0] + 44;
		String[] names = {"Browse", "My listings", "Sell", "Recent"};
		for (int i = 0; i < names.length; i++) {
			int t = i;
			Button b = root.add(new Button(names[i], () -> switchTab(t)).activeWhen(() -> tab == t));
			int bw = b.preferredWidth() + 4;
			b.bounds(tx, topY + 2, bw, 16);
			tx += bw + 3;
		}
		root.add(new Button(Icon.CLOSE, this::close).tip("Close  [Esc]")).bounds(tbr[0] + tbr[2] - 18, topY + 1, 18, 18);
		root.add(new Button(Icon.GRID, this::openEditor).tip("Layout: move, resize or hide the parts of this window,\nand the window style  [L]"))
			.bounds(tbr[0] + tbr[2] - 18 - 4 - 18, topY + 1, 18, 18);

		// tool row
		int ry = tlr[1] + 4, rx = tlr[0] + 4, rEnd = tlr[0] + tlr[2] - 4;
		if (!shown(Part.TOOLS)) {
		} else if (tab == TAB_SELL) {
			Gts.PcState pc = Gts.pcState();
			int box = pc == null ? 0 : pc.box(), boxes = pc == null ? 1 : pc.boxCount();
			root.add(new Button(Icon.ARROW_LEFT, () -> pcBox(box - 1)).enabledWhen(() -> box > 0).tip("Previous box")).bounds(rx, ry, 16, 16);
			root.add(new Button(Icon.ARROW_RIGHT, () -> pcBox(box + 1)).enabledWhen(() -> box + 1 < boxes).tip("Next box")).bounds(rx + 70, ry, 16, 16);
		} else if (tab == TAB_MINE && view() == Gts.VIEW_RECEIVED) { // the offers on one of my listings
			Button back = root.add(new Button("Back", () -> setView(Gts.VIEW_MINE)).withIcon(Icon.ARROW_LEFT).tip("Back to your listings"));
			back.bounds(rx, ry, back.preferredWidth() + 6, 16);
			offersLabelX = rx + back.w + 8;
		} else if (tab == TAB_RECENT || tab == TAB_MINE) {
			Gts.State s0 = st();
			String[] sub = tab == TAB_RECENT ? new String[] {"Sold", "Bought"} : new String[] {
				"Active" + (s0 == null || s0.activeCount() < 0 ? "" : " " + s0.activeCount() + (s0.listingLimit() > 0 ? "/" + s0.listingLimit() : "")),
				"Expired" + (s0 == null || s0.expiredCount() < 0 ? "" : " " + s0.expiredCount()), "Sent offers"};
			int[] views = tab == TAB_RECENT ? new int[] {Gts.VIEW_SOLD, Gts.VIEW_BOUGHT} : new int[] {Gts.VIEW_MINE, Gts.VIEW_EXPIRED, Gts.VIEW_SENT};
			int bx = rx;
			for (int i = 0; i < sub.length; i++) {
				int v = views[i];
				Button b = root.add(new Button(sub[i], () -> setView(v)).activeWhen(() -> view() == v));
				b.bounds(bx, ry, b.preferredWidth() + 6, 16);
				bx += b.w + 4;
			}
		} else if (tab == TAB_BROWSE) {
			int sw = Math.max(70, Math.min(130, tlr[2] / 3));
			search = root.add(new TextBox(this, queryDraft, 40).placeholder("Search Pokemon"));
			search.onChange(q -> queryDraft = q);
			search.onEnter = this::sendQuery;
			search.tip("Enter: search on the GTS");
			search.bounds(rx, ry, sw, 16);
			rx += sw + 4;
			// 1.19.0 (owner 2026-12-20): the label is the server's current order (it used to lag one click behind) and a
			// click opens the list of orders instead of stepping through all of them
			int more = filterCount();
			Button all = new Button(more > 0 ? "Filters (" + more + ")" : "Filters", () -> openPopup(new FilterPopup())).activeWhen(() -> filterCount() > 0);
			int aw = all.preferredWidth();
			Button size = new Button(sizeLabel(sizeToken), () -> openPopup(new SizePopup())).activeWhen(() -> sizeToken != null)
				.tip("Only Pokemon above or below a size");
			int zw = size.preferredWidth();
			Button sort = root.add(new Button(sortLabel(), () -> openPopup(new SortPopup())).withIcon(Icon.FILTER)
				.tip("Order: " + sortLabel() + "\nRight click: next order"));
			sort.bounds(rx, ry, Math.max(30, Math.min(Math.min(sort.preferredWidth(), 120), rEnd - aw - zw - 7 - rx)), 16); // small windows: trimmed
			rx += sort.w + 4;
			int[] quick = {1, 8, 3};
			for (int id : quick) { // only as many as fit next to the size and filter buttons (they used to overlap them)
				Button b = new Button(filterName(id), () -> toggleFilter(id)).activeWhen(() -> hasFilter(id));
				int bw = b.preferredWidth();
				if (rx + bw > rEnd - aw - zw - 6) break;
				root.add(b).bounds(rx, ry, bw, 16);
				rx += bw + 3;
			}
			int ax = Math.min(rx, rEnd - aw - zw - 3);
			root.add(size).bounds(ax, ry, zw, 16);
			root.add(all).bounds(ax + zw + 3, ry, aw, 16);
		}

		// grid
		gridY = car[1] + 2;
		gridH = car[3] - 2;
		layoutGrid(30);
		root.add(new Cards()).bounds(leftX + 4, gridY, leftW - 8, gridH);

		// footer: pages, refresh
		int fy = pgr[1] + 3;
		int fx = pgr[0], fw = pgr[2];
		if (tab != TAB_SELL && shown(Part.PAGES)) {
			int cx = fx + fw / 2;
			// 1.19.0 (owner 2026-12-20): the page text opens a page field, and buttons go straight to the first or the
			// last page
			Button rf = root.add(new Button("Refresh", () -> act(Gts.REFRESH)).withIcon(Icon.RESET));
			rf.bounds(fx + fw - 4 - rf.preferredWidth(), fy, rf.preferredWidth(), 16);
			Gts.State s0 = st();
			int pages = s0 == null ? 1 : Math.max(1, s0.pages());
			int pw = Math.max(66, Gfx.width("Page " + pages + " / " + pages) + 10);
			int c = Math.min(cx, rf.x - 4 - 18 - (pw - pw / 2)); // small windows: left of Refresh
			if (c - pw / 2 - 18 < fx + 4) { // still too small: a narrower page text (trimmed)
				pw = Math.max(30, rf.x - 4 - 18 - (fx + 4 + 18));
				c = fx + 4 + 18 + pw / 2;
			}
			int half = pw / 2;
			root.add(new Button(Icon.ARROW_LEFT, () -> page(-1)).enabledWhen(() -> st() != null && st().hasPrev()).tip("Previous page  [Left]"))
				.bounds(c - half - 18, fy, 16, 16);
			root.add(new PageLabel()).bounds(c - half, fy, pw, 16);
			root.add(new Button(Icon.ARROW_RIGHT, () -> page(1)).enabledWhen(() -> st() != null && st().hasNext()).tip("Next page  [Right]"))
				.bounds(c + pw - half + 2, fy, 16, 16);
			footLeft = c - half - 18;
			Button last = new Button(String.valueOf(pages), () -> goPage(Integer.MAX_VALUE))
				.enabledWhen(() -> st() != null && st().page() < st().pages()).tip("Last page  [End]");
			int lw = Math.max(16, last.preferredWidth());
			if (c + pw - half + 22 + lw + 4 <= rf.x && footLeft - 4 - lw >= fx + 60) {
				root.add(new Button("1", () -> goPage(1)).enabledWhen(() -> st() != null && st().page() > 1).tip("First page  [Home]"))
					.bounds(footLeft - 4 - lw, fy, lw, 16);
				root.add(last).bounds(c + pw - half + 22, fy, lw, 16);
				footLeft -= 4 + lw;
			}
		}

		// stage + its action
		if (shown(Part.MODEL)) root.add(new Stage()).bounds(mor[0], mor[1], mor[2], mor[3]);
		statsBtnW = 0;
		if (ivW == 0 && shown(Part.MODEL)) {
			Button sb = root.add(new Button(statsView ? "Model" : "Stats", () -> {
				statsView = !statsView;
				rebuild();
			}).activeWhen(() -> statsView).enabledWhen(() -> poke() != null)
				.tip(statsView ? "Show the Pokemon again" : "IVs, EVs, moves and offers (the window is too small for their own column)"));
			statsBtnW = Math.max(40, sb.preferredWidth() + 6);
			sb.bounds(stageX + stageW - 3 - statsBtnW, bodyY + 2, statsBtnW, 16);
		}
		int by = prr[1] + 4, px = prr[0], pww = prr[2];
		if (tab == TAB_SELL) {
			price = root.add(new TextBox(this, priceDraft, 14).placeholder("Price, e.g. 150k"));
			price.onChange(p -> priceDraft = p);
			price.onEnter = this::askList;
			price.tip("k = thousand, m = million  ·  at least " + Gts.money(Gts.MIN_PRICE));
			int pw = Math.min(96, pww / 3);
			price.bounds(px + 6, by + 2, pw, 16);
			Button list = root.add(new Button("List", this::askList).style(Button.Style.ACCENT)
				.enabledWhen(() -> selPc() != null && Gts.parsePrice(priceDraft) >= Gts.MIN_PRICE && !pending()));
			list.bounds(px + pww - 6 - 70, by + 2, 70, 16);
		} else {
			// the actions of the listing view the server shows (right to left)
			int bx = px + pww - 6;
			int v = view();
			List<Button> acts = new ArrayList<>();
			if (v == Gts.VIEW_BROWSE) {
				acts.add(new Button("Buy", this::askBuy).style(Button.Style.ACCENT).enabledWhen(() -> sel() != null && !pending() && !mine(sel()))
					.tip("Buy this Pokemon (asks once)"));
				acts.add(new Button("Offer", () -> askPrice("Make an offer", Gts.OFFER, "Offer", sel() == null ? 0 : sel().price()))
					.enabledWhen(() -> sel() != null && sel().allowOffers() && !mine(sel()) && !pending())
					.tip("Offer the seller a price of your own (only where the seller allows offers)"));
			} else if (v == Gts.VIEW_MINE) {
				// 1.20.0 (owner 2026-12-20): like the server's window - Manage (details, offers, take back) and the offers
				acts.add(new Button("Manage", this::askManage).style(Button.Style.ACCENT).enabledWhen(() -> sel() != null && !pending())
					.tip("Price, time left, the offers and Take back"));
				offersBtn = new Button(offersLabel(), () -> review(sel())).enabledWhen(() -> offerCount(sel()) > 0 && !pending())
					.tip("The offers on this listing: accept or decline them");
				acts.add(offersBtn);
			} else if (v == Gts.VIEW_EXPIRED) {
				acts.add(new Button("Relist", () -> askPrice("Relist", Gts.RELIST, "Relist", sel() == null ? 0 : sel().price()))
					.style(Button.Style.ACCENT).enabledWhen(() -> sel() != null && !pending()).tip("Put it on the GTS again, with a new price if you like"));
				acts.add(new Button("Take back", this::askTakeBack).enabledWhen(() -> sel() != null && !pending())
					.tip("Take the Pokemon back to your PC"));
			} else if (v == Gts.VIEW_RECEIVED) {
				acts.add(new Button("Accept", () -> askDeal(Gts.ACCEPT)).style(Button.Style.ACCENT).enabledWhen(() -> sel() != null && !pending())
					.tip("Sell for the offered price (asks once)"));
				acts.add(new Button("Decline", () -> askDeal(Gts.DECLINE)).enabledWhen(() -> sel() != null && !pending()).tip("Say no to this offer"));
			} else if (v == Gts.VIEW_SENT) {
				acts.add(new Button("Retract", () -> askDeal(Gts.RETRACT)).enabledWhen(() -> sel() != null && !pending())
					.tip("Take your offer back"));
			}
			for (Button b : acts) {
				int bw = Math.max(64, (b == offersBtn ? Gfx.width("99 offers") + 8 : b.preferredWidth()) + 8);
				bx -= bw;
				root.add(b).bounds(bx, by + 2, bw, 16);
				bx -= 4;
			}
			actionsW = px + pww - 6 - bx;
		}
		if (editor != null) editor.attach(root);
	}

	// ------------------------------------------------------------------ parts (layout editor, 1.23.0)

	EnumMap<Part, int[]> rects = new EnumMap<>(Part.class);
	EnumSet<Part> shownParts = EnumSet.allOf(Part.class);
	EnumSet<Part> defHidden = EnumSet.noneOf(Part.class);
	private EnumMap<Part, int[]> joins = new EnumMap<>(Part.class);
	LayoutEditor<Part> editor;

	boolean shown(Part p) {
		return shownParts.contains(p);
	}

	/** Parts lying in a bigger part of their group (drawn on its panel), and where each part draws its content (1.23.1). */
	EnumMap<Part, Part> nested = new EnumMap<>(Part.class);
	EnumMap<Part, int[]> content = new EnumMap<>(Part.class);

	int[] area(Part p) {
		int[] a = content.get(p);
		return a != null ? a : rects.get(p);
	}

	/**
	 * The window's own layout for its size (1.13.0 - 1.22.0): the listings left (tool row, cards, pages), the values
	 * column, the stage with its details and the price bar right; small windows leave the values column out (Stats
	 * button on the stage, 1.19.1).
	 */
	EnumMap<Part, int[]> defaultRects() {
		m = width >= 500 ? 10 : 6;
		int top = m, bodyW = width - 2 * m;
		int lx = m, lw = Math.max(220, Math.min(bodyW - 250, Math.round(bodyW * 0.47f)));
		int rx = lx + lw + 8, rw = width - m - rx;
		// 1.19.1 (owner 2026-12-20: no IVs / EVs on smaller screens): a narrower column first, and below that the stage
		// shows them instead of the model (button "Stats" in its title bar)
		int iw = rw >= 330 ? 104 : rw >= 300 ? 84 : 0;
		int sx = rx + (iw > 0 ? iw + 6 : 0), sw = width - m - sx;
		int by = top + 26, bh = height - m - by, info = 6 * 11 + 8;
		EnumMap<Part, int[]> r = new EnumMap<>(Part.class);
		r.put(Part.TOPBAR, new int[] {m, top, width - 2 * m, 20});
		r.put(Part.TOOLS, new int[] {lx, by, lw, 24});
		r.put(Part.CARDS, new int[] {lx, by + 24, lw, bh - 24 - 22});
		r.put(Part.PAGES, new int[] {lx, by + bh - 22, lw, 22});
		r.put(Part.VALUES, new int[] {rx, by, iw > 0 ? iw : 104, bh});
		r.put(Part.MODEL, new int[] {sx, by, sw, bh - 30 - info});
		r.put(Part.DETAILS, new int[] {sx, by + bh - 30 - info, sw, info});
		r.put(Part.PRICE, new int[] {sx, by + bh - 28, sw, 28});
		defHidden = EnumSet.noneOf(Part.class);
		if (iw == 0) defHidden.add(Part.VALUES);
		return r;
	}

	void panel(DrawContext g, Part p) {
		if (nested.containsKey(p)) return; // lies in a bigger part: drawn on its panel, one shape
		LayoutEditor.panel(g, rects.get(p), joins.get(p), width, height);
	}

	public String benchEditor() {
		return editor == null ? "closed" : "open, selected " + editor.sel + ", hidden " + editor.hidden;
	}

	public int[] benchRect(String part) {
		return (editor != null ? editor.rects : rects).get(Part.valueOf(part)).clone();
	}

	public void openEditor() {
		closeAllPopups();
		editor = new LayoutEditor<>(this, Part.class);
		rebuild();
	}

	@Override
	public KScreen screen() {
		return this;
	}

	@Override
	public String title() {
		return "LAYOUT · GTS";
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
	public void relayout() {
		root.clear();
		root.bounds(0, 0, width, height);
		build();
	}

	@Override
	public void editorClosed(String note) {
		editor = null;
		rebuild();
	}

	@Override
	public void keep(EnumMap<Part, int[]> r, EnumSet<Part> hidden, boolean turned) {
		Layouts.keep(GtsLayout.KEY, r, hidden, turned, width, height);
	}

	void layoutGrid(int n) {
		int aw = leftW - 8, ah = gridH, gap = 4;
		int best = 0;
		cols = 6;
		for (int c = 3; c <= 12; c++) {
			int r = (n + c - 1) / c;
			int cw = (aw - (c - 1) * gap) / c, ch = (ah - (r - 1) * gap) / r;
			int size = Math.min(cw, Math.round(ch / 1.15f));
			if (size > best) {
				best = size;
				cols = c;
			}
		}
		rows = (n + cols - 1) / cols;
		cellW = (aw - (cols - 1) * gap) / cols;
		cellH = Math.min((ah - (rows - 1) * gap) / rows, Math.round(cellW * 1.3f));
	}

	// ------------------------------------------------------------------ actions

	void switchTab(int t) {
		Gts.State s = st();
		if (s == null || t == tab && t != TAB_SELL) return;
		if (t == TAB_SELL && host != null) { // the server's own sell flow (its PC pick and price screen) takes over
			Gts.send(s, Gts.OPEN_SELL);
			sent();
			return;
		}
		if (t == TAB_SELL) {
			Gts.send(s, Gts.OPEN_SELL);
			sellStartRev = s.revision();
			selectedPc = null;
			tab = TAB_SELL;
			sent();
			rebuild();
			return;
		}
		int view = t == TAB_MINE ? Gts.VIEW_MINE : t == TAB_RECENT ? Gts.VIEW_SOLD : Gts.VIEW_BROWSE;
		if (tab == TAB_SELL) { // back from the PC: the server returns to its list first
			Gts.PcState pc = Gts.pcState();
			Gts.send(s, Gts.REFRESH, s.page(), s.view(), s.query(), s.filters(), s.sort(), null, null, 0, pc);
			wantView = view;
			tab = t;
			sent();
			rebuild();
			return;
		}
		tab = t;
		selected = null;
		setView(view);
	}

	void setView(int view) {
		Gts.State s = st();
		if (s == null) return;
		Gts.send(s, Gts.SET_VIEW, 0, view, s.query(), s.filters(), s.sort(), null, null, 0, null);
		sent();
		rebuild();
	}

	void page(int d) {
		Gts.State s = st();
		if (s == null) return;
		goPage(Math.max(1, s.page()) + d);
	}

	/** Opens a page (1 = first, clamped to the last one), like the page field of the server's window. */
	void goPage(int p) {
		Gts.State s = st();
		// 1.19.0: one request per answer of the server (fast clicks and held arrow keys sent the same page many times)
		if (s == null || pending()) return;
		int to = Math.max(1, Math.min(p, Math.max(1, s.pages())));
		if (to == Math.max(1, s.page())) return;
		Gts.send(s, Gts.PAGE, to, s.view(), s.query(), s.filters(), s.sort(), null, null, 0, null);
		sent();
	}

	void act(int action) {
		Gts.send(st(), action);
		sent();
	}

	void sendQuery() {
		Gts.State s = st();
		if (s == null) return;
		Gts.send(s, Gts.SET_QUERY, 0, s.view(), fullQuery(), s.filters(), s.sort(), null, null, 0, null);
		sent();
		unfocusText();
	}

	String fullQuery() {
		String t = queryDraft.trim();
		return sizeToken == null ? t : (t.isEmpty() ? sizeToken : t + " " + sizeToken);
	}

	static boolean isSizeToken(String w) {
		return w.matches("[<>][0-9]+(\\.[0-9]+)?x?");
	}

	/** Splits the server's query into the text and the size filter. */
	void readQuery(String q) {
		StringBuilder t = new StringBuilder();
		String size = null;
		for (String w : (q == null ? "" : q).trim().split("\\s+")) {
			if (w.isEmpty()) continue;
			if (isSizeToken(w)) size = w;
			else t.append(t.length() > 0 ? " " : "").append(w);
		}
		sizeToken = size;
		if (!isTyping()) queryDraft = t.toString();
	}

	static String sizeLabel(String token) {
		if (token == null) return "Size";
		String v = token.substring(1).replace("x", "");
		return (token.charAt(0) == '>' ? "Above " : "Below ") + v + "x";
	}

	/**
	 * Remembers search, filters and sort of the browse view (owner 2026-12-17, like the server's own window) and puts
	 * them back once per session, one step per answer of the server.
	 */
	/** session of the first state seen and its query then (the command's search, if any) */
	UUID firstSession;
	String firstQuery = "";

	/** True when this state still carries the query the session was opened with (no change of ours in between). */
	boolean seenSessionQuery(Gts.State s) {
		if (!s.session().equals(firstSession)) {
			firstSession = s.session();
			firstQuery = s.query();
		}
		return s.query().equals(firstQuery);
	}

	void remember(Gts.State s) {
		if (s.view() != Gts.VIEW_BROWSE) return;
		dev.pox.poxmon.Config c = dev.pox.poxmon.Config.get();
		if (!s.session().equals(restoredFor)) {
			if (pending()) return;
			// 1.17.3 (owner 2026-12-18, a friend: "/gts search <pokemon>" did not work with PoxMon's GTS on): a session
			// that the server opens with a search of its own (the command) keeps it; the remembered search used to be
			// sent at once and replaced it
			if (seenSessionQuery(s) && !s.query().isEmpty()) {
				restoredFor = s.session();
				c.gtsQuery = s.query();
				c.save();
				return;
			}
			String q = c.gtsQuery == null ? "" : c.gtsQuery;
			List<Integer> f = c.gtsFilters == null ? List.of() : c.gtsFilters;
			if (!q.equals(s.query())) {
				Gts.send(s, Gts.SET_QUERY, 0, s.view(), q, s.filters(), s.sort(), null, null, 0, null);
				sent();
				return;
			}
			if (!new java.util.HashSet<>(f).equals(new java.util.HashSet<>(s.filters()))) {
				Gts.send(s, Gts.SET_FILTERS, 0, s.view(), s.query(), f, s.sort(), null, null, 0, null);
				sent();
				return;
			}
			if (c.gtsSort >= 0 && c.gtsSort != s.sort()) {
				Gts.send(s, Gts.SET_SORT, 0, s.view(), s.query(), s.filters(), c.gtsSort, null, null, 0, null);
				sent();
				return;
			}
			restoredFor = s.session();
			return;
		}
		if (!s.query().equals(c.gtsQuery) || !s.filters().equals(c.gtsFilters) || s.sort() != c.gtsSort) {
			c.gtsQuery = s.query();
			c.gtsFilters = new ArrayList<>(s.filters());
			c.gtsSort = s.sort();
			c.save();
		}
	}

	void setSort(int d) {
		Gts.State s = st();
		if (s == null) return;
		chooseSort(Math.floorMod(s.sort() + d, Gts.SORTS.length));
	}

	void chooseSort(int sort) {
		Gts.State s = st();
		if (s == null || pending() || sort == s.sort()) return;
		Gts.send(s, Gts.SET_SORT, 0, s.view(), s.query(), s.filters(), sort, null, null, 0, null);
		sent();
		// the label follows when the server answers (tick() rebuilds on a new order or new filters)
	}

	/** The order and filters the bar was built for: a change rebuilds it (labels and widths). */
	String barKey() {
		Gts.State s = st();
		// 1.20.0: also the view (its buttons) and the counts on the "My listings" tabs
		return s == null ? "" : s.sort() + " " + s.filters() + " " + s.pages() + " " + s.view() + " " + s.activeCount() + " " + s.expiredCount()
			+ " " + s.listingLimit();
	}

	String sortLabel() {
		Gts.State s = st();
		int i = s == null ? 0 : Math.floorMod(s.sort(), Gts.SORTS.length);
		return Gts.SORTS[i];
	}

	static String filterName(int id) {
		for (int i = 0; i < Gts.FILTER_IDS.length; i++) if (Gts.FILTER_IDS[i] == id) return Gts.FILTER_NAMES[i];
		return "?";
	}

	boolean hasFilter(int id) {
		Gts.State s = st();
		return s != null && s.filters().contains(id);
	}

	int filterCount() {
		Gts.State s = st();
		int n = 0;
		if (s != null) for (int f : s.filters()) if (f != 0) n++;
		return n;
	}

	/** Quick filter buttons in the bar: only these on / off. */
	void toggleFilter(int id) {
		Gts.State s = st();
		if (s == null) return;
		List<Integer> f = new ArrayList<>(s.filters());
		f.remove(Integer.valueOf(0));
		if (f.contains(id)) f.remove(Integer.valueOf(id));
		else {
			f.remove(Integer.valueOf(-id));
			only(f, id);
		}
		sendFilters(f);
	}

	/** Turns a filter on in a list and drops the ones that cannot go with it. */
	static void only(java.util.Collection<Integer> f, int id) {
		if (id == 1 || id == 13) f.remove(Integer.valueOf(id == 1 ? 13 : 1)); // shiny or radiant, like the server's window
		if (id >= 9 && id <= 11) f.removeIf(x -> x >= 9 && x <= 11); // one gender at a time
		f.add(id);
	}

	/**
	 * 1.19.0: sends a new filter list once (the filter window used to send every click on its own, so a second click
	 * before the server's answer replaced the first one).
	 */
	void sendFilters(List<Integer> f) {
		Gts.State s = st();
		if (s == null || pending()) return;
		if (new java.util.HashSet<>(f).equals(new java.util.HashSet<>(s.filters()))) return;
		Gts.send(s, Gts.SET_FILTERS, 0, s.view(), s.query(), f.size() > 16 ? f.subList(0, 16) : f, s.sort(), null, null, 0, null);
		sent();
	}

	void pcBox(int box) {
		Gts.State s = st();
		Gts.PcState pc = Gts.pcState();
		if (s == null || pc == null || box < 0 || box >= pc.boxCount()) return;
		Gts.send(s, Gts.PC_BOX, box, s.view(), s.query(), s.filters(), s.sort(), null, null, 0, pc);
		selectedPc = null;
		sent();
	}

	boolean mine(Gts.Listing l) {
		MinecraftClient mc = MinecraftClient.getInstance();
		return l != null && mc.player != null && l.seller().equalsIgnoreCase(mc.player.getName().getString());
	}

	void askBuy() {
		Gts.Listing l = sel();
		if (l == null || pending()) return;
		openPopup(new BuyPopup(l));
	}

	static int offerCount(Gts.Listing l) {
		return l == null ? 0 : Math.max(l.offerCount(), l.bids().size());
	}

	String offersLabel() {
		int n = offerCount(sel());
		return n == 0 ? "No offers" : n + (n == 1 ? " offer" : " offers");
	}

	/** The offers on one of my listings (the server's "Review offers": its offers view for that listing). */
	void review(Gts.Listing l) {
		Gts.State s = st();
		if (s == null || l == null || pending()) return;
		reviewName = l.mon().name();
		Gts.send(s, Gts.SET_VIEW, 0, Gts.VIEW_RECEIVED, s.query(), s.filters(), s.sort(), l.id(), null, 0, null);
		selected = null;
		sent();
	}

	void askManage() {
		Gts.Listing l = sel();
		if (l == null || pending()) return;
		openPopup(new ManagePopup(l));
	}

	/**
	 * 1.20.0 (owner 2026-12-20: "a Manage button like in the normal GTS, and the offers there"): the listing's price,
	 * time left and all offers (highest first), then "Review offers" (accept / decline them) and Take back.
	 */
	final class ManagePopup extends Popup {
		final Gts.Listing l;

		ManagePopup(Gts.Listing l) {
			super("Manage listing");
			this.l = l;
			closeOnOutside = true;
		}

		int rows() {
			return Math.min(6, Math.max(1, l.bids().size()));
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 250, 22 + 5 * 11 + 8 + 14 + rows() * 10 + 8 + 24);
			int by = y + h - 22, n = offerCount(l);
			add(new Button("Cancel", this::close)).bounds(x + 8, by, 56, 16);
			Button tb = add(new Button("Take back", () -> {
				close();
				askTakeBack(l);
			}).tip("The Pokemon comes back to you" + (n > 0 ? " and every offer is refunded" : "")));
			int tw = tb.preferredWidth() + 8;
			tb.bounds(x + w - 8 - tw, by, tw, 16);
			if (n > 0) {
				Button rv = add(new Button("Review offers", () -> {
					close();
					review(l);
				}).style(Button.Style.ACCENT).enabledWhen(() -> !pending()).tip("Accept or decline the offers  [Enter]"));
				int rw = rv.preferredWidth() + 8;
				rv.bounds(x + w - 8 - tw - 4 - rw, by, rw, 16);
				onEnter = () -> {
					close();
					review(l);
				};
			}
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			int lx = x + 10, rx = x + w - 10, cy = contentY() + 2;
			Gts.Poke p = l.mon();
			Gfx.text(g, Gfx.trim(p.name(), w - 70), lx, cy, Theme.WHITE);
			Gfx.textRight(g, "Lv " + p.level(), rx, cy, Theme.TEXT_DIM);
			cy += 11;
			String[][] rows = {{"Size", String.format(java.util.Locale.ROOT, "%.2fx", p.size())}, {"Asking price", Gts.money(l.price())},
				{"Time left", l.expiresAt() > 0 ? Gts.span(ms(l.expiresAt()) - System.currentTimeMillis()) : "-"},
				{"Offers", l.allowOffers() ? String.valueOf(offerCount(l)) : "Off"}};
			for (String[] r : rows) {
				Gfx.text(g, r[0], lx, cy, Theme.TEXT_MUTED);
				Gfx.textRight(g, r[1], rx, cy, r[0].equals("Asking price") ? MONEY : Theme.TEXT);
				cy += 11;
			}
			Gfx.header(g, "OFFERS", lx, cy + 4, w - 20);
			cy += 16;
			if (l.bids().isEmpty()) {
				Gfx.text(g, !l.allowOffers() ? "Fixed price: no offers" : offerCount(l) > 0 ? offerCount(l) + " offers: Review offers shows them"
					: "No offers yet", lx, cy, Theme.TEXT_MUTED);
				return;
			}
			int shown = rows();
			for (int i = 0; i < shown; i++) {
				if (i == shown - 1 && l.bids().size() > shown) {
					Gfx.text(g, "+" + (l.bids().size() - i) + " more", lx, cy, Theme.TEXT_MUTED);
					break;
				}
				Gts.Bid b = l.bids().get(i);
				String amt = Gts.money(b.amount());
				Gfx.text(g, Gfx.trim(b.name(), w - 30 - Gfx.width(amt)), lx, cy, i == 0 ? Theme.WHITE : Theme.TEXT_DIM);
				Gfx.textRight(g, amt, rx, cy, i == 0 ? MONEY : Theme.TEXT_DIM);
				cy += 10;
			}
		}
	}

	void askTakeBack() {
		askTakeBack(sel());
	}

	void askTakeBack(Gts.Listing l) {
		if (l == null) return;
		openPopup(Dialogs.confirm("Take back listing", offerCount(l) > 0 ? "The listing leaves the GTS and every offer is refunded."
			: "The listing leaves the GTS.", l.mon().name() + " goes back to you.", "Take back", () -> {
			Gts.deal(st(), Gts.REMOVE, l, 0);
			sent();
		}));
	}

	void askList() {
		Gts.PcMon p = selPc();
		long pr = Gts.parsePrice(priceDraft);
		if (p == null || pr < Gts.MIN_PRICE || pending()) return;
		openPopup(new ListPopup(p, pr));
	}

	void askPrice(String title, int action, String verb, long start) {
		Gts.Listing l = sel();
		if (l == null || pending()) return;
		openPopup(new PricePopup(title, action, verb, l, start));
	}

	void askDeal(int action) {
		Gts.Listing l = sel();
		if (l == null || pending()) return;
		String what = action == Gts.ACCEPT ? "Accept offer" : action == Gts.DECLINE ? "Decline offer" : "Retract offer";
		String text = action == Gts.ACCEPT ? l.mon().name() + " goes to " + (l.offerPlayer().isEmpty() ? "the buyer" : l.offerPlayer()) + " for "
			+ Gts.money(l.offerPrice()) + "." : action == Gts.DECLINE ? "The offer of " + Gts.money(l.offerPrice()) + " is turned down."
			: "Your offer of " + Gts.money(l.offerPrice()) + " is taken back.";
		openPopup(new DealPopup(what, text, action, l));
	}

	final class DealPopup extends Popup {
		final String text;
		final int action;
		final Gts.Listing l;

		DealPopup(String title, String text, int action, Gts.Listing l) {
			super(title);
			this.text = text;
			this.action = action;
			this.l = l;
			borderColor = action == Gts.ACCEPT ? Theme.ACCENT : Theme.PANEL_BORDER;
			onEnter = this::go;
		}

		void go() {
			Gts.deal(st(), action, l, 0);
			sent();
			close();
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 240, 84);
			add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 6 - 90, y + h - 24, 60, 16);
			add(new Button(title.split(" ")[0], this::go).style(action == Gts.ACCEPT ? Button.Style.ACCENT : Button.Style.NORMAL))
				.bounds(x + w - 8 - 90, y + h - 24, 90, 16);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			int ty = contentY() + 4;
			StringBuilder line = new StringBuilder();
			for (String word : text.split(" ")) {
				if (line.length() > 0 && Gfx.width(line + " " + word) > w - 20) {
					Gfx.text(g, line.toString(), x + 10, ty, Theme.TEXT);
					ty += 11;
					line.setLength(0);
				}
				if (line.length() > 0) line.append(' ');
				line.append(word);
			}
			if (line.length() > 0) Gfx.text(g, line.toString(), x + 10, ty, Theme.TEXT);
		}
	}

	final class PricePopup extends Popup {
		final int action;
		final String verb;
		final Gts.Listing l;
		TextBox box;
		String draft;

		PricePopup(String title, int action, String verb, Gts.Listing l, long start) {
			super(title);
			this.action = action;
			this.verb = verb;
			this.l = l;
			this.draft = start > 0 ? String.valueOf(start) : "";
			borderColor = Theme.ACCENT;
			onEnter = this::go;
		}

		long price() {
			return Gts.parsePrice(draft);
		}

		void go() {
			long p = price();
			if (p < Gts.MIN_PRICE) return;
			Gts.deal(st(), action, l, p);
			sent();
			close();
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 240, 104);
			box = add(new TextBox(GtsWindow.this, draft, 14).placeholder("e.g. 150k"));
			box.onChange(t -> draft = t);
			box.onEnter = this::go;
			box.bounds(x + 62, contentY() + 22, 90, 16);
			add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 6 - 90, y + h - 24, 60, 16);
			add(new Button(verb, this::go).style(Button.Style.ACCENT).enabledWhen(() -> price() >= Gts.MIN_PRICE)).bounds(x + w - 8 - 90, y + h - 24, 90, 16);
			focusText(box);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			Models.drawAspects(g, l.mon().speciesId(), l.mon().aspects(), "price:" + l.id(), x + 8, contentY() + 2, 44, 1.3f, 0, false, 0);
			Gfx.text(g, Gfx.trim(l.mon().name() + "  Lv " + l.mon().level() + "  ·  listed " + Gts.money(l.price()), w - 70), x + 62, contentY() + 6, Theme.WHITE);
			long p = price();
			Gfx.text(g, p >= Gts.MIN_PRICE ? "= " + Gts.money(p) : draft.isEmpty() ? "k = thousand, m = million" : p < 0 ? "Not a price"
				: "At least " + Gts.money(Gts.MIN_PRICE), x + 158, contentY() + 26, p >= Gts.MIN_PRICE ? MONEY : p < 0 && !draft.isEmpty() ? Theme.DANGER : Theme.TEXT_MUTED);
		}
	}

	// ------------------------------------------------------------------ popups

	final class BuyPopup extends Popup {
		final Gts.Listing l;

		BuyPopup(Gts.Listing l) {
			super("Confirm purchase");
			this.l = l;
			borderColor = Theme.ACCENT;
			onEnter = this::buy;
		}

		void buy() {
			Gts.deal(st(), Gts.BUY, l, 0);
			sent();
			close();
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 230, 112);
			add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 6 - 110, y + h - 24, 60, 16);
			long bal = Gts.balance();
			add(new Button("Buy for " + Gts.money(l.price()), this::buy).style(Button.Style.ACCENT)
				.enabledWhen(() -> bal < 0 || bal >= l.price())).bounds(x + w - 8 - 110, y + h - 24, 110, 16);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			Models.drawAspects(g, l.mon().speciesId(), l.mon().aspects(), "buy:" + l.id(), x + 8, contentY() + 2, 46, 1.3f, 0, false, 0);
			int tx = x + 62, ty = contentY() + 4;
			Gfx.text(g, Gfx.trim(l.mon().name() + "  Lv " + l.mon().level(), w - 70), tx, ty, Theme.WHITE);
			Draw.kv(g, "Price", Gts.money(l.price()), tx, ty + 13, w - 70, MONEY);
			long bal = Gts.balance();
			if (bal >= 0) Draw.kv(g, "After", Gts.money(bal - l.price()), tx, ty + 25, w - 70, bal >= l.price() ? Theme.TEXT : Theme.DANGER);
			Gfx.text(g, bal >= 0 && bal < l.price() ? "Not enough money" : "Seller: " + l.seller(), tx, ty + 39, bal >= 0 && bal < l.price() ? Theme.DANGER : Theme.TEXT_MUTED);
		}
	}

	final class ListPopup extends Popup {
		final Gts.PcMon p;
		final long pr;

		ListPopup(Gts.PcMon p, long pr) {
			super("Confirm listing");
			this.p = p;
			this.pr = pr;
			borderColor = Theme.ACCENT;
			onEnter = this::list;
		}

		void list() {
			Gts.State s = st();
			Gts.send(s, Gts.LIST, s.page(), s.view(), s.query(), s.filters(), s.sort(), null, p.id(), pr, Gts.pcState());
			sent();
			close();
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 230, 100);
			add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 6 - 110, y + h - 24, 60, 16);
			add(new Button("List for " + Gts.money(pr), this::list).style(Button.Style.ACCENT)).bounds(x + w - 8 - 110, y + h - 24, 110, 16);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			Models.drawAspects(g, p.mon().speciesId(), p.mon().aspects(), "list:" + p.id(), x + 8, contentY() + 2, 40, 1.3f, 0, false, 0);
			int tx = x + 56, ty = contentY() + 4;
			Gfx.text(g, Gfx.trim(p.mon().name() + "  Lv " + p.mon().level(), w - 64), tx, ty, Theme.WHITE);
			Draw.kv(g, "Price", Gts.money(pr), tx, ty + 13, w - 64, MONEY);
			Gfx.text(g, "It leaves your PC until it sells", tx, ty + 27, Theme.TEXT_MUTED);
		}
	}

	/**
	 * 1.19.0 (owner 2026-12-20: "das Filtern muss gefixt werden"): the filters are picked first and sent once with
	 * Apply. A click steps a filter like the server's window does: only these, then hide these, then off. All 16 of the
	 * server's filters (Alpha, Has Mark and Open to offers were missing).
	 */
	final class FilterPopup extends Popup {
		final java.util.LinkedHashSet<Integer> draft = new java.util.LinkedHashSet<>();
		final Button[] buttons = new Button[Gts.FILTER_IDS.length];

		FilterPopup() {
			super("Filters");
			closeOnOutside = true;
			onEnter = this::apply;
			Gts.State s = st();
			if (s != null) for (int f : s.filters()) if (f != 0) draft.add(f);
		}

		String label(int i) {
			return (draft.contains(-Gts.FILTER_IDS[i]) ? "Not " : "") + Gts.FILTER_NAMES[i];
		}

		void relabel() {
			for (int i = 0; i < buttons.length; i++) if (buttons[i] != null) buttons[i].label = label(i);
		}

		void step(int id) {
			if (draft.remove(id)) draft.add(-id); // only these -> hide these
			else if (!draft.remove(-id)) only(draft, id); // off -> only these; hidden -> off
			relabel();
		}

		void apply() {
			sendFilters(new ArrayList<>(draft));
			close();
		}

		@Override
		protected void build(int sw, int sh) {
			int n = Gts.FILTER_IDS.length, colsP = 2, bw = 60;
			for (String name : Gts.FILTER_NAMES) bw = Math.max(bw, Gfx.width("Not " + name) + 12);
			int rowsP = (n + colsP - 1) / colsP;
			center(sw, sh, 8 + colsP * (bw + 4) + 4, 22 + rowsP * 18 + 30);
			for (int i = 0; i < n; i++) {
				int id = Gts.FILTER_IDS[i];
				buttons[i] = add(new Button(label(i), () -> step(id)).activeWhen(() -> draft.contains(id) || draft.contains(-id))
					.tip("Click: only these  \u00b7  again: hide these  \u00b7  again: off"));
				buttons[i].bounds(x + 8 + (i % colsP) * (bw + 4), contentY() + (i / colsP) * 18, bw, 16);
			}
			int by = y + h - 22;
			add(new Button("Clear", () -> {
				draft.clear();
				relabel();
			}).enabledWhen(() -> !draft.isEmpty())).bounds(x + 8, by, 50, 16);
			add(new Button("Cancel", this::close)).bounds(x + w - 8 - 56 - 4 - 56, by, 56, 16);
			add(new Button("Apply", this::apply).style(Button.Style.ACCENT).enabledWhen(() -> !pending()).tip("Enter")).bounds(x + w - 8 - 56, by, 56, 16);
		}
	}

	/** 1.19.0: the server's orders as a list (the active one lit). */
	final class SortPopup extends Popup {
		SortPopup() {
			super("Order");
			closeOnOutside = true;
		}

		@Override
		protected void build(int sw, int sh) {
			int bw = 60;
			for (String o : Gts.SORTS) bw = Math.max(bw, Gfx.width(o) + 12);
			int n = Gts.SORTS.length;
			center(sw, sh, bw + 16, 22 + n * 18 + 6);
			for (int i = 0; i < n; i++) {
				int o = i;
				add(new Button(Gts.SORTS[i], () -> {
					chooseSort(o);
					close();
				}).activeWhen(() -> st() != null && st().sort() == o)).bounds(x + 8, contentY() + i * 18, bw, 16);
			}
		}
	}

	/** 1.19.0 (owner 2026-12-20): type a page number, like the page field of the server's window. */
	final class PagePopup extends Popup {
		String draft = "";
		TextBox box;
		boolean wantFocus;

		PagePopup() {
			super("Go to page");
			closeOnOutside = true;
			onEnter = this::go;
		}

		int number() {
			try {
				return Integer.parseInt(draft.trim());
			} catch (Exception e) {
				return -1;
			}
		}

		void go() {
			if (number() < 1) return;
			goPage(number());
			close();
		}

		@Override
		protected void build(int sw, int sh) {
			Gts.State s = st();
			int pages = s == null ? 1 : Math.max(1, s.pages());
			center(sw, sh, 170, 46);
			int cy = contentY();
			box = add(new TextBox(GtsWindow.this, draft, 6).placeholder("1 - " + pages));
			box.onChange(t -> draft = t.replaceAll("[^0-9]", ""));
			box.onEnter = this::go;
			box.bounds(x + 8, cy, 70, 16);
			add(new Button("Go", this::go).style(Button.Style.ACCENT).enabledWhen(() -> number() >= 1 && !pending()).tip("Enter"))
				.bounds(x + 82, cy, 36, 16);
			add(new Button("Last", () -> {
				goPage(Integer.MAX_VALUE);
				close();
			}).tip("Page " + pages)).bounds(x + 122, cy, 40, 16);
			wantFocus = true; // not here: the click that opened the window takes the focus away again afterwards
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (wantFocus) {
				wantFocus = false;
				box.focus();
			}
			super.render(g, mx, my, delta);
		}
	}

	/** The "Page 3 / 182" text in the footer; a click opens {@link PagePopup}. */
	final class PageLabel extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gts.State s = st();
			if (s == null) return;
			boolean hot = over(mx, my) && s.pages() > 1;
			if (hot) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
			Gfx.textCentered(g, Gfx.trim("Page " + Math.max(1, s.page()) + " / " + Math.max(1, s.pages()), w - 2), x + w / 2, y + 4,
				hot ? Theme.WHITE : Theme.TEXT);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Gts.State s = st();
			if (button != 0 || s == null || s.pages() <= 1) return false;
			openPopup(new PagePopup());
			return true;
		}

		@Override
		public boolean interactive() {
			Gts.State s = st();
			return s != null && s.pages() > 1;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return interactive() ? "Click: go to a page" : null;
		}
	}

	final class SizePopup extends Popup {
		boolean above = sizeToken == null || sizeToken.charAt(0) == '>';
		String draft = sizeToken == null ? "" : sizeToken.substring(1).replace("x", "");
		TextBox box;

		SizePopup() {
			super("Size");
			closeOnOutside = true;
			onEnter = this::apply;
		}

		boolean valid() {
			try {
				double d = Double.parseDouble(draft.trim().replace(',', '.'));
				return d > 0 && d < 100;
			} catch (Exception e) {
				return false;
			}
		}

		void apply() {
			if (!valid()) return;
			sizeToken = (above ? ">" : "<") + draft.trim().replace(',', '.');
			sendQuery();
			close();
			rebuild();
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 200, 84);
			int cy = contentY() + 2;
			add(new Button("Above", () -> above = true).activeWhen(() -> above)).bounds(x + 8, cy, 50, 16);
			add(new Button("Below", () -> above = false).activeWhen(() -> !above)).bounds(x + 62, cy, 50, 16);
			box = add(new TextBox(GtsWindow.this, draft, 6).placeholder("1.5"));
			box.onChange(t -> draft = t);
			box.onEnter = this::apply;
			box.bounds(x + 118, cy, 50, 16);
			add(new Button("Clear", () -> {
				sizeToken = null;
				sendQuery();
				close();
				rebuild();
			})).bounds(x + 8, y + h - 22, 60, 16);
			add(new Button("Apply", this::apply).style(Button.Style.ACCENT).enabledWhen(this::valid)).bounds(x + w - 8 - 60, y + h - 22, 60, 16);
			focusText(box);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			Gfx.text(g, "x", x + 172, contentY() + 6, Theme.TEXT_MUTED);
		}
	}

	// ------------------------------------------------------------------ cards

	final class Cards extends Comp {
		int at(double mx, double my) {
			if (!over(mx, my)) return -1;
			int c = (int) ((mx - x) / (cellW + 4)), r = (int) ((my - y) / (cellH + 4));
			if (c >= cols || r >= rows) return -1;
			if (mx - x - c * (cellW + 4) >= cellW || my - y - r * (cellH + 4) >= cellH) return -1;
			int i = r * cols + c;
			return i < count() ? i : -1;
		}

		int count() {
			if (tab == TAB_SELL) {
				Gts.PcState pc = Gts.pcState();
				return pc == null ? 0 : pc.candidates().size();
			}
			return listings().size();
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int n = count();
			if (n == 0) {
				String t = tab == TAB_SELL ? (Gts.pcState() == null ? "Loading your PC..." : "No Pokemon to sell in this box")
					: st() == null ? (System.currentTimeMillis() - openedAt > 4000 ? "No answer from the GTS: close and open it again" : "Connecting...")
					: view() == Gts.VIEW_SENT ? "You sent no offers" : view() == Gts.VIEW_RECEIVED ? "No offers on this listing"
					: tab == TAB_MINE ? (view() == Gts.VIEW_EXPIRED ? "No expired listings" : "You have no listings") : tab == TAB_RECENT ? "Nothing here yet" : "No listings match";
				int tw = Gfx.width(t) + 12;
				Gfx.fill(g, x + w / 2 - tw / 2, y + h / 2 - 8, tw, 16, DARK);
				Gfx.textCentered(g, t, x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int hov = at(mx, my);
			for (int i = 0; i < n; i++) {
				int cx = x + (i % cols) * (cellW + 4), cy = y + (i / cols) * (cellH + 4);
				Gts.Poke p;
				String priceText;
				boolean isSel;
				String key;
				String corner = null;
				int cornerColor = Theme.TEXT_MUTED;
				if (tab == TAB_SELL) {
					Gts.PcMon pm = Gts.pcState().candidates().get(i);
					p = pm.mon();
					priceText = null;
					isSel = pm.id().equals(selectedPc);
					key = pm.id().toString();
				} else {
					Gts.Listing l = listings().get(i);
					p = l.mon();
					priceText = Gts.money(l.price());
					isSel = l.id().equals(selected);
					key = l.id().toString();
					if (offerView() && l.offerPrice() > 0) {
						priceText = Gts.money(l.offerPrice());
						corner = l.offerPlayer().isEmpty() ? null : Gfx.trim(l.offerPlayer(), cellW - 6);
						cornerColor = Theme.ACCENT_LIGHT;
					} else if (tab == TAB_MINE && (l.offerCount() > 0 || !l.bids().isEmpty()) && view() == Gts.VIEW_MINE) {
						// the highest offer, like the server's window (count when it sends no amounts)
						corner = l.topOffer() > 0 ? "best " + Gts.shortMoney(l.topOffer())
							: l.offerCount() + (l.offerCount() == 1 ? " offer" : " offers");
						if (l.topOffer() > 0 && Gfx.width(corner) > cellW - 6) corner = "↑" + Gts.shortMoney(l.topOffer());
						cornerColor = Theme.ACCENT_LIGHT;
					} else if (tab == TAB_MINE && !offerView()) {
						boolean expired = l.status().equalsIgnoreCase("EXPIRED") || l.expiresAt() > 0 && ms(l.expiresAt()) < System.currentTimeMillis();
						corner = expired ? "Expired" : null;
						cornerColor = Theme.CONFLICT;
					} else if (tab == TAB_RECENT && l.purchasedAt() != null) {
						corner = Gts.span(System.currentTimeMillis() - ms(l.purchasedAt())) + " ago";
					}
				}
				boolean hover = i == hov;
				boolean rad = p != null && p.radiant();
				// radiant cards get a pink frame so they stand out at a glance (owner 2026-12-18)
				Gfx.box(g, cx, cy, cellW, cellH, isSel ? 0xE01B3A6F : hover ? CELL_HOVER : CELL,
					isSel ? Theme.ACCENT_LIGHT : rad ? 0xC0FF7AD9 : hover ? 0x60FFFFFF : 0x24FFFFFF);
				int priceH = priceText != null ? 11 : 0;
				int ms = Math.min(cellW - 6, cellH - 12 - priceH);
				if (p != null) Models.drawAspects(g, p.speciesId(), p.aspects(), key, cx + (cellW - ms) / 2, cy + 9, ms, 1.3f, 0, false, 0);
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, 200);
				if (p != null) {
					if (cellW >= 36) Gfx.text(g, "Lv " + p.level(), cx + 3, cy + 2, Theme.TEXT_DIM);
					int mx2 = cx + cellW - 3;
					if (p.radiant()) {
						sparkle(g, mx2 - 7, cy + 2);
						mx2 -= 9;
					} else if (p.shiny()) {
						Gfx.textRight(g, "★", mx2, cy + 2, STAR);
						mx2 -= 9;
					}
					if (p.hidden() && cellW >= 44) Gfx.textRight(g, "HA", mx2, cy + 2, Theme.ACCENT_LIGHT);
					if (ms < 18 || cellW < 30) Gfx.textCentered(g, Gfx.trim(p.name(), cellW - 4), cx + cellW / 2, cy + cellH / 2 - 4, Theme.TEXT);
					// with a size filter the size shows on every card (like the server's window)
					boolean sizeShown = sizeToken != null && tab == TAB_BROWSE;
					if (sizeShown) {
						String sz = String.format(Locale.ROOT, "%.2fx", p.size());
						Gfx.fill(g, cx + 1, cy + 11, Gfx.width(sz) + 4, 10, 0xC0000000);
						Gfx.text(g, sz, cx + 3, cy + 12, Theme.ACCENT_LIGHT);
					}
					int stored = tab == TAB_SELL ? 0 : storedSkins(listings().get(i)).size();
					if (stored > 0) {
						String sk = cellW >= 50 ? stored + (stored == 1 ? " skin" : " skins") : "+" + stored;
						int skw = Gfx.width(sk) + 4;
						int sky = sizeShown ? cy + 22 : cy + 11; // under the size when both show
						Gfx.fill(g, cx + cellW - skw - 1, sky, skw, 10, 0xC0000000);
						Gfx.text(g, sk, cx + cellW - skw + 1, sky + 1, SKIN);
					}
				}
				if (priceText != null) {
					Gfx.fill(g, cx + 1, cy + cellH - 11, cellW - 2, 10, 0xA0000000);
					if (Gfx.width(priceText) > cellW - 4) priceText = Gts.shortMoney(offerView() && listings().get(i).offerPrice() > 0
						? listings().get(i).offerPrice() : listings().get(i).price());
					Gfx.textCentered(g, Gfx.trim(priceText, cellW - 2), cx + cellW / 2, cy + cellH - 10, MONEY);
				}
				if (corner != null) {
					int cw = Gfx.width(corner) + 4;
					Gfx.fill(g, cx + cellW - cw - 1, cy + cellH - 22, cw, 10, 0xC0000000);
					Gfx.text(g, corner, cx + cellW - cw + 1, cy + cellH - 21, cornerColor);
				}
				g.getMatrices().pop();
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int i = at(mx, my);
			if (i < 0) return false;
			if (tab == TAB_SELL) selectedPc = Gts.pcState().candidates().get(i).id();
			else {
				UUID id = listings().get(i).id();
				if (id.equals(selected) && button == 0 && tab == TAB_BROWSE 
					&& System.currentTimeMillis() - lastClick < 350) askBuy();
				selected = id;
				lastClick = System.currentTimeMillis();
			}
			yaw = 0;
			zoom = 1f;
			skinIdx = 0;
			return true;
		}

		long lastClick;

		@Override
		public boolean scroll(double mx, double my, double amount) {
			if (tab == TAB_SELL) {
				Gts.PcState pc = Gts.pcState();
				if (pc != null) pcBox(pc.box() + (amount < 0 ? 1 : -1));
			} else if (st() != null && (amount < 0 ? st().hasNext() : st().hasPrev())) page(amount < 0 ? 1 : -1);
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int i = at(mx, my);
			if (i < 0) return null;
			Gts.Poke p;
			String extra = "";
			if (tab == TAB_SELL) p = Gts.pcState().candidates().get(i).mon();
			else {
				Gts.Listing l = listings().get(i);
				p = l.mon();
				extra = "\n" + Gts.money(l.price()) + "  ·  " + (tab == TAB_RECENT ? (l.buyer().isEmpty() ? "" : "to " + l.buyer()) : l.seller());
			}
			if (p == null) return null;
			return p.name() + "  Lv " + p.level() + (p.radiant() ? "  Radiant" : p.shiny() ? "  ★" : "") + "\n" + p.nature() + "  ·  " + p.ability() + (p.hidden() ? " (HA)" : "")
				+ "\nIVs " + p.ivTotal() + "/186" + extra;
		}
	}

	static long ms(long t) {
		return t > 0 && t < 100_000_000_000L ? t * 1000 : t; // seconds or milliseconds
	}

	// ------------------------------------------------------------------ stage

	/** "cobblemon:shadow_flame" -> "Shadow flame"; nothing -> "None". */
	/** A small four-point sparkle (7 x 9), the radiant mark; the game font has no such sign. */
	static void sparkle(DrawContext g, int x, int y) {
		Gfx.fill(g, x + 3, y, 1, 9, RADIANT);
		Gfx.fill(g, x, y + 4, 7, 1, RADIANT);
		Gfx.fill(g, x + 2, y + 2, 3, 5, RADIANT);
		Gfx.fill(g, x + 1, y + 3, 5, 3, RADIANT);
		Gfx.fill(g, x + 3, y + 3, 1, 3, 0xFFFFFFFF);
	}

	static String skinName(String id) {
		if (id == null || id.isBlank() || id.equalsIgnoreCase("none") || id.equalsIgnoreCase("default")) return "None";
		String t = id.substring(id.indexOf(':') + 1).replace('_', ' ').replace('-', ' ').trim();
		return t.isEmpty() ? "None" : cap(t);
	}

	static final int SKIN = 0xFFC084FC;

	/** Stored credit skins: the ones on the listing that the Pokemon does not wear right now. */
	static List<Map.Entry<String, String>> storedSkins(Gts.Listing l) {
		if (l == null || l.creditSkins().isEmpty()) return List.of();
		List<Map.Entry<String, String>> out = new ArrayList<>();
		for (var e : l.creditSkins().entrySet()) if (!l.mon().aspects().contains(e.getKey())) out.add(e);
		return out;
	}

	/** Aspects of the look number i (0 = as it is now, 1.. = a stored skin put on instead of the worn one). */
	static List<String> lookAspects(Gts.Listing l, int i) {
		List<Map.Entry<String, String>> st = storedSkins(l);
		if (i <= 0 || i > st.size()) return l.mon().aspects();
		List<String> a = new ArrayList<>();
		for (String x : l.mon().aspects()) if (!l.creditSkins().containsKey(x)) a.add(x);
		a.add(st.get(i - 1).getKey());
		return a;
	}

	static String lookName(Gts.Listing l, int i) {
		if (i <= 0) {
			for (var e : l.creditSkins().entrySet())
				if (l.mon().aspects().contains(e.getKey())) return (e.getValue().isBlank() ? skinName(e.getKey()) : e.getValue()) + " · equipped";
			return "Normal · equipped";
		}
		var e = storedSkins(l).get(i - 1);
		return (e.getValue().isBlank() ? skinName(e.getKey()) : e.getValue()) + " · stored";
	}

	final class Stage extends Comp {
		int skinBarX, skinBarW;
		double lastX;
		boolean drag;

		int modelTop() {
			return y + 22;
		}

		int modelH() {
			return Math.max(30, h - 22 - 4);
		}

		int infoH() {
			return 5 * 11 + 8;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gts.Poke p = poke();
			Gfx.fill(g, x + 1, y + 1, w - 2, 19, DARK); // the panel itself: renderContent (1.23.0: parts, joined)
			if (p == null) {
				Gfx.textCentered(g, tab == TAB_SELL ? "Pick a Pokemon to sell" : "Select a listing", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int hx = x + 6;
			Gfx.text(g, "Lv " + p.level(), hx, y + 6, Theme.TEXT_MUTED);
			hx += Gfx.width("Lv " + p.level()) + 6;
			Gfx.text(g, p.name(), hx, y + 6, Theme.WHITE);
			hx += Gfx.width(p.name()) + 4;
			String gs = gender(p.gender());
			if (!gs.isEmpty()) {
				Gfx.text(g, gs, hx, y + 6, gs.equals("♂") ? MALE : FEMALE);
				hx += 8;
			}
			if (p.radiant()) {
				sparkle(g, hx, y + 5);
				Gfx.text(g, "Radiant", hx + 10, y + 6, RADIANT);
			}
			else if (p.shiny()) Gfx.text(g, "★", hx, y + 6, STAR);
			// right side: types and tera (left of the Stats button on small windows); what does not fit next to the
			// name is left out, tera first (1.19.1: they ran into the name on narrow stages)
			int rx = x + w - 6 - (statsBtnW > 0 ? statsBtnW + 1 : 0);
			if (p.radiant()) hx += 10 + Gfx.width("Radiant");
			else if (p.shiny()) hx += 8;
			int typesW = 0;
			for (String t : new String[] {p.type2(), p.type1()})
				if (t != null && !t.isEmpty()) typesW += Gfx.width(dev.pox.poxmon.cobble.Dex.typeLabel(t)) + 9;
			String tera = p.tera().isEmpty() ? "" : "Tera " + cap(p.tera());
			if (!tera.isEmpty() && rx - Gfx.width(tera) - 6 - typesW >= hx + 4) {
				rx -= Gfx.width(tera);
				Gfx.text(g, tera, rx, y + 6, Theme.TEXT_DIM);
				rx -= 6;
			}
			for (String t : new String[] {p.type2(), p.type1()}) {
				if (t == null || t.isEmpty()) continue;
				int cw = Gfx.width(dev.pox.poxmon.cobble.Dex.typeLabel(t)) + 6;
				if (rx - cw < hx + 4) break;
				rx -= cw;
				Draw.chip(g, t, rx, y + 5);
				rx -= 3;
			}
			if (statsView && ivW == 0) { // small windows: IVs / EVs instead of the model and the details
				skinBarW = 0;
				Gfx.fill(g, x, y + 20, w, h - 20, DARK);
				statsPanel(g, p, x, y + 20, w, h - 20);
				return;
			}
			// model: the player turns it by dragging (never by itself)
			int size = Math.min(w - 20, modelH());
			int mx0 = x + (w - size) / 2, my0 = modelTop() + (modelH() - size) / 2;
			g.enableScissor(x, modelTop(), x + w, modelTop() + modelH());
			Gts.Listing sl = tab == TAB_SELL ? null : sel();
			int looks = sl == null ? 0 : storedSkins(sl).size();
			if (skinIdx > looks) skinIdx = 0;
			List<String> asp = looks > 0 ? lookAspects(sl, skinIdx) : p.aspects();
			Models.drawAspects(g, p.speciesId(), asp, "stage:" + key() + ":" + skinIdx, mx0, my0, size, zoom, yaw, true, delta);
			g.disableScissor();
			skinBarW = 0;
			if (looks > 0) {
				// switch between the worn look and the stored skins (no animation, just the other model)
				String t = Gfx.trim(lookName(sl, skinIdx), w - 90) + "  " + (skinIdx + 1) + "/" + (looks + 1);
				skinBarW = Gfx.width(t) + 32;
				skinBarX = x + 4;
				int sy = modelTop() + 2;
				Gfx.fill(g, skinBarX, sy, skinBarW, 13, DARK);
				boolean hl = mx >= skinBarX && mx < skinBarX + 12 && my >= sy && my < sy + 13;
				boolean hr = mx >= skinBarX + skinBarW - 12 && mx < skinBarX + skinBarW && my >= sy && my < sy + 13;
				Gfx.text(g, "◀", skinBarX + 3, sy + 3, hl ? Theme.WHITE : Theme.TEXT_DIM);
				Gfx.text(g, t, skinBarX + 16, sy + 3, SKIN);
				Gfx.text(g, "▶", skinBarX + skinBarW - 10, sy + 3, hr ? Theme.WHITE : Theme.TEXT_DIM);
			}
			if (Math.abs(zoom - 1f) > 0.01f) {
				String z = Math.round(zoom * 100) + "%";
				Gfx.fill(g, x + w - Gfx.width(z) - 10, modelTop() + 2, Gfx.width(z) + 6, 11, DARK);
				Gfx.text(g, z, x + w - Gfx.width(z) - 7, modelTop() + 4, Theme.TEXT_MUTED);
			}
			if (!turned) {
				String hint = "Drag to turn  ·  scroll to zoom";
				Gfx.fill(g, x + 4, modelTop() + modelH() - 12, Gfx.width(hint) + 6, 11, DARK);
				Gfx.text(g, hint, x + 7, modelTop() + modelH() - 10, Theme.TEXT_MUTED);
			}
		}

		String key() {
			return tab == TAB_SELL ? String.valueOf(selectedPc) : String.valueOf(selected);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || my < modelTop() || my > modelTop() + modelH() || statsView && ivW == 0) return false;
			if (skinBarW > 0 && my < modelTop() + 15 && mx >= skinBarX && mx < skinBarX + skinBarW) {
				int looks = storedSkins(sel()).size() + 1;
				skinIdx = Math.floorMod(skinIdx + (mx < skinBarX + skinBarW / 2 ? -1 : 1), looks);
				return true;
			}
			drag = true;
			lastX = mx;
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (!drag) return;
			yaw += (float) (mx - lastX) * 1.6f;
			lastX = mx;
			turned = true;
		}

		@Override
		public void release(double mx, double my, int button) {
			drag = false;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			if (mx < x || mx >= x + w || my < modelTop() || my > modelTop() + modelH() || poke() == null || statsView && ivW == 0) return false;
			// calm steps, no animation: out to 40 %, in to 250 %
			zoom = Math.max(0.4f, Math.min(2.5f, Math.round((zoom + (amount > 0 ? 0.1f : -0.1f)) * 10f) / 10f));
			turned = true;
			return true;
		}

		@Override
		public boolean interactive() {
			return false;
		}
	}

	/** The details part (1.23.0: its own part; before, the bottom of the stage). */
	void details(DrawContext g, Gts.Poke p, int x, int iy, int w, int ih) {
		{
			Gfx.fill(g, x + 1, iy + 1, w - 2, ih - 2, DARK);
			int cw = (w - 18) / 2, c1 = x + 6, c2 = x + 12 + cw, ry = iy + 5;
			String nat = p.nature() + natMarks(p);
			String[][] left, right;
			Gts.Listing l = tab == TAB_SELL ? null : sel();
			String who = l == null ? "" : tab == TAB_RECENT ? (l.buyer().isEmpty() ? l.seller() : l.buyer()) : l.seller();
			String whoLabel = tab == TAB_RECENT && l != null && !l.buyer().isEmpty() ? "Buyer" : "Seller";
			Gts.PcMon pm = tab == TAB_SELL ? selPc() : null;
			left = new String[][] {{l == null ? "Place" : whoLabel, l != null ? who : pm != null ? "Box " + (pm.box() + 1) + ", slot " + (pm.slot() + 1) : "-"}, {"Nature", nat},
				{"Ability", p.ability() + (p.hidden() ? " (HA)" : "")}, {"Size", String.format(Locale.ROOT, "%.2fx", p.size())},
				{"Skin", skinName(p.skin())}};
			dev.pox.poxmon.cobble.Forms.Form form = dev.pox.poxmon.cobble.Forms.of(p.speciesId(), p.aspects());
			right = new String[][] {{"Held item", p.heldItem().isEmpty() ? "None" : p.heldItem()}, {"Ball", cap(p.ball())},
				{"Neutered", p.neutered() ? "Yes" : "No"}, {"Gender", p.gender().isEmpty() ? "-" : cap(p.gender())},
				{"Form", form.shown()}, // 1.25.1 (owner: Delta, Omega, Ultra, Gamma are forms, not skins)
				{"Labels", p.labels().isEmpty() ? "None" : String.join(", ", p.labels().stream().map(GtsWindow::skinName).toList())}};
			for (int i = 0; i < right.length; i++) {
				if (ry + i * 11 + 8 > iy + ih - 2) break;
				if (i < left.length)
					Draw.kv(g, left[i][0], left[i][1], c1, ry + i * 11, cw, i == 2 && p.hidden() ? Theme.ACCENT_LIGHT : Theme.TEXT);
				Draw.kv(g, right[i][0], right[i][1], c2, ry + i * 11, cw, i == 4 && !form.plain() ? Theme.ACCENT_LIGHT : Theme.TEXT);
			}
		}
	}

	Gts.Poke poke() {
		if (tab == TAB_SELL) {
			Gts.PcMon p = selPc();
			return p == null ? null : p.mon();
		}
		Gts.Listing l = sel();
		return l == null ? null : l.mon();
	}

	static String cap(String s) {
		if (s == null || s.isEmpty()) return "-";
		s = s.substring(s.indexOf(':') + 1).replace('_', ' ');
		return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
	}

	static String gender(String g) {
		String s = g == null ? "" : g.toLowerCase(Locale.ROOT);
		return s.startsWith("m") ? "♂" : s.startsWith("f") ? "♀" : "";
	}

	static String natMarks(Gts.Poke p) {
		if (p.natUp() < 0 || p.natDown() < 0 || p.natUp() == p.natDown() || p.natUp() >= 6 || p.natDown() >= 6) return "";
		return " +" + STATS[p.natUp()] + " -" + STATS[p.natDown()];
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void drawBackdrop(DrawContext g, float delta) {
		// the opacity setting lets the world show through (the panels keep their own dark backing)
		float a = Math.max(0, Math.min(100, Config.get().gtsBackgroundOpacity)) / 100f;
		if (Backgrounds.draw(g, width, height)) Gfx.fill(g, 0, 0, width, height, Math.round(0x30 * a) << 24 | 0x0E0F12);
		else Gfx.fill(g, 0, 0, width, height, Math.round(0x40 * a) << 24 | 0x0E0F12);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		benchOverlayFrames++;
		if (!popups.isEmpty()) benchPopupFrames++;
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		Gts.State s = st();
		joins = LayoutEditor.joins(Part.class, rects, this::shown);
		int[] tbr = area(Part.TOPBAR), tlr = area(Part.TOOLS), pgr = area(Part.PAGES), prr = area(Part.PRICE);
		// panels first (joined parts become one shape), then what is on them
		for (Part p0 : new Part[] {Part.TOOLS, Part.CARDS, Part.PAGES, Part.VALUES, Part.MODEL, Part.DETAILS, Part.PRICE})
			if (shown(p0)) panel(g, p0);
		// top bar
		Gfx.fill(g, tbr[0], tbr[1], tbr[2], tbr[3], DARK);
		Gfx.text(g, "GTS", tbr[0] + 8, topY + 6, Theme.WHITE);
		long bal = Gts.balance();
		if (bal >= 0) {
			String b = Gts.money(bal);
			int bw = Gfx.width(b) + 10;
			int bx = tbr[0] + tbr[2] - 44 - bw;
			Gfx.box(g, bx, topY + 2, bw, 16, 0xE00E0F12, 0x80F59E0B);
			Gfx.text(g, b, bx + 5, topY + 6, MONEY);
		}
		// tool row + footer backings
		if (shown(Part.TOOLS)) {
			Gfx.fill(g, tlr[0] + 1, tlr[1] + 1, tlr[2] - 2, tlr[3] - 1, DARK);
			if (tab == TAB_SELL) {
				Gts.PcState pc = Gts.pcState();
				String bt = pc == null ? "PC" : "Box " + (pc.box() + 1) + " / " + pc.boxCount();
				Gfx.textCentered(g, bt, tlr[0] + 4 + 43, tlr[1] + 8, Theme.WHITE);
				Gfx.text(g, Gfx.trim("Pokemon you can sell", tlr[2] - 110), tlr[0] + 96, tlr[1] + 8, Theme.TEXT_MUTED);
			}
			if (tab == TAB_MINE && view() == Gts.VIEW_RECEIVED) { // title of the offers view
				String name = !listings().isEmpty() ? listings().get(0).mon().name() : reviewName;
				Gfx.text(g, Gfx.trim(name.isEmpty() ? "Offers on your listing" : "Offers on your " + name, tlr[0] + tlr[2] - 6 - offersLabelX),
					offersLabelX, tlr[1] + 8, Theme.TEXT);
			}
		}
		if (shown(Part.PAGES)) {
			Gfx.fill(g, pgr[0] + 1, pgr[1], pgr[2] - 2, pgr[3] - 1, DARK);
			int fy = pgr[1] + 7;
			int leftRoom = (tab == TAB_SELL ? pgr[0] + pgr[2] - 6 : footLeft - 4) - (pgr[0] + 6);
			// up to the page buttons (the page text is a component, PageLabel)
			if (s != null && tab != TAB_SELL) Gfx.text(g, Gfx.trim(viewName(s.view()), leftRoom), pgr[0] + 6, fy, Theme.TEXT_MUTED);
			if (pending()) Gfx.text(g, Gfx.trim("Waiting for the server...", leftRoom), pgr[0] + 6, fy, Theme.ACCENT_LIGHT);
			else message(g, s, fy);
		}

		// IV / EV / moves column
		Gts.Poke p = poke();
		if (ivW > 0) {
			int[] v = area(Part.VALUES);
			if (p != null) statsPanel(g, p, v[0], v[1], v[2], v[3]);
		}
		if (shown(Part.DETAILS) && p != null && !(statsView && ivW == 0)) {
			int[] d = area(Part.DETAILS);
			details(g, p, d[0], d[1], d[2], d[3]);
		}
		// price bar
		int by = prr[1] + 4, stageX = prr[0], stageW = prr[2];
		Gfx.fill(g, stageX + 1, by - 3, stageW - 2, prr[3] - 2, DARK);
		Gfx.fill(g, stageX + 1, by - 4, stageW - 2, 1, 0x80F59E0B);
		Gts.Listing l = tab == TAB_SELL ? null : sel();
		if (tab == TAB_SELL) {
			long pr = Gts.parsePrice(priceDraft);
			int tx = stageX + 6 + Math.min(96, stageW / 3) + 6;
			if (pr >= Gts.MIN_PRICE) Gfx.text(g, "= " + Gts.money(pr), tx, by + 6, MONEY);
			else if (!priceDraft.isEmpty()) Gfx.text(g, pr < 0 ? "Not a price" : "At least " + Gts.money(Gts.MIN_PRICE), tx, by + 6, Theme.DANGER);
		} else if (l != null) {
			boolean offerView = s != null && (s.view() == Gts.VIEW_SENT || s.view() == Gts.VIEW_RECEIVED) && l.offerPrice() > 0;
			long amount = offerView ? l.offerPrice() : l.price();
			int right = stageX + stageW - (tab == TAB_RECENT ? 6 : 6 + actionsW);
			// 1.19.1: small windows - smaller, then short ("4M") instead of under the buttons
			String money = Gts.money(amount);
			int room = right - (stageX + 8) - 2;
			float sc = Gfx.width(money) * 1.5f <= room ? 1.5f : 1f;
			if (sc == 1f && Gfx.width(money) > room) money = Gts.shortMoney(amount);
			g.getMatrices().push();
			g.getMatrices().translate(stageX + 8, sc > 1f ? by + 3 : by + 6, 0);
			g.getMatrices().scale(sc, sc, 1f);
			Gfx.text(g, money, 0, 0, MONEY);
			g.getMatrices().pop();
			String info = l.own() && l.topOffer() > 0 && !offerView ? "best offer " + Gts.shortMoney(l.topOffer())
				+ (l.bids().isEmpty() ? "" : " from " + l.bids().get(0).name()) : offerView ? (l.offerPlayer().isEmpty() ? "" : "from " + l.offerPlayer() + " · ") + "listed " + Gts.shortMoney(l.price())
				: tab == TAB_RECENT && l.purchasedAt() != null ? (s != null && s.view() == Gts.VIEW_SOLD ? "sold " : "bought ")
				+ Gts.span(System.currentTimeMillis() - ms(l.purchasedAt())) + " ago"
				: l.expiresAt() > 0 ? "ends in " + Gts.span(ms(l.expiresAt()) - System.currentTimeMillis()) : "";
			int left = stageX + 8 + Math.round(Gfx.width(money) * sc) + 8;
			info = Gfx.trim(info, Math.max(0, right - left));
			if (right - left >= 20) Gfx.text(g, info, right - Gfx.width(info), by + 6, Theme.TEXT_MUTED);
		}
	}

	/**
	 * IVs, EVs, moves and the offers on the listing: one column (the column next to the stage), or IVs | EVs side by
	 * side with the moves in two columns below (the stage of small windows, 1.19.1).
	 */
	void statsPanel(DrawContext g, Gts.Poke p, int x, int y, int w, int h) {
		int bottom = y + h, cy;
		int ivc = p.ivTotal() >= 170 ? Theme.GOOD : Theme.TEXT_DIM;
		if (w >= 180) {
			int cw = (w - 18) / 2, x2 = x + 12 + cw;
			int a = statBlock(g, "IVS", p.ivs(), 31, p.ivTotal() + "/186", ivc, x + 6, y + 6, cw);
			int b = statBlock(g, "EVS", p.evs(), 252, p.evTotal() + "/510", Theme.TEXT_DIM, x2, y + 6, cw);
			cy = Math.max(a, b);
			if (cy + 16 <= bottom && !p.moves().isEmpty()) {
				Gfx.header(g, "MOVES", x + 6, cy + 6, w - 12);
				cy += 18;
				List<String> mv = p.moves();
				for (int i = 0; i < mv.size(); i += 2) {
					if (cy > bottom - 10) break;
					Gfx.text(g, Gfx.trim(mv.get(i), cw), x + 6, cy, Theme.TEXT);
					if (i + 1 < mv.size()) Gfx.text(g, Gfx.trim(mv.get(i + 1), cw), x2, cy, Theme.TEXT);
					cy += 10;
				}
			}
		} else {
			cy = statBlock(g, "IVS", p.ivs(), 31, p.ivTotal() + "/186", ivc, x + 6, y + 6, w - 12);
			cy = statBlock(g, "EVS", p.evs(), 252, p.evTotal() + "/510", Theme.TEXT_DIM, x + 6, cy + 6, w - 12);
			Gfx.header(g, "MOVES", x + 6, cy + 6, w - 12);
			cy += 18;
			for (String mv : p.moves()) {
				if (cy > bottom - 10) break;
				Gfx.text(g, Gfx.trim(mv, w - 12), x + 6, cy, Theme.TEXT);
				cy += 10;
			}
		}
		cy = extras(g, p, x, cy, w, bottom);
		// every offer on the listing, highest first (the server's client sends them since 2026-12-17)
		Gts.Listing ol = tab == TAB_SELL ? null : sel();
		// (not in the offer views: there each entry is an offer itself, 1.20.0)
		if (ol != null && (ol.allowOffers() && !offerView() || !ol.bids().isEmpty()) && cy < bottom - 30) {
			Gfx.header(g, "OFFERS" + (ol.bids().isEmpty() ? "" : "  " + ol.bids().size()), x + 6, cy + 6, w - 12);
			cy += 18;
			if (ol.bids().isEmpty()) Gfx.text(g, Gfx.trim(ol.own() ? "No offers yet" : "Be the first to offer", w - 12), x + 6, cy, Theme.TEXT_MUTED);
			UUID me = MinecraftClient.getInstance().player == null ? null : MinecraftClient.getInstance().player.getUuid();
			for (int i = 0; i < ol.bids().size(); i++) {
				if (cy > bottom - 20 && i < ol.bids().size() - 1) {
					Gfx.text(g, "+" + (ol.bids().size() - i) + " more", x + 6, cy, Theme.TEXT_MUTED);
					break;
				}
				Gts.Bid b = ol.bids().get(i);
				String amt = Gts.shortMoney(b.amount());
				int aw = Gfx.width(amt);
				boolean mine = b.bidder() != null && b.bidder().equals(me);
				Gfx.text(g, Gfx.trim(b.name() + (mine ? " (you)" : ""), w - 16 - aw), x + 6, cy, i == 0 ? Theme.WHITE : Theme.TEXT_DIM);
				Gfx.textRight(g, amt, x + w - 6, cy, i == 0 ? MONEY : Theme.TEXT_DIM);
				cy += 10;
			}
		}
	}

	/**
	 * Special values and marks (1.32.0, owner 2026-12-30: like the server's GTS "Other" tab and its list of marks):
	 * "SPECIAL" with each value (a bar when it has a range, dim when used up), "MARKS" with the names. Returns the y below.
	 */
	int extras(DrawContext g, Gts.Poke p, int x, int cy, int w, int bottom) {
		if (!p.traits().isEmpty() && cy + 26 <= bottom) {
			Gfx.header(g, "SPECIAL", x + 6, cy + 6, w - 12);
			cy += 18;
			for (int i = 0; i < p.traits().size(); i++) {
				Gts.Trait t = p.traits().get(i);
				if (cy > bottom - 10) break;
				if (cy > bottom - 20 && i < p.traits().size() - 1) {
					Gfx.text(g, "+" + (p.traits().size() - i) + " more", x + 6, cy, Theme.TEXT_MUTED);
					cy += 10;
					break;
				}
				int lc = t.spent() ? Theme.TEXT_MUTED : Theme.TEXT_DIM, vc = t.spent() ? Theme.TEXT_MUTED : Theme.TEXT;
				if (Gfx.width(t.label()) + 6 + Gfx.width(t.value()) <= w - 12) {
					Gfx.text(g, t.label(), x + 6, cy, lc);
					Gfx.textRight(g, t.value(), x + w - 6, cy, vc);
				} else { // a narrow column: the name, then the value under it
					Gfx.text(g, Gfx.trim(t.label(), w - 12), x + 6, cy, lc);
					cy += 10;
					Gfx.textRight(g, Gfx.trim(t.value(), w - 12), x + w - 6, cy, vc);
				}
				cy += 10;
				if (t.hasMeter()) {
					int bw = w - 12, fillW = (int) Math.round(bw * Math.max(0, Math.min(1, (t.meter() - t.min()) / (double) (t.max() - t.min()))));
					Gfx.fill(g, x + 6, cy - 1, bw, 2, 0xFF24272D);
					int c = t.rgb() != 0 ? 0xFF000000 | t.rgb() : t.meter() >= t.max() ? Theme.GOOD : Theme.ACCENT;
					if (fillW > 0) Gfx.fill(g, x + 6, cy - 1, fillW, 2, c);
					cy += 3;
				}
			}
		}
		if (!p.marks().isEmpty() && cy + 26 <= bottom) {
			Gfx.header(g, "MARKS  " + p.marks().size(), x + 6, cy + 6, w - 12);
			cy += 18;
			for (int i = 0; i < p.marks().size(); i++) {
				if (cy > bottom - 10) break;
				if (cy > bottom - 20 && i < p.marks().size() - 1) {
					Gfx.text(g, "+" + (p.marks().size() - i) + " more", x + 6, cy, Theme.TEXT_MUTED);
					cy += 10;
					break;
				}
				Gfx.text(g, Gfx.trim(p.marks().get(i), w - 12), x + 6, cy, Theme.TEXT);
				cy += 10;
			}
		}
		return cy;
	}

	int statBlock(DrawContext g, String title, List<Integer> vals, int max, String total, int totalColor, int x, int y, int w) {
		Gfx.header(g, title, x, y, w - Gfx.width(total) - 4);
		Gfx.textRight(g, total, x + w, y, totalColor);
		y += 12;
		for (int i = 0; i < 6; i++) {
			int v = i < vals.size() ? vals.get(i) : 0;
			Gfx.text(g, STATS[i], x, y, Theme.TEXT_DIM);
			int bx = x + 22, bw = w - 22 - Gfx.width(max == 31 ? "31" : "252") - 3; // 1.19.1: 252 touched the bar
			Gfx.fill(g, bx, y + 3, bw, 3, 0xFF24272D);
			int c = max == 31 ? (v == 31 ? Theme.GOOD : v >= 20 ? Theme.ACCENT : 0xFF5B6472) : (v >= 252 ? Theme.GOOD : Theme.ACCENT);
			if (v > 0) Gfx.fill(g, bx, y + 3, Math.max(1, bw * Math.min(v, max) / max), 3, c);
			Gfx.textRight(g, String.valueOf(v), x + w, y, max == 31 && v == 31 ? Theme.GOOD : Theme.TEXT);
			y += 10;
		}
		return y;
	}

	void message(DrawContext g, Gts.State s, int fy) {
		if (s == null || s.message() == null || s.message().isEmpty()) return;
		if (s.revision() != msgRev) {
			msgRev = s.revision();
			msgAt = System.currentTimeMillis();
		}
		if (System.currentTimeMillis() - msgAt > 6000) return;
		int[] pg = area(Part.PAGES);
		String t = Gfx.trim(s.message(), pg[2] - 12);
		int tw = Gfx.width(t) + 8;
		Gfx.fill(g, pg[0] + 2, fy - 3, tw, 13, 0xF00E0F12);
		Gfx.text(g, t, pg[0] + 6, fy, s.messageOk() ? Theme.GOOD : Theme.DANGER);
	}

	static String viewName(int v) {
		return switch (v) {
			case Gts.VIEW_MINE -> "My listings";
			case Gts.VIEW_SOLD -> "Sold";
			case Gts.VIEW_BOUGHT -> "Bought";
			case Gts.VIEW_EXPIRED -> "Expired";
			case Gts.VIEW_SENT -> "Sent offers";
			case Gts.VIEW_RECEIVED -> "Offers on your listing";
			default -> "All listings";
		};
	}

	// ------------------------------------------------------------------ life cycle

	long seenRev = -1;
	/** {@link #barKey()} when the window was last built; footLeft: where the page buttons in the footer start. */
	String builtBar = "";
	int footLeft;
	/** Small windows: the stage shows the IVs / EVs instead of the model (kept while the game runs); width of its button. */
	public static boolean statsView;
	int statsBtnW;
	/** 1.20.0: "N offers" on my listings (its label follows the selected listing); the offers view's title. */
	Button offersBtn;
	int offersLabelX;
	String reviewName = "";

	@Override
	public void tick() {
		Gts.State s = st();
		if (s == null) return;
		if (!s.active() && Gts.fake == null) return; // the server ended the session: its own screen closes
		if (!s.query().equals(lastStateQuery)) {
			lastStateQuery = s.query();
			readQuery(s.query());
			if (search != null && !isTyping()) rebuild();
		}
		// 1.19.0 (owner 2026-12-20: "Most Recent" stood there while the list was by highest price): the bar is built
		// from the server's state, so a new order or new filters rebuild it once the server has answered
		if (!barKey().equals(builtBar) && !isTyping()) rebuild();
		if (offersBtn != null) offersBtn.label = offersLabel();
		if (s.revision() != seenRev) {
			seenRev = s.revision();
			if (dev.pox.poxmon.Config.get().gtsRemember) remember(s);
			if (tab == TAB_SELL && sellStartRev >= 0 && s.revision() > sellStartRev && wantView < 0) { // listed: back to the lists
				tab = tabOf(s.view());
				sellStartRev = -1;
				priceDraft = "";
				selectedPc = null;
				rebuild();
			} else if (wantView >= 0) {
				int v = wantView;
				wantView = -1;
				if (s.view() != v) setView(v);
				else rebuild();
			} else if (tab != TAB_SELL) {
				int t = tabOf(s.view());
				if (t != tab) {
					tab = t;
					rebuild();
				}
			}
		}
	}

	@Override
	public void close() {
		closing = true;
		current = null;
		if (host != null) { // the server's screen closes itself (and tells the server)
			Screen h = host;
			host = null;
			h.close();
			return;
		}
		Gts.close(st());
		MinecraftClient.getInstance().setScreen(parent);
	}

	@Override
	public void removed() {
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
	public boolean mouseClicked(double mx, double my, int button) {
		if (button == 1 && tab == TAB_BROWSE && popups.isEmpty()) { // right click on the sort button: next order
			for (Comp c : root.children)
				if (c instanceof Button b && b.icon == Icon.FILTER && b.over(mx, my)) {
					setSort(1);
					return true;
				}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (editor != null) return editor.key(key, mods) || true;
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
		if (key == GLFW.GLFW_KEY_L && !ctrl) {
			openEditor();
			return true;
		}
		if (ctrl && key == GLFW.GLFW_KEY_F && search != null) {
			search.focus();
			return true;
		}
		if (MinecraftClient.getInstance().options.inventoryKey.matchesKey(key, scan)) { // like the server's window: E closes when nothing is focused
			close();
			return true;
		}
		switch (key) {
			case GLFW.GLFW_KEY_LEFT -> {
				if (tab == TAB_SELL) {
					Gts.PcState pc = Gts.pcState();
					if (pc != null) pcBox(pc.box() - 1);
				} else if (st() != null && st().hasPrev()) page(-1);
			}
			case GLFW.GLFW_KEY_RIGHT -> {
				if (tab == TAB_SELL) {
					Gts.PcState pc = Gts.pcState();
					if (pc != null) pcBox(pc.box() + 1);
				} else if (st() != null && st().hasNext()) page(1);
			}
			case GLFW.GLFW_KEY_HOME -> {
				if (tab == TAB_SELL) return false;
				goPage(1);
			}
			case GLFW.GLFW_KEY_END -> {
				if (tab == TAB_SELL) return false;
				goPage(Integer.MAX_VALUE);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ bench

	public void benchTab(int t) {
		switchTab(t);
	}

	public void benchSelect(int i) {
		if (tab == TAB_SELL) selectedPc = Gts.pcState().candidates().get(i).id();
		else selected = listings().get(i).id();
	}

	public void benchPrice(String p) {
		priceDraft = p;
		rebuild();
	}

	public void benchYaw(float y) {
		yaw = y;
		turned = true;
	}

	public int[] benchCell(int i) {
		return new int[] {leftX + 4 + (i % cols) * (cellW + 4) + cellW / 2, gridY + (i / cols) * (cellH + 4) + cellH / 2};
	}

	public int[] benchStageCenter() {
		return new int[] {stageX + stageW / 2, bodyY + 22 + (bodyH - 30 - 22 - 52) / 2};
	}

	public static boolean benchDepthFix = true;
	public static int benchOverlayFrames, benchPopupFrames;
	public static String benchError = "";

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		try {
			super.render(g, mx, my, delta);
		} catch (Throwable t) {
			if (benchError.isEmpty()) {
				benchError = t.toString();
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon GTS: drawing failed", t);
			}
		}
	}

	public int benchIvW() {
		return ivW;
	}

	public int benchStageW() {
		return stageW;
	}

	public String benchSortLabel() {
		for (Comp c : root.children) if (c instanceof Button b && b.icon == Icon.FILTER) return b.label;
		return "-";
	}

	/** Centre of a button with this label: in the top popup if one is open, else in the window. */
	public int[] benchButtonAt(String label) {
		List<Comp> cs = popups.isEmpty() ? root.children : popups.get(popups.size() - 1).children;
		for (Comp c : cs) if (c instanceof Button b && label.equals(b.label)) return new int[] {b.x + b.w / 2, b.y + b.h / 2};
		return null;
	}

	public int[] benchPageLabel() {
		for (Comp c : root.children) if (c instanceof PageLabel p) return new int[] {p.x + p.w / 2, p.y + p.h / 2};
		return null;
	}

	public String benchPopup() {
		if (popups.isEmpty()) return "none";
		Popup p = popups.get(popups.size() - 1);
		return p.getClass().getSimpleName() + " " + p.x + "," + p.y + " " + p.w + "x" + p.h + " of " + width + "x" + height;
	}

	public float benchZoom(double amount) {
		for (Comp c : root.children) if (c instanceof Stage st) st.scroll(st.x + st.w / 2.0, st.modelTop() + st.modelH() / 2.0, amount);
		return zoom;
	}

	public float benchYawNow() {
		return yaw;
	}

	public String benchSkins() {
		Gts.Listing l = sel();
		return l == null ? "-" : "idx " + skinIdx + " stored " + storedSkins(l).stream().map(Map.Entry::getKey).toList() + " look "
			+ lookAspects(l, skinIdx) + " name " + lookName(l, skinIdx);
	}

	public void benchSkinNext() {
		skinIdx = Math.floorMod(skinIdx + 1, storedSkins(sel()).size() + 1);
	}

	public String benchSize(String token) {
		sizeToken = token;
		sendQuery();
		pendingRev = -1; // no server on the bench
		return fullQuery();
	}

	public String benchState() {
		return "tab=" + tab + " cols=" + cols + " cell=" + cellW + "x" + cellH + " selected=" + (poke() == null ? "-" : poke().name());
	}

	public String benchSearch() {
		return search == null ? "-" : queryDraft + " focused=" + isTyping();
	}

	public void benchFocusSearch() {
		if (search != null) search.focus();
	}

	public void benchAskDeal(int action) {
		askDeal(action);
	}

	public void benchAskPrice(int action) {
		askPrice("Bench", action, "Go", sel() == null ? 0 : sel().price());
	}

	public String benchTopButtons() {
		StringBuilder b = new StringBuilder();
		for (Comp c : root.children) if (c instanceof Button bt && bt.label != null && c.y <= bodyY + 30) b.append(bt.label).append(" | ");
		return b.toString();
	}

	public String benchButtons() {
		StringBuilder b = new StringBuilder();
		for (Comp c : root.children) if (c instanceof Button bt && bt.label != null && c.y > bodyY + bodyH - 30) b.append(bt.label).append(' ');
		return b.toString().trim();
	}

	public void benchBuy() {
		askBuy();
	}

	public void benchList() {
		askList();
	}
}
