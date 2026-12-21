package dev.pox.poxmon.look;

import dev.pox.poxmon.pc.MarksUi;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.KScreen;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.Slider;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Window style (1.22.0, owner 2026-12-21: "custom borders etc. like PoxHud's HUD designer, in an extra window"). Every
 * change shows at once on the window behind it. Saved designs on top: PoxUI, own ones ("Keep as ...").
 */
public final class StyleWindow extends Popup {
	final KScreen screen0;

	public StyleWindow(KScreen screen) {
		super("Window style · all PoxMon windows");
		this.screen0 = screen;
		titleIcon = Icon.BRUSH;
		modal = false;
		onEnter = this::close;
	}

	static WinStyle s() {
		return WinStyle.get();
	}

	static void changed() {
		WinStyle.changed();
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(sw - 8, 268), h = Math.min(sh - 8, 330);
		bounds(4, Math.max(4, (sh - h) / 2), w, h);
		int lx = x + 8, cw = w - 16, y0 = contentY() + 2, lab = 62;
		int yy = y0;
		// designs
		int dx = lx;
		Button pox = new Button("PoxUI", () -> {
			WinStyle.use("PoxUI (default)", WinStyle.poxui());
			relayout();
		}).activeWhen(() -> WinStyle.name().startsWith("PoxUI"));
		int pw = pox.preferredWidth();
		add(pox).bounds(dx, yy, pw, 14);
		dx += pw + 3;
		for (String n : WinStyle.designs().keySet()) {
			Button b = new Button(n, () -> {
				WinStyle.use(n, WinStyle.designs().get(n));
				relayout();
			}).activeWhen(() -> WinStyle.name().equals(n));
			int bw = b.preferredWidth();
			if (dx + bw > lx + cw - 40) break;
			add(b).bounds(dx, yy, bw, 14);
			dx += bw + 3;
		}
		add(new Button(Icon.PLUS, () -> screen0.openPopup(Dialogs.prompt(screen0, "Keep this design", "Name", "My design", "Keep", v -> {
			if (!v.isBlank()) WinStyle.keep(v.strip());
			relayout();
		}))).tip("Keep this look as a design of its own")).bounds(lx + cw - 36, yy, 16, 14);
		add(new Button(Icon.TRASH, () -> {
			String n = WinStyle.name();
			if (WinStyle.designs().containsKey(n)) WinStyle.forget(n);
			relayout();
		}).enabledWhen(() -> WinStyle.designs().containsKey(WinStyle.name())).tip("Forget the chosen design")).bounds(lx + cw - 16, yy, 16, 14);
		yy += 20 + 10;
		// background
		seg(lx + lab, yy, cw - lab, new String[] {"Colour", "Gradient", "Picture", "None"}, () -> s().fill, v -> s().fill = v,
			"Picture: the GTS background picture (Settings › GTS), seen through the panels");
		yy += 16;
		add(new Swatch(() -> s().color1 | 0xFF000000, c -> s().color1 = c & 0xFFFFFF, "Panel colour (top)")).bounds(lx + lab, yy + 1, 14, 12);
		add(new Swatch(() -> s().color2 | 0xFF000000, c -> s().color2 = c & 0xFFFFFF, "Gradient: bottom colour")).bounds(lx + lab + 18, yy + 1, 14, 12);
		add(new Slider("", 0, 100, 5, () -> s().opacity, v -> {
			s().opacity = (int) v;
			changed();
		}).fmt(v -> (int) v + " %")).bounds(lx + lab + 40, yy, cw - lab - 40, 14);
		yy += 16 + 12;
		// frame
		seg(lx + lab, yy, cw - lab, new String[] {"Line", "Double", "Pixel", "Glow", "None"}, () -> s().frame, v -> s().frame = v, null);
		yy += 16;
		add(new Swatch(() -> s().frameColor, c -> s().frameColor = c & 0xFFFFFF | 0xFF000000, "Frame colour")).bounds(lx + lab, yy + 1, 14, 12);
		add(new Slider("", 0, 255, 5, () -> s().frameColor >>> 24, v -> {
			s().frameColor = (int) v << 24 | s().frameColor & 0xFFFFFF;
			changed();
		}).fmt(v -> Math.round(v / 2.55) + " %")).bounds(lx + lab + 18, yy, (cw - lab - 18) / 2, 14);
		seg(lx + lab + 18 + (cw - lab - 18) / 2 + 4, yy, (cw - lab - 18) / 2 - 4, new String[] {"1", "2", "3"}, () -> s().frameWidth - 1, v -> s().frameWidth = v + 1,
			"Frame width (px)");
		yy += 16 + 12;
		// corners
		seg(lx + lab, yy, cw - lab, new String[] {"Cut", "Round", "Square"}, () -> s().corners, v -> s().corners = v, null);
		yy += 16;
		add(new Slider("", 0, 10, 1, () -> s().radius, v -> {
			s().radius = (int) v;
			changed();
		}).fmt(v -> (int) v + " px")).bounds(lx + lab, yy, cw - lab, 14);
		yy += 16 + 12;
		// joining
		seg(lx + lab, yy, cw - lab, new String[] {"Joined", "Apart"}, () -> s().join ? 0 : 1, v -> s().join = v == 0,
			"Joined: touching parts that belong together become one shape\n(no frame and square corners where they meet)");
		yy += 16;
		add(new Slider("", 0, 10, 1, () -> s().gap, v -> {
			s().gap = (int) v;
			changed();
		}).fmt(v -> (int) v + " px gap")).bounds(lx + lab, yy, cw - lab, 14);
		yy += 16 + 12;
		// text, titles, places
		add(new Swatch(() -> s().text, c -> s().text = c, "Text")).bounds(lx + lab, yy + 1, 14, 12);
		add(new Swatch(() -> s().dim, c -> s().dim = c, "Second text (values, counts)")).bounds(lx + lab + 18, yy + 1, 14, 12);
		add(new Swatch(() -> s().muted, c -> s().muted = c, "Muted text (titles, hints)")).bounds(lx + lab + 36, yy + 1, 14, 12);
		add(new Swatch(() -> s().accent, c -> s().accent = c, "Accent (bars, selection)")).bounds(lx + lab + 54, yy + 1, 14, 12);
		yy += 16;
		seg(lx + lab, yy, cw - lab, new String[] {"Left", "Centre", "Right"}, () -> s().titleAlign, v -> s().titleAlign = v, "Where titles (IVS, PARTY ...) stand");
		yy += 16;
		seg(lx + lab, yy, cw - lab, new String[] {"Square", "Rounded", "Circle"}, () -> s().places, v -> s().places = v, "Shape of the places in the grid and the party");
		add(new Button("Done", this::close).style(Button.Style.ACCENT).tip("[Enter]")).bounds(x + w - 8 - 56, y + h - 22, 56, 16);
	}

