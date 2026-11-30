package dev.pox.poxkeyatlas.layout;

import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/** Turns key codes into the short text printed on a key cap. */
public final class KeyLegends {
    private KeyLegends() {
    }

    // Physical positions whose printed legend depends on the language layout.
    private static final int[] POS_R1 = {GLFW_KEY_GRAVE_ACCENT, GLFW_KEY_1, GLFW_KEY_2, GLFW_KEY_3, GLFW_KEY_4,
            GLFW_KEY_5, GLFW_KEY_6, GLFW_KEY_7, GLFW_KEY_8, GLFW_KEY_9, GLFW_KEY_0, GLFW_KEY_MINUS, GLFW_KEY_EQUAL};
    private static final int[] POS_R2 = {GLFW_KEY_Q, GLFW_KEY_W, GLFW_KEY_E, GLFW_KEY_R, GLFW_KEY_T, GLFW_KEY_Y,
            GLFW_KEY_U, GLFW_KEY_I, GLFW_KEY_O, GLFW_KEY_P, GLFW_KEY_LEFT_BRACKET, GLFW_KEY_RIGHT_BRACKET};
    private static final int[] POS_R3 = {GLFW_KEY_A, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_F, GLFW_KEY_G, GLFW_KEY_H,
            GLFW_KEY_J, GLFW_KEY_K, GLFW_KEY_L, GLFW_KEY_SEMICOLON, GLFW_KEY_APOSTROPHE};
    private static final int[] POS_R4 = {GLFW_KEY_Z, GLFW_KEY_X, GLFW_KEY_C, GLFW_KEY_V, GLFW_KEY_B, GLFW_KEY_N,
            GLFW_KEY_M, GLFW_KEY_COMMA, GLFW_KEY_PERIOD, GLFW_KEY_SLASH};

    public enum LegendSet {
        AUTO("Auto (System)", false, null, null, null, null, null, null),
        US("US", false, "` 1 2 3 4 5 6 7 8 9 0 - =", "Q W E R T Y U I O P [ ]", "\\",
                "A S D F G H J K L ; '", "Z X C V B N M , . /", "\\"),
        UK("UK", true, "` 1 2 3 4 5 6 7 8 9 0 - =", "Q W E R T Y U I O P [ ]", "#",
                "A S D F G H J K L ; '", "Z X C V B N M , . /", "\\"),
        DE("German (QWERTZ)", true, "^ 1 2 3 4 5 6 7 8 9 0 ß ´", "Q W E R T Z U I O P Ü +", "#",
                "A S D F G H J K L Ö Ä", "Y X C V B N M , . -", "<"),
        CH("Swiss (QWERTZ)", true, "§ 1 2 3 4 5 6 7 8 9 0 ' ^", "Q W E R T Z U I O P Ü ¨", "$",
                "A S D F G H J K L Ö Ä", "Y X C V B N M , . -", "<"),
        FR("French (AZERTY)", true, "² & É \" ' ( - È _ Ç À ) =", "A Z E R T Y U I O P ^ $", "*",
                "Q S D F G H J K L M Ù", "W X C V B N , ; : !", "<"),
        ES("Spanish", true, "º 1 2 3 4 5 6 7 8 9 0 ' ¡", "Q W E R T Y U I O P ` +", "Ç",
                "A S D F G H J K L Ñ ´", "Z X C V B N M , . -", "<"),
        IT("Italian", true, "\\ 1 2 3 4 5 6 7 8 9 0 ' Ì", "Q W E R T Y U I O P È +", "Ù",
                "A S D F G H J K L Ò À", "Z X C V B N M , . -", "<"),
        NORDIC("Swedish / Finnish", true, "§ 1 2 3 4 5 6 7 8 9 0 + ´", "Q W E R T Y U I O P Å ¨", "'",
                "A S D F G H J K L Ö Ä", "Z X C V B N M , . -", "<"),
        NO("Norwegian", true, "| 1 2 3 4 5 6 7 8 9 0 + \\", "Q W E R T Y U I O P Å ¨", "'",
                "A S D F G H J K L Ø Æ", "Z X C V B N M , . -", "<"),
        DK("Danish", true, "½ 1 2 3 4 5 6 7 8 9 0 + ´", "Q W E R T Y U I O P Å ¨", "'",
                "A S D F G H J K L Æ Ø", "Z X C V B N M , . -", "<"),
        DVORAK("Dvorak", false, "` 1 2 3 4 5 6 7 8 9 0 [ ]", "' , . P Y F G C R L / =", "\\",
                "A O E U I D H T N S -", "; Q J K X B M W V Z", "\\"),
        COLEMAK("Colemak", false, "` 1 2 3 4 5 6 7 8 9 0 - =", "Q W F P G J L U Y ; [ ]", "\\",
                "A R S T D H N E I O '", "Z X C V B K M , . /", "\\");

