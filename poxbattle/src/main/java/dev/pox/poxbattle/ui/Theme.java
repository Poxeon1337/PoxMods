package dev.pox.poxbattle.ui;

/**
 * PoxBattle's colours (0xAARRGGBB). Two sets, dark (the Keyscope / PoxUI colours) and light, switched with
 * {@link #apply}; the fields are read when something is drawn, so a switch shows with the next frame. (They are
 * deliberately not final: a final int would be copied into every class at compile time.)
 */
public final class Theme {
	private Theme() {}

	/** Text and icons on a coloured fill (accent, danger, a type's colour): white in both modes. */
	public static final int ON_COLOR = 0xFFFFFFFF;

	// surfaces: background -> panels -> controls
	public static int BG = 0xFF0E0F12;
	public static int PANEL = 0xFF17191D;
	public static int PANEL_LIGHT = 0xFF1F2227;
	public static int PANEL_BORDER = 0xFF30343B;
	public static int BORDER_HOVER = 0xFF3C414A;
	public static int ROW_HOVER = 0xFF272B32;
	public static int INPUT_BG = 0xFF101114;
	public static int KEY_FILL = 0xFF25282E;
	public static int KEY_DISABLED = 0xFF1C1E22;

	// accent & status (colour means something, never decoration)
	public static int ACCENT = 0xFF3B82F6;
	public static int ACCENT_HOVER = 0xFF4C8EF7;
	public static int ACCENT_LIGHT = 0xFF7EB0FF;
	public static int SELECTED = 0xFF1B3A6F;
	public static int GOOD = 0xFF34D399;
	public static int CONFLICT = 0xFFF59E0B;
	public static int DANGER = 0xFFEF4444;
	public static int DANGER_FILL = 0xFF9F2B2B;
	public static int LINE_A = 0xFF7C8594;
	public static int LINE_B = 0xFF4F7DC0;

	// text (Minecraft font, no shadow). WHITE is the strongest text on a panel: white in dark mode, near black in light.
	public static int WHITE = 0xFFFFFFFF;
	public static int TEXT = 0xFFE6E8EB;
	public static int TEXT_DIM = 0xFFA3A9B2;
	public static int TEXT_MUTED = 0xFF6B717B;

	// battle: log words, the opponent's marks, the stage
	public static int LOG_FOE = 0xFFF87171;
	public static int LOG_EFFECT = 0xFFC4B5FD;
	public static int FOE_BORDER = 0xFF8A3D3D;
	public static int FOE_FILL = 0xFF2A1F22;
	public static int STAGE = 0xFF101114;
	public static int STAGE_GROUND = 0xFF14171C;
	public static int PLATFORM = 0xFF23272E;

	// category colours (mods, tags)
	public static final int[] CATEGORY = {
		0xFFA855F7, 0xFF6366F1, 0xFF3B82F6, 0xFF06B6D4, 0xFF14B8A6, 0xFF22C55E,
		0xFF84CC16, 0xFFEAB308, 0xFFF97316, 0xFFEF4444, 0xFFEC4899, 0xFF9CA3AF
	};

	// spacing steps
	public static final int S4 = 4, S6 = 6, S8 = 8;
	public static final int ROW = 16;

	private static boolean light;

	public static boolean light() { return light; }

	/** Switches every colour to the light or the dark set. */
	public static void apply(boolean toLight) {
		light = toLight;
		if (toLight) {
			BG = 0xFFEEF0F3; PANEL = 0xFFFFFFFF; PANEL_LIGHT = 0xFFF3F5F7; PANEL_BORDER = 0xFFAAB2BD; BORDER_HOVER = 0xFF7D8794;
			ROW_HOVER = 0xFFE4E8EE; INPUT_BG = 0xFFE7EAEE; KEY_FILL = 0xFFE9ECF0; KEY_DISABLED = 0xFFE3E6EA;
			ACCENT = 0xFF2563EB; ACCENT_HOVER = 0xFF3B76F0; ACCENT_LIGHT = 0xFF1D4ED8; SELECTED = 0xFFDBE7FF;
			GOOD = 0xFF0F8A5F; CONFLICT = 0xFFB45309; DANGER = 0xFFDC2626; DANGER_FILL = 0xFFB91C1C;
			LINE_A = 0xFF7C8594; LINE_B = 0xFF4F7DC0;
			WHITE = 0xFF0B0D10; TEXT = 0xFF1B1F25; TEXT_DIM = 0xFF4A5360; TEXT_MUTED = 0xFF68717E;
			LOG_FOE = 0xFFB91C1C; LOG_EFFECT = 0xFF6D28D9; FOE_BORDER = 0xFFC25B5B; FOE_FILL = 0xFFFBE9E9;
			STAGE = 0xFFDFE9F2; STAGE_GROUND = 0xFFD3DCCB; PLATFORM = 0xFFB9C4AE;
		} else {
			BG = 0xFF0E0F12; PANEL = 0xFF17191D; PANEL_LIGHT = 0xFF1F2227; PANEL_BORDER = 0xFF30343B; BORDER_HOVER = 0xFF3C414A;
			ROW_HOVER = 0xFF272B32; INPUT_BG = 0xFF101114; KEY_FILL = 0xFF25282E; KEY_DISABLED = 0xFF1C1E22;
			ACCENT = 0xFF3B82F6; ACCENT_HOVER = 0xFF4C8EF7; ACCENT_LIGHT = 0xFF7EB0FF; SELECTED = 0xFF1B3A6F;
			GOOD = 0xFF34D399; CONFLICT = 0xFFF59E0B; DANGER = 0xFFEF4444; DANGER_FILL = 0xFF9F2B2B;
			LINE_A = 0xFF7C8594; LINE_B = 0xFF4F7DC0;
			WHITE = 0xFFFFFFFF; TEXT = 0xFFE6E8EB; TEXT_DIM = 0xFFA3A9B2; TEXT_MUTED = 0xFF6B717B;
			LOG_FOE = 0xFFF87171; LOG_EFFECT = 0xFFC4B5FD; FOE_BORDER = 0xFF8A3D3D; FOE_FILL = 0xFF2A1F22;
			STAGE = 0xFF101114; STAGE_GROUND = 0xFF14171C; PLATFORM = 0xFF23272E;
		}
	}
}
