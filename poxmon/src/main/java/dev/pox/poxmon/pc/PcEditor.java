package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;
import dev.pox.poxmon.look.St;
import dev.pox.poxmon.look.StyleWindow;
import dev.pox.poxmon.look.WinStyle;
import dev.pox.poxmon.pc.PcLayout.Part;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Container;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;

/**
 * The PC's layout editor (1.22.0, owner 2026-12-21: "like PoxHud's HUD designer"; the parts keep their content while
 * editing). Drag a part to move it (snaps to the window, its middle and the other parts; Shift: no snapping), drag a
 * corner or an edge to resize it, scroll over it to make it bigger or smaller, right click puts it back. H hides the
 * selected part, R turns the values, arrows move it (Shift: 10 px), Ctrl+Z undoes, Enter or Esc keeps the layout.
 * The panel lists every part (eye: shown / hidden), the team list's "always show", joining and the window style.
 */
final class PcEditor {
	final GlassPc pc;
	EnumMap<Part, int[]> rects = new EnumMap<>(Part.class);
	EnumSet<Part> hidden = EnumSet.noneOf(Part.class);
	boolean valuesH;
	Part sel;
	private int mode, edges, guideX = -1, guideY = -1;
	private double pressX, pressY;
	private int[] start;
	private final List<Object[]> undo = new ArrayList<>();
	final Overlay overlay = new Overlay();
	final Panel panel = new Panel();
	int panelX = 4, panelY = 4;
	boolean small;

	PcEditor(GlassPc pc) {
		this.pc = pc;
		for (Part p : Part.values()) {
			rects.put(p, pc.rects.get(p).clone());
			if (!pc.shown(p)) hidden.add(p);
		}
		valuesH = pc.valuesH;
		panelX = Math.max(4, pc.width - 162);
		panelY = 4;
	}

	void attach(Container root) {
		root.add(overlay).bounds(0, 0, pc.width, pc.height);
		panel.build();
		root.add(panel);
	}

	/** A Pokemon to show while editing: the open box's first, else the party's first. */
	Mon sample(GlassPc pc) {
		for (int i = 0; i < pc.store.boxSize(pc.box); i++) {
			Mon m = pc.monAt(new Pos(pc.box, i));
			if (m != null) return m;
		}
		for (int i = 0; i < pc.store.partySize(); i++) {
			Mon m = pc.monAt(new Pos(PcStore.PARTY, i));
			if (m != null) return m;
		}
		return null;
	}

	void snapshot() {
		EnumMap<Part, int[]> r = new EnumMap<>(Part.class);
		for (var e : rects.entrySet()) r.put(e.getKey(), e.getValue().clone());
		undo.add(new Object[] {r, EnumSet.copyOf(hidden.isEmpty() ? EnumSet.noneOf(Part.class) : hidden), valuesH});
		if (undo.size() > 60) undo.remove(0);
	}

	@SuppressWarnings("unchecked")
	void undo() {
		if (undo.isEmpty()) return;
		Object[] u = undo.remove(undo.size() - 1);
		rects = (EnumMap<Part, int[]>) u[0];
		hidden = (EnumSet<Part>) u[1];
		valuesH = (Boolean) u[2];
		pc.relayout();
	}

	void toggle(Part p) {
		if (p == null || !p.canHide()) return;
		snapshot();
		if (!hidden.remove(p)) hidden.add(p);
		else if (p == Part.TEAMS && !hidden.contains(Part.BOXES)) { // shown again: make room under the box list
			int[] t = rects.get(Part.TEAMS), b = rects.get(Part.BOXES);
			boolean overlap = t[0] < b[0] + b[2] && b[0] < t[0] + t[2] && t[1] < b[1] + b[3] && b[1] < t[1] + t[3];
			if (overlap && b[3] - t[3] - 4 >= Part.BOXES.minH) {
				b[3] = Math.max(Part.BOXES.minH, t[1] - 4 - b[1]);
				t[0] = b[0];
				t[2] = b[2];
			}
		}
		pc.relayout();
	}

