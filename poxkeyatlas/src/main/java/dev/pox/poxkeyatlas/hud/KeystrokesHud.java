package dev.pox.poxkeyatlas.hud;

import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import dev.pox.poxkeyatlas.binding.Combos;
import dev.pox.poxkeyatlas.layout.KeyLegends;
import dev.pox.poxkeyatlas.ui.Theme;
import dev.pox.poxkeyatlas.ui.Ui;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Util;
import dev.pox.poxkeyatlas.core.PoxHud;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keystrokes HUD: shows which keys are pressed right now (movement keys, jump / sneak / sprint, mouse buttons with
 * clicks per second) and a short list of the keys pressed last, with the action bound to them.
 * Drawn through the shared PoxHud as "poxkeyatlas:keystrokes", so it is moved and sized in "Move HUD".
 */
public final class KeystrokesHud {
    private static final int K = 22, GAP = 2;
    private static final int GRID_W = 3 * K + 2 * GAP;
    private static final int ROW_H = 13;
    private static final int MOD_LSHIFT = 340, MOD_LCTRL = 341, MOD_LALT = 342, MOD_RSHIFT = 344, MOD_RCTRL = 345, MOD_RALT = 346;

    private record Entry(String keys, String action, long[] time, int[] count) {
    }

    private static final ArrayDeque<Entry> HISTORY = new ArrayDeque<>();
    private static final ArrayDeque<Long> LEFT_CLICKS = new ArrayDeque<>();
    private static final ArrayDeque<Long> RIGHT_CLICKS = new ArrayDeque<>();
    /** Keys that are still held since their press: a held key (key repeat) is not listed again. */
    private static final Map<Long, InputUtil.Key> HELD = new HashMap<>();
    private static final Map<String, Float> GLOW = new HashMap<>();
    /**
     * 1.8.2: keys that are part of a hidden key combination (e.g. the first key of a two-key binding an add-on hides):
     * shown only after they were released without the hidden combination being completed.
     */
    private record Pending(InputUtil.Key key, long time) {
    }

    private static final Map<Long, Pending> PENDING = new HashMap<>();
    private static long lastFrame;

    private KeystrokesHud() {
    }

    // ------------------------------------------------------------------ input

    /** Every key press in the game (keyboard and mouse), from the key binding hook. */
    public static void onPress(InputUtil.Key key) {
        PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
        if (!cfg.keystrokes || key == null) return;
        long now = Util.getMeasuringTimeMs();
        if (key.getCategory() == InputUtil.Type.MOUSE) {
            if (key.getCode() == 0) LEFT_CLICKS.add(now);
            if (key.getCode() == 1) RIGHT_CLICKS.add(now);
        }
        HELD.values().removeIf(k -> !Combos.isDown(k));
        long id = dev.pox.poxkeyatlas.binding.BindingIndex.keyId(key);
        if (HELD.putIfAbsent(id, key) != null) return; // key repeat while held
        if ("KEYS".equals(cfg.keystrokesMode)) return;
        if (partOfHiddenCombo(key)) {
            PENDING.put(id, new Pending(key, now));
            return;
        }
        addHistory(key, now, cfg);
    }

    private static boolean hidden(KeyBinding kb) {
        return dev.pox.poxkeyatlas.binding.BindingIndex.leftOut(kb, null) || dev.pox.poxkeyatlas.api.PoxKeyAtlasApi.isHiddenFromKeystrokes(kb);
    }

