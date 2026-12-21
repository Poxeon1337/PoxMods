package dev.pox.poxmon.look;

import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Container;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.KScreen;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * The layout editor of PoxMon's windows (1.22.0 for the PC, 1.23.0 also the GTS; owner 2026-12-21: "like PoxHud's HUD
 * designer", the parts keep their content while editing). Drag a part to move it (snaps to the window's edges and
 * middle and to the other parts, also at the joining gap; Shift: no snapping), drag a corner or an edge to resize it,
 * scroll over it to make it bigger or smaller, right click puts it back. H / Delete hides the selected part, R turns
 * the values (where the window has that), arrows move it (Shift: 10 px), Ctrl+Z undoes, Enter or Esc keeps the layout.
 * A panel lists every part (eye: shown / hidden), the window's own switches, joining and the window style.
 */
public final class LayoutEditor<P extends Enum<P> & LayoutEditor.Spec> {
	/** A part of a window. */
	public interface Spec {
		String label();

		String sub();

		/** Parts of the same group (not 0) that touch become one shape. */
		int group();

		int minW();

		int minH();

		boolean canHide();
	}

	/** A switch of the window shown in the panel (e.g. "Team list: always show"). */
	public record Extra(Supplier<String> label, Runnable action, String tip) {}

	/** The window being edited. */
	public interface Host<P extends Enum<P> & Spec> {
		KScreen screen();

		String title();

		/** Where the parts are now. */
		EnumMap<P, int[]> liveRects();

		boolean shownNow(P p);

		/** The window's own layout for its size. */
		EnumMap<P, int[]> defaults();

		EnumSet<P> defaultHidden();

		/** Builds the parts again without ending a drag. */
		void relayout();

		/** The editor closed: back to normal use. */
		void editorClosed(String note);

		/** Keeps the layout. */
		void keep(EnumMap<P, int[]> rects, EnumSet<P> hidden, boolean turned);

		/** The part R turns, or null. */
		default P turnPart() {
			return null;
		}

		default boolean turned() {
			return false;
		}

		/** New size of the turned part ({x, y, w, h} of it now). */
		default int[] turnedSize(int[] r, boolean turned) {
			return r;
		}

		default List<Extra> extras(LayoutEditor<P> e) {
			return List.of();
		}

		/** After a part was shown or hidden (e.g. to make room for it). */
		default void afterToggle(LayoutEditor<P> e, P p, boolean nowShown) {}
	}

	final Host<P> host;
	final Class<P> type;
	final P[] parts;
	public EnumMap<P, int[]> rects;
	public EnumSet<P> hidden;
	public boolean turned;
	public P sel;
	private int mode, edges, guideX = -1, guideY = -1;
	private double pressX, pressY;
	private int[] start;
	/** Parts that follow the drag: {part, edges} (joined neighbours on the same edge; with Ctrl the whole shape). */
	private final List<Object[]> linked = new ArrayList<>();
	private final java.util.Map<P, int[]> linkedStart = new java.util.HashMap<>();
	private final List<Object[]> undo = new ArrayList<>();
	final Overlay overlay = new Overlay();
	final Panel panel = new Panel();
	int panelX, panelY = 4;
	boolean small;

	public LayoutEditor(Host<P> host, Class<P> type) {
		this.host = host;
		this.type = type;
		this.parts = type.getEnumConstants();
		rects = new EnumMap<>(type);
		hidden = EnumSet.noneOf(type);
		for (P p : parts) {
			rects.put(p, host.liveRects().get(p).clone());
			if (!host.shownNow(p)) hidden.add(p);
		}
		turned = host.turned();
		panelX = Math.max(4, w() - Panel.W - 6);
	}

	int w() {
		return host.screen().width;
	}

	int h() {
		return host.screen().height;
	}

	/** Puts the editor's overlay and panel on top of the window's parts (call at the end of the window's build). */
	public void attach(Container root) {
		root.add(overlay).bounds(0, 0, w(), h());
		panel.build();
		root.add(panel);
	}