	void turnValues() {
		snapshot();
		valuesH = !valuesH;
		int[] r = rects.get(Part.VALUES); // turned: wide and low, or narrow and high
		int cx = r[0] + r[2] / 2, cy = r[1] + r[3] / 2;
		int w = valuesH ? Math.max(r[2], 200) : 118, h = valuesH ? 12 + 6 * 10 + 8 : Math.max(r[3], 3 * 65 + 10);
		r[2] = Math.min(w, pc.width);
		r[3] = Math.min(h, pc.height);
		r[0] = Math.max(0, Math.min(pc.width - r[2], cx - r[2] / 2));
		r[1] = Math.max(0, Math.min(pc.height - r[3], cy - r[3] / 2));
		pc.relayout();
	}

	void reset() {
		snapshot();
		EnumMap<Part, int[]> def = pc.defaultRects();
		rects = def;
		hidden = EnumSet.copyOf(pc.defHidden);
		valuesH = false;
		pc.relayout();
	}

	void done() {
		PcLayout.keep(rects, hidden, pc.width, pc.height);
		PcLayout.setValuesHorizontal(valuesH);
		PcLayout.save();
		pc.editor = null;
		pc.relayout();
		pc.say("Layout kept (Layout button: change it again)", false);
	}

	boolean key(int key, int mods) {
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
		int step = shift ? 10 : 1;
		switch (key) {
			case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> done();
			case GLFW.GLFW_KEY_Z -> {
				if (ctrl) undo();
			}
			case GLFW.GLFW_KEY_H, GLFW.GLFW_KEY_DELETE -> toggle(sel);
			case GLFW.GLFW_KEY_R -> turnValues();
			case GLFW.GLFW_KEY_LEFT -> nudge(-step, 0);
			case GLFW.GLFW_KEY_RIGHT -> nudge(step, 0);
			case GLFW.GLFW_KEY_UP -> nudge(0, -step);
			case GLFW.GLFW_KEY_DOWN -> nudge(0, step);
			default -> {
				return false;
			}
		}
		return true;
	}

	void nudge(int dx, int dy) {
		if (sel == null) return;
		snapshot();
		int[] r = rects.get(sel);
		r[0] = Math.max(0, Math.min(pc.width - r[2], r[0] + dx));
		r[1] = Math.max(0, Math.min(pc.height - r[3], r[1] + dy));
		pc.relayout();
	}

