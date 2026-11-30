package dev.pox.poxjournal.book;

/** Time and easing for the book's animations. The bench can stop the clock to take pictures of single moments. */
public final class Anim {
	private Anim() {}

	/** When >= 0 the clock stands at this value (ms), for pictures of the animation. */
	public static long fixed = -1;

	public static long now() {
		return fixed >= 0 ? fixed : System.nanoTime() / 1_000_000L;
	}

	public static float clamp(float v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	/** Part of a phase: 0 before start, 1 after end. */
	public static float phase(float t, float start, float end) {
		return clamp((t - start) / (end - start));
	}

	/** Slow at the start and at the end. */
	public static float inOut(float t) {
		t = clamp(t);
		return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
	}

	/** Slow at the end only. */
	public static float out(float t) {
		t = clamp(t);
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	/** Slow at the start only. */
	public static float in(float t) {
		t = clamp(t);
		return t * t;
	}

	public static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}
}
