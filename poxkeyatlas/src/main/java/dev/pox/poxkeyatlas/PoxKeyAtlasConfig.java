package dev.pox.poxkeyatlas;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** All user settings, stored in config/poxkeyatlas/poxkeyatlas.json. */
public final class PoxKeyAtlasConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static PoxKeyAtlasConfig instance = new PoxKeyAtlasConfig();

    // Display
    public float sizeFactor = 1.0f;
    public boolean animations = true;
    public boolean pageAnimations = true;
    /** "SLIDE", "FADE" or "OFF". */
    public String pageTransition = "SLIDE";
    /** 1 = normal; lower is slower and gentler. */
    public float animationSpeed = 1.0f;
    public boolean blur = false;
    public float dim = 0.6f;
    /** Panels are always fully opaque now (the setting was removed). */
    public float panelOpacity = 1f;
    /** Callout labels around the keyboard: removed in 1.9.2 (always off), kept so old config files still load. */
    public boolean labels = false;
    public boolean altLineColors = true;
    public boolean colorByMod = false;

    // Keyboard
    /** One of the PresetLayouts.Form names, or "CUSTOM". */
    public String form = "TKL";
    public boolean iso = false;
    /** One of the KeyLegends.LegendSet names. */
    public String legends = "AUTO";
    public String customLayout = "";
    public int mouseButtons = 5;
    /** One of the MouseShapes.Style names. */
    public String mouseStyle = "CLASSIC";

    // Sound
    public boolean sounds = true;
    public float soundVolume = 0.7f;

    // Keystrokes HUD
    public boolean keystrokes = true;
    /** "KEYS" (movement / mouse grid), "HISTORY" (recently pressed keys) or "BOTH". */
    public String keystrokesMode = "BOTH";
    public boolean keystrokesMouse = true;
    public boolean keystrokesCps = true;
    public boolean keystrokesExtraRow = true;
    public float keystrokesHistory = 5f;
    public float keystrokesFade = 3f;
    public boolean keystrokesNames = true;
    public float keystrokesOpacity = 0.75f;

    // State
    public boolean detected = false;
    public Set<String> expandedMods = new HashSet<>();

    public static PoxKeyAtlasConfig get() {
        return instance;
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("poxkeyatlas").resolve("poxkeyatlas.json");
    }

    public static void load() {
        Path path = file();
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                PoxKeyAtlasConfig loaded = GSON.fromJson(reader, PoxKeyAtlasConfig.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (Exception e) {
                PoxKeyAtlasClient.LOGGER.warn("Could not read PoxKeyAtlas config, using defaults", e);
            }
        }
        if (!instance.pageAnimations && "SLIDE".equals(instance.pageTransition)) {
            instance.pageTransition = "OFF"; // older config: animations were switched off
            instance.pageAnimations = true;
        }
        instance.panelOpacity = 1f;
        if (instance.expandedMods == null) {
            instance.expandedMods = new HashSet<>();
        }
        instance.save();
    }

    public void save() {
        Path path = file();
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception e) {
            PoxKeyAtlasClient.LOGGER.warn("Could not save PoxKeyAtlas config", e);
        }
    }
}
