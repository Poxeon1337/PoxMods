package dev.pox.poxmon.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Ready-made popups: confirm ("Sure?"), message and text prompt. */
public final class Dialogs {
	private Dialogs() {}

	/** Splits text into lines that fit into maxWidth. */
	public static List<String> wrap(String text, int maxWidth) {
		List<String> out = new ArrayList<>();
		for (String para : text.split("\n")) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String test = line.length() == 0 ? word : line + " " + word;
				if (Gfx.width(test) > maxWidth && line.length() > 0) {
					out.add(line.toString());
					line = new StringBuilder(word);
				} else {
					line = new StringBuilder(test);
				}
			}
			out.add(line.toString());
		}
		return out;
	}

	/** Text block component. */
	public static class Label extends Comp {
		public List<String> lines = new ArrayList<>();
		public int color = Theme.TEXT;
		public int firstColor = 0;

		public Label(String text, int width) {
			this.lines = wrap(text, width);
			this.w = width;
			this.h = lines.size() * 10;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			for (int i = 0; i < lines.size(); i++) {
				Gfx.text(g, lines.get(i), x, y + i * 10, i == 0 && firstColor != 0 ? firstColor : color);
			}
		}
	}

	/**
	 * Confirmation for destructive actions. Uses the Keyscope warning style: red border,
	 * risk text in CONFLICT colour, the rest in TEXT.
	 */
	public static Popup confirm(String title, String risk, String text, String confirmLabel, Runnable onConfirm) {
		Popup p = new Popup(title) {
			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(260, sw - 16);
				Label riskLabel = new Label(risk == null ? "" : risk, w - 16);
				riskLabel.color = Theme.CONFLICT;
				Label textLabel = new Label(text == null ? "" : text, w - 16);
				int hh = 22 + (risk == null ? 0 : riskLabel.h + 4) + (text == null ? 0 : textLabel.h + 4) + 30;
				center(sw, sh, w, hh);
				int cy = contentY() + 2;
				if (risk != null) {
					add(riskLabel).bounds(x + 8, cy, w - 16, riskLabel.h);
					cy += riskLabel.h + 4;
				}
				if (text != null) {
					add(textLabel).bounds(x + 8, cy, w - 16, textLabel.h);
				}
				int by = y + h - 24;
				add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 4 - 70, by, 60, 18);
				add(new Button(confirmLabel, () -> {
					close();
					onConfirm.run();
				}).style(Button.Style.DANGER)).bounds(x + w - 8 - 70, by, 70, 18);
			}
		};
		p.borderColor = Theme.DANGER;
		p.titleIcon = Icon.WARN;
		p.titleColor = Theme.CONFLICT;
		p.onEnter = () -> {
			p.close();
			onConfirm.run();
		};
		return p;
	}

	public static Popup message(String title, String text) {
		return message(title, text, false);
	}

	public static Popup message(String title, String text, boolean warning) {
		Popup p = new Popup(title) {
			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(280, sw - 16);
				Label l = new Label(text, w - 16);
				center(sw, sh, w, 22 + l.h + 34);
				add(l).bounds(x + 8, contentY() + 2, w - 16, l.h);
				add(new Button("OK", this::close).style(Button.Style.ACCENT)).bounds(x + w - 8 - 50, y + h - 24, 50, 18);
			}
		};
		if (warning) {
			p.borderColor = Theme.DANGER;
			p.titleIcon = Icon.WARN;
			p.titleColor = Theme.CONFLICT;
		}
		p.onEnter = p::close;
		return p;
	}

	/** Asks for a line of text. */
	public static Popup prompt(KScreen screen, String title, String label, String initial, String okLabel, Consumer<String> onOk) {
		return prompt(screen, title, label, initial, okLabel, 256, onOk);
	}

	/** Asks for a line of text of at most {@code max} letters. */
	public static Popup prompt(KScreen screen, String title, String label, String initial, String okLabel, int max, Consumer<String> onOk) {
		Popup p = new Popup(title) {
			TextBox box;

			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(260, sw - 16);
				center(sw, sh, w, 22 + 14 + 18 + 32);
				int cy = contentY() + 2;
				add(new Label(label, w - 16)).bounds(x + 8, cy, w - 16, 10);
				String keep = box != null ? box.text() : initial;
				box = add(new TextBox(screen, keep, max));
				box.bounds(x + 8, cy + 12, w - 16, 16);
				box.onEnter = this::ok;
				add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 4 - 60, y + h - 24, 60, 18);
				add(new Button(okLabel, this::ok).style(Button.Style.ACCENT)).bounds(x + w - 8 - 60, y + h - 24, 60, 18);
				screen.focusText(box);
			}

			void ok() {
				String v = box.text();
				close();
				onOk.accept(v);
			}
		};
		return p;
	}
}
