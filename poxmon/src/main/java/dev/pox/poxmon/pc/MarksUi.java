package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.DynTex;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;

/** The windows for {@link Marks} (1.21.0): the marks of one Pokemon (right click) and the list of all marks. */
public final class MarksUi {
	private MarksUi() {}

	// ------------------------------------------------------------------ colour picker

	/** Brightness / saturation square, colour strip, both drawn from small textures. */
	public static final class ColourPicker extends Comp {
		float hue, sat = 1, val = 1;
		IntConsumer onChange;
		private DynTex square, strip;
		private float squareHue = -1;
		private int dragging; // 1 square, 2 strip

		public ColourPicker(int argb, IntConsumer onChange) {
			set(argb);
			this.onChange = onChange;
		}

		public void set(int argb) {
			float[] hsv = hsv(argb);
			hue = hsv[0];
			sat = hsv[1];
			val = hsv[2];
		}

		public int color() {
			return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF;
		}

		static float[] hsv(int argb) {
			return java.awt.Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
		}

		int sq() {
			return Math.max(20, Math.min(h, w - 16));
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int s = sq();
			if (square == null) {
				square = new DynTex("poxmon_sv");
				square.linear = true;
				strip = new DynTex("poxmon_hue");
				strip.linear = true;
				int[] px = new int[64];
				for (int i = 0; i < 64; i++) px[i] = 0xFF000000 | java.awt.Color.HSBtoRGB(i / 63f, 1, 1) & 0xFFFFFF;
				strip.upload(px, 1, 64);
			}
			if (squareHue != hue) {
				squareHue = hue;
				int n = 32;
				int[] px = new int[n * n];
				for (int yy = 0; yy < n; yy++)
					for (int xx = 0; xx < n; xx++) px[yy * n + xx] = 0xFF000000 | java.awt.Color.HSBtoRGB(hue, xx / (n - 1f), 1 - yy / (n - 1f)) & 0xFFFFFF;
				square.upload(px, n, n);
			}
			Gfx.outline(g, x - 1, y - 1, s + 2, s + 2, Theme.PANEL_BORDER);
			square.draw(g, x, y, s, s);
			int cx = x + Math.round(sat * (s - 1)), cy = y + Math.round((1 - val) * (s - 1));
			Gfx.outline(g, cx - 3, cy - 3, 7, 7, 0xFF000000);
			Gfx.outline(g, cx - 2, cy - 2, 5, 5, 0xFFFFFFFF);
			int sx = x + s + 6;
			Gfx.outline(g, sx - 1, y - 1, 12, s + 2, Theme.PANEL_BORDER);
			strip.draw(g, sx, y, 10, s);
			int hy = y + Math.round(hue * (s - 1));
			Gfx.outline(g, sx - 2, hy - 2, 14, 5, 0xFF000000);
			Gfx.outline(g, sx - 1, hy - 1, 12, 3, 0xFFFFFFFF);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			int s = sq();
			if (mx >= x && mx < x + s && my >= y && my < y + s) dragging = 1;
			else if (mx >= x + s + 4 && mx < x + s + 18 && my >= y && my < y + s) dragging = 2;
			else return false;
			drag(mx, my, button, 0, 0);
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			int s = sq();
			if (dragging == 1) {
				sat = (float) Math.max(0, Math.min(1, (mx - x) / (s - 1)));
				val = (float) Math.max(0, Math.min(1, 1 - (my - y) / (s - 1)));
			} else if (dragging == 2) hue = (float) Math.max(0, Math.min(0.999, (my - y) / (s - 1)));
			else return;
			if (onChange != null) onChange.accept(color());
		}

		@Override
		public void release(double mx, double my, int button) {
			dragging = 0;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	public static String hex(int argb) {
		return String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF);
	}

	public static int parseHex(String s) {
		String t = s.trim().replace("#", "");
		if (!t.matches("[0-9a-fA-F]{6}")) return 0;
		return 0xFF000000 | Integer.parseInt(t, 16);
	}

	/** A mark as a small button: its colour as a stripe, lit when the Pokemon has it. */
	static Button chip(Marks.Tag t, java.util.function.BooleanSupplier on, Runnable action) {
		Button b = new Button(t.name, action) {
			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				super.render(g, mx, my, delta);
				Gfx.fill(g, x + 2, y + h - 3, w - 4, 2, t.color);
				if (on.getAsBoolean()) Gfx.outline(g, x - 1, y - 1, w + 2, h + 2, t.color);
			}
		}.activeWhen(on);
		return b;
	}