        public final String display;
        public final boolean isoDefault;
        private final Map<Integer, String> map = new HashMap<>();

        LegendSet(String display, boolean isoDefault, String r1, String r2, String backslash,
                  String r3, String r4, String isoExtra) {
            this.display = display;
            this.isoDefault = isoDefault;
            if (r1 == null) {
                return;
            }
            fill(POS_R1, r1);
            fill(POS_R2, r2);
            fill(POS_R3, r3);
            fill(POS_R4, r4);
            map.put(GLFW_KEY_BACKSLASH, backslash);
            map.put(GLFW_KEY_WORLD_2, isoExtra);
            map.put(GLFW_KEY_WORLD_1, isoExtra);
        }

        private void fill(int[] positions, String legends) {
            String[] parts = legends.split(" ");
            for (int i = 0; i < positions.length && i < parts.length; i++) {
                map.put(positions[i], parts[i]);
            }
        }

        public static LegendSet parse(String s) {
            for (LegendSet set : values()) {
                if (set.name().equalsIgnoreCase(s)) {
                    return set;
                }
            }
            return AUTO;
        }
    }

    private static final Map<Integer, String> SPECIAL = new HashMap<>();
    private static final Map<Integer, String> SYSTEM_CACHE = new HashMap<>();

    static {
        SPECIAL.put(GLFW_KEY_ESCAPE, "Esc");
        SPECIAL.put(GLFW_KEY_TAB, "Tab");
        SPECIAL.put(GLFW_KEY_CAPS_LOCK, "Caps");
        SPECIAL.put(GLFW_KEY_LEFT_SHIFT, "Shift");
        SPECIAL.put(GLFW_KEY_RIGHT_SHIFT, "Shift");
        SPECIAL.put(GLFW_KEY_LEFT_CONTROL, "Ctrl");
        SPECIAL.put(GLFW_KEY_RIGHT_CONTROL, "Ctrl");
        SPECIAL.put(GLFW_KEY_LEFT_ALT, "Alt");
        SPECIAL.put(GLFW_KEY_RIGHT_ALT, "Alt");
        SPECIAL.put(GLFW_KEY_LEFT_SUPER, "Win");
        SPECIAL.put(GLFW_KEY_RIGHT_SUPER, "Win");
        SPECIAL.put(GLFW_KEY_MENU, "Menu");
        SPECIAL.put(GLFW_KEY_SPACE, "Space");
        SPECIAL.put(GLFW_KEY_ENTER, "Enter");
        SPECIAL.put(GLFW_KEY_BACKSPACE, "Bksp");
        SPECIAL.put(GLFW_KEY_INSERT, "Ins");
        SPECIAL.put(GLFW_KEY_DELETE, "Del");
        SPECIAL.put(GLFW_KEY_HOME, "Home");
        SPECIAL.put(GLFW_KEY_END, "End");
        SPECIAL.put(GLFW_KEY_PAGE_UP, "PgUp");
        SPECIAL.put(GLFW_KEY_PAGE_DOWN, "PgDn");
        SPECIAL.put(GLFW_KEY_PRINT_SCREEN, "PrtSc");
        SPECIAL.put(GLFW_KEY_SCROLL_LOCK, "ScrLk");
        SPECIAL.put(GLFW_KEY_PAUSE, "Pause");
        SPECIAL.put(GLFW_KEY_NUM_LOCK, "Num");
        SPECIAL.put(GLFW_KEY_UP, "^");
        SPECIAL.put(GLFW_KEY_DOWN, "v");
        SPECIAL.put(GLFW_KEY_LEFT, "<");
        SPECIAL.put(GLFW_KEY_RIGHT, ">");
        for (int i = 0; i <= 9; i++) SPECIAL.put(GLFW_KEY_KP_0 + i, String.valueOf(i));
        SPECIAL.put(GLFW_KEY_KP_DECIMAL, ".");
        SPECIAL.put(GLFW_KEY_KP_DIVIDE, "/");
        SPECIAL.put(GLFW_KEY_KP_MULTIPLY, "*");
        SPECIAL.put(GLFW_KEY_KP_SUBTRACT, "-");
        SPECIAL.put(GLFW_KEY_KP_ADD, "+");
        SPECIAL.put(GLFW_KEY_KP_ENTER, "Ent");
        SPECIAL.put(GLFW_KEY_KP_EQUAL, "=");
        for (int i = 0; i < 25; i++) SPECIAL.put(GLFW_KEY_F1 + i, "F" + (i + 1));
    }

