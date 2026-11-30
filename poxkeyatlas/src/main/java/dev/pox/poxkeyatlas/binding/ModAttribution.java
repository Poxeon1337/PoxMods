package dev.pox.poxkeyatlas.binding;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.option.KeyBinding;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Works out which mod a key binding belongs to.
 * 1. The class that constructed the binding (recorded by a mixin) is looked up in each mod's jar.
 * 2. Otherwise the translation key / category is matched against mod ids.
 * 3. Vanilla categories fall back to Minecraft.
 */
public final class ModAttribution {
    public static final String MINECRAFT = "minecraft";
    public static final String UNKNOWN = "unknown";

    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final Map<KeyBinding, Class<?>> CREATORS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<KeyBinding, String> CACHE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<String, String> CLASS_CACHE = new HashMap<>();

    private static final Set<String> VANILLA_CATEGORIES = Set.of(
            "key.categories.movement", "key.categories.misc", "key.categories.multiplayer",
            "key.categories.gameplay", "key.categories.ui", "key.categories.inventory",
            "key.categories.creative");

    private static final Set<String> IGNORED_MODS = Set.of(
            "minecraft", "java", "fabricloader", "mixinextras", "fabric-api", "fabric-api-base");

    private ModAttribution() {
    }

    /** Called from the KeyBinding constructor mixin. */
    public static void recordCreation(KeyBinding binding) {
        try {
            Class<?> creator = WALKER.walk(frames -> frames
                    .map(StackWalker.StackFrame::getDeclaringClass)
                    .filter(c -> !KeyBinding.class.isAssignableFrom(c))
                    .filter(c -> c != ModAttribution.class)
                    .filter(c -> {
                        String n = c.getName();
                        return !n.startsWith("java.") && !n.startsWith("jdk.") && !n.startsWith("sun.")
                                && !n.startsWith("org.spongepowered.");
                    })
                    .findFirst()
                    .orElse(null));
            if (creator != null) {
                CREATORS.put(binding, creator);
            }
        } catch (Throwable ignored) {
            // Attribution is best effort only
        }
    }

    public static String modIdOf(KeyBinding binding) {
        String cached = CACHE.get(binding);
        if (cached != null) {
            return cached;
        }
        String id = resolve(binding);
        CACHE.put(binding, id);
        return id;
    }

    private static String resolve(KeyBinding binding) {
        Class<?> creator = CREATORS.get(binding);
        if (creator != null) {
            String name = creator.getName();
            if (name.startsWith("net.minecraft.") || name.startsWith("com.mojang.")) {
                // Vanilla options, unless a mod injected the binding there (then its name usually tells)
                String byName = byTranslationKey(binding);
                return byName != null ? byName : MINECRAFT;
            }
            String byJar = byJar(creator);
            if (byJar != null) {
                return byJar;
            }
        }
        String byName = byTranslationKey(binding);
        if (byName != null) {
            return byName;
        }
        if (VANILLA_CATEGORIES.contains(binding.getCategory())) {
            return MINECRAFT;
        }
        return UNKNOWN;
    }

    /** Mod that contains this class (lambdas count as their host class), or null for Minecraft/unknown. */
    public static String modOfClass(Class<?> c) {
        String n = c.getName();
        int lambda = n.indexOf("$$Lambda");
        if (lambda > 0) {
            try {
                c = Class.forName(n.substring(0, lambda), false, c.getClassLoader());
            } catch (Throwable t) {
                return null;
            }
        }
        if (c.getName().startsWith("net.minecraft.") || c.getName().startsWith("com.mojang.")) {
            return null;
        }
        return byJar(c);
    }

    private static String byJar(Class<?> creator) {
        String className = creator.getName();
        synchronized (CLASS_CACHE) {
            if (CLASS_CACHE.containsKey(className)) {
                return CLASS_CACHE.get(className);
            }
        }
        String path = className.replace('.', '/') + ".class";
        String found = null;
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            if (IGNORED_MODS.contains(id)) {
                continue;
            }
            try {
                if (mod.findPath(path).isPresent()) {
                    found = id;
                    break;
                }
            } catch (Throwable ignored) {
                // some containers cannot be searched
            }
        }
        synchronized (CLASS_CACHE) {
            CLASS_CACHE.put(className, found);
        }
        return found;
    }

    private static String byTranslationKey(KeyBinding binding) {
        String key = binding.getTranslationKey().toLowerCase(Locale.ROOT);
        String category = binding.getCategory().toLowerCase(Locale.ROOT);
        String best = null;
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId().toLowerCase(Locale.ROOT);
            if (id.length() < 3 || IGNORED_MODS.contains(id) || id.startsWith("fabric-")) {
                continue;
            }
            boolean match = key.startsWith(id + ".") || key.contains("." + id + ".") || key.endsWith("." + id)
                    || category.contains("." + id + ".") || category.endsWith("." + id) || category.startsWith(id + ".")
                    || category.equals(id);
            if (match && (best == null || id.length() > best.length())) {
                best = mod.getMetadata().getId();
            }
        }
        return best;
    }
}
