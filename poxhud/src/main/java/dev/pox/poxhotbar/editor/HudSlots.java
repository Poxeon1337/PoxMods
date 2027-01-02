package dev.pox.poxhotbar.editor;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every movable HUD element is drawn inside a "slot": before it draws we move/scale the draw matrix,
 * and while it draws we record which area it paints (so the editor knows where it is and how big).
 * Nested slots (hearts inside the status bars) are drawn relative to the original matrix,
 * so moving the outer element does not drag the inner ones along.
 */
public final class HudSlots {
    private HudSlots() {
    }

    /** Fallback area while an element was never seen: x, y, w, h for a screen of the given size. */
    public interface Fallback {
        float[] rect(int w, int h);
    }

    public static final class Element {
        public final String id;
        public final String name;
        public final String group;
        public final boolean vanilla;
        final Fallback fallback;
        /** Area as the game/mod draws it, without our changes. */
        public float nx, ny, nw, nh;
        public boolean known;
        /** Screen size the area was measured on (0 = unknown). */
        int mw, mh;
        long lastFrame = -10;

        Element(String id, String name, String group, boolean vanilla, Fallback fallback) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.vanilla = vanilla;
            this.fallback = fallback;
        }

        /** True when it was drawn in one of the last frames. */
        public boolean visibleNow() {
            return frame - lastFrame <= 2;
        }

