package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.binding.ModAttribution;

/** Dark colour scheme. Colours are 0xRRGGBB unless a method says otherwise. */
public final class Theme {
    private Theme() {
    }

    public static final int BG = 0x0E0F12;
    public static final int PANEL = 0x17191D;
    public static final int PANEL_LIGHT = 0x1F2227;
    public static final int PANEL_BORDER = 0x30343B;
    public static final int ROW_HOVER = 0x272B32;
    public static final int INPUT_BG = 0x101114;

    public static final int KEY_FILL = 0x25282E;
    public static final int KEY_DISABLED = 0x1C1E22;
    public static final int KEY_TEXT = 0x8A909A;

    public static final int ACCENT = 0x3B82F6;
    public static final int ACCENT_LIGHT = 0x7EB0FF;
    public static final int CONFLICT = 0xF59E0B;
    public static final int GOOD = 0x34D399;
    public static final int DANGER = 0xEF4444;

    public static final int TEXT = 0xE6E8EB;
    public static final int TEXT_DIM = 0xA3A9B2;
    public static final int TEXT_MUTED = 0x6B717B;

    public static final int LINE_A = 0x7C8594;
    public static final int LINE_B = 0x4F7DC0;

    private static final int[] MOD_PALETTE = {
            0x3B82F6, 0xF97316, 0xA855F7, 0xEC4899, 0x14B8A6, 0xEAB308,
            0xEF4444, 0x6366F1, 0x84CC16, 0x06B6D4, 0xF43F5E, 0xD946EF};

    public static int modColor(String modId) {
        if (ModAttribution.MINECRAFT.equals(modId)) {
            return 0x22C55E;
        }
        if (ModAttribution.UNKNOWN.equals(modId)) {
            return 0x9CA3AF;
        }
        return MOD_PALETTE[Math.floorMod(modId.hashCode(), MOD_PALETTE.length)];
    }

    public static int argb(float alpha, int rgb) {
        int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    public static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    public static int lighten(int rgb, float t) {
        return mix(rgb, 0xFFFFFF, t);
    }

    public static int darken(int rgb, float t) {
        return mix(rgb, 0x000000, t);
    }
}
