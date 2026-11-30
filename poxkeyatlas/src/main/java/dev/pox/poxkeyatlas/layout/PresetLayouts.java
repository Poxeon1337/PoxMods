package dev.pox.poxkeyatlas.layout;

import java.util.List;

import static org.lwjgl.glfw.GLFW.*;

/** Builds the physical keyboard presets (60% to 100%, ANSI or ISO). GLFW key codes are positional. */
public final class PresetLayouts {
    private PresetLayouts() {
    }

    public enum Form {
        SIXTY("60%"),
        SIXTY_FIVE("65%"),
        SEVENTY_FIVE("75%"),
        TKL("TKL (80%)"),
        FULL("100%");

        public final String display;

        Form(String display) {
            this.display = display;
        }

        public static Form parse(String s) {
            for (Form f : values()) {
                if (f.name().equalsIgnoreCase(s)) {
                    return f;
                }
            }
            return TKL;
        }
    }

    private static final int[] NUM_ROW = {GLFW_KEY_1, GLFW_KEY_2, GLFW_KEY_3, GLFW_KEY_4, GLFW_KEY_5,
            GLFW_KEY_6, GLFW_KEY_7, GLFW_KEY_8, GLFW_KEY_9, GLFW_KEY_0};
    private static final int[] Q_ROW = {GLFW_KEY_Q, GLFW_KEY_W, GLFW_KEY_E, GLFW_KEY_R, GLFW_KEY_T, GLFW_KEY_Y,
            GLFW_KEY_U, GLFW_KEY_I, GLFW_KEY_O, GLFW_KEY_P, GLFW_KEY_LEFT_BRACKET, GLFW_KEY_RIGHT_BRACKET};
    private static final int[] A_ROW = {GLFW_KEY_A, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_F, GLFW_KEY_G, GLFW_KEY_H,
            GLFW_KEY_J, GLFW_KEY_K, GLFW_KEY_L, GLFW_KEY_SEMICOLON, GLFW_KEY_APOSTROPHE};
    private static final int[] Z_ROW = {GLFW_KEY_Z, GLFW_KEY_X, GLFW_KEY_C, GLFW_KEY_V, GLFW_KEY_B, GLFW_KEY_N,
            GLFW_KEY_M, GLFW_KEY_COMMA, GLFW_KEY_PERIOD, GLFW_KEY_SLASH};

    public static KeyboardLayout build(Form form, boolean iso) {
        KeyboardLayout layout = new KeyboardLayout();
        layout.name = form.display + (iso ? " ISO" : " ANSI");
        List<KeyDef> k = layout.keys;

        float y0;
        switch (form) {
            case SIXTY, SIXTY_FIVE -> y0 = 0f;
            case SEVENTY_FIVE -> {
                y0 = 1.25f;
                compactFunctionRow(k);
            }
            default -> {
                y0 = 1.5f;
                functionRow(k);
            }
        }

        boolean escInGrave = form == Form.SIXTY || form == Form.SIXTY_FIVE;
        int[] rightColumn = null;
        if (form == Form.SIXTY_FIVE) {
            rightColumn = new int[]{GLFW_KEY_DELETE, GLFW_KEY_PAGE_UP, GLFW_KEY_PAGE_DOWN, GLFW_KEY_END};
        } else if (form == Form.SEVENTY_FIVE) {
            rightColumn = new int[]{GLFW_KEY_HOME, GLFW_KEY_PAGE_UP, GLFW_KEY_PAGE_DOWN, GLFW_KEY_END};
        }
        mainBlock(k, y0, iso, escInGrave, rightColumn);

        if (form == Form.TKL || form == Form.FULL) {
            navCluster(k, y0);
        }
        if (form == Form.FULL) {
            numpad(k, y0);
        }
        return layout;
    }

    private static void functionRow(List<KeyDef> k) {
        add(k, GLFW_KEY_ESCAPE, 0, 0);
        for (int i = 0; i < 4; i++) add(k, GLFW_KEY_F1 + i, 2 + i, 0);
        for (int i = 0; i < 4; i++) add(k, GLFW_KEY_F5 + i, 6.5f + i, 0);
        for (int i = 0; i < 4; i++) add(k, GLFW_KEY_F9 + i, 11 + i, 0);
        add(k, GLFW_KEY_PRINT_SCREEN, 15.25f, 0, 1, 1, 1);
        add(k, GLFW_KEY_SCROLL_LOCK, 16.25f, 0, 1, 1, 1);
        add(k, GLFW_KEY_PAUSE, 17.25f, 0, 1, 1, 1);
    }