        /** Native area; falls back to the last saved or a typical place. */
        public float[] nativeRect(int sw, int sh) {
            if (known && (mw <= 0 || (mw == sw && mh == sh))) {
                return new float[]{nx, ny, nw, nh};
            }
            HudLayout.Seen s = HudLayout.get().seen.get(id);
            if (known) {
                // measured on another screen size (the first frames after a resolution change): where it will be
                s = new HudLayout.Seen();
                s.x = nx; s.y = ny; s.w = nw; s.h = nh; s.screenW = mw; s.screenH = mh;
            }
            if (s != null && s.screenW > 0 && s.screenH > 0) {
                // keep it where it was relative to the nearest screen edge
                float cx = s.x + s.w / 2f, cy = s.y + s.h / 2f;
                float nxp = cx < s.screenW / 3f ? s.x : cx > s.screenW * 2f / 3f ? s.x + (sw - s.screenW) : s.x + (sw - s.screenW) / 2f;
                float nyp = cy < s.screenH / 3f ? s.y : cy > s.screenH * 2f / 3f ? s.y + (sh - s.screenH) : s.y + (sh - s.screenH) / 2f;
                return new float[]{nxp, nyp, s.w, s.h};
            }
            return fallback != null ? fallback.rect(sw, sh) : null;
        }
    }

    private static final Map<String, Element> ELEMENTS = new LinkedHashMap<>();
    private static final ArrayDeque<String> STACK = new ArrayDeque<>();
    private static final Map<String, float[]> FRAME = new HashMap<>();
    /** Offset each element was drawn with in this frame (so measuring undoes exactly that). */
    private static final Map<String, float[]> USED = new HashMap<>();
    private static Matrix4f base;
    static long frame;
    /** While the editor is open hidden elements are drawn, so they can be found and shown again. */
    public static boolean editorOpen;
    /**
     * 2.14.0 (owner 2026-12-19): while the editor is open, only this element is drawn (double-click on it; double-click
     * on empty space shows all again), or only the elements of this group (the editor's mod filter). Null = all.
     */
    public static String editorFocus, editorGroup;

    /** The editor's focus or mod filter leaves this element out (never outside the editor, never a container). */
    public static boolean editorHides(String id) {
        if (!editorOpen || id == null || (editorFocus == null && editorGroup == null) || CONTAINERS.contains(id)) return false;
        if (editorFocus != null) return !id.equals(editorFocus);
        Element e = ELEMENTS.get(id);
        return e != null && !e.group.equals(editorGroup);
    }

    /**
     * An element drawn across (nearly) the whole screen: a vignette, darkening or particles of another mod. The editor
     * draws no frame for it (it covered everything) and it is picked from the list, not by clicking (2.14.0).
     */
    public static boolean screenEffect(Element e, int sw, int sh) {
        float[] n = e.nativeRect(sw, sh);
        return n != null && sw > 0 && sh > 0 && n[2] >= sw * 0.85f && n[3] >= sh * 0.85f;
    }
    /** Element selected in the editor: shown as a preview when it is not on screen (title, action bar, Tab list). */
    public static String previewing;
    private static final float HIDE = -100000f;

    static {
        vanilla("hotbar", "Hotbar", (w, h) -> r(w / 2f - 91, h - 22, 182, 22));
        vanilla("health", "Health", (w, h) -> r(w / 2f - 91, h - 39, 81, 9));
        vanilla("armor", "Armor", (w, h) -> r(w / 2f - 91, h - 49, 81, 9));
        vanilla("food", "Hunger", (w, h) -> r(w / 2f + 10, h - 39, 81, 9));
        vanilla("air", "Air bubbles", (w, h) -> r(w / 2f + 10, h - 49, 81, 9));
        vanilla("mount_health", "Mount health", (w, h) -> r(w / 2f + 10, h - 39, 81, 9));
        vanilla("experience", "Experience bar", (w, h) -> r(w / 2f - 91, h - 35, 182, 11));
        vanilla("held_item", "Item name", (w, h) -> r(w / 2f - 40, h - 59, 80, 9));
        vanilla("crosshair", "Crosshair", (w, h) -> r(w / 2f - 7, h / 2f - 7, 15, 15));
        vanilla("effects", "Status effects", (w, h) -> r(w - 51, 1, 50, 24));
        vanilla("bossbar", "Boss bars", (w, h) -> r(w / 2f - 91, 3, 182, 15));
        vanilla("scoreboard", "Scoreboard", (w, h) -> r(w - 82, h / 2f - 40, 80, 80));
        vanilla("actionbar", "Action bar", (w, h) -> r(w / 2f - 60, h - 72, 120, 9));
        vanilla("title", "Title", (w, h) -> r(w / 2f - 80, h / 2f - 34, 160, 40));
        vanilla("chat", "Chat", (w, h) -> r(2, h - 48 - 90, 320, 90));
        vanilla("playerlist", "Player list (Tab)", (w, h) -> r(w / 2f - 80, 10, 160, 50));
        vanilla("subtitles", "Subtitles", (w, h) -> r(w - 160, h - 70, 150, 40));
    }

    private static float[] r(float x, float y, float w, float h) {
        return new float[]{x, y, w, h};
    }

    private static void vanilla(String id, String name, Fallback f) {
        ELEMENTS.put(id, new Element(id, name, "Minecraft", true, f));
    }

    /** HUD drawn by another mod through Fabric's HUD event. */
    static String registerMod(String modId, String modName) {
        String id = "mod:" + modId;
        ELEMENTS.computeIfAbsent(id, k -> new Element(id, modName + " HUD", modName, false, null));
        return id;
    }

    /**
     * One of several HUD listeners of another mod ("mod:<id>/<key>"), so each can be moved and scaled on its own. The
     * place the mod's single element had before (one element for all its listeners) is taken over by every part once.
     */
    static String registerModPart(String modId, String modName, String key, String label) {
        String id = "mod:" + modId + "/" + key;
        if (!ELEMENTS.containsKey(id)) {
            ELEMENTS.put(id, new Element(id, label, modName, false, null));
            ELEMENTS.remove("mod:" + modId);
            HudLayout l = HudLayout.get();
            HudLayout.Placement old = l.placement("mod:" + modId);
            if (old != null && l.placement(id) == null) {
                // the plain move and size only: the old screen rect was the whole mod's, every part would go there
                HudLayout.Placement p = old.copy();
                p.refW = p.refH = 0;
                p.fx = p.fy = p.fw = p.fh = 0;
                l.elements.put(id, p);
                l.save();
            }
        }
        return id;
    }

    /** Mods that draw their HUD parts through the shared PoxHud (their whole-mod slot is then not used). */
    private static final java.util.Set<String> OWN_SLOTS = new java.util.HashSet<>();

    /** One named HUD part of a mod, drawn through the shared {@code PoxHud}. Id "modid:part". */
    static String registerPart(String id, String name) {
        Element el = ELEMENTS.get(id);
        if (el == null) {
            int c = id.indexOf(':');
            String mod = c > 0 ? id.substring(0, c) : id;
            OWN_SLOTS.add(mod);
            if (mod.equals("poxhotbar")) mod = "poxhud"; // old part ids (kept so saved places still match)
            String group = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(mod)
                    .map(m -> m.getMetadata().getName()).orElse(mod);
            OWN_SLOTS.add(mod);
            ELEMENTS.put(id, new Element(id, name, group, false, null));
        }
        return id;
    }

    /**
     * Cobblemon draws party, battle HUD and ride controls in one hook; moving that hook as a whole also moved (and
     * shrank) the battle HUD while its mouse-over areas stayed. So with Cobblemon installed its whole-mod element is
     * replaced by own parts (party, ride controls) and the battle HUD stays in place.
     */
    public static void registerModParts() {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("cobblemon")) return;
        cobblemonPart("party");
        cobblemonPart("ride");
        // a party placed with the old whole-mod element keeps its place
        HudLayout l = HudLayout.get();
        HudLayout.Placement old = l.placement("mod:cobblemon");
        if (old != null && l.placement("cobblemon:party") == null) {
            l.elements.put("cobblemon:party", old.copy());
            l.elements.remove("mod:cobblemon");
            l.save();
        }
    }

    public static String cobblemonPart(String part) {
        return registerPart("cobblemon:" + part, part.equals("party") ? "Cobblemon party" : "Cobblemon ride controls");
    }

    /** True when the mod draws its HUD parts as own elements. */
    static boolean hasOwnParts(String mod) {
        return OWN_SLOTS.contains(mod);
    }

    /**
     * Elements the editor offers: vanilla parts another mod draws itself (PoxHotbar's health, food, XP ...) and
     * mod hooks that never drew anything (logic-only mixins) are left out.
     */
    public static List<Element> editable() {
        List<Element> out = new ArrayList<>();
        for (Element e : elements()) {
            if (e.vanilla && replaced(e.id)) continue;
            if (!e.vanilla && !e.known && HudLayout.get().seen.get(e.id) == null) continue;
            out.add(e);
        }
        return out;
    }

    private static boolean replaced(String part) {
        try {
            return dev.pox.poxhotbar.core.PoxHud.isVanillaReplaced(part);
        } catch (Throwable t) {
            return false; // older the shared without this method
        }
    }

    /** Last known place exists (drawn this session or saved from an earlier one). */
    public static boolean placeKnown(Element e) {
        return e.known || HudLayout.get().seen.get(e.id) != null;
    }

    public static List<Element> elements() {
        // Minecraft first, then each mod's elements together; a mod's whole-HUD slot is left out once it names its parts
        List<Element> out = new ArrayList<>();
        List<String> groups = new ArrayList<>();
        for (Element e : ELEMENTS.values()) {
            if (e.vanilla) out.add(e);
            else if (!groups.contains(e.group)) groups.add(e.group);
        }
        for (String g : groups) {
            for (Element e : ELEMENTS.values()) {
                if (e.vanilla || !e.group.equals(g)) continue;
                if (e.id.startsWith("mod:") && OWN_SLOTS.contains(modOf(e.id))) continue;
                if (CONTAINERS.contains(e.id)) continue;
                out.add(e);
            }
        }
        return out;
    }

    /** "mod:<id>" or "mod:<id>/<part>" -> "<id>". */
    static String modOf(String elementId) {
        String m = elementId.substring(4);
        int slash = m.indexOf('/');
        return slash < 0 ? m : m.substring(0, slash);
    }

    public static Element element(String id) {
        return ELEMENTS.get(id);
    }

    /** The parts that listener elements ({@link #container}) were seen to draw, and the names made from them. */
    private static final Map<String, java.util.Set<String>> INSIDE = new HashMap<>();
    private static final Map<String, String> LABELS = new HashMap<>();

    /**
     * "Jade HUD" / "Delta Client: Raid Compass": the element's name for lists outside the editor. A listener that draws
     * several parts is named after them ("Delta Client: Dungeon Boss Bar, Raid").
     */
    static String label(String id) {
        return LABELS.computeIfAbsent(id, k -> {
            Element e = ELEMENTS.get(k);
            if (e == null) return k;
            if (k.indexOf('/') <= 0 && !INSIDE.containsKey(k)) return e.name;
            StringBuilder b = new StringBuilder();
            int n = 0;
            for (String c : INSIDE.getOrDefault(k, java.util.Set.of())) {
                Element p = ELEMENTS.get(c);
                if (p == null) continue;
                if (n == 3) b.append(" ...");
                if (n++ >= 3) break;
                b.append(b.length() == 0 ? "" : ", ").append(p.name);
            }
            return e.group + ": " + (b.length() == 0 ? e.name : b);
        });
    }

    /** Where the element is on the screen now (moved and scaled): x, y, w, h; null when unknown or hidden. */
    static float[] area(String id, int sw, int sh) {
        Element e = ELEMENTS.get(id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id);
        if (id.startsWith("mod:") && (e == null || !e.known)) {
            // a mod with several elements, asked for as a whole, or a listener with parts: the area around all of them
            // (starting with the place it was given in the editor: maps drawn with buffers of their own are measured badly)
            HudLayout.Placement put = HudLayout.get().placement(id);
            float[] all = null;
            if (put != null && !put.hidden && put.refW > 0 && put.fw > 1 && put.fh > 1) {
                float k = fit(put, sw, sh);
                all = new float[] {anchored(put.fx * k, put.fw * k, Math.round(put.refW * k), sw),
                        anchored(put.fy * k, put.fh * k, Math.round(put.refH * k), sh), put.fw * k, put.fh * k};
            }
            java.util.Set<String> inside = INSIDE.getOrDefault(id, java.util.Set.of());
            for (Element p : ELEMENTS.values()) {
                boolean in = id.indexOf('/') < 0 ? p.id.startsWith(id + "/") : inside.contains(p.id);
                float[] a = !in ? null : p.known ? area(p, sw, sh) : area(p.id, sw, sh);
                if (a == null) continue;
                if (all == null) all = a.clone();
                else {
                    float x2 = Math.max(all[0] + all[2], a[0] + a[2]), y2 = Math.max(all[1] + all[3], a[1] + a[3]);
                    all[0] = Math.min(all[0], a[0]);
                    all[1] = Math.min(all[1], a[1]);
                    all[2] = x2 - all[0];
                    all[3] = y2 - all[1];
                }
            }
            return all;
        }
        return e == null ? null : area(e, sw, sh);
    }

    private static float[] area(Element e, int sw, int sh) {
        if (!e.known) return null;
        float[] n = e.nativeRect(sw, sh);
        HudLayout.Placement p = HudLayout.get().placement(e.id);
        if (n == null || p == null) return n;
        if (p.hidden) return null;
        float[] o = offset(e.id, p, sw, sh);
        float s = scaleOf(o, p);
        return new float[] {o[0] + n[0] * s, o[1] + n[1] * s, n[2] * s, n[3] * s};
    }

    // ------------------------------------------------------------------ frame

    private static int lastW, lastH;

    public static void beginFrame() {
        flushAll();
        // things drawn after the last HUD frame (the chat of an open chat screen) are measured now
        commit(lastW, lastH);
        frame++;
        renderThread = Thread.currentThread();
        vertexW = 0;
        primitiveDepth = 0;
        USED.clear();
        MOD_STACK.clear();
        STACK.clear();
        modSlotOpen = false;
        base = null;
        slotStack = null;
        patchedEntry = null;
        patch = null;
        guiProjection = new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
        boundFramebuffer = -1;
        logDepth = 0; // (an input method that threw)
        BATTLE_STACK.clear();
        hoverAt = Float.NaN;
        HudCallbacks.refresh();
    }

    public static void endFrame(int screenW, int screenH) {
        flushAll();
        lastW = screenW;
        lastH = screenH;
        commit(screenW, screenH);
        STACK.clear();
        modSlotOpen = false;
        base = null;
        slotStack = null;
    }

    private static void commit(int screenW, int screenH) {
        for (Map.Entry<String, float[]> e : FRAME.entrySet()) {
            Element el = ELEMENTS.get(e.getKey());
            if (el == null) continue;
            float[] b = e.getValue();
            el.nx = b[0];
            el.ny = b[1];
            el.nw = Math.max(1, b[2] - b[0]);
            el.nh = Math.max(1, b[3] - b[1]);
            el.known = true;
            el.mw = screenW;
            el.mh = screenH;
            el.lastFrame = frame;
            HudLayout.Seen s = HudLayout.get().seen.computeIfAbsent(el.id, k -> new HudLayout.Seen());
            s.x = el.nx;
            s.y = el.ny;
            s.w = el.nw;
            s.h = el.nh;
            s.screenW = screenW;
            s.screenH = screenH;
            if ("chat".equals(el.id) && openChat()) {
                // what the open chat covers (with what chat mods draw around it: side bars, tab bars, the field):
                // the moved chat is kept so that all of it stays on the screen (see offset)
                HudLayout.Seen o = HudLayout.get().seen.computeIfAbsent(OPEN_CHAT, k -> new HudLayout.Seen());
                o.x = el.nx;
                o.y = el.ny;
                o.w = el.nw;
                o.h = el.nh;
                o.screenW = screenW;
                o.screenH = screenH;
                openMeasured = true;
            }
        }
        FRAME.clear();
    }

    // ------------------------------------------------------------------ screen size

    /**
     * Offset (x, y) to use for an element on a screen of the given size. Placed on the same size: the stored offset.
     * On another size: the element keeps its distance to the edge (or centre) it was closest to and stays inside
     * the screen, so moved HUD elements follow window and GUI-scale changes.
     */
    public static float[] offset(String id, HudLayout.Placement p, int sw, int sh) {
        if ("chat".equals(id)) {
            // owner: the chat never moves on its own (it wandered while open on small screens: its measured size
            // changes what keeps it on screen). It is worked out again only in "Move HUD" or when the placement or
            // the screen size changes.
            String key = p.x + "/" + p.y + "/" + p.scale + "/" + p.refW + "/" + sw + "x" + sh + "/" + openChat();
            boolean editing = net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof HudEditorScreen;
            if (!editing && chatFrozen != null && key.equals(chatKey)) return chatFrozen.clone();
            float[] o = chatOffset(id, p, sw, sh);
            // the open chat is kept once its size on this screen is known (first frame measures it)
            if (!openChat()) openMeasured = false;
            Element ce = ELEMENTS.get(id);
            boolean sized = ce == null || !ce.known || (ce.mw == sw && ce.mh == sh); // not yet measured after a resize
            boolean known = (!openChat() || openMeasured) && sized;
            boolean keep = !editing && known;
            chatKey = keep ? key : null;
            chatFrozen = keep ? o.clone() : null;
            return o;
        }
        // owner: a moved HUD part stays where it was put - its own size changes (a panel growing, a mod drawing more
        // for a moment) never push it around. Worked out once per placement and screen size (when its size on this
        // screen is known, so it is on screen), again only in "Move HUD".
        boolean editing = net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof HudEditorScreen;
        String key = p.x + "/" + p.y + "/" + p.scale + "/" + p.refW + "/" + p.refH + "/" + p.fx + "/" + p.fy + "/" + sw + "x" + sh;
        float[] frozen = FROZEN.get(id);
        if (!editing && frozen != null && key.equals(FROZEN_KEY.get(id))) return frozen.clone();
        float[] o = rawOffset(id, p, sw, sh);
        Element el = ELEMENTS.get(id);
        if (!editing && el != null && el.known && el.mw == sw && el.mh == sh) {
            FROZEN.put(id, o.clone());
            FROZEN_KEY.put(id, key);
        } else {
            FROZEN.remove(id);
            FROZEN_KEY.remove(id);
        }
        return o;
    }

    private static final Map<String, float[]> FROZEN = new HashMap<>();
    private static final Map<String, String> FROZEN_KEY = new HashMap<>();
    private static String chatKey;
    /** The open chat's size was measured since it opened (a stored one may be from another look). */
    private static boolean openMeasured;
    private static float[] chatFrozen;

    private static float[] chatOffset(String id, HudLayout.Placement p, int sw, int sh) {
        float[] o = rawOffset(id, p, sw, sh);
        {
            // Like vanilla, the chat ends 40 px above the screen bottom: room for the input field (and what other
            // mods put above it, e.g. tab bars) when the chat opens. A chat placed lower sits that much higher.
            float s = scaleOf(o, p);
            HudLayout.Seen open = HudLayout.get().seen.get(OPEN_CHAT);
            if (open != null && open.screenH > 0 && open.w > 0 && open.h > 0) {
                // keep the whole open chat on the screen (it is anchored to the bottom like the chat)
                float x0 = open.x * s, y0 = (open.y + sh - open.screenH) * s, w = open.w * s, h = open.h * s;
                if (w <= sw) o[0] = Math.max(-x0, Math.min(sw - w - x0, o[0]));
                if (h <= sh) o[1] = Math.min(sh - h - y0, o[1]);
                o[1] = Math.min(o[1], (float) Math.floor((sh - 40) * (1 - s)));
                if (h <= sh) o[1] = Math.max(-y0, o[1]);
            } else {
                o[1] = Math.min(o[1], (float) Math.floor((sh - 40) * (1 - s)));
            }
        }
        return o;
    }

    /** Seen key of the area the open chat covers. */
    static final String OPEN_CHAT = "chat#open";

    private static boolean openChat() {
        net.minecraft.client.gui.screen.Screen sc = net.minecraft.client.MinecraftClient.getInstance().currentScreen;
        return sc instanceof net.minecraft.client.gui.screen.ChatScreen && !(sc instanceof HudEditorScreen);
    }

    private static float[] rawOffset(String id, HudLayout.Placement p, int sw, int sh) {
        float s = p.scale <= 0 ? 1 : p.scale;
        boolean stamped = p.refW > 0 && p.refH > 0 && p.fw > 0 && p.fh > 0;
        if (stamped && p.refW == sw && p.refH == sh) {
            // Same screen as when placed: the move is exactly what the editor stored, never taken from the live
            // size. A mod that briefly draws something more (Xaero's Minimap shows a small popup next to the map on
            // some keys) must not push the whole element around (it jumped while a key was spammed / held).
            float fx = Math.max(0, Math.min(Math.max(0, sw - p.fw), p.fx));
            float fy = Math.max(0, Math.min(Math.max(0, sh - p.fh), p.fy));
            return new float[]{Math.round(p.x + fx - p.fx), Math.round(p.y + fy - p.fy), s};
        }
        Element el = ELEMENTS.get(id);
        float[] n = el == null || sw <= 0 || sh <= 0 ? null : el.nativeRect(sw, sh);
        if (n == null) {
            return new float[]{p.x, p.y, s};
        }
        // owner 2026-12-10: on a smaller screen (window or GUI scale changed) the layout shrinks as a whole, so the
        // parts keep their look and never pile up; on a bigger one they keep their size
        float k = fit(p, sw, sh);
        float w = stamped ? p.fw * k : n[2] * s, h = stamped ? p.fh * k : n[3] * s;
        float fx, fy;
        if (stamped) {
            // other screen size: keep the distance to the nearest edge (or the centre) of the (shrunk) layout
            fx = anchored(p.fx * k, p.fw * k, Math.round(p.refW * k), sw);
            fy = anchored(p.fy * k, p.fh * k, Math.round(p.refH * k), sh);
            s *= k;
        } else {
            fx = p.x + n[0] * s;
            fy = p.y + n[1] * s;
        }
        // never (partly) outside the screen, e.g. after the window got smaller
        fx = Math.max(0, Math.min(Math.max(0, sw - w), fx));
        fy = Math.max(0, Math.min(Math.max(0, sh - h), fy));
        return new float[]{Math.round(fx - n[0] * s), Math.round(fy - n[1] * s), s};
    }

    /** Shrink of an element's layout on a screen smaller than the one it was placed on (1 = none). */
    public static float fit(HudLayout.Placement p, int sw, int sh) {
        if (p.refW <= 0 || p.refH <= 0 || p.fw <= 0 || p.fh <= 0 || sw <= 0 || sh <= 0) return 1;
        return Math.min(1f, Math.min(sw / (float) p.refW, sh / (float) p.refH));
    }

    /** Effective scale of an offset (third value), else the placement's own scale. */
    public static float scaleOf(float[] o, HudLayout.Placement p) {
        if (o != null && o.length > 2 && o[2] > 0) return o[2];
        return p == null || p.scale <= 0 ? 1 : p.scale;
    }

    /** Before the editor changes an element shrunk by {@link #fit}: the shrink becomes its own scale on this screen. */
    public static void bakeFit(HudLayout.Placement p, int sw, int sh) {
        float k = fit(p, sw, sh);
        if (k >= 1) return;
        p.scale = Math.round(Math.max(0.1f, (p.scale <= 0 ? 1 : p.scale) * k) * 100f) / 100f;
    }

    private static float anchored(float pos, float size, int ref, int now) {
        float c = pos + size / 2f;
        if (c < ref / 3f) return pos;                      // left / top third: same distance to that edge
        if (c > ref * 2f / 3f) return pos + (now - ref);   // right / bottom third: same distance to that edge
        return pos + (now - ref) / 2f;                     // middle: same distance to the centre
    }

    /** Remembers screen size and on-screen place after the editor changed an element. */
    public static void stamp(String id, HudLayout.Placement p, int sw, int sh) {
        Element el = ELEMENTS.get(id);
        float[] n = el == null ? null : el.nativeRect(sw, sh);
        if (n == null) {
            p.refW = 0;
            p.refH = 0;
            return;
        }
        float s = p.scale <= 0 ? 1 : p.scale;
        p.refW = sw;
        p.refH = sh;
        p.fx = p.x + n[0] * s;
        p.fy = p.y + n[1] * s;
        p.fw = n[2] * s;
        p.fh = n[3] * s;
    }

    // ------------------------------------------------------------------ slots

    public static void begin(DrawContext ctx, String id) {
        MatrixStack ms = ctx.getMatrices();
        ms.push();
        Matrix4f pm = ms.peek().getPositionMatrix();
        PRE.push(new Matrix4f(pm));
        if (STACK.isEmpty()) {
            base = new Matrix4f(pm);
            slotStack = ms;
        } else if (base != null && !CONTAINERS.contains(STACK.peek())) {
            pm.set(base); // nested: undo the outer element's move (a container has none; its own z etc. stay)
        }
        HudLayout.Placement p = HudLayout.get().placement(id);
        float[] mv = NO_MOVE;
        if (editorHides(id)) {
            ms.translate(HIDE, HIDE, 0f); // focus / mod filter of the editor: only the chosen ones are drawn
        } else if (p != null) {
            if (p.hidden && !editorOpen) {
                ms.translate(HIDE, HIDE, 0f);
            } else {
                float[] o = offset(id, p, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
                USED.put(id, o);
                ms.translate(o[0], o[1], 0f);
                float es = scaleOf(o, p);
                ms.scale(es, es, 1f);
                mv = new float[] {o[0], o[1], es};
            }
        }
        MOVE.push(mv);
        STACK.push(id);
        updateModSlot();
    }

    /** The matrix stack the outermost open element was started on. */
    private static MatrixStack slotStack;

    /**
     * Some mods reset the matrix to identity before drawing their HUD (Xaero's Minimap does
     * {@code push(); loadIdentity(); translate(...)}), which would throw away our move. Inside another mod's element
     * the reset keeps the element's move and size, so for that mod "identity" is the moved place.
     */
    public static void afterLoadIdentity(MatrixStack ms) {
        if (!modSlotOpen || ms != slotStack || Thread.currentThread() != renderThread || offScreen()) {
            return; // (drawing into an own picture keeps its own coordinates)
        }
        String id = STACK.peek();
        HudLayout.Placement p = id == null ? null : HudLayout.get().placement(id);
        if (p == null) {
            return;
        }
        if ((p.hidden && !editorOpen) || editorHides(id)) {
            ms.translate(HIDE, HIDE, 0f);
            return;
        }
        float[] o = USED.get(id);
        if (o == null) {
            return;
        }
        if (base != null) {
            // keep what the GUI itself had applied (normally nothing) under the move
            ms.peek().getPositionMatrix().set(base);
        }
        ms.translate(o[0], o[1], 0f);
        float es = scaleOf(o, p);
        ms.scale(es, es, 1f);
        patchedEntry = ms.peek();
        patch = new Matrix4f(patchedEntry.getPositionMatrix());
    }

    /** Matrix entry where {@link #afterLoadIdentity} put our move (and that move), until the mod draws elsewhere. */
    private static MatrixStack.Entry patchedEntry;
    private static Matrix4f patch;

    /**
     * Another framebuffer is bound for drawing. Xaero's Minimap does {@code push(); loadIdentity()} and only then
     * binds its own map picture: the move added on loadIdentity is taken out again, so the map is drawn into its
     * picture as usual (the picture itself is then drawn at the moved place).
     */
    public static void framebufferBound(int framebuffer) {
        boundFramebuffer = framebuffer;
        if (patchedEntry == null || slotStack == null || Thread.currentThread() != renderThread) {
            return;
        }
        net.minecraft.client.gl.Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
        if (main == null || framebuffer == main.fbo) {
            return;
        }
        if (slotStack.peek() == patchedEntry) {
            Matrix4f pm = patchedEntry.getPositionMatrix();
            pm.mulLocal(new Matrix4f(patch).invert()); // pm = patch^-1 * pm: what the mod did after loadIdentity
        }
        patchedEntry = null;
        patch = null;
    }

    /**
     * Scissor areas are given in screen coordinates and ignore the matrix. Inside a moved element (Cobblemon clips
     * each party portrait with one) the area moves and scales with the element, else the picture is cut off.
     * Returns null when nothing changes.
     */
    public static int[] scissor(int x1, int y1, int x2, int y2) {
        String id = STACK.peek();
        if (id == null || Thread.currentThread() != renderThread) {
            return null;
        }
        HudLayout.Placement p = HudLayout.get().placement(id);
        float[] o = USED.get(id);
        if (p == null || o == null) {
            return null;
        }
        float s = scaleOf(o, p);
        return new int[]{Math.round(o[0] + x1 * s), Math.round(o[1] + y1 * s), Math.round(o[0] + x2 * s), Math.round(o[1] + y2 * s)};
    }

    public static void end(DrawContext ctx) {
        if (!STACK.isEmpty()) {
            STACK.pop();
        }
        if (!PRE.isEmpty()) PRE.pop();
        if (!MOVE.isEmpty()) MOVE.pop();
        updateModSlot();
        ctx.getMatrices().pop();
    }

    public static void wrap(DrawContext ctx, String id, Runnable body) {
        int depth = STACK.size();
        begin(ctx, id);
        try {
            body.run();
        } finally {
            // parts opened inside and not closed (the drawing threw) are closed first
            while (STACK.size() > depth + 1) end(ctx);
            end(ctx);
            if (depth == 0) PART_STACK.clear();
        }
    }

    // ------------------------------------------------------------------ parts inside another mod's HUD listener

    /** Listener elements whose parts are their own elements: listed nowhere, moved never. */
    private static final java.util.Set<String> CONTAINERS = new java.util.HashSet<>();
    private static final ArrayDeque<Boolean> PART_STACK = new ArrayDeque<>();
    private static final Map<String, String> PART_LABELS = new HashMap<>();
    private static final java.util.Set<String> MIGRATED = new java.util.HashSet<>();

    /** move (x, y, size) of each open element, empty when it is not moved (2.13.4: the mouse for hover tips) */
    private static final ArrayDeque<float[]> MOVE = new ArrayDeque<>();
    private static final float[] NO_MOVE = new float[0];

    /**
     * 2.13.4 (owner 2026-12-18: hover tips of other mods' HUD parts still at the old place): while another mod's moved
     * HUD part draws, the mouse position it reads (window px) is moved back by the part's move, so its hover checks
     * and tips match where the part is drawn. {@code axis} 0 = x, 1 = y; {@code scale} = window px per GUI px.
     */
    public static double mouseForPart(double v, int axis, double scale) {
        if (MOVE.isEmpty() || !modSlotOpen || Thread.currentThread() != renderThread) return v;
        float[] m = MOVE.peek();
        if (m.length < 3 || m[2] == 0) return v;
        return ((v / scale) - m[axis]) / m[2] * scale;
    }

    /*
     * 2.17.1 (owner 2027-01-02: hovering the moved modifiers panel of the Delta client's adventure HUD broke again):
     * Delta's build of 2027-01-01 reads the mouse once for the whole HUD, draws the tooltip after the panels and lets
     * players drag, fold and scroll the panels in the chat, all by the panel rectangles it notes. The editor's mixin
     * plugin makes those rectangles, the hover places and the tooltip anchors screen places of the moved parts, and
     * the mouse local again inside the panels.
     */
    private static final java.util.Map<String, float[]> MARKS = new java.util.HashMap<>();

    /** The open mod part's move {x, y, size}, null when none is open or it is not moved. */
    private static float[] partMoveNow() {
        if (MOVE.isEmpty() || !modSlotOpen || Thread.currentThread() != renderThread) return null;
        float[] m = MOVE.peek();
        if (m.length < 3 || m[2] == 0 || (m[0] == 0 && m[1] == 0 && m[2] == 1)) return null;
        return m;
    }

    /** A screen place (GUI px) as the open moved part sees it (-1 = no mouse stays -1). */
    public static int partLocal(int v, int axis) {
        float[] m = partMoveNow();
        return m == null || v < 0 ? v : Math.round((v - m[axis]) / m[2]);
    }

    /** A place of the open moved part on the screen. */
    public static int partScreen(int v, int axis) {
        float[] m = partMoveNow();
        return m == null ? v : Math.round(m[axis] + v * m[2]);
    }

    /** A size of the open moved part on the screen. */
    public static int partSize(int v) {
        float[] m = partMoveNow();
        return m == null ? v : Math.round(v * m[2]);
    }

    /** Notes the open part's move under a name (while a mod part draws; outside of parts nothing changes). */
    public static void markPart(String key) {
        if (!modSlotOpen || Thread.currentThread() != renderThread) return;
        float[] m = partMoveNow();
        MARKS.put(key, m == null ? null : m.clone());
    }

    /** A screen place given back in the local place of the part noted under the name (its own drag). */
    public static Integer markedLocal(Integer v, String key, int axis) {
        float[] m = v == null ? null : MARKS.get(key);
        return m == null ? v : Integer.valueOf(Math.round((v - m[axis]) / m[2]));
    }

    /** matrix of each open element before its own move (2.13.2: a part can itself hold parts) */
    private static final ArrayDeque<Matrix4f> PRE = new ArrayDeque<>();

    /**
     * Called at the start of a listener, or of a part's drawing method, that draws several parts (bytecode added by
     * the editor's mixin plugin): its element moves nothing and is not listed, its parts are elements.
     */
    public static void container(DrawContext ctx) {
        String id = STACK.peek();
        if (ctx == null || id == null || !id.startsWith("mod:")) return;
        CONTAINERS.add(id);
        USED.remove(id);
        if (!PRE.isEmpty()) ctx.getMatrices().peek().getPositionMatrix().set(PRE.peek()); // its own move undone
        if (!MOVE.isEmpty()) {
            MOVE.pop();
            MOVE.push(NO_MOVE);
        }
    }

    /** One part of such a listener: "mod:<id>/<key>", e.g. "DungeonHudRenderer" or "TutorialClientHooks.renderLetterbox". */
    public static void beginPart(DrawContext ctx, String mod, String key) {
        String top = STACK.peek();
        if (ctx == null || (top != null && !CONTAINERS.contains(top)) || hasOwnParts(mod)) {
            PART_STACK.push(false);
            return;
        }
        String name = MOD_NAMES.computeIfAbsent(mod, m -> net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer(m).map(c -> c.getMetadata().getName()).orElse(m));
        String label = PART_LABELS.computeIfAbsent(key, HudSlots::partLabel);
        String id = registerModPart(mod, name, key, label);
        // a part of a part (Excavation HUD -> its stability bar / its find card) starts at the place the whole had
        if (top != null && CONTAINERS.contains(top) && top.indexOf('/') > 0 && !MIGRATED.contains(id)) {
            MIGRATED.add(id);
            HudLayout l = HudLayout.get();
            HudLayout.Placement old = l.placement(top);
            if (old != null && l.placement(id) == null) {
                HudLayout.Placement p = old.copy();
                p.refW = p.refH = 0;
                p.fx = p.fy = p.fw = p.fh = 0;
                l.elements.put(id, p);
                l.save();
            }
        }
        if (top != null && INSIDE.computeIfAbsent(top, k -> new java.util.LinkedHashSet<>()).add(id)) LABELS.remove(top);
        begin(ctx, id);
        dev.pox.poxhotbar.core.PoxViewers.begin(ctx, id, label(id)); // 2.17.2: each panel on its own for viewers too
        PART_STACK.push(true);
    }

    public static void endPart(DrawContext ctx) {
        if (PART_STACK.isEmpty() || !PART_STACK.pop()) return;
        dev.pox.poxhotbar.core.PoxViewers.end(ctx);
        if (!STACK.isEmpty()) end(ctx);
    }

    /** "DungeonBossBarRenderer" -> "Dungeon Boss Bar", "DeltaClient.renderDialogueBox" -> "Dialogue Box". */
    static String partLabel(String key) {
        int dot = key.indexOf('.');
        if (dot >= 0) {
            // "ExcavationHud.drawStability" -> "Excavation Stability"; the main class's own ones by the method only
            String owner = key.substring(0, dot), m = HudCallbacks.handlerLabel(key.substring(dot + 1));
            for (String suf : new String[] {"Hud", "Renderer", "Overlay"})
                if (owner.endsWith(suf) && owner.length() > suf.length()) return HudCallbacks.readable(owner.substring(0, owner.length() - suf.length())) + " " + m;
            return m;
        }
        String k = key;
        for (String suf : new String[] {"Renderer", "State", "Overlay", "ClientHooks", "Hooks"}) {
            if (k.endsWith(suf) && k.length() > suf.length()) {
                k = k.substring(0, k.length() - suf.length());
                break;
            }
        }
        return HudCallbacks.readable(k);
    }

    /** Called for every primitive drawn while a slot is open. Coordinates are in the drawing's own space. */
    public static void record(DrawContext ctx, float x1, float y1, float x2, float y2) {
        if (STACK.peek() == null) {
            return;
        }
        Matrix4f m = ctx.getMatrices().peek().getPositionMatrix();
        recordScreen(x1 * m.m00() + m.m30(), y1 * m.m11() + m.m31(), x2 * m.m00() + m.m30(), y2 * m.m11() + m.m31(),
                ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
    }

    /**
     * Fills with the game's own GUI layers are visible; mods use own layers for masks and depth clearing (Xaero's
     * Minimap clears the depth of a large square around the map) - those do not count.
     */
    public static boolean guiLayer(net.minecraft.client.render.RenderLayer layer) {
        return layer == net.minecraft.client.render.RenderLayer.getGui() || layer == net.minecraft.client.render.RenderLayer.getGuiOverlay()
                || layer == net.minecraft.client.render.RenderLayer.getGuiTextHighlight()
                || layer == net.minecraft.client.render.RenderLayer.getGuiGhostRecipeOverlay();
    }

    /** A filled area: invisible fills (alpha 0, used by some mods for clearing / masks) do not count. */
    public static void recordFill(DrawContext ctx, float x1, float y1, float x2, float y2, int color) {
        if ((color >>> 24) == 0) {
            return;
        }
        record(ctx, x1, y1, x2, y2);
    }

    /** Depth of DrawContext primitives in progress: their vertices are measured by the primitive itself. */
    public static int primitiveDepth;
    private static int vertexW, vertexH;

    /** True while an element of another mod is drawing outside DrawContext's own methods (own buffers, minimaps). */
    public static boolean vertexRecording() {
        // vertices are also written by chunk-building threads: only the render thread inside a mod element counts
        return modSlotOpen && primitiveDepth == 0 && Thread.currentThread() == renderThread;
    }

    private static volatile boolean modSlotOpen;
    private static volatile Thread renderThread;

    private static void updateModSlot() {
        String top = STACK.peek();
        // other mods' elements (whole-mod hooks and the parts PoxKeyAtlas cuts out of them, e.g. Cobblemon's party)
        modSlotOpen = top != null && (top.startsWith("mod:") || top.startsWith("cobblemon:"));
    }

    /** Projection of the HUD (GUI pixels): things drawn with another one go into an off-screen picture. */
    private static Matrix4f guiProjection;

    /** Last bound draw framebuffer (-1 = none bound since the HUD frame started, i.e. the screen). */
    public static volatile int boundFramebuffer = -1;

    /** True while drawing goes into an off-screen picture (own framebuffer or own projection), not onto the HUD. */
    private static boolean offScreen() {
        if (boundFramebuffer >= 0) {
            net.minecraft.client.gl.Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
            if (main != null && boundFramebuffer != main.fbo) return true;
        }
        return guiProjection != null && !guiProjection.equals(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
    }

    /** Vertices of one own buffer since it was started, per element (committed when the buffer ends). */
    private static final class Pending {
        final String id;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

        Pending(String id) {
            this.id = id;
        }
    }

    private static final Map<Object, Pending> PENDING = new java.util.IdentityHashMap<>();

    /**
     * One vertex of an own buffer (already in screen space). Collected per buffer and only counted when the buffer
     * really covers an area: Xaero's Minimap flushes buffers with an empty rectangle at 0,0, which would otherwise
     * stretch its element to the screen's left / top edge.
     */
    public static void recordVertex(Object buffer, float x, float y) {
        String id = STACK.peek();
        if (id == null || offScreen()) {
            return;
        }
        Pending p = PENDING.get(buffer);
        if (p != null && !p.id.equals(id)) {
            flush(PENDING.remove(buffer));
            p = null;
        }
        if (p == null) {
            p = new Pending(id);
            PENDING.put(buffer, p);
        }
        p.minX = Math.min(p.minX, x);
        p.minY = Math.min(p.minY, y);
        p.maxX = Math.max(p.maxX, x);
        p.maxY = Math.max(p.maxY, y);
    }

    /** An own buffer was finished: its vertices count now (if they cover an area). */
    public static void bufferEnded(Object buffer) {
        if (!PENDING.isEmpty()) {
            Pending p = PENDING.remove(buffer);
            if (p != null) flush(p);
        }
    }

    private static void flushAll() {
        if (PENDING.isEmpty()) return;
        for (Pending p : PENDING.values()) flush(p);
        PENDING.clear();
    }

    private static void flush(Pending p) {
        if (p == null || (p.maxX - p.minX < 0.5f && p.maxY - p.minY < 0.5f)) {
            return; // a point or empty rectangle draws nothing
        }
        if (vertexW <= 0) {
            MinecraftClient mc = MinecraftClient.getInstance();
            vertexW = mc.getWindow().getScaledWidth();
            vertexH = mc.getWindow().getScaledHeight();
        }
        recordScreen(p.id, p.minX, p.minY, p.maxX, p.maxY, vertexW, vertexH);
    }

    /** Area in screen space, turned back into the element's own place (without our move). */
    private static void recordScreen(float ax, float ay, float bx, float by, int sw, int sh) {
        recordScreen(STACK.peek(), ax, ay, bx, by, sw, sh);
    }

    private static void recordScreen(String id, float ax, float ay, float bx, float by, int sw, int sh) {
        if (id == null || dev.pox.poxhotbar.core.PoxViewers.drawing()) { // (the second drawing for viewers is not measured)
            return;
        }
        // Xaero's Minimap first draws the map into its own 512x512 framebuffer with its own projection: not on screen
        if (modSlotOpen && offScreen()) {
            return;
        }
        // full-screen layers (overlays, darkening) are not part of a HUD element's size
        if (sw > 0 && sh > 0 && Math.abs(bx - ax) >= sw * 0.9f && Math.abs(by - ay) >= sh * 0.9f) {
            return;
        }
        HudLayout.Placement p = HudLayout.get().placement(id);
        float ox = 0, oy = 0, s = 1;
        if (editorHides(id)) {
            ox = HIDE;
            oy = HIDE;
        } else if (p != null) {
            if (p.hidden && !editorOpen) {
                ox = HIDE;
                oy = HIDE;
            } else {
                float[] o = USED.get(id);
                ox = o != null ? o[0] : p.x;
                oy = o != null ? o[1] : p.y;
                s = scaleOf(o, p);
            }
        }
        float bsx = 1, bsy = 1, btx = 0, bty = 0;
        if (base != null) {
            bsx = base.m00() == 0 ? 1 : base.m00();
            bsy = base.m11() == 0 ? 1 : base.m11();
            btx = base.m30();
            bty = base.m31();
        }
        ax = btx + ((ax - btx) / bsx - ox) / s * bsx;
        bx = btx + ((bx - btx) / bsx - ox) / s * bsx;
        ay = bty + ((ay - bty) / bsy - oy) / s * bsy;
        by = bty + ((by - bty) / bsy - oy) / s * bsy;
        float minX = Math.min(ax, bx), maxX = Math.max(ax, bx), minY = Math.min(ay, by), maxY = Math.max(ay, by);
        if (maxX - minX <= 0 || maxY - minY <= 0) {
            return;
        }
        float[] acc = FRAME.get(id);
        if (acc == null) {
            FRAME.put(id, new float[]{minX, minY, maxX, maxY});
        } else {
            acc[0] = Math.min(acc[0], minX);
            acc[1] = Math.min(acc[1], minY);
            acc[2] = Math.max(acc[2], maxX);
            acc[3] = Math.max(acc[3], maxY);
        }
    }

    // ------------------------------------------------------------------ chat

    /** {offsetX, offsetY, scale} of the moved chat on this screen size, or null when the chat is not moved. */
    public static float[] chatTransform(int sw, int sh) {
        if (editorHides("chat")) return new float[]{HIDE, HIDE, 1};
        HudLayout.Placement p = HudLayout.get().placement("chat");
        if (p == null || p.isDefault() || (p.hidden && !editorOpen)) return null;
        float[] o = offset("chat", p, sw, sh);
        return new float[]{o[0], o[1], scaleOf(o, p)};
    }

    // ------------------------------------------------------------------ HUDs drawn from other mods' mixins

    private static final ArrayDeque<Boolean> MOD_STACK = new ArrayDeque<>();
    private static final Map<String, String> MOD_NAMES = new HashMap<>();

    /**
     * Called (by bytecode the mixin plugin adds) right before another mod's {@code @Inject} handler in
     * {@code InGameHud} runs: everything the handler draws becomes that mod's movable element. Inside a vanilla
     * element (e.g. an overlay on the hunger bar) it simply moves with that element.
     */
    public static void beginMod(DrawContext ctx, String mod) {
        if (ctx == null || !STACK.isEmpty() || hasOwnParts(mod)) {
            MOD_STACK.push(false);
            return;
        }
        String name = MOD_NAMES.computeIfAbsent(mod, m -> net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer(m).map(c -> c.getMetadata().getName()).orElse(m));
        begin(ctx, registerMod(mod, name));
        MOD_STACK.push(true);
    }

    /**
     * 2.12.1: as {@link #beginMod(DrawContext, String)}, but a mod with several HUD pieces (handlers here plus listeners
     * of Fabric's HUD event) gets one element per handler ("mod:<id>/mixin.<handler>").
     */
    public static void beginMod(DrawContext ctx, String mod, String handler) {
        if (ctx == null || !STACK.isEmpty() || hasOwnParts(mod)) {
            MOD_STACK.push(false);
            return;
        }
        String name = MOD_NAMES.computeIfAbsent(mod, m -> net.fabricmc.loader.api.FabricLoader.getInstance()
                .getModContainer(m).map(c -> c.getMetadata().getName()).orElse(m));
        String id = HudCallbacks.pieces(mod) <= 1 ? registerMod(mod, name)
                : registerModPart(mod, name, "mixin." + handler, HudCallbacks.handlerLabel(handler));
        begin(ctx, id);
        MOD_STACK.push(true);
    }

    public static void endMod(DrawContext ctx) {
        if (!MOD_STACK.isEmpty() && MOD_STACK.pop()) {
            end(ctx);
        }
    }

    public static boolean recording() {
        return !STACK.isEmpty();
    }

    // ------------------------------------------------------------------ Cobblemon's battle HUD (2.14.0)

    /*
     * Owner 2026-12-19: the parts of Cobblemon's battle overlay (and of the Cobblemon Delta client's copy of it) are
     * Move HUD elements: each side as a group (all its tiles, in double battles too; Delta: with its nameplate, side
     * effects, party column and the info card), the battle log, the hint text, Delta's turn counter and field effects.
     * The editor's mixin plugin wraps the drawing methods ({@code EditorMixinPlugin.splitBattle}); mouse positions those
     * classes read are moved back, so hover tips, clicks and scrolling fit the moved parts (also in the battle screen).
     */
    public static final String BATTLE_OWN = "cobblemon:battle_own", BATTLE_FOE = "cobblemon:battle_foe",
            BATTLE_LOG = "cobblemon:battle_log", BATTLE_HINT = "cobblemon:battle_hint",
            BATTLE_TURN = "cobblemon:battle_turn", BATTLE_FIELD = "cobblemon:battle_field";
    private static final ArrayDeque<Boolean> BATTLE_STACK = new ArrayDeque<>();
    /** x of the portrait a hover check (outside the tiles' drawing) asks about: picks the side's move, NaN = none */
    private static float hoverAt = Float.NaN;

    public static String battleName(String id) {
        return switch (id) {
            case BATTLE_OWN -> "Battle: your Pokemon";
            case BATTLE_FOE -> "Battle: opponent";
            case BATTLE_LOG -> "Battle: messages";
            case BATTLE_HINT -> "Battle: hint text";
            case BATTLE_TURN -> "Battle: turn counter";
            case BATTLE_FIELD -> "Battle: field effects";
            default -> id;
        };
    }

    /** The battle elements, registered (listed in the editor once drawn or shown as a sample). */
    public static String battleElement(String id) {
        if (!ELEMENTS.containsKey(id)) registerPart(id, battleName(id));
        return id;
    }

    /** Start of a tile ({@code left} = the player's side). */
    public static void battleSide(DrawContext ctx, boolean own) {
        battleBegin(ctx, own ? BATTLE_OWN : BATTLE_FOE);
    }

    /** Start of a side's nameplate, side effects, party column, info card ({@code reversed} = the opponent's side). */
    public static void battleSideRev(DrawContext ctx, boolean reversed) {
        battleBegin(ctx, reversed ? BATTLE_FOE : BATTLE_OWN);
    }

    /** Start of the log, the hint text, the turn counter or the field effects ("battle_log" ...). */
    public static void battlePart(DrawContext ctx, String part) {
        battleBegin(ctx, "cobblemon:" + part);
    }

    private static void battleBegin(DrawContext ctx, String id) {
        if (ctx == null || !STACK.isEmpty()) {
            // inside another element (the same side, e.g. a tile drawing its party column): moves with it
            BATTLE_STACK.push(false);
            return;
        }
        if (renderThread == null) renderThread = Thread.currentThread();
        begin(ctx, battleElement(id));
        dev.pox.poxhotbar.core.PoxViewers.begin(ctx, id, battleName(id)); // 2.17.2: a part viewers see or not, like all others
        BATTLE_STACK.push(true);
    }

    public static void battleEnd(DrawContext ctx) {
        if (BATTLE_STACK.isEmpty() || !BATTLE_STACK.pop()) return;
        dev.pox.poxhotbar.core.PoxViewers.end(ctx);
        if (!STACK.isEmpty()) end(ctx);
    }

    /** Move {x, y, size} of an element on this screen (null = not moved), for input outside the drawing. */
    public static float[] moveOf(String id) {
        HudLayout.Placement p = HudLayout.get().placement(id);
        if (p == null) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
        if (p.hidden && !editorOpen) return new float[]{HIDE, HIDE, 1};
        float[] o = USED.get(id);
        if (o == null) o = offset(id, p, sw, sh);
        return new float[]{o[0], o[1], scaleOf(o, p)};
    }

    /**
     * A mouse position (GUI px, as int field of the battle overlay) read while a moved battle part draws, moved back
     * by its move. A portrait hover check outside the drawing ({@link #battleHoverAt}) uses the move of the side the
     * portrait is on. {@code axis} 0 = x, 1 = y.
     */
    public static int battleMouse(int v, int axis) {
        float[] m = null;
        if (!MOVE.isEmpty() && STACK.peek() != null && STACK.peek().startsWith("cobblemon:battle")) {
            m = MOVE.peek();
        } else if (!Float.isNaN(hoverAt) && STACK.isEmpty()) {
            int sw = MinecraftClient.getInstance().getWindow().getScaledWidth();
            m = moveOf(hoverAt < sw / 2f ? BATTLE_OWN : BATTLE_FOE);
        }
        if (m == null || m.length < 3 || m[2] == 0) return v;
        return Math.round((v - m[axis]) / m[2]);
    }

    public static void battleHoverAt(float portraitX) {
        hoverAt = portraitX;
    }

    public static void battleHoverDone() {
        hoverAt = Float.NaN;
    }

    /** Depth of the battle log's input methods (its list code calls the others with the moved-back position). */
    private static int logDepth;

    public static void battleLogEnter() {
        logDepth++;
    }

    public static void battleLogExit() {
        if (logDepth > 0) logDepth--;
    }

    /** The battle log's mouse input (screen, GUI px) moved back by the log's move, at the outermost input call. */
    public static double battleLogMouse(double v, int axis) {
        if (logDepth > 0 || !STACK.isEmpty()) return v; // already moved back / inside a drawing
        float[] m = moveOf(BATTLE_LOG);
        if (m == null || m[2] == 0) return v;
        return (v - m[axis]) / m[2];
    }

    /** As {@link #battleMouse} for the int mouse position handed to the battle log's drawing. */
    public static int battleLogMouseI(int v, int axis) {
        return battleMouse(v, axis);
    }

    /*
     * 2.16.1 (owner 2026-12-30): Delta's build of 2026-12-30 draws the info card of a hovered party member after all
     * columns (so it lies over the other side's column), outside the side's drawing: the column remembers its side
     * when it asks for the card, the card is drawn moved with that side.
     */
    private static String keptSide;

    /** The current battle side (or nothing), remembered when a party column asks for its info card. */
    public static void battleKeep() {
        String top = STACK.isEmpty() ? null : STACK.peek();
        keptSide = top != null && top.startsWith("cobblemon:battle") ? top : null;
    }

    /** Start of the info card drawn after the columns: moved with the side remembered by {@link #battleKeep}. */
    public static void battleKept(DrawContext ctx) {
        String id = keptSide;
        if (id == null) {
            BATTLE_STACK.push(false);
            return;
        }
        battleBegin(ctx, id);
    }

    /** Move {x, y, size} of the battle part drawing now, null if none or not moved. */
    private static float[] battleMove() {
        if (MOVE.isEmpty() || STACK.peek() == null || !STACK.peek().startsWith("cobblemon:battle")) return null;
        float[] m = MOVE.peek();
        return m.length >= 3 && m[2] != 0 ? m : null;
    }

    /** The screen height a moved battle part sees (keeps Delta's info card on the screen where it is shown). */
    public static int battleScreenH(int h) {
        float[] m = battleMove();
        return m == null ? h : (int) Math.floor((h - m[1]) / m[2]);
    }

    /** A click area value (x, y or size: {@code axis} 0, 1, 2) stored where the moved battle part shows it. */
    public static float battleAt(float v, int axis) {
        float[] m = battleMove();
        if (m == null) return v;
        return axis == 2 ? v * m[2] : m[axis] + v * m[2];
    }

    /**
     * Delta's party columns remember their area for clicks and drags ({@code columnHitboxes.put(uuid, {x, y, w, h})});
     * the area is stored where it is shown (moved with its side), since the clicks come in screen coordinates.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object battleBox(java.util.Map map, Object key, Object value) {
        if (value instanceof float[] b && b.length == 4 && !MOVE.isEmpty() && STACK.peek() != null
                && STACK.peek().startsWith("cobblemon:battle")) {
            float[] m = MOVE.peek();
            if (m.length >= 3 && m[2] != 0) {
                value = new float[]{m[0] + b[0] * m[2], m[1] + b[1] * m[2], b[2] * m[2], b[3] * m[2]};
            }
        }
        return map.put(key, value);
    }
}
