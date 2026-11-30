package dev.pox.poxkeyatlas.binding;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.pox.poxkeyatlas.PoxKeyAtlasClient;
import dev.pox.poxkeyatlas.layout.KeyLegends;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Key combinations: a binding fires only while extra keys are held (Alt + B, A + B, ...).
 * The binding's normal key stays the main key; the extra keys are stored here,
 * in config/poxkeyatlas/combos.json, keyed by the binding's translation key.
 */
public final class Combos {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, List<InputUtil.Key>> COMBOS = new HashMap<>();

    private Combos() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("poxkeyatlas").resolve("combos.json");
    }

    public static void load() {
        COMBOS.clear();
        Path path = file();
        if (!Files.exists(path)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Type type = new TypeToken<Map<String, List<String>>>() {
            }.getType();
            Map<String, List<String>> raw = GSON.fromJson(reader, type);
            if (raw == null) {
                return;
            }
            for (Map.Entry<String, List<String>> e : raw.entrySet()) {
                List<InputUtil.Key> keys = new ArrayList<>();
                for (String name : e.getValue()) {
                    try {
                        keys.add(InputUtil.fromTranslationKey(name));
                    } catch (Exception ignored) {
                        // unknown key name: skip it
                    }
                }
                if (!keys.isEmpty()) {
                    COMBOS.put(e.getKey(), keys);
                }
            }
        } catch (Exception e) {
            PoxKeyAtlasClient.LOGGER.warn("Could not read key combinations", e);
        }
    }

    private static void save() {
        Map<String, List<String>> raw = new LinkedHashMap<>();
        for (Map.Entry<String, List<InputUtil.Key>> e : COMBOS.entrySet()) {
            List<String> names = new ArrayList<>();
            for (InputUtil.Key k : e.getValue()) {
                names.add(k.getTranslationKey());
            }
            raw.put(e.getKey(), names);
        }
        try {
            Files.createDirectories(file().getParent());
            try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(raw, writer);
            }
        } catch (Exception e) {
            PoxKeyAtlasClient.LOGGER.warn("Could not save key combinations", e);
        }
    }

    /** Extra keys that must be held for this binding; empty when it has no combination. */
    public static List<InputUtil.Key> get(KeyBinding kb) {
        List<InputUtil.Key> list = COMBOS.get(kb.getTranslationKey());
        return list == null ? Collections.emptyList() : list;
    }

    public static boolean has(KeyBinding kb) {
        return COMBOS.containsKey(kb.getTranslationKey());
    }

    public static void set(KeyBinding kb, List<InputUtil.Key> modifiers) {
        if (modifiers == null || modifiers.isEmpty()) {
            COMBOS.remove(kb.getTranslationKey());
        } else {
            COMBOS.put(kb.getTranslationKey(), new ArrayList<>(modifiers));
        }
        save();
    }

    /** Is this key physically held down right now? */
    public static boolean isDown(InputUtil.Key key) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null || key == null) {
            return false;
        }
        long handle = client.getWindow().getHandle();
        if (key.getCategory() == InputUtil.Type.KEYSYM) {
            return key.getCode() >= 0 && InputUtil.isKeyPressed(handle, key.getCode());
        }
        if (key.getCategory() == InputUtil.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(handle, key.getCode()) == GLFW.GLFW_PRESS;
        }
        return false;
    }

    public static boolean allDown(List<InputUtil.Key> keys) {
        for (InputUtil.Key k : keys) {
            if (!isDown(k)) {
                return false;
            }
        }
        return true;
    }

    /** Stable text for "same main key + same extra keys", used to find real conflicts. */
    public static String signature(KeyBinding kb) {
        List<String> parts = new ArrayList<>();
        for (InputUtil.Key k : get(kb)) {
            parts.add(k.getTranslationKey());
        }
        Collections.sort(parts);
        return String.join("+", parts);
    }

    /** "Alt + " style prefix for display, empty without a combination. */
    public static String prefix(KeyBinding kb, KeyLegends.LegendSet legends) {
        return prefix(get(kb), legends);
    }

    public static String prefix(List<InputUtil.Key> keys, KeyLegends.LegendSet legends) {
        if (keys.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (InputUtil.Key k : keys) {
            sb.append(KeyLegends.shortName(k, legends)).append(" + ");
        }
        return sb.toString();
    }
}