	public boolean hasUndo() {
		return !undo.isEmpty();
	}

	void snapshot() {
		EnumMap<P, int[]> r = new EnumMap<>(type);
		for (var e : rects.entrySet()) r.put(e.getKey(), e.getValue().clone());
		undo.add(new Object[] {r, EnumSet.copyOf(hidden.isEmpty() ? EnumSet.noneOf(type) : hidden), turned});
		if (undo.size() > 60) undo.remove(0);
	}

	@SuppressWarnings("unchecked")
	public void undo() {
		if (undo.isEmpty()) return;
		Object[] u = undo.remove(undo.size() - 1);
		rects = (EnumMap<P, int[]>) u[0];
		hidden = (EnumSet<P>) u[1];
		turned = (Boolean) u[2];
		host.relayout();
	}

	public void toggle(P p) {
		if (p == null || !p.canHide()) return;
		snapshot();
		boolean nowShown = hidden.remove(p);
		if (!nowShown) hidden.add(p);
		host.afterToggle(this, p, nowShown);
		host.relayout();
	}

	public void turn() {
		P p = host.turnPart();
		if (p == null) return;
		snapshot();
		turned = !turned;
		int[] r = rects.get(p), n = host.turnedSize(r.clone(), turned);
		int cx = r[0] + r[2] / 2, cy = r[1] + r[3] / 2;
		r[2] = Math.min(n[2], w());
		r[3] = Math.min(n[3], h());
		r[0] = Math.max(0, Math.min(w() - r[2], cx - r[2] / 2));
		r[1] = Math.max(0, Math.min(h() - r[3], cy - r[3] / 2));
		host.relayout();
	}

	public void reset() {
		snapshot();
		rects = host.defaults();
		hidden = EnumSet.copyOf(host.defaultHidden().isEmpty() ? EnumSet.noneOf(type) : host.defaultHidden());
		turned = false;
		host.relayout();
	}

	public void done() {
		host.keep(rects, hidden, turned);
		host.editorClosed("Layout kept (Layout button: change it again)");
	}