	void relayout() {
		layout(screen0.width, screen0.height);
	}

	private void seg(int x0, int y0, int w0, String[] labels, IntSupplier get, IntConsumer set, String tip) {
		int bw = (w0 - (labels.length - 1) * 2) / labels.length;
		for (int i = 0; i < labels.length; i++) {
			int k = i;
			Button b = new Button(labels[i], () -> {
				set.accept(k);
				changed();
			}).activeWhen(() -> get.getAsInt() == k);
			if (tip != null) b.tip(tip);
			add(b).bounds(x0 + i * (bw + 2), y0, i == labels.length - 1 ? w0 - i * (bw + 2) : bw, 14);
		}
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		int lx = x + 8, cw = w - 16, yy = contentY() + 2 + 20;
		String[][] heads = {{"BACKGROUND", "Fill", "Colours"}, {"FRAME", "Kind", "Colour"}, {"CORNERS", "Shape", "Radius"}, {"JOINING", "Parts", "Gap"}};
		for (String[] hd : heads) {
			Gfx.header(g, hd[0], lx, yy, cw);
			Gfx.text(g, hd[1], lx, yy + 13, Theme.TEXT_DIM);
			Gfx.text(g, hd[2], lx, yy + 29, Theme.TEXT_DIM);
			yy += 10 + 32 + 12 - 10 + 10;
		}
		Gfx.header(g, "TEXT · TITLES · PLACES", lx, yy, cw);
		Gfx.text(g, "Colours", lx, yy + 13, Theme.TEXT_DIM);
		Gfx.text(g, "Titles", lx, yy + 29, Theme.TEXT_DIM);
		Gfx.text(g, "Places", lx, yy + 45, Theme.TEXT_DIM);
		String n = WinStyle.name();
		Gfx.text(g, Gfx.trim(n.isEmpty() ? "Own look (not kept as a design)" : "Design: " + n, w - 80), lx, y + h - 18, Theme.TEXT_MUTED);
	}

	/** A colour swatch: click opens a colour picker. */
	final class Swatch extends Comp {
		final IntSupplier get;
		final IntConsumer set;

		Swatch(IntSupplier get, IntConsumer set, String tip) {
			this.get = get;
			this.set = set;
			tooltip = tip + "  (click: change)";
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.fill(g, x, y, w, h, get.getAsInt() | 0xFF000000);
			Gfx.outline(g, x - 1, y - 1, w + 2, h + 2, over(mx, my) ? Theme.WHITE : Theme.PANEL_BORDER);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			screen0.openPopup(new ColourPopup(get.getAsInt(), c -> {
				set.accept(c);
				changed();
			}));
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Colour picker with a hex field; every change applies at once. */
	final class ColourPopup extends Popup {
		final IntConsumer set;
		final int start;
		MarksUi.ColourPicker picker;
		TextBox hex;

		ColourPopup(int start, IntConsumer set) {
			super("Colour");
			this.start = start;
			this.set = set;
			modal = false;
			closeOnOutside = true;
			onEnter = this::close;
		}

		@Override
		protected void build(int sw, int sh) {
			int w = 150, h = 22 + 90 + 22 + 22;
			bounds(Math.min(sw - w - 4, StyleWindow.this.x + StyleWindow.this.w + 4), Math.max(4, (sh - h) / 2), w, h);
			int c0 = picker == null ? start : picker.color();
			picker = add(new MarksUi.ColourPicker(c0 | 0xFF000000, c -> {
				set.accept(c);
				if (hex != null) hex.setText(MarksUi.hex(c));
			}));
			picker.bounds(x + 8, contentY() + 2, w - 16, 88);
			hex = add(new TextBox(screen0, MarksUi.hex(c0), 7));
			hex.bounds(x + 8, contentY() + 94, 70, 16);
			hex.onChange(t -> {
				int c = MarksUi.parseHex(t);
				if (c != 0) {
					set.accept(c);
					picker.set(c);
				}
			});
			add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(x + w - 8 - 48, contentY() + 94, 48, 16);
		}
	}
}
