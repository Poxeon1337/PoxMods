package dev.pox.poxprinter.ui;

/** Keyscope design system colours (0xAARRGGBB). */
public final class Theme {
	private Theme() {}

	// surfaces: background -> panels -> controls
	public static final int BG = 0xFF0E0F12;
	public static final int PANEL = 0xFF17191D;
	public static final int PANEL_LIGHT = 0xFF1F2227;
	public static final int PANEL_BORDER = 0xFF30343B;
	public static final int ROW_HOVER = 0xFF272B32;
	public static final int INPUT_BG = 0xFF101114;
	public static final int KEY_FILL = 0xFF25282E;
	public static final int KEY_DISABLED = 0xFF1C1E22;

	// accent & status (colour means something, never decoration)
	public static final int ACCENT = 0xFF3B82F6;
	public static final int ACCENT_LIGHT = 0xFF7EB0FF;
	public static final int SELECTED = 0xFF1B3A6F;
	public static final int GOOD = 0xFF34D399;
	public static final int CONFLICT = 0xFFF59E0B;
	public static final int DANGER = 0xFFEF4444;
	public static final int DANGER_FILL = 0xFF9F2B2B;
	public static final int LINE_A = 0xFF7C8594;
	public static final int LINE_B = 0xFF4F7DC0;

	// text (Minecraft font, no shadow)
	public static final int WHITE = 0xFFFFFFFF;
	public static final int TEXT = 0xFFE6E8EB;
	public static final int TEXT_DIM = 0xFFA3A9B2;
	public static final int TEXT_MUTED = 0xFF6B717B;

	// category colours (mods, tags)
	public static final int[] CATEGORY = {
		0xFFA855F7, 0xFF6366F1, 0xFF3B82F6, 0xFF06B6D4, 0xFF14B8A6, 0xFF22C55E,
		0xFF84CC16, 0xFFEAB308, 0xFFF97316, 0xFFEF4444, 0xFFEC4899, 0xFF9CA3AF
	};

	// spacing steps
	public static final int S4 = 4, S6 = 6, S8 = 8;
	public static final int ROW = 16;
}
