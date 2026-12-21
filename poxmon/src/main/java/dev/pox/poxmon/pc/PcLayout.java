package dev.pox.poxmon.pc;

import dev.pox.poxmon.look.LayoutEditor;
import dev.pox.poxmon.look.Layouts;

/**
 * The parts of PoxMon's PC (1.22.0, owner 2026-12-21: "UI editor like PoxHud's HUD designer: take out what you do not
 * want, move it, make it bigger or smaller"). Where they sit is kept by {@link Layouts} (window "pc"). Parts of the same
 * group (the Pokemon's parts, the box parts) that touch are drawn as one shape.
 */
public final class PcLayout {
	private PcLayout() {}

	public static final int NONE = 0, MON = 1, BOX = 2;
	static final String KEY = "pc";

	public enum Part implements LayoutEditor.Spec {
		VALUES("Values", "IVs, EVs, base stats  ·  R: turn", MON, 90, 40),
		MODEL("Model", "3D model, name, types", MON, 60, 50),
		INFO("Info rows", "size, nature, ability, item ...", MON, 90, 30),
		MOVES("Moves", "the four moves", MON, 90, 30),
		MARKS("Marks row", "marks of the selected one, Copy", MON, 80, 16),
		TOOLBAR("Box row", "box, search hits, Sort, Marks, Team", NONE, 150, 18),
		SEARCH("Search", "search field and filters", NONE, 90, 16),
		GRID("Grid", "the open box", NONE, 6 * 14 + 15, 5 * 14 + 12),
		PARTY("Party", "column or row: follows its shape", BOX, 60, 40),
		RELEASE("Release", "drop a Pokemon here to release it", NONE, 20, 16),
		BOXES("Box list", "every box, how full, search hits", BOX, 70, 60),
		TEAMS("Team list", "your teams, always shown", BOX, 70, 40),
		STATUS("Status line", "what is going on", NONE, 60, 10);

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
			return this != GRID;
		}
	}

	public static boolean custom() {
		return Layouts.custom(KEY);
	}

	public static boolean valuesHorizontal() {
		return Layouts.turned(KEY);
	}

	/** Back to the PC's own layout (settings, bench). */
	public static void benchReset() {
		Layouts.reset(KEY);
	}
}
