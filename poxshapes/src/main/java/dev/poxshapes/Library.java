package dev.poxshapes;

import com.google.gson.*;
import dev.poxshapes.shape.Blueprint;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Blueprint library data: favourites, tags and folders (blueprints/library.json). */
public final class Library {
    private Library() {}

    public static final class Meta {
        public boolean favorite;
        public String folder = "";
        public final List<String> tags = new ArrayList<>();
    }

    private static final Map<String, Meta> META = new HashMap<>();
    private static boolean loaded;

    static String k(String name) { return name.toLowerCase(Locale.ROOT); }

    public static Meta meta(String name) {
        load();
        return META.computeIfAbsent(k(name), q -> new Meta());
    }

    public static Set<String> folders() {
        load();
        TreeSet<String> s = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Meta m : META.values()) if (!m.folder.isBlank()) s.add(m.folder);
        return s;
    }

    public static void rename(String from, String to) {
        load();
        Meta m = META.remove(k(from));
        if (m != null) META.put(k(to), m);
        save();
    }

    private static Path file() { return Blueprint.dir == null ? null : Blueprint.dir.resolve("library.json"); }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (f == null || !Files.exists(f)) return;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                JsonObject q = e.getValue().getAsJsonObject();
                Meta m = new Meta();
                m.favorite = q.has("fav") && q.get("fav").getAsBoolean();
                m.folder = q.has("folder") ? q.get("folder").getAsString() : "";
                if (q.has("tags")) for (JsonElement t : q.getAsJsonArray("tags")) m.tags.add(t.getAsString());
                META.put(e.getKey(), m);
            }
        } catch (Exception ex) {
            PoxShapes.LOG.warn("PoxShapes: could not read library.json: {}", ex.toString());
        }
    }

    public static void save() {
        Path f = file();
        if (f == null) return;
        try {
            JsonObject o = new JsonObject();
            for (Map.Entry<String, Meta> e : META.entrySet()) {
                Meta m = e.getValue();
                if (!m.favorite && m.folder.isBlank() && m.tags.isEmpty()) continue;
                JsonObject q = new JsonObject();
                if (m.favorite) q.addProperty("fav", true);
                if (!m.folder.isBlank()) q.addProperty("folder", m.folder);
                if (!m.tags.isEmpty()) {
                    JsonArray a = new JsonArray();
                    for (String t : m.tags) a.add(new JsonPrimitive(t));
                    q.add("tags", a);
                }
                o.add(e.getKey(), q);
            }
            Files.createDirectories(f.getParent());
            Files.writeString(f, o.toString(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            PoxShapes.LOG.warn("PoxShapes: could not save library.json: {}", ex.toString());
        }
    }

    /** Top-down picture of a blueprint (ARGB, size x size): the highest block's colour, darker further down. */
    public static int[] thumbnail(Blueprint b, int size) {
        int[] out = new int[size * size];
        if (b == null || b.size() == 0) return out;
        int[] bd = b.bounds();
        int sx = bd[3] - bd[0] + 1, sz = bd[5] - bd[2] + 1, sy = bd[4] - bd[1] + 1;
        int span = Math.max(sx, sz);
        double sc = (double) size / span;
        int ox = (int) ((size - sx * sc) / 2), oz = (int) ((size - sz * sc) / 2);
        int[] topY = new int[size * size];
        Arrays.fill(topY, Integer.MIN_VALUE);
        for (int i = 0; i < b.size(); i++) {
            int x = b.xyz[3 * i] - bd[0], y = b.xyz[3 * i + 1] - bd[1], z = b.xyz[3 * i + 2] - bd[2];
            int px0 = ox + (int) (x * sc), pz0 = oz + (int) (z * sc);
            int px1 = Math.max(px0 + 1, ox + (int) ((x + 1) * sc)), pz1 = Math.max(pz0 + 1, oz + (int) ((z + 1) * sc));
            int col = b.colors[b.pal[i]];
            if (col == 0) col = 0x9CA3AF;
            for (int px = px0; px < px1 && px < size; px++) for (int pz = pz0; pz < pz1 && pz < size; pz++) {
                int q = pz * size + px;
                if (y >= topY[q]) {
                    topY[q] = y;
                    float f = 0.55f + 0.45f * (sy <= 1 ? 1f : (float) y / (sy - 1));
                    int r = Math.round(((col >> 16) & 255) * f), g = Math.round(((col >> 8) & 255) * f), bl = Math.round((col & 255) * f);
                    out[q] = 0xFF000000 | (r << 16) | (g << 8) | bl;
                }
            }
        }
        // light edge where the height drops, for depth
        for (int pz = 1; pz < size; pz++) for (int px = 1; px < size; px++) {
            int q = pz * size + px;
            if (topY[q] == Integer.MIN_VALUE) continue;
            if (topY[q - 1] != Integer.MIN_VALUE && topY[q - 1] < topY[q] - 1) out[q] = brighten(out[q]);
            else if (topY[q - size] != Integer.MIN_VALUE && topY[q - size] < topY[q] - 1) out[q] = brighten(out[q]);
        }
        return out;
    }

    static int brighten(int c) {
        int r = Math.min(255, ((c >> 16) & 255) + 30), g = Math.min(255, ((c >> 8) & 255) + 30), b = Math.min(255, (c & 255) + 30);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
