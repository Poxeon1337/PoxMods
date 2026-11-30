package dev.pox.poxkeyatlas.api;

import dev.pox.poxkeyatlas.PoxKeyAtlasClient;
import dev.pox.poxkeyatlas.binding.Combos;
import dev.pox.poxkeyatlas.binding.KeyDispatch;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Public API for PoxKeyAtlas add-ons. Add-ons receive the instance through their {@link PoxKeyAtlasAddon} entry point.
 */
public final class PoxKeyAtlasApi {
    private static final PoxKeyAtlasApi INSTANCE = new PoxKeyAtlasApi();
    private static final List<Supplier<AtlasPage>> PAGES = new ArrayList<>();
    private static final List<Consumer<InputUtil.Key>> PRESS_LISTENERS = new ArrayList<>();
    private static final List<Supplier<List<Assignment>>> ASSIGNMENTS = new ArrayList<>();
    private static final List<java.util.function.BiPredicate<KeyBinding, String>> LEAVE_OUT = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final List<java.util.function.Predicate<KeyBinding>> NO_KEYSTROKES = new java.util.concurrent.CopyOnWriteArrayList<>();

    private PoxKeyAtlasApi() {
    }

    /** Loads every add-on declared with the "poxkeyatlas" entry point. */
    public static void loadAddons() {
        for (var container : FabricLoader.getInstance().getEntrypointContainers("poxkeyatlas", PoxKeyAtlasAddon.class)) {
            try {
                container.getEntrypoint().init(INSTANCE);
                PoxKeyAtlasClient.LOGGER.info("Loaded PoxKeyAtlas add-on {}", container.getProvider().getMetadata().getId());
            } catch (Throwable t) {
                PoxKeyAtlasClient.LOGGER.error("PoxKeyAtlas add-on {} failed to load", container.getProvider().getMetadata().getId(), t);
            }
        }
    }

    // ------------------------------------------------------------------ registration

    /** Adds a page after the built-in keyboard and mouse pages. The supplier is called each time the atlas opens. */
    public void registerPage(Supplier<AtlasPage> page) {
        PAGES.add(page);
    }

    /** Called for every in-game key or mouse button press (while no screen is open). */
    public void onKeyPress(Consumer<InputUtil.Key> listener) {
        PRESS_LISTENERS.add(listener);
    }

    /** Supplies extra assignments to show on the atlas keys. Called whenever the atlas rebuilds. */
    public void addAssignments(Supplier<List<Assignment>> provider) {
        ASSIGNMENTS.add(provider);
    }

    /**
     * Leaves key bindings out of the atlas and the keystrokes display (1.7.0). The filter gets the binding and the id of
     * the mod it belongs to (null when unknown) and returns true for bindings that must not be shown right now.
     */
    public void leaveOut(java.util.function.BiPredicate<KeyBinding, String> filter) {
        if (filter != null) LEAVE_OUT.add(filter);
    }

    /** Does an add-on want this binding left out right now? */
    public static boolean isLeftOut(KeyBinding binding, String mod) {
        for (var f : LEAVE_OUT) {
            try {
                if (f.test(binding, mod)) return true;
            } catch (Throwable t) {
                // a broken add-on filter never hides keys
            }
        }
        return false;
    }

    /**
     * Keeps key bindings out of the keystrokes display only (1.8.1): they stay in the atlas, so the player still finds
     * and changes them, but pressing them is never shown on screen (or on a stream).
     */
    public void hideFromKeystrokes(java.util.function.Predicate<KeyBinding> filter) {
        if (filter != null) NO_KEYSTROKES.add(filter);
    }

    /** Does an add-on keep this binding out of the keystrokes display? */
    public static boolean isHiddenFromKeystrokes(KeyBinding binding) {
        for (var f : NO_KEYSTROKES) {
            try {
                if (f.test(binding)) return true;
            } catch (Throwable t) {
                // a broken add-on filter never hides keys
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ helpers for add-ons

    /** Is this key held down right now? */
    public boolean isDown(InputUtil.Key key) {
        return Combos.isDown(key);
    }

    public boolean allDown(List<InputUtil.Key> keys) {
        return Combos.allDown(keys);
    }

    /** One simulated press of a binding (counts like a real tap). */
    public void tap(KeyBinding binding) {
        KeyDispatch.tap(binding);
    }

    /** Holds or releases a binding as if its key were held. */
    public void hold(KeyBinding binding, boolean held) {
        binding.setPressed(held);
    }

    /** PoxKeyAtlas's UI sounds, so add-on pages sound like the rest of the atlas. */
    public void hoverSound() {
        dev.pox.poxkeyatlas.ui.Sounds.hover(false);
    }

    public void clickSound() {
        dev.pox.poxkeyatlas.ui.Sounds.key();
    }

    // ------------------------------------------------------------------ used by PoxKeyAtlas itself

    public static List<AtlasPage> createPages() {
        List<AtlasPage> out = new ArrayList<>();
        for (Supplier<AtlasPage> s : PAGES) {
            try {
                AtlasPage p = s.get();
                if (p != null) out.add(p);
            } catch (Throwable t) {
                PoxKeyAtlasClient.LOGGER.error("PoxKeyAtlas add-on page failed", t);
            }
        }
        return out;
    }

    public static List<Assignment> assignments() {
        if (ASSIGNMENTS.isEmpty()) {
            return Collections.emptyList();
        }
        List<Assignment> out = new ArrayList<>();
        for (Supplier<List<Assignment>> s : ASSIGNMENTS) {
            try {
                List<Assignment> list = s.get();
                if (list != null) out.addAll(list);
            } catch (Throwable t) {
                PoxKeyAtlasClient.LOGGER.error("PoxKeyAtlas add-on assignments failed", t);
            }
        }
        return out;
    }

    public static void firePress(InputUtil.Key key) {
        for (Consumer<InputUtil.Key> l : PRESS_LISTENERS) {
            try {
                l.accept(key);
            } catch (Throwable t) {
                PoxKeyAtlasClient.LOGGER.error("PoxKeyAtlas add-on key listener failed", t);
            }
        }
    }
}