    private static void compactFunctionRow(List<KeyDef> k) {
        add(k, GLFW_KEY_ESCAPE, 0, 0);
        for (int i = 0; i < 12; i++) add(k, GLFW_KEY_F1 + i, 1 + i, 0);
        add(k, GLFW_KEY_PRINT_SCREEN, 13, 0);
        add(k, GLFW_KEY_INSERT, 14, 0);
        add(k, GLFW_KEY_DELETE, 15, 0);
    }

    private static void mainBlock(List<KeyDef> k, float y, boolean iso, boolean escInGrave, int[] right) {
        // Number row
        add(k, escInGrave ? GLFW_KEY_ESCAPE : GLFW_KEY_GRAVE_ACCENT, 0, y);
        for (int i = 0; i < 10; i++) add(k, NUM_ROW[i], 1 + i, y);
        add(k, GLFW_KEY_MINUS, 11, y);
        add(k, GLFW_KEY_EQUAL, 12, y);
        add(k, GLFW_KEY_BACKSPACE, 13, y, 2, 1, 0);
        if (right != null) add(k, right[0], 15, y);

        // Top letter row
        float r2 = y + 1;
        add(k, GLFW_KEY_TAB, 0, r2, 1.5f, 1, 0);
        for (int i = 0; i < Q_ROW.length; i++) add(k, Q_ROW[i], 1.5f + i, r2);
        if (iso) {
            KeyDef enter = add(k, GLFW_KEY_ENTER, 13.5f, r2, 1.5f, 1, 0);
            enter.x2 = 13.75f;
            enter.y2 = r2 + 1;
            enter.w2 = 1.25f;
            enter.h2 = 1;
        } else {
            add(k, GLFW_KEY_BACKSLASH, 13.5f, r2, 1.5f, 1, 0);
        }
        if (right != null) add(k, right[1], 15, r2);

        // Home row
        float r3 = y + 2;
        add(k, GLFW_KEY_CAPS_LOCK, 0, r3, 1.75f, 1, 0);
        for (int i = 0; i < A_ROW.length; i++) add(k, A_ROW[i], 1.75f + i, r3);
        if (iso) {
            add(k, GLFW_KEY_BACKSLASH, 12.75f, r3); // the "#" key on ISO boards
        } else {
            add(k, GLFW_KEY_ENTER, 12.75f, r3, 2.25f, 1, 0);
        }
        if (right != null) add(k, right[2], 15, r3);

        // Bottom letter row
        float r4 = y + 3;
        if (iso) {
            add(k, GLFW_KEY_LEFT_SHIFT, 0, r4, 1.25f, 1, 0);
            KeyDef extra = add(k, GLFW_KEY_WORLD_2, 1.25f, r4); // "<>" key, reported as WORLD_1 on some systems
            extra.altCode = GLFW_KEY_WORLD_1;
        } else {
            add(k, GLFW_KEY_LEFT_SHIFT, 0, r4, 2.25f, 1, 0);
        }
        for (int i = 0; i < Z_ROW.length; i++) add(k, Z_ROW[i], 2.25f + i, r4);
        if (right != null) {
            add(k, GLFW_KEY_RIGHT_SHIFT, 12.25f, r4, 1.75f, 1, 0);
            add(k, GLFW_KEY_UP, 14, r4);
            add(k, right[3], 15, r4);
        } else {
            add(k, GLFW_KEY_RIGHT_SHIFT, 12.25f, r4, 2.75f, 1, 0);
        }

        // Space row
        float r5 = y + 4;
        add(k, GLFW_KEY_LEFT_CONTROL, 0, r5, 1.25f, 1, 0);
        add(k, GLFW_KEY_LEFT_SUPER, 1.25f, r5, 1.25f, 1, 0);
        add(k, GLFW_KEY_LEFT_ALT, 2.5f, r5, 1.25f, 1, 0);
        add(k, GLFW_KEY_SPACE, 3.75f, r5, 6.25f, 1, 0);
        if (right != null) {
            add(k, GLFW_KEY_RIGHT_ALT, 10, r5);
            KeyDef fn = add(k, -1, 11, r5);
            fn.label = "Fn";
            add(k, GLFW_KEY_RIGHT_CONTROL, 12, r5);
            add(k, GLFW_KEY_LEFT, 13, r5);
            add(k, GLFW_KEY_DOWN, 14, r5);
            add(k, GLFW_KEY_RIGHT, 15, r5);
        } else {
            add(k, GLFW_KEY_RIGHT_ALT, 10, r5, 1.25f, 1, 0);
            add(k, GLFW_KEY_RIGHT_SUPER, 11.25f, r5, 1.25f, 1, 0);
            add(k, GLFW_KEY_MENU, 12.5f, r5, 1.25f, 1, 0);
            add(k, GLFW_KEY_RIGHT_CONTROL, 13.75f, r5, 1.25f, 1, 0);
        }
    }

