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
    private static boolean broken;

    private HudCallbacks() {
    }

    private record Wrapped(HudRenderCallback delegate, String slot, String mod) implements HudRenderCallback {
        @Override
        public void onHudRender(DrawContext ctx, RenderTickCounter tick) {
            // mods that name their HUD parts through the shared PoxHud are moved part by part, not as one block
            if (HudSlots.hasOwnParts(mod)) delegate.onHudRender(ctx, tick);
            else HudSlots.wrap(ctx, slot, () -> delegate.onHudRender(ctx, tick));
        }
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
            if (handlers == lastHandlers) {
                return;
            }
            lastHandlers = handlers;
            HudRenderCallback[] wrapped = new HudRenderCallback[handlers.length];
            for (int i = 0; i < handlers.length; i++) {
                HudRenderCallback h = (HudRenderCallback) handlers[i];
                String mod = h instanceof Wrapped ? null : EditorGuard.modOfClass(h.getClass());
                if (mod == null || mod.equals("poxhud")) {
                    wrapped[i] = h;
                } else {
                    String name = FabricLoader.getInstance().getModContainer(mod)
                            .map(c -> c.getMetadata().getName()).orElse(mod);
                    wrapped[i] = new Wrapped(h, HudSlots.registerMod(mod, name), mod);
                }
            }
            Function<HudRenderCallback[], HudRenderCallback> factory =
                    (Function<HudRenderCallback[], HudRenderCallback>) factoryField.get(event);
            invokerField.set(event, factory.apply(wrapped));
        } catch (Throwable t) {
            broken = true;
            EditorGuard.LOG.warn("HUD elements of other mods cannot be moved (Fabric API changed?)", t);
        }
    }
}
