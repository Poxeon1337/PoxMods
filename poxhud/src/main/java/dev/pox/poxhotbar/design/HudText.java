package dev.pox.poxhotbar.design;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * 2.17.0 (owner 2027-01-02: "texts and font for everything"): the HUD texts in the design's font (Minecraft or the
 * smooth Unicode font), bold, italic, shadow on / off / as drawn and an outline. Colours go through {@link PartFx}.
 */
public final class HudText {
	private HudText() {}

	private static final Identifier UNIFORM = Identifier.of("minecraft", "uniform");
	/** style of the design drawn now (PoxHud sets it at the start of every frame) */
	private static Design.Texts st;

	public static void use(Design d) {
		st = d == null ? null : d.texts;
	}

	public static Design.Texts style() {
		return st;
	}

	static TextRenderer tr() {
		return MinecraftClient.getInstance().textRenderer;
	}

	static boolean plain() {
		return st == null || (!"uniform".equals(st.font) && !st.bold && !st.italic);
	}

	public static Text text(String s) {
		Style style = Style.EMPTY;
		if (st != null) {
			if ("uniform".equals(st.font)) style = style.withFont(UNIFORM);
			if (st.bold) style = style.withBold(true);
			if (st.italic) style = style.withItalic(true);
		}
		return Text.literal(s).setStyle(style);
	}

	public static int width(String s) {
		return plain() ? tr().getWidth(s) : tr().getWidth(text(s));
	}

	static boolean shadow(boolean asDrawn) {
		if (st == null || st.shadow == null) return asDrawn;
		return switch (st.shadow) {
			case "on" -> true;
			case "off" -> false;
			default -> asDrawn;
		};
	}

	/** Text at (x, y) (top left) in the design's style, with its outline. */
	public static void draw(DrawContext g, String s, float x, float y, int col, boolean shadow) {
		if (s == null || s.isEmpty()) return;
		if (st != null && st.outline) {
			int oc = st.outlineColor;
			int oa = Math.round(((oc >>> 24) & 255) * ((col >>> 24) & 255) / 255f);
			int ocol = (oa << 24) | (oc & 0xFFFFFF);
			for (int k = 0; k < 8; k++) {
				double a = k * Math.PI / 4;
				drawPlain(g, s, x + (float) Math.round(Math.cos(a)), y + (float) Math.round(Math.sin(a)), ocol, false);
			}
			drawPlain(g, s, x, y, col, false);
			return;
		}
		drawPlain(g, s, x, y, col, shadow(shadow));
	}

	/** Text in the design's font (no outline, shadow as given). */
	public static void drawPlain(DrawContext g, String s, float x, float y, int col, boolean shadow) {
		if (s == null || s.isEmpty()) return;
		int c = PartFx.col(col);
		if ((c >>> 24) < 5) return;
		int ix = Math.round(x), iy = Math.round(y);
		if (plain()) g.drawText(tr(), s, ix, iy, c, shadow);
		else g.drawText(tr(), text(s), ix, iy, c, shadow);
	}
}
