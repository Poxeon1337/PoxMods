package dev.pox.poxkeyatlas.binding;

import dev.pox.poxkeyatlas.api.PoxKeyAtlasApi;
import dev.pox.poxkeyatlas.mixin.KeyBindingAccessor;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes key presses when key combinations are involved. Vanilla lets only one binding react per key;
 * when a key carries combinations we decide ourselves:
 * the bindings whose extra keys are all held win, and the most specific combination wins over simpler ones
 * (Alt + B beats B). Keys without combinations are left entirely to vanilla.
 */
public final class KeyDispatch {
    private KeyDispatch() {
    }

    private static List<KeyBinding> bindingsOn(InputUtil.Key key) {
        List<KeyBinding> out = new ArrayList<>();
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null) {
            return out;
        }
        long id = BindingIndex.keyId(key);
        for (KeyBinding kb : client.options.allKeys) {
            InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(kb);
            if (bound != null && BindingIndex.keyId(bound) == id) {
                out.add(kb);
            }
        }
        return out;
    }

    /**
     * Key went down. count = true for the "was pressed" counter (onKeyPressed), false for the held state.
     * Returns true when vanilla handling must be skipped.
     */
    public static boolean press(InputUtil.Key key, boolean count) {
        if (key == null || key.getCode() == InputUtil.UNKNOWN_KEY.getCode()) {
            return false;
        }
        if (count) {
            PoxKeyAtlasApi.firePress(key);
            dev.pox.poxkeyatlas.hud.KeystrokesHud.onPress(key);
        }
        pressedAsExtraKey(key, count);
        List<KeyBinding> list = bindingsOn(key);
        boolean anyCombo = false;
        for (KeyBinding kb : list) {
            if (Combos.has(kb)) {
                anyCombo = true;
                break;
            }
        }
        if (!anyCombo) {
            return false;
        }
        int best = -1;
        for (KeyBinding kb : list) {
            List<InputUtil.Key> mods = Combos.get(kb);
            if (Combos.allDown(mods)) {
                best = Math.max(best, mods.size());
            }
        }
        if (best < 0) {
            return true; // only combinations live here and their extra keys are not held
        }
        for (KeyBinding kb : list) {
            List<InputUtil.Key> mods = Combos.get(kb);
            if (mods.size() == best && Combos.allDown(mods)) {
                if (count) {
                    KeyBindingAccessor acc = (KeyBindingAccessor) kb;
                    acc.poxkeyatlas$setTimesPressed(acc.poxkeyatlas$getTimesPressed() + 1);
                } else {
                    kb.setPressed(true);
                }
            }
        }
        return true;
    }

    /**
     * Order does not matter: when the key just pressed is one of a combination's extra keys and the
     * main key (plus any other extra keys) is already held, the combination fires now.
     */
    private static void pressedAsExtraKey(InputUtil.Key key, boolean count) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null) {
            return;
        }
        long id = BindingIndex.keyId(key);
        for (KeyBinding kb : client.options.allKeys) {
            List<InputUtil.Key> mods = Combos.get(kb);
            if (mods.isEmpty()) continue;
            boolean isExtra = false;
            for (InputUtil.Key m : mods) {
                if (BindingIndex.keyId(m) == id) {
                    isExtra = true;
                    break;
                }
            }
            if (!isExtra) continue;
            InputUtil.Key main = KeyBindingHelper.getBoundKeyOf(kb);
            if (main == null || !Combos.isDown(main) || !Combos.allDown(mods)) continue;
            if (count) {
                KeyBindingAccessor acc = (KeyBindingAccessor) kb;
                acc.poxkeyatlas$setTimesPressed(acc.poxkeyatlas$getTimesPressed() + 1);
            } else {
                kb.setPressed(true);
            }
        }
    }

    /** Key went up: release every binding on it. */
    public static boolean release(InputUtil.Key key) {
        if (key == null) {
            return false;
        }
        // letting go of an extra key ends the combination too
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            long id = BindingIndex.keyId(key);
            for (KeyBinding kb : client.options.allKeys) {
                for (InputUtil.Key m : Combos.get(kb)) {
                    if (BindingIndex.keyId(m) == id) {
                        kb.setPressed(false);
                        break;
                    }
                }
            }
        }
        List<KeyBinding> list = bindingsOn(key);
        boolean anyCombo = false;
        for (KeyBinding kb : list) {
            if (Combos.has(kb)) {
                anyCombo = true;
                break;
            }
        }
        if (!anyCombo) {
            return false;
        }
        for (KeyBinding kb : list) {
            kb.setPressed(false);
        }
        return true;
    }

    /** After vanilla re-reads held keys (e.g. closing a screen): combinations need their extra keys too. */
    public static void afterPressedStatesUpdated() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null) {
            return;
        }
        for (KeyBinding kb : client.options.allKeys) {
            if (kb.isPressed() && Combos.has(kb) && !Combos.allDown(Combos.get(kb))) {
                kb.setPressed(false);
            }
        }
    }

    /** Simulates one tap of a binding (used by add-ons). */
    public static void tap(KeyBinding kb) {
        KeyBindingAccessor acc = (KeyBindingAccessor) kb;
        acc.poxkeyatlas$setTimesPressed(acc.poxkeyatlas$getTimesPressed() + 1);
    }
}
