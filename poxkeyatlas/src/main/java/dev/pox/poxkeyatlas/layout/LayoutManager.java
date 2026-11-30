package dev.pox.poxkeyatlas.layout;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxkeyatlas.PoxKeyAtlasClient;
import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Resolves the active layout and stores custom layouts in config/poxkeyatlas/layouts/*.json. */
public final class LayoutManager {
    public static final String CUSTOM = "CUSTOM";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, KeyboardLayout> CUSTOMS = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    private LayoutManager() {
    }

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("poxkeyatlas").resolve("layouts");
    }

    public static void load() {
        CUSTOMS.clear();
        Path dir = dir();
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.json")) {
            for (Path file : stream) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    KeyboardLayout layout = GSON.fromJson(reader, KeyboardLayout.class);
                    if (layout == null || layout.keys == null) {
                        continue;
                    }
                    if (layout.name == null || layout.name.isBlank()) {
                        String fn = file.getFileName().toString();
                        layout.name = fn.substring(0, fn.length() - 5);
                    }
                    layout.keys.removeIf(k -> k == null);
                    CUSTOMS.put(layout.name, layout);
                } catch (Exception e) {
                    PoxKeyAtlasClient.LOGGER.warn("Could not read custom layout {}", file, e);
                }
            }
        } catch (Exception e) {
            PoxKeyAtlasClient.LOGGER.warn("Could not list custom layouts", e);
        }
    }

    public static List<String> names() {
        return new ArrayList<>(CUSTOMS.keySet());
    }

    public static boolean exists(String name) {
        return name != null && CUSTOMS.containsKey(name);
    }

    public static KeyboardLayout custom(String name) {
        return name == null ? null : CUSTOMS.get(name);
    }

    public static String uniqueName(String base) {
        if (!exists(base)) {
            return base;
        }
        int i = 2;
        while (exists(base + " " + i)) {
            i++;
        }
        return base + " " + i;
    }

    private static Path fileFor(String name) {
        String safe = name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (safe.isEmpty()) {
            safe = "layout";
        }
        return dir().resolve(safe + ".json");
    }

    /** Saves a layout. When it was renamed, pass the previous name so the old file is removed. */
    public static void save(KeyboardLayout layout, String previousName) {
        if (previousName != null && !previousName.equalsIgnoreCase(layout.name)) {
            delete(previousName);
        }
        KeyboardLayout stored = layout.copy();
        CUSTOMS.put(stored.name, stored);
        try {
            Files.createDirectories(dir());
            try (Writer writer = Files.newBufferedWriter(fileFor(stored.name), StandardCharsets.UTF_8)) {
                GSON.toJson(stored, writer);
            }
        } catch (Exception e) {
            PoxKeyAtlasClient.LOGGER.warn("Could not save custom layout {}", stored.name, e);
        }
    }

    public static void delete(String name) {
        if (name == null) {
            return;
        }
        CUSTOMS.remove(name);
        try {
            Files.deleteIfExists(fileFor(name));
        } catch (Exception e) {
            PoxKeyAtlasClient.LOGGER.warn("Could not delete custom layout {}", name, e);
        }
    }

    public static boolean usingCustom() {
        PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
        return CUSTOM.equals(cfg.form) && !CUSTOMS.isEmpty();
    }

    /** The layout the atlas should draw right now. */
    public static KeyboardLayout current() {
        PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
        if (CUSTOM.equals(cfg.form)) {
            KeyboardLayout custom = CUSTOMS.get(cfg.customLayout);
            if (custom == null && !CUSTOMS.isEmpty()) {
                custom = CUSTOMS.values().iterator().next();
            }
            if (custom != null) {
                return custom;
            }
        }
        return preset();
    }

    public static KeyboardLayout preset() {
        PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
        return PresetLayouts.build(PresetLayouts.Form.parse(cfg.form), cfg.iso);
    }

    /** A new custom layout based on the selected preset, with the current legends written onto the keys. */
    public static KeyboardLayout newFromPreset(String name) {
        KeyboardLayout layout = preset();
        layout.name = name;
        KeyLegends.LegendSet set = KeyLegends.LegendSet.parse(PoxKeyAtlasConfig.get().legends);
        for (KeyDef d : layout.keys) {
            if (d.label == null && d.code >= 0) {
                d.label = KeyLegends.legendFor(d, set);
            }
        }
        return layout;
    }
}
