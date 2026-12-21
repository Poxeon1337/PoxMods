package dev.pox.poxmon.gts;

import dev.pox.poxmon.look.LayoutEditor;

/**
 * The parts of PoxMon's GTS window (1.23.0, owner 2026-12-21: the layout editor of the PC for the GTS too). Where they
 * sit is kept by {@link dev.pox.poxmon.look.Layouts} (window "gts"). The listing parts (tool row, cards, pages) and the
 * Pokemon's parts (values, model, details, price) each become one shape where they touch.
 */
public final class GtsLayout {
	private GtsLayout() {}

	public static final int NONE = 0, LIST = 1, MON = 2;
	static final String KEY = "gts";

	public enum Part implements LayoutEditor.Spec {
		TOPBAR("Top bar", "GTS, tabs, money, Layout, Close", NONE, 160, 20),
		TOOLS("Tool row", "search, order, filters  ·  the view's tabs", LIST, 140, 20),
		CARDS("Listings", "the cards of the page", LIST, 120, 60),
		PAGES("Pages", "page buttons, Refresh, messages", LIST, 140, 18),
		VALUES("Values", "IVs, EVs, moves, offers", MON, 70, 60),
		MODEL("Model", "name, types, the 3D model", MON, 80, 60),
		DETAILS("Details", "seller, nature, ability, item, size ...", MON, 120, 40),
		PRICE("Price", "price and Buy / Offer / Manage ...", MON, 140, 22);

		public final String label, sub;
		public final int group, minW, minH;

		Part(String label, String sub, int group, int minW, int minH) {
			this.label = label;
			this.sub = sub;
			this.group = group;
			this.minW = minW;
			this.minH = minH;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String sub() {
			return sub;
		}

		@Override
		public int group() {
			return group;
		}

		@Override
		public int minW() {
			return minW;
		}

		@Override
		public int minH() {
			return minH;
		}

		@Override
		public boolean canHide() {
			return this != CARDS && this != TOPBAR && this != PRICE; // the list, the tabs and Buy stay
		}
	}
}
