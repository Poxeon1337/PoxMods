package dev.pox.poxhotbar.design;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.RotationAxis;

/**
 * 2.17.0 (owner 2027-01-02: "effects for everything"): transparency, shadow, glow and animation of a HUD part.
 * The part is drawn once per pass: the glow passes (flat glow colour, around the part), the shadow pass (flat shadow
 * colour, moved), then the part itself. Colours are changed where they are put into the vertices ({@link #col}, used
 * by Tint, Skin, CustomDraw and PoxHud's fills and texts), not through the shader colour: HUD batching and shader mods
 * leave the shader colour out (the reason for {@code Tint}).
 *
 * <pre>
 * for (PartFx.Pass p = PartFx.start(g, fx, cx, cy); p.next(); ) { ... draw the part ... }
 * </pre>
 * The part's drawing must not change state per call (it runs up to ten times a frame).
 */
public final class PartFx {
	private PartFx() {}

	/** filter on (any pass of a part with effects) */
	private static boolean on;
	/** alpha factor */
	private static float mul = 1f;
	/** flat colour of a glow / shadow pass (rgb), -1 = own colours */
	private static int flat = -1;

	/** A colour as the current pass draws it. */
	public static int col(int argb) {
		if (!on) return argb;
		int a = Math.round(((argb >>> 24) & 255) * mul);
		if (a > 255) a = 255;
		if (a < 0) a = 0;
		return (a << 24) | (flat >= 0 ? flat : argb & 0xFFFFFF);
	}

	/** True in the pass that draws the part itself (or without effects): things that cannot be recoloured go here. */
	public static boolean mainPass() {
		return !on || flat < 0;
	}

	/** Alpha factor of the current pass (items and icons that are drawn at full strength leave out faded parts). */
	public static float alpha() {
		return on ? mul : 1f;
	}

	public static void fill(DrawContext g, int x0, int y0, int x1, int y1, int c) {
		int cc = col(c);
		if ((cc >>> 24) == 0) return;
		g.fill(x0, y0, x1, y1, cc);
	}

	public static float time() {
		return (System.currentTimeMillis() % 3_600_000L) / 1000f;
	}

	/** Starts the passes of a part centred at (cx, cy); fx null = one plain pass. */
	public static Pass start(DrawContext g, Design.Fx fx, float cx, float cy) {
		return new Pass(g, fx, cx, cy);
	}

	/** Only the animation of a part (items in animated slots): pushes a matrix, true when pushed (pop it then). */
	public static boolean pushAnim(DrawContext g, Design.Fx fx, float cx, float cy) {
		if (fx == null || fx.anim == null || "none".equals(fx.anim) || "pulse".equals(fx.anim)) return false;
		g.getMatrices().push();
		Pass p = new Pass(g, fx, cx, cy);
		p.animate();
		return true;
	}

	public static final class Pass {
		final DrawContext g;
		final Design.Fx fx;
		final float cx, cy;
		final boolean prevOn;
		final float prevMul;
		final int prevFlat;
		/** -1 before the first pass; glow passes 0..7, shadow 8, main 9 */
		int pass = -1;
		boolean pushed;
		final float baseMul;

		Pass(DrawContext g, Design.Fx fx, float cx, float cy) {
			this.g = g;
			this.fx = fx;
			this.cx = cx;
			this.cy = cy;
			prevOn = on;
			prevMul = mul;
			prevFlat = flat;
			float m = 1f;
			if (fx != null) {
				m *= Math.max(0, Math.min(100, fx.opacity)) / 100f;
				if ("pulse".equals(fx.anim)) m *= 0.55f + 0.45f * (0.5f + 0.5f * (float) Math.sin(time() * speed() * 3));
			}
			baseMul = m;
		}

		float speed() {
			return fx == null ? 1f : Math.max(1, Math.min(10, fx.animSpeed)) / 5f;
		}

		/** Sets up the next pass; false when all are done (the state is back as before). */
		public boolean next() {
			if (pushed) {
				g.getMatrices().pop();
				pushed = false;
			}
			pass = nextPass(pass);
			if (pass > 9) {
				on = prevOn;
				mul = prevMul;
				flat = prevFlat;
				return false;
			}
			if (fx == null) {
				// plain: draw once with the colours as they are
				on = prevOn;
				mul = prevMul;
				flat = prevFlat;
				return true;
			}
			g.getMatrices().push();
			pushed = true;
			animate();
			on = true;
			float m = prevOn ? prevMul * baseMul : baseMul;
			if (pass < 8) {
				double a = pass * Math.PI / 4;
				float r = Math.max(0.5f, fx.glowSize);
				g.getMatrices().translate((float) Math.cos(a) * r, (float) Math.sin(a) * r, 0);
				mul = m * 0.22f * ((fx.glowColor >>> 24) & 255) / 255f;
				flat = prevOn && prevFlat >= 0 ? prevFlat : fx.glowColor & 0xFFFFFF;
			} else if (pass == 8) {
				g.getMatrices().translate(fx.shadowX, fx.shadowY, 0);
				mul = m * ((fx.shadowColor >>> 24) & 255) / 255f;
				flat = prevOn && prevFlat >= 0 ? prevFlat : fx.shadowColor & 0xFFFFFF;
			} else {
				mul = m;
				flat = prevOn ? prevFlat : -1;
			}
			return true;
		}

		private int nextPass(int p) {
			if (fx == null) return p < 0 ? 9 : 10;
			for (int q = p + 1; q <= 10; q++) {
				if (q < 8 && !fx.glow) continue;
				if (q == 8 && !fx.shadow) continue;
				return q;
			}
			return 10;
		}

		private void animate() {
			String an = fx.anim == null ? "none" : fx.anim;
			float t = time() * speed();
			var m = g.getMatrices();
			switch (an) {
				case "breathe" -> {
					float s = 1f + 0.05f * (float) Math.sin(t * 2);
					m.translate(cx, cy, 0);
					m.scale(s, s, 1);
					m.translate(-cx, -cy, 0);
				}
				case "float" -> m.translate(0, -1.5f * (float) Math.sin(t * 2), 0);
				case "wobble" -> {
					m.translate(cx, cy, 0);
					m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(5f * (float) Math.sin(t * 2.5)));
					m.translate(-cx, -cy, 0);
				}
				case "spin" -> {
					m.translate(cx, cy, 0);
					m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((t * 40f) % 360f));
					m.translate(-cx, -cy, 0);
				}
				default -> { }
			}
		}
	}
}