	/** The part under the mouse (the smallest one when parts overlap). */
	Part partAt(double mx, double my) {
		Part best = null;
		long area = Long.MAX_VALUE;
		for (Part p : Part.values()) {
			if (hidden.contains(p)) continue;
			int[] r = rects.get(p);
			if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3] && (long) r[2] * r[3] < area) {
				best = p;
				area = (long) r[2] * r[3];
			}
		}
		return best;
	}

	/** Which edges of the selected part are under the mouse (corners and edges resize). */
	int edgesAt(double mx, double my) {
		if (sel == null) return 0;
		int[] r = rects.get(sel);
		int e = 0, t = 3;
		boolean inX = mx >= r[0] - t && mx <= r[0] + r[2] + t, inY = my >= r[1] - t && my <= r[1] + r[3] + t;
		if (!inX || !inY) return 0;
		if (Math.abs(mx - r[0]) <= t) e |= St.L;
		if (Math.abs(mx - (r[0] + r[2])) <= t) e |= St.R;
		if (Math.abs(my - r[1]) <= t) e |= St.T;
		if (Math.abs(my - (r[1] + r[3])) <= t) e |= St.B;
		return e;
	}

	/** Snaps a value to the nearest line within 4 px; the line found is kept for the guide. */
	private int snap(int v, List<Integer> lines, boolean x) {
		if (Screen.hasShiftDown()) return v;
		int best = v, d = 5;
		for (int l : lines) if (Math.abs(l - v) < d) {
			d = Math.abs(l - v);
			best = l;
		}
		if (best != v || d == 0) {
			if (x) guideX = best;
			else guideY = best;
		}
		return best;
	}

	private List<Integer> lines(boolean x) {
		List<Integer> l = new ArrayList<>();
		int size = x ? pc.width : pc.height;
		l.add(4);
		l.add(size - 4);
		l.add(size / 2);
		for (Part p : Part.values()) {
			if (p == sel || hidden.contains(p)) continue;
			int[] r = rects.get(p);
			int a = x ? r[0] : r[1], b = x ? r[0] + r[2] : r[1] + r[3];
			l.add(a);
			l.add(b);
			l.add(a - WinStyle.get().gap); // the joining gap on both sides
			l.add(b + WinStyle.get().gap);
		}
		return l;
	}

	final class Overlay extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			var ms = g.getMatrices();
			ms.push();
			ms.translate(0, 0, 350);
			Part over = mode == 0 ? partAt(mx, my) : sel;
			for (Part p : Part.values()) {
				if (hidden.contains(p)) continue;
				int[] r = rects.get(p);
				boolean on = p == sel;
				int c = on ? Theme.ACCENT_LIGHT : p == over ? 0xC0FFFFFF : 0x807EB0FF;
				dashed(g, r[0], r[1], r[2], r[3], c, on);
				String lab = p.label + (p == Part.VALUES ? valuesH ? " · horizontal" : " · vertical" : "");
				int lw = Gfx.width(lab) + 6, ly = r[1] >= 11 ? r[1] - 10 : r[1];
				if (on || p == over) {
					Gfx.fill(g, r[0], ly, lw, 10, on ? St.accent() : 0xD0272B32);
					Gfx.text(g, lab, r[0] + 3, ly + 1, Theme.WHITE);
				}
				if (on) for (int hx = 0; hx < 3; hx++) for (int hy = 0; hy < 3; hy++) {
					if (hx == 1 && hy == 1) continue;
					int x = r[0] + hx * r[2] / 2 - 2, y = r[1] + hy * r[3] / 2 - 2;
					Gfx.fill(g, x, y, 5, 5, Theme.WHITE);
					Gfx.outline(g, x, y, 5, 5, St.accent());
				}
			}
			if (mode != 0 && guideX >= 0) Gfx.fill(g, guideX, 0, 1, pc.height, 0x90F59E0B);
			if (mode != 0 && guideY >= 0) Gfx.fill(g, 0, guideY, pc.width, 1, 0x90F59E0B);
			ms.pop();
		}

		void dashed(DrawContext g, int x, int y, int w, int h, int c, boolean solid) {
			if (solid) {
				Gfx.outline(g, x, y, w, h, c);
				return;
			}
			for (int i = 0; i < w; i += 6) {
				Gfx.fill(g, x + i, y, Math.min(3, w - i), 1, c);
				Gfx.fill(g, x + i, y + h - 1, Math.min(3, w - i), 1, c);
			}
			for (int i = 0; i < h; i += 6) {
				Gfx.fill(g, x, y + i, 1, Math.min(3, h - i), c);
				Gfx.fill(g, x + w - 1, y + i, 1, Math.min(3, h - i), c);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Part p = partAt(mx, my);
			if (button == 1) { // back to the PC's own place
				if (p != null) {
					snapshot();
					rects.put(p, pc.defaultRects().get(p).clone());
					pc.relayout();
				}
				return true;
			}
			if (button != 0) return true;
			int e = edgesAt(mx, my);
			if (e != 0) mode = 2;
			else {
				sel = p;
				mode = p == null ? 0 : 1;
			}
			edges = e;
			if (mode != 0) {
				snapshot();
				pressX = mx;
				pressY = my;
				start = rects.get(sel).clone();
			}
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (mode == 0 || sel == null) return;
			int[] r = rects.get(sel);
			int ddx = (int) Math.round(mx - pressX), ddy = (int) Math.round(my - pressY);
			guideX = -1;
			guideY = -1;
			List<Integer> lx = lines(true), ly = lines(false);
			if (mode == 1) {
				int x = start[0] + ddx, y = start[1] + ddy;
				int sx = snap(x, lx, true);
				if (sx == x) sx = snap(x + start[2], lx, true) - start[2];
				if (sx == x && !Screen.hasShiftDown()) { // the middle on the window's middle
					int c = snap(x + start[2] / 2, List.of(pc.width / 2), true);
					if (c != x + start[2] / 2) sx = c - start[2] / 2;
				}
				int sy = snap(y, ly, false);
				if (sy == y) sy = snap(y + start[3], ly, false) - start[3];
				r[0] = Math.max(0, Math.min(pc.width - r[2], sx));
				r[1] = Math.max(0, Math.min(pc.height - r[3], sy));
			} else {
				int x0 = start[0], y0 = start[1], x1 = start[0] + start[2], y1 = start[1] + start[3];
				if ((edges & St.L) != 0) x0 = Math.min(x1 - sel.minW, snap(x0 + ddx, lx, true));
				if ((edges & St.R) != 0) x1 = Math.max(x0 + sel.minW, snap(x1 + ddx, lx, true));
				if ((edges & St.T) != 0) y0 = Math.min(y1 - sel.minH, snap(y0 + ddy, ly, false));
				if ((edges & St.B) != 0) y1 = Math.max(y0 + sel.minH, snap(y1 + ddy, ly, false));
				r[0] = Math.max(0, x0);
				r[1] = Math.max(0, y0);
				r[2] = Math.min(pc.width, x1) - r[0];
				r[3] = Math.min(pc.height, y1) - r[1];
			}
			pc.relayout();
		}

		@Override
		public void release(double mx, double my, int button) {
			mode = 0;
			guideX = -1;
			guideY = -1;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			Part p = partAt(mx, my);
			if (p == null) return true;
			snapshot();
			int[] r = rects.get(p);
			float k = amount > 0 ? 1.06f : 1 / 1.06f;
			int w = Math.max(p.minW, Math.min(pc.width, Math.round(r[2] * k))), h = Math.max(p.minH, Math.min(pc.height, Math.round(r[3] * k)));
			r[0] = Math.max(0, Math.min(pc.width - w, r[0] + (r[2] - w) / 2));
			r[1] = Math.max(0, Math.min(pc.height - h, r[1] + (r[3] - h) / 2));
			r[2] = w;
			r[3] = h;
			sel = p;
			pc.relayout();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			if (mode != 0) return null;
			Part p = partAt(mx, my);
			return p == null ? null : p.label + ": " + p.sub + "\nDrag: move  ·  corners / edges: size  ·  scroll: bigger / smaller\nH: hide  ·  right click: back to its place";
		}
	}

	/** The editor's panel: parts with eyes, values turned, team list, joining, window style, Undo / Reset / Done. */
	final class Panel extends Container {
		private boolean moving;
		private double grabX, grabY;
		static final int W = 156, ROW = 12;

		void build() {
			clear();
			int rows = Part.values().length;
			int h = small ? 16 : 16 + rows * ROW + 4 + 4 * 18 + 22 + 6;
			panelX = Math.max(0, Math.min(pc.width - W, panelX));
			panelY = Math.max(0, Math.min(pc.height - h, panelY));
			bounds(panelX, panelY, W, h);
			add(new Button(small ? Icon.ARROW_DOWN : Icon.UP, () -> {
				small = !small;
				pc.relayout();
			}).tip(small ? "Open the panel" : "Fold the panel up")).bounds(x + w - 16, y + 2, 13, 12);
			if (small) return;
			int yy = y + 16 + rows * ROW + 4;
			add(new Button("", () -> turnValues()) {
				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					label = "Values: " + (valuesH ? "horizontal" : "vertical") + "  [R]";
					super.render(g, mx, my, delta);
				}
			}.tip("Turn the values: IVs / EVs / base one under the other,\nor one row per stat with IV and EV side by side")).bounds(x + 4, yy, W - 8, 16);
			yy += 18;
			add(new Button("", () -> toggle(Part.TEAMS)) {
				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					label = "Team list: " + (hidden.contains(Part.TEAMS) ? "dropdown" : "always show");
					super.render(g, mx, my, delta);
				}
			}.tip("Dropdown: only the Team button (saves room)\nAlways show: the list as its own part you can move")).bounds(x + 4, yy, W - 8, 16);
			yy += 18;
			add(new Button("", () -> {
				WinStyle.get().join = !WinStyle.get().join;
				WinStyle.changed();
			}) {
				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					label = "Join touching parts: " + (WinStyle.get().join ? "on" : "off");
					super.render(g, mx, my, delta);
				}
			}.tip("Parts that belong together (the Pokemon's parts; box list,\nparty and team list) become one shape where they touch")).bounds(x + 4, yy, W - 8, 16);
			yy += 18;
			add(new Button("Window style ...", () -> pc.openPopup(new StyleWindow(pc))).withIcon(Icon.BRUSH)
				.tip("Background, frame, corners, colours of every PoxMon window")).bounds(x + 4, yy, W - 8, 16);
			yy += 22;
			int bw = (W - 8 - 8) / 3;
			add(new Button("Undo", PcEditor.this::undo).enabledWhen(() -> !undo.isEmpty()).tip("Ctrl+Z")).bounds(x + 4, yy, bw, 16);
			add(new Button("Reset", PcEditor.this::reset).tip("Back to the PC's own layout for this window")).bounds(x + 4 + bw + 4, yy, bw, 16);
			add(new Button("Done", PcEditor.this::done).style(Button.Style.ACCENT).tip("Keep this layout  [Enter]")).bounds(x + 4 + 2 * (bw + 4), yy, bw, 16);
			add(new Rows()).bounds(x, y + 16, W, rows * ROW);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			g.draw(); // 3D models reach far towards the camera: a fresh depth buffer keeps them under the panel
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
			var ms = g.getMatrices();
			ms.push();
			ms.translate(0, 0, 360);
			Gfx.box(g, x, y, w, h, Theme.PANEL, St.accent());
			Gfx.text(g, "LAYOUT · PC", x + 5, y + 4, Theme.WHITE);
			super.render(g, mx, my, delta);
			ms.pop();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (my < y + 15) { // the title bar moves the panel
				moving = true;
				grabX = mx - x;
				grabY = my - y;
				return true;
			}
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (!moving) return;
			panelX = (int) (mx - grabX);
			panelY = (int) (my - grabY);
			pc.relayout();
		}

		@Override
		public void release(double mx, double my, int button) {
			moving = false;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return my < y + 15 ? "Drag here to move this panel" : null;
		}

		/** One row per part: eye (shown / hidden) and its name; click selects it. */
		final class Rows extends Comp {
			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				Part[] ps = Part.values();
				for (int i = 0; i < ps.length; i++) {
					Part p = ps[i];
					int ry = y + i * ROW;
					boolean off = hidden.contains(p), on = p == sel, ov = mx >= x && mx < x + w && my >= ry && my < ry + ROW;
					if (on || ov) Gfx.fill(g, x + 2, ry, w - 4, ROW, on ? Theme.SELECTED : Theme.ROW_HOVER);
					if (p.canHide()) Gfx.icon(g, off ? Icon.EYE_OFF : Icon.EYE, x + 5, ry + 1, 10, off ? Theme.TEXT_MUTED : Theme.TEXT_DIM, St.accent());
					Gfx.text(g, Gfx.trim(p.label, w - 24), x + 19, ry + 2, off ? Theme.TEXT_MUTED : on ? Theme.WHITE : Theme.TEXT);
				}
			}

			@Override
			public boolean click(double mx, double my, int button) {
				int i = (int) ((my - y) / ROW);
				Part[] ps = Part.values();
				if (i < 0 || i >= ps.length) return true;
				Part p = ps[i];
				if (mx < x + 17 || button == 1) toggle(p);
				else sel = p;
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}

			@Override
			public String tooltipAt(double mx, double my) {
				int i = (int) ((my - y) / ROW);
				Part[] ps = Part.values();
				if (i < 0 || i >= ps.length) return null;
				return ps[i].label + ": " + ps[i].sub + (ps[i].canHide() ? "\nEye: show / hide" : "\nAlways shown");
			}
		}
	}
}
