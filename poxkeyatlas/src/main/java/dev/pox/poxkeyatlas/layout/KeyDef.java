package dev.pox.poxkeyatlas.layout;

/**
 * One key (or mouse button) on a layout. Positions and sizes are in key units (1u = one standard key).
 * A key may have a second rectangle (x2/y2/w2/h2) for shapes like the ISO Enter key.
 */
public class KeyDef {
    public static final String KEY = "key";
    public static final String MOUSE = "mouse";
    public static final String DECO = "deco";

    public String type = KEY;
    /** GLFW key code (or mouse button index). -1 = not mapped to anything. */
    public int code = -1;
    /** Optional second code that the same physical key may report (e.g. ISO extra key on some systems). */
    public int altCode = -1;
    /** Fixed legend. null = derived from the chosen legend set. */
    public String label;
    /** 0 = main page, 1 = second page (navigation / numpad), 2 = mouse. */
    public int section = 0;

    public float x, y, w = 1f, h = 1f;
    public float x2, y2, w2, h2;

    public KeyDef() {
    }

    public KeyDef(String type, int code, float x, float y, float w, float h, int section) {
        this.type = type;
        this.code = code;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.section = section;
    }

    public boolean hasExtra() {
        return w2 > 0 && h2 > 0;
    }

    public boolean isDeco() {
        return DECO.equals(type);
    }

    public boolean isMouse() {
        return MOUSE.equals(type);
    }

    public boolean isInteractive() {
        return !isDeco() && code >= 0;
    }

    public float minX() {
        return hasExtra() ? Math.min(x, x2) : x;
    }

    public float minY() {
        return hasExtra() ? Math.min(y, y2) : y;
    }

    public float maxX() {
        return hasExtra() ? Math.max(x + w, x2 + w2) : x + w;
    }

    public float maxY() {
        return hasExtra() ? Math.max(y + h, y2 + h2) : y + h;
    }

    public void translate(float dx, float dy) {
        x += dx;
        y += dy;
        if (hasExtra()) {
            x2 += dx;
            y2 += dy;
        }
    }

    public boolean containsUnit(float ux, float uy) {
        if (ux >= x && ux < x + w && uy >= y && uy < y + h) {
            return true;
        }
        return hasExtra() && ux >= x2 && ux < x2 + w2 && uy >= y2 && uy < y2 + h2;
    }

    public KeyDef copy() {
        KeyDef c = new KeyDef(type, code, x, y, w, h, section);
        c.altCode = altCode;
        c.label = label;
        c.x2 = x2;
        c.y2 = y2;
        c.w2 = w2;
        c.h2 = h2;
        return c;
    }
}