    /** Is this key one of the extra keys of a hidden binding's combination? */
    private static boolean partOfHiddenCombo(InputUtil.Key key) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options == null) return false;
        long id = dev.pox.poxkeyatlas.binding.BindingIndex.keyId(key);
        for (KeyBinding kb : mc.options.allKeys) {
            if (!Combos.has(kb) || !hidden(kb)) continue;
            for (InputUtil.Key m : Combos.get(kb)) if (dev.pox.poxkeyatlas.binding.BindingIndex.keyId(m) == id) return true;
        }
        return false;
    }

    /** Held-back keys whose hidden combination was not completed: listed after they were released. */
    private static void flushPending(PoxKeyAtlasConfig cfg) {
        if (PENDING.isEmpty()) return;
        var it = PENDING.values().iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (Combos.isDown(p.key())) continue;
            it.remove();
            addHistory(p.key(), p.time(), cfg);
        }
    }

    private static boolean isModifier(int code) {
        return code == MOD_LSHIFT || code == MOD_RSHIFT || code == MOD_LCTRL || code == MOD_RCTRL
                || code == MOD_LALT || code == MOD_RALT;
    }

    private static void addHistory(InputUtil.Key key, long now, PoxKeyAtlasConfig cfg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        List<KeyBinding> bound = boundTo(key);
        // 1.7.0: bindings an add-on leaves out (PoxKeyAtlasApi.leaveOut) are not shown
        for (KeyBinding kb : bound)
            if (hidden(kb)) {
                // its other keys of the combination are not shown either
                for (InputUtil.Key m : Combos.get(kb)) PENDING.remove(dev.pox.poxkeyatlas.binding.BindingIndex.keyId(m));
                return;
            }
        // with the key grid on screen, movement / jump / mouse keys would only repeat what the grid shows
        if ("BOTH".equals(cfg.keystrokesMode)) {
            for (KeyBinding kb : bound) {
                if (gridKeys(mc.options).contains(kb)) return;
            }
        }
        StringBuilder keys = new StringBuilder();
        boolean keyboard = key.getCategory() == InputUtil.Type.KEYSYM;
        if (!(keyboard && isModifier(key.getCode()))) {
            if (down(MOD_LCTRL) || down(MOD_RCTRL)) keys.append("Ctrl + ");
            if (down(MOD_LSHIFT) || down(MOD_RSHIFT)) keys.append("Shift + ");
            if (down(MOD_LALT) || down(MOD_RALT)) keys.append("Alt + ");
        }
        keys.append(KeyLegends.shortName(key, KeyLegends.LegendSet.AUTO));
        String action = "";
        if (!bound.isEmpty()) {
            action = I18n.translate(bound.get(0).getTranslationKey());
            if (bound.size() > 1) action += "  +" + (bound.size() - 1);
        }
        Entry last = HISTORY.peekLast();
        if (last != null && last.keys.equals(keys.toString()) && now - last.time[0] < 1500) {
            last.time[0] = now;
            last.count[0]++;
            return;
        }
        HISTORY.add(new Entry(keys.toString(), action, new long[]{now}, new int[]{1}));
        while (HISTORY.size() > 12) HISTORY.removeFirst();
    }

    private static boolean down(int code) {
        return Combos.isDown(InputUtil.Type.KEYSYM.createFromCode(code));
    }

    private static List<KeyBinding> boundTo(InputUtil.Key key) {
        List<KeyBinding> out = new ArrayList<>();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options == null) return out;
        long id = dev.pox.poxkeyatlas.binding.BindingIndex.keyId(key);
        for (KeyBinding kb : mc.options.allKeys) {
            InputUtil.Key b = KeyBindingHelper.getBoundKeyOf(kb);
            if (b != null && dev.pox.poxkeyatlas.binding.BindingIndex.keyId(b) == id) out.add(kb);
        }
        return out;
    }

    private static List<KeyBinding> gridKeys(GameOptions o) {
        return List.of(o.forwardKey, o.leftKey, o.backKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey,
                o.attackKey, o.useKey);
    }

    // ------------------------------------------------------------------ drawing

    public static void render(DrawContext ctx) {
        PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!cfg.keystrokes || mc.player == null || mc.options == null) return;
        // F1 hides the whole HUD (Fabric's HUD event still runs then); the editor still shows it to place it
        if (mc.options.hudHidden && !PoxHud.isEditorOpen()) return;
        PoxHud.draw(ctx, "poxkeyatlas:keystrokes", "Keystrokes", () -> draw(ctx, mc, cfg));
    }

    private static void draw(DrawContext ctx, MinecraftClient mc, PoxKeyAtlasConfig cfg) {
        long now = Util.getMeasuringTimeMs();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        HELD.values().removeIf(k -> !Combos.isDown(k));
        flushPending(cfg);
        while (!LEFT_CLICKS.isEmpty() && now - LEFT_CLICKS.peekFirst() > 1000) LEFT_CLICKS.removeFirst();
        while (!RIGHT_CLICKS.isEmpty() && now - RIGHT_CLICKS.peekFirst() > 1000) RIGHT_CLICKS.removeFirst();

        TextRenderer tr = mc.textRenderer;
        GameOptions o = mc.options;
        int x = 6, y = Math.max(6, ctx.getScaledWindowHeight() / 2 - 60);
        boolean grid = !"HISTORY".equals(cfg.keystrokesMode);

        if (grid) {
            key(ctx, tr, cfg, dt, o.forwardKey, x + K + GAP, y, K, K, null);
            y += K + GAP;
            key(ctx, tr, cfg, dt, o.leftKey, x, y, K, K, null);
            key(ctx, tr, cfg, dt, o.backKey, x + K + GAP, y, K, K, null);
            key(ctx, tr, cfg, dt, o.rightKey, x + 2 * (K + GAP), y, K, K, null);
            y += K + GAP;
            if (cfg.keystrokesMouse) {
                int mw = (GRID_W - GAP) / 2, mh = cfg.keystrokesCps ? 24 : K;
                key(ctx, tr, cfg, dt, o.attackKey, x, y, mw, mh, cfg.keystrokesCps ? LEFT_CLICKS.size() + " CPS" : null);
                key(ctx, tr, cfg, dt, o.useKey, x + mw + GAP, y, GRID_W - mw - GAP, mh,
                        cfg.keystrokesCps ? RIGHT_CLICKS.size() + " CPS" : null);
                y += mh + GAP;
            }
            if (cfg.keystrokesExtraRow) {
                key(ctx, tr, cfg, dt, o.jumpKey, x, y, GRID_W, 13, null);
                y += 13 + GAP;
                int hw = (GRID_W - GAP) / 2;
                key(ctx, tr, cfg, dt, o.sneakKey, x, y, hw, 13, null);
                key(ctx, tr, cfg, dt, o.sprintKey, x + hw + GAP, y, GRID_W - hw - GAP, 13, null);
                y += 13 + GAP;
            }
            y += 2;
        }

        if (!"KEYS".equals(cfg.keystrokesMode)) {
            history(ctx, tr, cfg, now, x, y);
        }
    }

    private static void key(DrawContext ctx, TextRenderer tr, PoxKeyAtlasConfig cfg, float dt, KeyBinding kb,
                            int x, int y, int w, int h, String second) {
        InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(kb);
        // physical keys only count in the game itself: typing in chat or a menu must not light up W A S D
        boolean inGame = MinecraftClient.getInstance().currentScreen == null;
        boolean pressed = kb.isPressed() || (inGame && bound != null && bound.getCode() >= 0 && Combos.isDown(bound));
        String id = kb.getTranslationKey();
        float glow = GLOW.getOrDefault(id, 0f);
        if (!cfg.animations) {
            glow = pressed ? 1f : 0f;
        } else {
            glow = pressed ? 1f : Math.max(0f, glow - dt / 0.15f); // short fade after release
        }
        GLOW.put(id, glow);

        float a = cfg.keystrokesOpacity;
        int fill = Theme.mix(Theme.PANEL, Theme.ACCENT, glow);
        int border = Theme.mix(Theme.PANEL_BORDER, Theme.darken(Theme.ACCENT, 0.3f), glow);
        Ui.cutRect(ctx, x, y, w, h, Theme.argb(Math.max(a, glow), border));
        Ui.rect(ctx, x + 1, y + 1, w - 2, h - 2, Theme.argb(Math.max(a, glow * 0.95f), fill));
        int text = Theme.opaque(Theme.mix(Theme.TEXT, 0xFFFFFF, glow));
        String legend = bound == null ? "-" : KeyLegends.shortName(bound, KeyLegends.LegendSet.AUTO);
        if (kb == MinecraftClient.getInstance().options.jumpKey) {
            // a space bar: a short line instead of the word when the key is space
            if (bound != null && bound.getCode() == 32) {
                Ui.rect(ctx, x + w / 2 - 12, y + h / 2 - 1, 24, 2, text);
                return;
            }
        }
        legend = Ui.trim(tr, legend, w - 4);
        if (second == null) {
            Ui.textCentered(ctx, tr, legend, x + w / 2f, y + h / 2f + 0.5f, 1f, text);
        } else {
            Ui.textCentered(ctx, tr, legend, x + w / 2f, y + 7.5f, 1f, text);
            Ui.textCentered(ctx, tr, Ui.trim(tr, second, w - 2), x + w / 2f, y + 17.5f, 1f,
                    Theme.opaque(Theme.mix(Theme.TEXT_DIM, 0xFFFFFF, glow)));
        }
    }

    private static void history(DrawContext ctx, TextRenderer tr, PoxKeyAtlasConfig cfg, long now, int x, int y) {
        long life = Math.round(cfg.keystrokesFade * 1000);
        HISTORY.removeIf(e -> now - e.time[0] > life);
        List<Entry> shown = new ArrayList<>(HISTORY);
        boolean sample = shown.isEmpty() && PoxHud.isEditorOpen(); // placeholder so it can be placed
        if (sample) {
            // something to grab and place while the HUD editor is open
            shown.add(new Entry("Ctrl + Q", "Drop Stack", new long[]{now}, new int[]{1}));
            shown.add(new Entry("E", "Open/Close Inventory", new long[]{now}, new int[]{1}));
            shown.add(new Entry("LMB", "Attack/Destroy", new long[]{now}, new int[]{3}));
        }
        int max = Math.max(1, Math.round(cfg.keystrokesHistory));
        int from = Math.max(0, shown.size() - max);
        for (int i = shown.size() - 1; i >= from; i--) { // newest on top
            Entry e = shown.get(i);
            float age = sample ? 0 : (now - e.time[0]) / (float) life;
            float alpha = age < 0.75f ? 1f : Math.max(0f, 1f - (age - 0.75f) / 0.25f);
            if (alpha <= 0.02f) continue;
            String keys = e.keys + (e.count[0] > 1 ? "  x" + e.count[0] : "");
            int kw = tr.getWidth(keys) + 8;
            Ui.cutRect(ctx, x, y, kw, ROW_H - 1, Theme.argb(alpha * Math.max(cfg.keystrokesOpacity, 0.6f), Theme.PANEL_BORDER));
            Ui.rect(ctx, x + 1, y + 1, kw - 2, ROW_H - 3, Theme.argb(alpha * cfg.keystrokesOpacity, Theme.PANEL_LIGHT));
            ctx.drawText(tr, keys, x + 4, y + 2, Theme.argb(alpha, i == shown.size() - 1 ? 0xFFFFFF : Theme.TEXT), false);
            if (cfg.keystrokesNames && !e.action.isEmpty()) {
                ctx.drawText(tr, Ui.trim(tr, e.action, 140), x + kw + 4, y + 2, Theme.argb(alpha, Theme.TEXT_DIM), true);
            }
            y += ROW_H;
        }
    }
}