    public static void clearCache() {
        SYSTEM_CACHE.clear();
    }

    /** The character the operating system's current layout prints on this key, upper-cased, or null. */
    public static String systemName(int code) {
        if (SYSTEM_CACHE.containsKey(code)) {
            return SYSTEM_CACHE.get(code);
        }
        String result = null;
        try {
            String name = GLFW.glfwGetKeyName(code, 0);
            if (name != null && !name.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                name.codePoints().forEach(cp -> sb.appendCodePoint(Character.toUpperCase(cp)));
                result = sb.toString();
            }
        } catch (Throwable ignored) {
            // GLFW not ready - fall back to static legends
        }
        SYSTEM_CACHE.put(code, result);
        return result;
    }

    public static String legendFor(KeyDef def, LegendSet set) {
        if (def.label != null && !def.label.isEmpty()) {
            return def.label;
        }
        if (def.isMouse()) {
            return "M" + (def.code + 1);
        }
        if (def.isDeco() || def.code < 0) {
            return "";
        }
        return legendForCode(def.code, set);
    }

    public static String legendForCode(int code, LegendSet set) {
        String special = SPECIAL.get(code);
        if (special != null) {
            return special;
        }
        if (set == LegendSet.AUTO) {
            String sys = systemName(code);
            if (sys != null) {
                return sys;
            }
        } else {
            String fromSet = set.map.get(code);
            if (fromSet != null) {
                return fromSet;
            }
        }
        String us = LegendSet.US.map.get(code);
        if (us != null) {
            return us;
        }
        if (code >= GLFW_KEY_A && code <= GLFW_KEY_Z) {
            return String.valueOf((char) code);
        }
        if (code >= GLFW_KEY_0 && code <= GLFW_KEY_9) {
            return String.valueOf((char) code);
        }
        return InputUtil.Type.KEYSYM.createFromCode(code).getLocalizedText().getString();
    }

    /** Short legend for any bound key: keyboard, mouse or scancode. */
    public static String shortName(InputUtil.Key key, LegendSet set) {
        if (key == null || key.getCode() < 0) {
            return "-";
        }
        if (key.getCategory() == InputUtil.Type.MOUSE) {
            return switch (key.getCode()) {
                case 0 -> "LMB";
                case 1 -> "RMB";
                case 2 -> "MMB";
                default -> "M" + (key.getCode() + 1);
            };
        }
        if (key.getCategory() == InputUtil.Type.KEYSYM) {
            return legendForCode(key.getCode(), set);
        }
        return key.getLocalizedText().getString();
    }
}
