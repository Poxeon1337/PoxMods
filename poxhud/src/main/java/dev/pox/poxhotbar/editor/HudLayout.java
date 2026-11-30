package dev.pox.poxhotbar.editor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Where the user moved each HUD element: config/poxhud/hud.json (taken over once from config/poxkeyatlas/hud.json). */
public final class HudLayout {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static HudLayout instance = new HudLayout();

    /** Offset and size of one element relative to where the game or mod draws it. */
    public static final class Placement {
        public float x;
        public float y;
        public float scale = 1f;
        public boolean hidden;
        /**
         * Screen size (GUI pixels) and on-screen top-left / size when the element was placed. On another screen
         * size the element keeps its distance to the nearest edge (or the centre) and stays inside the screen.
         * 0 = placed by an older version: plain offset.
         */
        public int refW, refH;
        public float fx, fy, fw, fh;

        public boolean isDefault() {
            return x == 0 && y == 0 && scale == 1f && !hidden;
        }

        public Placement copy() {
            Placement p = new Placement();
            p.x = x;
            p.y = y;
            p.scale = scale;
            p.hidden = hidden;
            p.refW = refW;
            p.refH = refH;
            p.fx = fx;
            p.fy = fy;
            p.fw = fw;
            p.fh = fh;
            return p;
        }
    }

    /** Last known size and place of an element (as drawn without our changes), for the editor. */
    public static final class Seen {
        public float x, y, w, h;
        public int screenW, screenH;
    }

    public boolean snap = true;
    public Map<String, Placement> elements = new LinkedHashMap<>();
    public Map<String, Seen> seen = new LinkedHashMap<>();

    public static HudLayout get() {
        return instance;
    }

    public Placement placement(String id) {
        return elements.get(id);
    }

    public Placement edit(String id) {
        return elements.computeIfAbsent(id, k -> new Placement());
    }

    public void cleanUp() {
        elements.values().removeIf(Placement::isDefault);
    }

    /** Deep copy for undo. */
    public Map<String, Placement> snapshot() {
        Map<String, Placement> out = new LinkedHashMap<>();
        elements.forEach((k, v) -> out.put(k, v.copy()));
        return out;
    }

    public void restore(Map<String, Placement> snap) {
        elements = new LinkedHashMap<>();
        snap.forEach((k, v) -> elements.put(k, v.copy()));
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("poxhud").resolve("hud.json");
    }

    public static void load() {
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                HudLayout l = GSON.fromJson(r, HudLayout.class);
                if (l != null) {
                    if (l.elements == null) l.elements = new LinkedHashMap<>();
                    if (l.seen == null) l.seen = new LinkedHashMap<>();
                    instance = l;
                }
            } catch (Exception e) {
                EditorGuard.LOG.warn("Could not read the HUD layout", e);
            }
        }
    }

    public void save() {
        cleanUp();
        try {
            Files.createDirectories(file().getParent());
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
        } catch (Exception e) {
            EditorGuard.LOG.warn("Could not save the HUD layout", e);
        }
    }
}
