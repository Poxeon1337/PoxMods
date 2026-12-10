package dev.pox.poxjournal.book;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** Writing on the pages: text in the book's fonts, measured and wrapped in page units. */
public final class Ink {
	private Ink() {}

	static TextRenderer tr() {
		return MinecraftClient.getInstance().textRenderer;
	}

	public static Text text(String s, Style st) {
		return Text.literal(s == null ? "" : s).setStyle(st);
	}

	public static int width(String s, Style st) {
		return tr().getWidth(text(s, st));
	}

	public static List<String> wrap(String s, Style st, int w) {
		List<String> out = new ArrayList<>();
		if (s == null || s.isEmpty()) {
			out.add("");
			return out;
		}
		for (StringVisitable v : tr().getTextHandler().wrapLines(s, Math.max(10, w), st)) out.add(v.getString());
		if (out.isEmpty()) out.add("");
		return out;
	}

	/** Cuts with "..." so it fits w. */
	public static String trim(String s, Style st, int w) {
		if (width(s, st) <= w) return s;
		String e = "...";
		int ew = width(e, st);
		String r = tr().trimToWidth(text(s, st), Math.max(0, w - ew)).getString();
		return r + e;
	}

	public static void draw(DrawContext g, String s, Style st, float x, float y, int color) {
		draw(g, s, st, x, y, color, 1f);
	}

	public static void draw(DrawContext g, String s, Style st, float x, float y, int color, float scale) {
		var m = g.getMatrices();
		m.push();
		m.translate(x, y, 0);
		if (scale != 1f) m.scale(scale, scale, 1);
		g.drawText(tr(), text(s, st), 0, 0, color, false);
		// the handwriting has very thin strokes: drawn a second time a hair to the side, the pen line gets fuller
		// and reads better (the width does not change)
		if (isHand(st)) {
			m.translate(0.38f, 0.12f, 0);
			g.drawText(tr(), text(s, st), 0, 0, color, false);
		}
		m.pop();
	}

	private static boolean isHand(Style st) {
		var f = st.getFont();
		return f != null && "poxjournal".equals(f.getNamespace()) && "hand".equals(f.getPath());
	}

	public static void underline(DrawContext g, float x, float y, float w, int color) {
		var m = g.getMatrices();
		m.push();
		m.translate(x, y, 0);
		m.scale(w, 0.6f, 1);
		g.fill(0, 0, 1, 1, color);
		m.pop();
	}
}
