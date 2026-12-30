package dev.pox.poxhotbar.editor;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

import java.lang.reflect.Field;
import java.util.function.Function;

/**
 * Other mods draw their HUD through Fabric's HudRenderCallback. We put each listener into its own
 * slot (one per mod), so it can be moved like a vanilla element. The registered listeners are not
 * changed; only the event's invoker is rebuilt from wrapped copies whenever the listener list changes.
 */
final class HudCallbacks {
    private static Field handlersField, factoryField, invokerField;
    private static Object lastHandlers;
    private static boolean broken, lastOnTop;

    private HudCallbacks() {
    }

    private record Wrapped(HudRenderCallback delegate, String slot, String mod) implements HudRenderCallback {
        @Override
        public void onHudRender(DrawContext ctx, RenderTickCounter tick) {
            // mods that name their HUD parts through the shared PoxHud are moved part by part, not as one block
            if (HudSlots.hasOwnParts(mod)) delegate.onHudRender(ctx, tick);
            else HudSlots.wrap(ctx, slot, () -> dev.pox.poxhotbar.core.PoxViewers.part(ctx, slot, HudSlots.label(slot), () -> delegate.onHudRender(ctx, tick)));
        }
    }

    /** Bench / fallback: {@code -Dpoxhud.onehudpermod=true} keeps one element per mod as before 2.12.1. */
    private static final boolean OFF_SPLIT = Boolean.getBoolean("poxhud.onehudpermod");

    private static final java.util.Map<String, Integer> LISTENERS = new java.util.concurrent.ConcurrentHashMap<>();

    private static int mixinPieces(String mod) {
        java.util.Set<String> h = EditorMixinPlugin.HANDLERS.get(mod);
        return h == null ? 0 : h.size();
    }

    /** HUD pieces of a mod: its listeners of Fabric's HUD event and its handlers in InGameHud (1 when split is off). */
    static int pieces(String mod) {
        if (OFF_SPLIT) return 1;
        refresh();
        return LISTENERS.getOrDefault(mod, 0) + mixinPieces(mod);
    }

    /** "renderRaidCompass" / "onRenderHotbar" -> "Raid Compass" / "Hotbar". */
    static String handlerLabel(String handler) {
        String h = handler;
        for (String pre : new String[] {"onRender", "render", "onDraw", "draw", "on"}) {
            if (h.startsWith(pre) && h.length() > pre.length() && Character.isUpperCase(h.charAt(pre.length()))) {
                h = h.substring(pre.length());
                break;
            }
        }
        h = h.isEmpty() ? handler : Character.toUpperCase(h.charAt(0)) + h.substring(1);
        return readable(h);
    }

    /** Simple name of the class that holds the listener (for a lambda or method reference: the class it was written in). */
    static String hostName(Class<?> c) {
        String n = c.getName();
        int lambda = n.indexOf("$$Lambda");
        if (lambda > 0) n = n.substring(0, lambda);
        n = n.substring(n.lastIndexOf('.') + 1);
        int inner = n.lastIndexOf('$');
        if (inner >= 0 && inner < n.length() - 1 && !Character.isDigit(n.charAt(inner + 1))) n = n.substring(inner + 1);
        else if (inner > 0) n = n.substring(0, n.indexOf('$'));
        return n.isEmpty() ? "HUD" : n;
    }