    private static void navCluster(List<KeyDef> k, float y) {
        add(k, GLFW_KEY_INSERT, 15.25f, y, 1, 1, 1);
        add(k, GLFW_KEY_HOME, 16.25f, y, 1, 1, 1);
        add(k, GLFW_KEY_PAGE_UP, 17.25f, y, 1, 1, 1);
        add(k, GLFW_KEY_DELETE, 15.25f, y + 1, 1, 1, 1);
        add(k, GLFW_KEY_END, 16.25f, y + 1, 1, 1, 1);
        add(k, GLFW_KEY_PAGE_DOWN, 17.25f, y + 1, 1, 1, 1);
        add(k, GLFW_KEY_UP, 16.25f, y + 3, 1, 1, 1);
        add(k, GLFW_KEY_LEFT, 15.25f, y + 4, 1, 1, 1);
        add(k, GLFW_KEY_DOWN, 16.25f, y + 4, 1, 1, 1);
        add(k, GLFW_KEY_RIGHT, 17.25f, y + 4, 1, 1, 1);
    }

    private static void numpad(List<KeyDef> k, float y) {
        float x = 18.5f;
        add(k, GLFW_KEY_NUM_LOCK, x, y, 1, 1, 1);
        add(k, GLFW_KEY_KP_DIVIDE, x + 1, y, 1, 1, 1);
        add(k, GLFW_KEY_KP_MULTIPLY, x + 2, y, 1, 1, 1);
        add(k, GLFW_KEY_KP_SUBTRACT, x + 3, y, 1, 1, 1);
        add(k, GLFW_KEY_KP_7, x, y + 1, 1, 1, 1);
        add(k, GLFW_KEY_KP_8, x + 1, y + 1, 1, 1, 1);
        add(k, GLFW_KEY_KP_9, x + 2, y + 1, 1, 1, 1);
        add(k, GLFW_KEY_KP_ADD, x + 3, y + 1, 1, 2, 1);
        add(k, GLFW_KEY_KP_4, x, y + 2, 1, 1, 1);
        add(k, GLFW_KEY_KP_5, x + 1, y + 2, 1, 1, 1);
        add(k, GLFW_KEY_KP_6, x + 2, y + 2, 1, 1, 1);
        add(k, GLFW_KEY_KP_1, x, y + 3, 1, 1, 1);
        add(k, GLFW_KEY_KP_2, x + 1, y + 3, 1, 1, 1);
        add(k, GLFW_KEY_KP_3, x + 2, y + 3, 1, 1, 1);
        add(k, GLFW_KEY_KP_ENTER, x + 3, y + 3, 1, 2, 1);
        add(k, GLFW_KEY_KP_0, x, y + 4, 2, 1, 1);
        add(k, GLFW_KEY_KP_DECIMAL, x + 2, y + 4, 1, 1, 1);
    }

    private static KeyDef add(List<KeyDef> k, int code, float x, float y) {
        return add(k, code, x, y, 1, 1, 0);
    }

    private static KeyDef add(List<KeyDef> k, int code, float x, float y, float w, float h, int section) {
        KeyDef d = new KeyDef(KeyDef.KEY, code, x, y, w, h, section);
        k.add(d);
        return d;
    }
}