	// ------------------------------------------------------------------ one Pokemon

	/** Right click on a Pokemon: switch its marks on and off, make a new one. */
	public static final class MarkPopup extends Popup {
		final GlassPc pc;
		final UUID id;
		final String name;

		public MarkPopup(GlassPc pc, UUID id, String name) {
			super("Marks · " + name);
			this.pc = pc;
			this.id = id;
			this.name = name;
			titleIcon = Icon.EDIT;
			closeOnOutside = true;
			onEnter = this::close;
		}

		@Override
		protected void build(int sw, int sh) {
			List<Marks.Tag> tags = Marks.tags();
			int w = Math.min(sw - 16, 300), bx = 8, rowW = w - 16, rows = 1, cx = 0;
			for (Marks.Tag t : tags) {
				int bw = Gfx.width(t.name) + 14;
				if (cx > 0 && cx + bw > rowW) {
					rows++;
					cx = 0;
				}
				cx += bw + 4;
			}
			int h = 22 + 6 + (tags.isEmpty() ? 14 : rows * 20) + 8 + 18 + 8;
			center(sw, sh, w, h);
			int cy = contentY() + 4;
			cx = 0;
			for (Marks.Tag t : tags) {
				int bw = Gfx.width(t.name) + 14;
				if (cx > 0 && cx + bw > rowW) {
					cy += 20;
					cx = 0;
				}
				add(chip(t, () -> Marks.has(id, t.id), () -> Marks.toggle(id, t.id))).tip("Click: on / off").bounds(x + bx + cx, cy, bw, 16);
				cx += bw + 4;
			}
			int by = y + h - 24;
			add(new Button("New mark", () -> {
				close();
				Marks.Tag t = Marks.add("", Marks.SWATCHES[Marks.tags().size() % Marks.SWATCHES.length]);
				Marks.toggle(id, t.id);
				pc.openPopup(new MarksWindow(pc, id, name, t.id, true));
			}).withIcon(Icon.PLUS)).bounds(x + 8, by, 84, 18);
			add(new Button("All marks", () -> {
				close();
				pc.openPopup(new MarksWindow(pc, id, name, null, false));
			})).bounds(x + 96, by, 70, 18);
			add(new Button("Done", this::close).withIcon(Icon.CHECK)).bounds(x + w - 8 - 60, by, 60, 18);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			if (Marks.tags().isEmpty())
				Gfx.text(g, "No marks yet: make one with New mark", x + 8, contentY() + 6, Theme.TEXT_MUTED);
		}
	}

	// ------------------------------------------------------------------ all marks

	/** Toolbar › Marks: the list, name and colour of the selected mark, and the marks of the selected Pokemon. */
	public static final class MarksWindow extends Popup {
		final GlassPc pc;
		final UUID mon;
		final String monName;
		String sel;
		boolean nameFocus;
		TextBox nameBox, hexBox;
		ColourPicker picker;

		public MarksWindow(GlassPc pc, UUID mon, String monName, String select, boolean focusName) {
			super("Marks");
			this.pc = pc;
			this.mon = mon;
			this.monName = monName;
			this.sel = select != null ? select : Marks.tags().isEmpty() ? null : Marks.tags().get(0).id;
			this.nameFocus = focusName;
			closeOnOutside = false;
			onEnter = this::close;
			onClosed = Marks::save;
		}

		Marks.Tag tag() {
			return sel == null ? null : Marks.tag(sel);
		}