	public boolean key(int key, int mods) {
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
		int step = shift ? 10 : 1;
		switch (key) {
			case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> done();
			case GLFW.GLFW_KEY_Z -> {
				if (ctrl) undo();
			}
			case GLFW.GLFW_KEY_H, GLFW.GLFW_KEY_DELETE -> toggle(sel);
			case GLFW.GLFW_KEY_R -> turn();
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
		r[0] = Math.max(0, Math.min(w() - r[2], r[0] + dx));
		r[1] = Math.max(0, Math.min(h() - r[3], r[1] + dy));
		host.relayout();
	}

	/** The part under the mouse (the smallest one when parts overlap). */
	P partAt(double mx, double my) {
		P best = null;
		long area = Long.MAX_VALUE;
		for (P p : parts) {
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

	/**
	 * A part let go mostly (60 % or more) on a bigger part of its group goes fully into it (a little gap from its edge),
	 * so it becomes part of that shape and the bigger one makes room for it.
	 */
	void settleInside(P c) {
		int[] r = rects.get(c);
		for (P p : parts) {
			if (p == c || p.group() != c.group() || hidden.contains(p)) continue;
			int[] q = rects.get(p);
			if (area(q) <= area(r) || overlap(r, q) < area(r) * 0.6) continue;
			int pad = 0;
			r[2] = Math.min(r[2], q[2] - 2 * pad);
			r[3] = Math.min(r[3], q[3] - 2 * pad);
			r[0] = Math.max(q[0] + pad, Math.min(q[0] + q[2] - pad - r[2], r[0]));
			r[1] = Math.max(q[1] + pad, Math.min(q[1] + q[3] - pad - r[3], r[1]));
			host.relayout();
			return;
		}
	}

	/** Whether two parts touch (up to the joining gap + 2 px) along a side. */
	boolean touch(int[] a, int[] b) {
		int tol = WinStyle.get().gap + 2;
		int ov = Math.min(a[1] + a[3], b[1] + b[3]) - Math.max(a[1], b[1]), oh = Math.min(a[0] + a[2], b[0] + b[2]) - Math.max(a[0], b[0]);
		boolean side = ov > 0 && (Math.abs(b[0] - (a[0] + a[2])) <= tol || Math.abs(a[0] - (b[0] + b[2])) <= tol);
		boolean topBottom = oh > 0 && (Math.abs(b[1] - (a[1] + a[3])) <= tol || Math.abs(a[1] - (b[1] + b[3])) <= tol);
		return side || topBottom;
	}

	/**
	 * Which parts go along with a drag of the selected one. Resizing: parts of its group that touch it (or one that goes
	 * along) and have the dragged edge in the same place, so a column of joined parts keeps one width. Ctrl + move: the
	 * whole joined shape.
	 */
	void findLinked(boolean whole) {
		linked.clear();
		linkedStart.clear();
		if (sel == null || sel.group() == 0) return;
		List<P> set = new ArrayList<>(List.of(sel));
		boolean grew = true;
		while (grew) {
			grew = false;
			for (P p : parts) {
				if (set.contains(p) || hidden.contains(p) || p.group() != sel.group()) continue;
				int[] r = rects.get(p), s0 = rects.get(sel);
				boolean near = false;
				for (P q : set) if (touch(rects.get(q), r)) near = true;
				if (!near) continue;
				int e = 0;
				if (!whole) {
					if ((edges & St.L) != 0 && Math.abs(r[0] - s0[0]) <= 1) e |= St.L;
					if ((edges & St.R) != 0 && Math.abs(r[0] + r[2] - (s0[0] + s0[2])) <= 1) e |= St.R;
					if ((edges & St.T) != 0 && Math.abs(r[1] - s0[1]) <= 1) e |= St.T;
					if ((edges & St.B) != 0 && Math.abs(r[1] + r[3] - (s0[1] + s0[3])) <= 1) e |= St.B;
					if (e == 0) continue;
				}
				set.add(p);
				linked.add(new Object[] {p, e});
				linkedStart.put(p, r.clone());
				grew = true;
			}
		}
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
		int size = x ? w() : h();
		l.add(4);
		l.add(size - 4);
		l.add(size / 2);
		for (P p : parts) {
			if (p == sel || hidden.contains(p) || linkedStart.containsKey(p)) continue;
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
			P over = mode == 0 ? partAt(mx, my) : sel;
			for (P p : parts) {
				if (hidden.contains(p)) continue;
				int[] r = rects.get(p);
				boolean on = p == sel;
				int c = on ? Theme.ACCENT_LIGHT : p == over ? 0xC0FFFFFF : 0x807EB0FF;
				dashed(g, r[0], r[1], r[2], r[3], c, on);
				String lab = p.label() + (p == host.turnPart() ? turned ? " · horizontal" : " · vertical" : "");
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
			if (mode != 0 && guideX >= 0) Gfx.fill(g, guideX, 0, 1, h(), 0x90F59E0B);
			if (mode != 0 && guideY >= 0) Gfx.fill(g, 0, guideY, w(), 1, 0x90F59E0B);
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
			P p = partAt(mx, my);
			if (button == 1) { // back to the window's own place
				if (p != null) {
					snapshot();
					rects.put(p, host.defaults().get(p).clone());
					host.relayout();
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
				findLinked(mode == 1);
				if (mode == 1 && !Screen.hasControlDown()) { // moving: alone, unless Ctrl takes the whole shape
					linked.clear();
					linkedStart.clear();
				}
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
					int c = snap(x + start[2] / 2, List.of(w() / 2), true);
					if (c != x + start[2] / 2) sx = c - start[2] / 2;
				}
				int sy = snap(y, ly, false);
				if (sy == y) sy = snap(y + start[3], ly, false) - start[3];
				r[0] = Math.max(0, Math.min(w() - r[2], sx));
				r[1] = Math.max(0, Math.min(h() - r[3], sy));
				for (Object[] l : linked) { // Ctrl: the joined parts move along
					@SuppressWarnings("unchecked") P p = (P) l[0];
					int[] q = rects.get(p), q0 = linkedStart.get(p);
					q[0] = Math.max(0, Math.min(w() - q[2], q0[0] + r[0] - start[0]));
					q[1] = Math.max(0, Math.min(h() - q[3], q0[1] + r[1] - start[1]));
				}
			} else {
				int x0 = start[0], y0 = start[1], x1 = start[0] + start[2], y1 = start[1] + start[3];
				if ((edges & St.L) != 0) x0 = Math.min(x1 - sel.minW(), snap(x0 + ddx, lx, true));
				if ((edges & St.R) != 0) x1 = Math.max(x0 + sel.minW(), snap(x1 + ddx, lx, true));
				if ((edges & St.T) != 0) y0 = Math.min(y1 - sel.minH(), snap(y0 + ddy, ly, false));
				if ((edges & St.B) != 0) y1 = Math.max(y0 + sel.minH(), snap(y1 + ddy, ly, false));
				r[0] = Math.max(0, x0);
				r[1] = Math.max(0, y0);
				r[2] = Math.min(w(), x1) - r[0];
				r[3] = Math.min(h(), y1) - r[1];
				for (Object[] l : linked) { // joined parts with the same edge keep it with this one
					@SuppressWarnings("unchecked") P p = (P) l[0];
					int e = (Integer) l[1];
					int[] q = rects.get(p), q0 = linkedStart.get(p);
					int a0 = q0[0], b0 = q0[1], a1 = q0[0] + q0[2], b1 = q0[1] + q0[3];
					if ((e & St.L) != 0) a0 = Math.min(a1 - p.minW(), r[0]);
					if ((e & St.R) != 0) a1 = Math.max(a0 + p.minW(), r[0] + r[2]);
					if ((e & St.T) != 0) b0 = Math.min(b1 - p.minH(), r[1]);
					if ((e & St.B) != 0) b1 = Math.max(b0 + p.minH(), r[1] + r[3]);
					q[0] = a0;
					q[1] = b0;
					q[2] = a1 - a0;
					q[3] = b1 - b0;
				}
			}
			host.relayout();
		}

		@Override
		public void release(double mx, double my, int button) {
			if (mode == 1 && sel != null && sel.group() != 0 && linked.isEmpty()) settleInside(sel);
			mode = 0;
			guideX = -1;
			guideY = -1;
			linked.clear();
			linkedStart.clear();
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			P p = partAt(mx, my);
			if (p == null) return true;
			snapshot();
			int[] r = rects.get(p);
			float k = amount > 0 ? 1.06f : 1 / 1.06f;
			int w = Math.max(p.minW(), Math.min(w(), Math.round(r[2] * k))), h = Math.max(p.minH(), Math.min(h(), Math.round(r[3] * k)));
			r[0] = Math.max(0, Math.min(w() - w, r[0] + (r[2] - w) / 2));
			r[1] = Math.max(0, Math.min(h() - h, r[1] + (r[3] - h) / 2));
			r[2] = w;
			r[3] = h;
			sel = p;
			host.relayout();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			if (mode != 0) return null;
			P p = partAt(mx, my);
			return p == null ? null : p.label() + ": " + p.sub() + "\nDrag: move  ·  Ctrl+drag: move the whole joined shape\nCorners / edges: size (joined parts on the same edge follow)  ·  scroll: bigger / smaller\nH: hide  ·  right click: back to its place";
		}
	}

	/** The editor's panel: parts with eyes, the window's switches, joining, window style, Undo / Reset / Done. */
	final class Panel extends Container {
		private boolean moving;
		private double grabX, grabY;
		static final int W = 156, ROW = 12;

		void build() {
			clear();
			List<Extra> extras = new ArrayList<>(host.extras(LayoutEditor.this));
			int rows = parts.length;
			int h = small ? 16 : 16 + rows * ROW + 4 + (extras.size() + 2) * 18 + 22 + 6;
			panelX = Math.max(0, Math.min(w() - W, panelX));
			panelY = Math.max(0, Math.min(h() - h, panelY));
			bounds(panelX, panelY, W, h);
			add(new Button(small ? Icon.ARROW_DOWN : Icon.UP, () -> {
				small = !small;
				host.relayout();
			}).tip(small ? "Open the panel" : "Fold the panel up")).bounds(x + w - 16, y + 2, 13, 12);
			if (small) return;
			int yy = y + 16 + rows * ROW + 4;
			extras.add(new Extra(() -> "Join touching parts: " + (WinStyle.get().join ? "on" : "off"), () -> {
				WinStyle.get().join = !WinStyle.get().join;
				WinStyle.changed();
			}, "Parts that belong together become one shape where they touch"));
			for (Extra e : extras) {
				add(new Button("", e.action()) {
					@Override
					public void render(DrawContext g, int mx, int my, float delta) {
						label = e.label().get();
						super.render(g, mx, my, delta);
					}
				}.tip(e.tip())).bounds(x + 4, yy, W - 8, 16);
				yy += 18;
			}
			add(new Button("Window style ...", () -> host.screen().openPopup(new StyleWindow(host.screen()))).withIcon(Icon.BRUSH)
				.tip("Background, frame, corners, colours of every PoxMon window")).bounds(x + 4, yy, W - 8, 16);
			yy += 22;
			int bw = (W - 8 - 8) / 3;
			add(new Button("Undo", LayoutEditor.this::undo).enabledWhen(LayoutEditor.this::hasUndo).tip("Ctrl+Z")).bounds(x + 4, yy, bw, 16);
			add(new Button("Reset", LayoutEditor.this::reset).tip("Back to the window's own layout for this size")).bounds(x + 4 + bw + 4, yy, bw, 16);
			add(new Button("Done", LayoutEditor.this::done).style(Button.Style.ACCENT).tip("Keep this layout  [Enter]")).bounds(x + 4 + 2 * (bw + 4), yy, bw, 16);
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
			Gfx.text(g, host.title(), x + 5, y + 4, Theme.WHITE);
			super.render(g, mx, my, delta);
			ms.pop();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (my < y + 15) { // the title bar moves the panel
				moving = true;
				grabX = mx - x;
				grabY = my - y;
			}
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (!moving) return;
			panelX = (int) (mx - grabX);
			panelY = (int) (my - grabY);
			host.relayout();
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
				for (int i = 0; i < parts.length; i++) {
					P p = parts[i];
					int ry = y + i * ROW;
					boolean off = hidden.contains(p), on = p == sel, ov = mx >= x && mx < x + w && my >= ry && my < ry + ROW;
					if (on || ov) Gfx.fill(g, x + 2, ry, w - 4, ROW, on ? Theme.SELECTED : Theme.ROW_HOVER);
					if (p.canHide()) Gfx.icon(g, off ? Icon.EYE_OFF : Icon.EYE, x + 5, ry + 1, 10, off ? Theme.TEXT_MUTED : Theme.TEXT_DIM, St.accent());
					Gfx.text(g, Gfx.trim(p.label(), w - 24), x + 19, ry + 2, off ? Theme.TEXT_MUTED : on ? Theme.WHITE : Theme.TEXT);
				}
			}

			@Override
			public boolean click(double mx, double my, int button) {
				int i = (int) ((my - y) / ROW);
				if (i < 0 || i >= parts.length) return true;
				P p = parts[i];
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
				if (i < 0 || i >= parts.length) return null;
				return parts[i].label() + ": " + parts[i].sub() + (parts[i].canHide() ? "\nEye: show / hide" : "\nAlways shown");
			}
		}
	}

	// ------------------------------------------------------------------ parts in parts

	/** Whether a part's place reaches into the area x, y, w, h. */
	public static boolean overlapsArea(int[] r, int x, int y, int w, int h) {
		return overlap(r, new int[] {x, y, w, h}) > 0;
	}

	static long area(int[] r) {
		return Math.max(0, (long) r[2]) * Math.max(0, r[3]);
	}

	static long overlap(int[] a, int[] b) {
		long w = Math.min(a[0] + a[2], b[0] + b[2]) - Math.max(a[0], b[0]), h = Math.min(a[1] + a[3], b[1] + b[3]) - Math.max(a[1], b[1]);
		return w <= 0 || h <= 0 ? 0 : w * h;
	}

	/**
	 * Parts that lie (90 % or more) inside a bigger shown part of their group, with that part (owner 2026-12-21: "the
	 * windows adapt to how things lie in each other"; e.g. the values put into the model): they are drawn on its panel,
	 * as one shape, and it keeps its own content out of their way ({@link #content}).
	 */
	public static <P extends Enum<P> & Spec> EnumMap<P, P> nested(Class<P> type, EnumMap<P, int[]> rects, java.util.function.Predicate<P> shown) {
		EnumMap<P, P> out = new EnumMap<>(type);
		P[] ps = type.getEnumConstants();
		for (P c : ps) {
			if (c.group() == 0 || !shown.test(c)) continue;
			int[] r = rects.get(c);
			P best = null;
			for (P p : ps) {
				if (p == c || p.group() != c.group() || !shown.test(p)) continue;
				int[] q = rects.get(p);
				if (area(q) <= area(r) || overlap(r, q) < area(r) * 0.9) continue;
				if (best == null || area(q) < area(rects.get(best))) best = p; // the smallest one around it
			}
			if (best != null) out.put(c, best);
		}
		return out;
	}

	/**
	 * Where each part draws its content: its place, minus the parts nested in it and the gap around them (the biggest
	 * rectangle that is left: beside, above or below them).
	 */
	public static <P extends Enum<P> & Spec> EnumMap<P, int[]> content(Class<P> type, EnumMap<P, int[]> rects, EnumMap<P, P> nested) {
		EnumMap<P, int[]> out = new EnumMap<>(type);
		int gap = Math.max(2, St.s().gap);
		for (P p : type.getEnumConstants()) {
			int[] free = rects.get(p).clone();
			for (var e : nested.entrySet()) {
				if (e.getValue() != p) continue;
				int[] c = e.getKey() == p ? null : rects.get(e.getKey());
				if (c == null || overlap(free, c) == 0) continue;
				int fx = free[0], fy = free[1], fr = free[0] + free[2], fb = free[1] + free[3];
				int[][] cand = {
					{fx, fy, c[0] - gap - fx, free[3]}, // left of it
					{c[0] + c[2] + gap, fy, fr - (c[0] + c[2] + gap), free[3]}, // right of it
					{fx, fy, free[2], c[1] - gap - fy}, // above
					{fx, c[1] + c[3] + gap, free[2], fb - (c[1] + c[3] + gap)}}; // below
				int[] best = null;
				for (int[] k : cand) if (k[2] > 0 && k[3] > 0 && (best == null || area(k) > area(best))) best = k;
				free = best != null ? best : new int[] {fx, fy, 0, 0};
			}
			out.put(p, free);
		}
		return out;
	}

	// ------------------------------------------------------------------ joined parts

	/**
	 * For each shown part of a group: the sides that touch another shown part of the same group (up to the gap + 2 px,
	 * along at least 60 % of the shorter side) and how far to widen each side to fill the gap: {mask, l, t, r, b}.
	 */
	public static <P extends Enum<P> & Spec> EnumMap<P, int[]> joins(Class<P> type, EnumMap<P, int[]> rects, java.util.function.Predicate<P> shown0) {
		EnumMap<P, P> in = nested(type, rects, shown0);
		java.util.function.Predicate<P> shown = p -> shown0.test(p) && !in.containsKey(p); // parts inside others join through them
		EnumMap<P, int[]> out = new EnumMap<>(type);
		boolean on = St.s().join;
		int tol = St.s().gap + 2;
		P[] ps = type.getEnumConstants();
		for (P a : ps) {
			int mask = 0;
			int[] ext = new int[4];
			if (on && a.group() != 0 && shown.test(a)) {
				int[] r = rects.get(a);
				for (P b : ps) {
					if (b == a || b.group() != a.group() || !shown.test(b)) continue;
					int[] q = rects.get(b);
					int ov = Math.min(r[1] + r[3], q[1] + q[3]) - Math.max(r[1], q[1]); // vertical overlap
					int oh = Math.min(r[0] + r[2], q[0] + q[2]) - Math.max(r[0], q[0]); // horizontal overlap
					int dR = q[0] - (r[0] + r[2]), dL = r[0] - (q[0] + q[2]), dB = q[1] - (r[1] + r[3]), dT = r[1] - (q[1] + q[3]);
					if (dR >= -1 && dR <= tol && ov >= Math.min(r[3], q[3]) * 0.6) {
						mask |= St.R;
						ext[2] = Math.max(ext[2], (Math.max(0, dR) + 1) / 2);
					}
					if (dL >= -1 && dL <= tol && ov >= Math.min(r[3], q[3]) * 0.6) {
						mask |= St.L;
						ext[0] = Math.max(ext[0], Math.max(0, dL) / 2);
					}
					if (dB >= -1 && dB <= tol && oh >= Math.min(r[2], q[2]) * 0.6) {
						mask |= St.B;
						ext[3] = Math.max(ext[3], (Math.max(0, dB) + 1) / 2);
					}
					if (dT >= -1 && dT <= tol && oh >= Math.min(r[2], q[2]) * 0.6) {
						mask |= St.T;
						ext[1] = Math.max(ext[1], Math.max(0, dT) / 2);
					}
				}
			}
			out.put(a, new int[] {mask, ext[0], ext[1], ext[2], ext[3], Integer.MIN_VALUE, 0});
		}
		// one gradient over each joined shape: its top and bottom (the parts linked by joined sides)
		for (P a : ps) {
			if (!shown.test(a) || out.get(a)[0] == 0) continue;
			java.util.List<P> shape = new java.util.ArrayList<>(java.util.List.of(a));
			for (int i = 0; i < shape.size(); i++) {
				P q = shape.get(i);
				int[] rq = rects.get(q);
				for (P b : ps) {
					if (shape.contains(b) || !shown.test(b) || b.group() != a.group() || out.get(b)[0] == 0) continue;
					int[] rb = rects.get(b);
					long ox = Math.min(rq[0] + rq[2], rb[0] + rb[2]) - Math.max(rq[0], rb[0]), oy = Math.min(rq[1] + rq[3], rb[1] + rb[3]) - Math.max(rq[1], rb[1]);
					boolean side = oy > 0 && (Math.abs(rb[0] - (rq[0] + rq[2])) <= tol || Math.abs(rq[0] - (rb[0] + rb[2])) <= tol);
					boolean tb = ox > 0 && (Math.abs(rb[1] - (rq[1] + rq[3])) <= tol || Math.abs(rq[1] - (rb[1] + rb[3])) <= tol);
					if (side || tb) shape.add(b);
				}
			}
			int top = Integer.MAX_VALUE, lowest = Integer.MIN_VALUE;
			for (P q : shape) {
				int[] rq = rects.get(q), j = out.get(q);
				top = Math.min(top, rq[1] - j[2]);
				lowest = Math.max(lowest, rq[1] + rq[3] + j[4]);
			}
			int[] j = out.get(a);
			j[5] = top;
			j[6] = lowest;
		}
		return out;
	}

	/** A part's panel in the window style, joined to its neighbours. */
	public static void panel(DrawContext g, int[] r, int[] join, int sw, int sh) {
		int[] j = join == null ? new int[] {0, 0, 0, 0, 0, Integer.MIN_VALUE, 0} : join;
		St.panel(g, r[0], r[1], r[2], r[3], j[0], new int[] {j[1], j[2], j[3], j[4]}, sw, sh, j[5], j[6]);
	}
}
