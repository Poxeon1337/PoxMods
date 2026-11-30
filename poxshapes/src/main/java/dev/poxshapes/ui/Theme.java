package dev.poxshapes.ui;

/** Keyscope design system colours (0xRRGGBB). Use {@link #a(int)} for opaque ARGB. */
public final class Theme {
    private Theme() {}

    // Surfaces
    public static final int BG = 0x0E0F12;
    public static final int PANEL = 0x17191D;
    public static final int PANEL_LIGHT = 0x1F2227;
    public static final int PANEL_BORDER = 0x30343B;
    public static final int ROW_HOVER = 0x272B32;
    public static final int INPUT_BG = 0x101114;
    public static final int KEY_FILL = 0x25282E;
    public static final int KEY_DISABLED = 0x1C1E22;

    // Accent & status
    public static final int ACCENT = 0x3B82F6;
    public static final int ACCENT_LIGHT = 0x7EB0FF;
    public static final int SELECTED = 0x1B3A6F;
    public static final int GOOD = 0x34D399;
    public static final int CONFLICT = 0xF59E0B;
    public static final int DANGER = 0xEF4444;
    public static final int DANGER_DARK = 0x9F2B2B;
    public static final int LINE_A = 0x7C8594;
    public static final int LINE_B = 0x4F7DC0;

    // Text
    public static final int WHITE = 0xFFFFFF;
    public static final int TEXT = 0xE6E8EB;
    public static final int TEXT_DIM = 0xA3A9B2;
    public static final int TEXT_MUTED = 0x6B717B;

    /** Category colours, used as shape colour presets. */
    public static final int[] CATEGORY = {
            0xA855F7, 0x6366F1, 0x3B82F6, 0x06B6D4, 0x14B8A6, 0x22C55E,
            0x84CC16, 0xEAB308, 0xF97316, 0xEF4444, 0xEC4899, 0x9CA3AF
    };

    public static int a(int rgb) { return 0xFF000000 | rgb; }
    public static int a(int rgb, int alpha) { return (alpha << 24) | (rgb & 0xFFFFFF); }
}