		@Override
		protected void build(int sw, int sh) {
			int w = Math.min(sw - 16, 560), h = Math.min(sh - 16, 290);
			center(sw, sh, w, h);
			int top = contentY() + 4, bottom = y + h - 26;
			int lw = Math.max(120, w * 30 / 100), ew = Math.max(150, w * 36 / 100);
			int lx = x + 8, ex = lx + lw + 10, rx = ex + ew + 10, rw = x + w - 8 - rx;
			// list
			add(new TagList()).bounds(lx, top + 12, lw, bottom - 24 - (top + 12));
			add(new Button("New mark", () -> {
				Marks.Tag t = Marks.add("", Marks.SWATCHES[Marks.tags().size() % Marks.SWATCHES.length]);
				sel = t.id;
				nameFocus = true;
				pc.rebuild();
			}).withIcon(Icon.PLUS)).bounds(lx, bottom - 20, lw - 44, 18);
			add(new Button(Icon.UP, () -> {
				if (sel != null) Marks.shift(sel, -1);
			}).tip("Move up in the list\n(the list's order is the order of Sort › Marks)")).bounds(lx + lw - 40, bottom - 20, 18, 18);
			add(new Button(Icon.DOWN, () -> {
				if (sel != null) Marks.shift(sel, 1);
			}).tip("Move down in the list")).bounds(lx + lw - 18, bottom - 20, 18, 18);
			// edit
			Marks.Tag t = tag();
			if (t != null) {
				nameBox = add(new TextBox(pc, t.name, 24).placeholder("Name, e.g. Raid"));
				nameBox.onChange(s -> {
					Marks.Tag tt = tag();
					if (tt != null && !s.isBlank()) tt.name = s.trim();
				});
				nameBox.bounds(ex + 36, top + 12, ew - 36, 16);
				int ps = Math.max(40, Math.min(ew - 20 - 70, bottom - 24 - (top + 34)));
				picker = add(new ColourPicker(t.color, c -> {
					Marks.Tag tt = tag();
					if (tt != null) tt.color = c;
					if (hexBox != null && !hexBox.tf.isFocused()) hexBox.setText(hex(c));
				}));
				picker.bounds(ex, top + 34, ps + 16, ps);
				int px = ex + ps + 22, pw = x + w; // swatches beside the picker
				pw = ex + ew - px;
				hexBox = add(new TextBox(pc, hex(t.color), 7));
				hexBox.onChange(s -> {
					int c = parseHex(s);
					Marks.Tag tt = tag();
					if (c != 0 && tt != null) {
						tt.color = c;
						picker.set(c);
					}
				});
				hexBox.bounds(px, top + 34 + 26, Math.max(40, pw), 16);
				int i = 0;
				List<Integer> recent = new java.util.ArrayList<>(Marks.recent());
				for (int c : Marks.SWATCHES) if (!recent.contains(c)) recent.add(c);
				int per = Math.max(1, (pw + 3) / 15);
				for (int c : recent) {
					if (i >= per * 3) break;
					final int col = c;
					add(new Swatch(col, () -> {
						Marks.Tag tt = tag();
						if (tt == null) return;
						tt.color = col;
						picker.set(col);
						hexBox.setText(hex(col));
					})).bounds(px + (i % per) * 15, top + 34 + 50 + (i / per) * 15, 12, 12);
					i++;
				}
				add(new Button("Delete mark", () -> {
					Marks.Tag tt = tag();
					if (tt == null) return;
					int n = Marks.count(tt.id);
					pc.openPopup(Dialogs.confirm("Delete mark", "The mark „" + tt.name + "“ goes away" + (n > 0 ? " from " + n + " Pokemon." : "."),
						"The Pokemon themselves stay where they are.", "Delete", () -> {
							Marks.delete(tt.id);
							sel = Marks.tags().isEmpty() ? null : Marks.tags().get(0).id;
							pc.rebuild();
						}));
				}).style(Button.Style.DANGER)).bounds(ex, bottom - 20, 80, 18);
				if (nameFocus) {
					nameFocus = false;
					pc.focusText(nameBox);
				}
			}
			// marks of the selected Pokemon
			if (mon != null) {
				int cx = 0, cy = top + 12;
				for (Marks.Tag m : Marks.tags()) {
					int bw = Gfx.width(m.name) + 14;
					if (cx > 0 && cx + bw > rw) {
						cy += 20;
						cx = 0;
					}
					if (cy > bottom - 60) break;
					add(chip(m, () -> Marks.has(mon, m.id), () -> Marks.toggle(mon, m.id))).bounds(rx + cx, cy, bw, 16);
					cx += bw + 4;
				}
			}
			add(new Button("Done", this::close).withIcon(Icon.CHECK).style(Button.Style.ACCENT)).bounds(x + w - 8 - 60, bottom - 20 + 0, 60, 18);
		}