    /** "RaidCompassHud" -> "Raid Compass HUD". */
    static String readable(String cls) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cls.length(); i++) {
            char ch = cls.charAt(i);
            if (i > 0 && Character.isUpperCase(ch) && (Character.isLowerCase(cls.charAt(i - 1))
                    || i + 1 < cls.length() && Character.isLowerCase(cls.charAt(i + 1)) && Character.isUpperCase(cls.charAt(i - 1))))
                b.append(' ');
            b.append(ch);
        }
        return b.toString().replace("Hud", "HUD");
    }

    private static Field find(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                // look in the superclass
            }
        }
        throw new NoSuchFieldException(name);
    }

    /**
     * 2.14.0: Cobblemon's HUD on top (setting "Cobblemon above other HUD"): PoxHud's Cobblemon layer (party tiles and
     * Cobblemon's own HUD hook) and the HUD listeners of Cobblemon and its Delta client run after all others; the
     * order among the rest stays as it was.
     */
    private static HudRenderCallback[] cobblemonLast(HudRenderCallback[] in, String[] mods) {
        HudRenderCallback[] out = new HudRenderCallback[in.length];
        int n = 0;
        for (int i = 0; i < in.length; i++) {
            if (!(in[i] == dev.pox.poxhotbar.party.CobbleLayer.INSTANCE || isCobblemon(mods[i]))) out[n++] = in[i];
        }
        for (int i = 0; i < in.length; i++) {
            if (in[i] == dev.pox.poxhotbar.party.CobbleLayer.INSTANCE) out[n++] = in[i];
        }
        for (int i = 0; i < in.length; i++) {
            if (in[i] != dev.pox.poxhotbar.party.CobbleLayer.INSTANCE && isCobblemon(mods[i])) out[n++] = in[i];
        }
        return out;
    }

    static boolean isCobblemon(String mod) {
        return mod != null && (mod.equals("cobblemon") || mod.equals("deltaclient"));
    }

    @SuppressWarnings("unchecked")
    static void refresh() {
        if (broken) {
            return;
        }
        try {
            Event<HudRenderCallback> event = HudRenderCallback.EVENT;
            if (handlersField == null) {
                handlersField = find(event.getClass(), "handlers");
                factoryField = find(event.getClass(), "invokerFactory");
                invokerField = find(Event.class, "invoker");
            }
            Object[] handlers = (Object[]) handlersField.get(event);
            boolean onTop = dev.pox.poxhotbar.Config.cobbleOnTop;
            if (handlers == lastHandlers && onTop == lastOnTop) {
                return;
            }
            lastHandlers = handlers;
            lastOnTop = onTop;
            // 2.12.1 (owner 2026-12-17, DeltaClient of the Cobblemon Delta server: all its HUD parts were one element,
            // moving or scaling one moved all): a mod with several listeners gets one element per listener, named
            // after the class that registered it ("mod:<id>/<Class>", a number when one class registered several).
            // A mod with one listener keeps its single "mod:<id>" element.
            String[] mods = new String[handlers.length];
            java.util.Map<String, Integer> perMod = new java.util.HashMap<>();
            for (int i = 0; i < handlers.length; i++) {
                HudRenderCallback h = (HudRenderCallback) handlers[i];
                String mod = h instanceof Wrapped w ? w.mod : EditorGuard.modOfClass(h.getClass());
                if (mod != null && !mod.equals("poxhud")) {
                    mods[i] = mod;
                    perMod.merge(mod, 1, Integer::sum);
                }
            }
            LISTENERS.clear();
            LISTENERS.putAll(perMod);
            java.util.Map<String, Integer> perHost = new java.util.HashMap<>();
            HudRenderCallback[] wrapped = new HudRenderCallback[handlers.length];
            for (int i = 0; i < handlers.length; i++) {
                HudRenderCallback h = (HudRenderCallback) handlers[i];
                if (h instanceof Wrapped w) h = w.delegate;
                String mod = mods[i];
                if (mod == null) {
                    wrapped[i] = h;
                    continue;
                }
                String name = FabricLoader.getInstance().getModContainer(mod)
                        .map(c -> c.getMetadata().getName()).orElse(mod);
                if (perMod.get(mod) + mixinPieces(mod) <= 1 || OFF_SPLIT) {
                    wrapped[i] = new Wrapped(h, HudSlots.registerMod(mod, name), mod);
                    continue;
                }
                String host = hostName(h.getClass());
                int n = perHost.merge(mod + "/" + host, 1, Integer::sum);
                String key = host + (n > 1 ? "#" + n : "");
                String label = readable(host) + (n > 1 ? " " + n : "");
                wrapped[i] = new Wrapped(h, HudSlots.registerModPart(mod, name, key, label), mod);
            }
            if (onTop) wrapped = cobblemonLast(wrapped, mods);
            Function<HudRenderCallback[], HudRenderCallback> factory =
                    (Function<HudRenderCallback[], HudRenderCallback>) factoryField.get(event);
            invokerField.set(event, factory.apply(wrapped));
        } catch (Throwable t) {
            broken = true;
            EditorGuard.LOG.warn("HUD elements of other mods cannot be moved (Fabric API changed?)", t);
        }
    }
}
