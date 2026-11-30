package dev.pox.poxkeyatlas.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * A mouse with 3, 5 or 8 buttons. Codes are GLFW mouse button indices (0 = left).
 * The rectangles here are only bounding boxes; the real shapes are drawn by the UI.
 */
public final class MouseLayout {
    private MouseLayout() {
    }

    public static List<KeyDef> build(int buttons) {
        List<KeyDef> m = new ArrayList<>();
        // body is 3.3 x 5.6 units (keep in sync with MouseShapes.BODY_W / BODY_H)
        m.add(new KeyDef(KeyDef.DECO, -1, 0, 0, 3.3f, 5.6f, 2));
        m.add(button(0, 0, 0, 1.5f, 2.4f, "L"));
        m.add(button(1, 1.8f, 0, 1.5f, 2.4f, "R"));
        m.add(button(2, 1.47f, 0.5f, 0.36f, 0.95f, "M"));
        if (buttons >= 5) {
            m.add(button(4, 0.05f, 2.5f, 0.3f, 0.6f, "5"));
            m.add(button(3, 0.05f, 3.15f, 0.3f, 0.6f, "4"));
        }
        if (buttons >= 8) {
            m.add(button(5, 1.47f, 1.6f, 0.36f, 0.4f, "6"));
            m.add(button(6, 2.95f, 2.5f, 0.3f, 0.6f, "7"));
            m.add(button(7, 2.95f, 3.15f, 0.3f, 0.6f, "8"));
        }
        return m;
    }

    private static KeyDef button(int code, float x, float y, float w, float h, String label) {
        KeyDef d = new KeyDef(KeyDef.MOUSE, code, x, y, w, h, 2);
        d.label = label;
        return d;
    }

    public static String buttonName(int code) {
        return switch (code) {
            case 0 -> "Left Button";
            case 1 -> "Right Button";
            case 2 -> "Middle Button (Wheel)";
            case 3 -> "Back Button (4)";
            case 4 -> "Forward Button (5)";
            case 5 -> "Button 6 (below wheel)";
            case 6 -> "Button 7 (right side)";
            case 7 -> "Button 8 (right side)";
            default -> "Button " + (code + 1);
        };
    }
}
