package dev.poxshapes;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Own block palettes: a named set of blocks with weights and a pattern, made once and then put on any shape or blueprint
 * (all its blocks, or one block type of it). Shared by all worlds ({@code config/poxshapes/palettes.json}); the
 * ready-made block sets of the Create tab are offered as palettes too.
 */
public final class Palettes {
    private Palettes() {}

    public static final String[] PATTERNS = {"Random mix", "Patches", "Bottom → top", "West → east", "North → south", "Centre → outside"};

    /** One palette. {@code blocks} are block ids (no states), {@code weights} 1..100. */
    public static final class Pal {
        public String name;
        public final List<String> blocks = new ArrayList<>();
        public final List<Integer> weights = new ArrayList<>();
        public int pattern;
        public boolean builtIn;

        public Pal(String name) { this.name = name; }

        public Pal copy(String n) {
            Pal p = new Pal(n);
            p.blocks.addAll(blocks); p.weights.addAll(weights); p.pattern = pattern;
            return p;
        }

        /** Short text for lists: "stone bricks 60 %, mossy ...". */
        public String summary() {
            int sum = 0;
            for (int w : weights) sum += Math.max(0, w);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < blocks.size(); i++) {
                if (i > 0) b.append(", ");
                String id = blocks.get(i);
                b.append(id.startsWith("minecraft:") ? id.substring(10).replace('_', ' ') : id);
                if (pattern <= 1 && sum > 0) b.append(' ').append(Math.round(100.0 * Math.max(0, weights.get(i)) / sum)).append('%');
            }
            return b.toString();
        }
    }

    private static final List<Pal> own = new ArrayList<>();
    private static boolean loaded;

    /** Own palettes first, then the ready-made ones. */
    public static List<Pal> all() {
        load();
        List<Pal> l = new ArrayList<>(own);
        for (Generators.Ramp r : Generators.RAMPS) {
            Pal p = new Pal(r.name());
            for (String b : r.blocks()) { p.blocks.add(b); p.weights.add(10); }
            p.pattern = 1;
            p.builtIn = true;
            l.add(p);
        }
        return l;
    }

    public static List<Pal> own() { load(); return own; }

    public static Pal get(String name) {
        if (name == null) return null;
        if (isInline(name)) return parseInline(name);
        for (Pal p : all()) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    // ------------------------------------------------------------------ blocks chosen right on a shape
    // A shape's own block choice is kept in its mixes like a palette name, written out: "=<pattern>;<id>*<weight>,...".

    public static boolean isInline(String name) { return name != null && name.startsWith("="); }

    /** The palette written in a shape's own block choice. */
    public static Pal parseInline(String name) {
        Pal p = new Pal("Own blocks");
        p.builtIn = true;
        try {
            int semi = name.indexOf(';');
            p.pattern = Math.max(0, Math.min(PATTERNS.length - 1, Integer.parseInt(name.substring(1, semi))));
            for (String part : name.substring(semi + 1).split(",")) {
                if (part.isBlank()) continue;
                int star = part.lastIndexOf('*');
                p.blocks.add(star < 0 ? part : part.substring(0, star));
                p.weights.add(star < 0 ? 1 : Math.max(0, Integer.parseInt(part.substring(star + 1))));
            }
        } catch (Exception ignored) {
            // a broken entry: what could be read
        }
        return p;
    }

    /** A shape's own block choice written out (see isInline); null when no block is left. */
    public static String inline(Pal p) {
        StringBuilder b = new StringBuilder("=").append(p.pattern).append(';');
        int n = 0;
        for (int i = 0; i < p.blocks.size(); i++) {
            if (p.weights.get(i) <= 0) continue;
            if (n++ > 0) b.append(',');
            b.append(p.blocks.get(i)).append('*').append(p.weights.get(i));
        }
        return n == 0 ? null : b.toString();
    }

    /** Like {@link #inline}, but blocks with share 0 stay in the list (a slider that can be pulled up again). */
    public static String inlineAll(Pal p) {
        StringBuilder b = new StringBuilder("=").append(p.pattern).append(';');
        for (int i = 0; i < p.blocks.size(); i++) b.append(i > 0 ? "," : "").append(p.blocks.get(i)).append('*').append(Math.max(0, p.weights.get(i)));
        return b.toString();
    }

    public static String[] names() { return all().stream().map(p -> p.name).toArray(String[]::new); }

    public static String freeName(String base) {
        String n = base;
        for (int i = 2; get(n) != null; i++) n = base + " " + i;
        return n;
    }

    public static void add(Pal p) { load(); own.add(p); save(); }

    public static void remove(Pal p) { load(); own.remove(p); save(); changed(); }

    /** A palette was edited: shapes using it are built again. */
    public static void changed() {
        save();
        for (dev.poxshapes.shape.Shape s : ShapeManager.shapes) if (!s.mods.mixes.isEmpty()) {
            s.rt.voxKey = null;
            ShapeManager.rebuild(s);
        }
    }

    /** Key that changes when one of the given palettes changes (part of the geometry key). */
    public static String keyOf(java.util.Collection<String> names) {
        StringBuilder b = new StringBuilder();
        for (String n : names) {
            Pal p = get(n);
            if (p != null) b.append(n).append(p.blocks).append(p.weights).append(p.pattern);
        }
        return Integer.toHexString(b.toString().hashCode());
    }

    // ------------------------------------------------------------------ picking blocks
    /**
     * Which member of the palette a block gets: random (fixed per position), patches (smooth noise) or a gradient
     * over the shape's box.
     */
    public static int pick(Pal p, int x, int y, int z, int[] box, long seed) {
        int n = p.blocks.size();
        if (n <= 1) return 0;
        if (p.pattern <= 1) {
            int sum = 0;
            for (int w : p.weights) sum += Math.max(0, w);
            if (sum <= 0) return Math.floorMod((int) (Generators.hash(x, y, z, seed) * 1000), n);
            double u = p.pattern == 0 ? (Generators.hash(x, y, z, seed) + 1) / 2
                    : Math.min(0.999, Math.max(0, 0.5 + 0.5 * Generators.noise(x * 0.22, y * 0.22, z * 0.22, seed) * 1.6));
            double acc = 0;
            for (int j = 0; j < n; j++) { acc += Math.max(0, p.weights.get(j)) / (double) sum; if (u < acc) return j; }
            return n - 1;
        }
        // box: minX, minY, minZ, maxX, maxY, maxZ
        double t = switch (p.pattern) {
            case 2 -> box[4] <= box[1] ? 0 : (y - box[1]) / (double) (box[4] - box[1]);
            case 3 -> box[3] <= box[0] ? 0 : (x - box[0]) / (double) (box[3] - box[0]);
            case 4 -> box[5] <= box[2] ? 0 : (z - box[2]) / (double) (box[5] - box[2]);
            default -> {
                double cx = (box[0] + box[3]) / 2.0, cz = (box[2] + box[5]) / 2.0;
                double maxR = 0.5 + Math.hypot(box[3] - cx, box[5] - cz);
                yield Math.min(1, Math.hypot(x - cx, z - cz) / maxR);
            }
        };
        double f = t * n + Generators.hash(x, y, z, seed) * 0.6;
        return Math.max(0, Math.min(n - 1, (int) Math.floor(f)));
    }

    // ------------------------------------------------------------------ storage
    private static Path file() { return Storage.dir().resolve("palettes.json"); }

    private static void load() {
        if (loaded) return;
        loaded = true;
        own.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonObject root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement el : root.getAsJsonArray("palettes")) {
                JsonObject o = el.getAsJsonObject();
                Pal p = new Pal(o.get("name").getAsString());
                p.pattern = o.has("pattern") ? Math.max(0, Math.min(PATTERNS.length - 1, o.get("pattern").getAsInt())) : 0;
                for (JsonElement b : o.getAsJsonArray("blocks")) {
                    JsonObject bo = b.getAsJsonObject();
                    p.blocks.add(bo.get("id").getAsString());
                    p.weights.add(bo.has("weight") ? bo.get("weight").getAsInt() : 10);
                }
                own.add(p);
            }
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not read PoxShapes palettes: {}", e.toString());
        }
    }

    static void save() {
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        for (Pal p : own) {
            JsonObject o = new JsonObject();
            o.addProperty("name", p.name);
            o.addProperty("pattern", p.pattern);
            JsonArray bl = new JsonArray();
            for (int i = 0; i < p.blocks.size(); i++) {
                JsonObject bo = new JsonObject();
                bo.addProperty("id", p.blocks.get(i));
                bo.addProperty("weight", p.weights.get(i));
                bl.add(bo);
            }
            o.add("blocks", bl);
            arr.add(o);
        }
        root.add("palettes", arr);
        Storage.write(file(), root);
    }
}