		@Override
		public void close() {
			Marks.Tag t = tag();
			if (t != null) Marks.used(t.color);
			Marks.save();
			super.close();
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			int top = contentY() + 4, bottom = y + h - 26;
			int lw = Math.max(120, w * 30 / 100), ew = Math.max(150, w * 36 / 100);
			int lx = x + 8, ex = lx + lw + 10, rx = ex + ew + 10, rw = x + w - 8 - rx;
			Gfx.header(g, "YOUR MARKS", lx, top, lw);
			Marks.Tag t = tag();
			Gfx.header(g, t == null ? "EDIT" : "EDIT  " + Gfx.trim(t.name, ew - 50), ex, top, ew);
			if (t != null) {
				Gfx.text(g, "Name", ex, top + 16, Theme.TEXT_DIM);
				int ps = picker == null ? 0 : picker.h;
				int px = ex + ps + 22;
				Gfx.fill(g, px, top + 34, Math.max(20, ex + ew - px), 20, t.color);
				Gfx.text(g, "Recent", px, top + 34 + 44 - 2, Theme.TEXT_MUTED);
			} else Gfx.text(g, Gfx.trim("Make your first mark with New mark", ew), ex, top + 16, Theme.TEXT_MUTED);
			Gfx.header(g, mon == null ? "ON A POKEMON" : "ON " + Gfx.trim(monName.toUpperCase(Locale.ROOT), rw - 30), rx, top, rw);
			if (mon == null) {
				int yy = top + 16;
				for (String line : Dialogs.wrap("Right click a Pokemon in the PC to give it marks. Search a mark's name to light its Pokemon in its colour.", rw)) {
					Gfx.text(g, line, rx, yy, Theme.TEXT_MUTED);
					yy += 10;
				}
			} else {
				int yy = bottom - 46;
				for (String line : Dialogs.wrap("One stripe per mark along the bottom of a place. Searching a mark's name lights its Pokemon in that colour.", rw)) {
					Gfx.text(g, line, rx, yy, Theme.TEXT_MUTED);
					yy += 10;
				}
			}
		}

		/** The marks as rows: colour, name, how many Pokemon carry it. */
		final class TagList extends Comp {
			int scroll;

			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				Gfx.fill(g, x, y, w, h, Theme.INPUT_BG);
				Gfx.outline(g, x, y, w, h, Theme.PANEL_BORDER);
				g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
				int yy = y + 2 - scroll;
				for (Marks.Tag t : Marks.tags()) {
					boolean s = t.id.equals(sel), o = over(mx, my) && my >= yy && my < yy + 16;
					if (s) Gfx.fill(g, x + 2, yy, w - 4, 16, Theme.SELECTED);
					else if (o) Gfx.fill(g, x + 2, yy, w - 4, 16, Theme.ROW_HOVER);
					Gfx.fill(g, x + 6, yy + 4, 8, 8, t.color);
					String c = String.valueOf(Marks.count(t.id));
					Gfx.text(g, Gfx.trim(t.name, w - 30 - Gfx.width(c)), x + 18, yy + 4, s ? Theme.WHITE : t.color);
					Gfx.textRight(g, c, x + w - 6, yy + 4, Theme.TEXT_MUTED);
					yy += 17;
				}
				g.disableScissor();
			}

			@Override
			public boolean click(double mx, double my, int button) {
				int i = (int) ((my - y - 2 + scroll) / 17);
				List<Marks.Tag> l = Marks.tags();
				if (i < 0 || i >= l.size()) return true;
				Marks.Tag cur = tag();
				if (cur != null) Marks.used(cur.color);
				sel = l.get(i).id;
				pc.rebuild();
				return true;
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				int max = Math.max(0, Marks.tags().size() * 17 - h + 4);
				scroll = (int) Math.max(0, Math.min(max, scroll - amount * 17));
				return true;
			}

			@Override
			public boolean interactive() {
				return true;
			}
		}
	}

	static final class Swatch extends Comp {
		final int color;
		final Runnable action;

		Swatch(int color, Runnable action) {
			this.color = color;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.fill(g, x, y, w, h, color);
			Gfx.outline(g, x - 1, y - 1, w + 2, h + 2, over(mx, my) ? Theme.WHITE : Theme.PANEL_BORDER);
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

	/** The marks of a Pokemon as stripes along the bottom of a place. */
	public static void stripes(DrawContext g, Mon m, int x, int y, int s) {
		if (m == null) return;
		List<Marks.Tag> l = Marks.of(m.uuid);
		if (l.isEmpty()) return;
		int n = l.size(), hh = Math.max(2, s / 22), w = s - 2;
		for (int i = 0; i < n; i++) {
			int a = x + 1 + w * i / n, b = x + 1 + w * (i + 1) / n;
			Gfx.fill(g, a, y + s - 1 - hh, b - a, hh, l.get(i).color);
		}
	}
}
