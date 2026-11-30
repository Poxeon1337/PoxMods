package dev.poxshapes;

import com.google.gson.*;
import dev.poxshapes.shape.Shape;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Planning data of a world: projects (a group of shapes with notes and a check list), notes floating in the
 * world and kept measurements. Stored next to the shapes (worlds/&lt;world&gt;.plan.json).
 */
public final class Plan {
    private Plan() {}

    public static final class Item { public String text; public boolean done; public Item(String t, boolean d) { text = t; done = d; } }

    public static final class Project {
        public String name;
        public String notes = "";
        public final List<Item> checklist = new ArrayList<>();
        public long created = System.currentTimeMillis();
        Project(String n) { name = n; }

        public List<Shape> shapes() {
            List<Shape> l = new ArrayList<>();
            for (Shape s : ShapeManager.shapes) if (s.group.equalsIgnoreCase(name)) l.add(s);
            return l;
        }
    }

    public static final class Note {
        public String dim, text;
        public int x, y, z, color;
        Note(String dim, int x, int y, int z, String text, int color) { this.dim = dim; this.x = x; this.y = y; this.z = z; this.text = text; this.color = color; }
    }

    public static final class Measure {
        public String dim, label;
        public int[] a, b;
        Measure(String dim, int[] a, int[] b, String label) { this.dim = dim; this.a = a; this.b = b; this.label = label; }
        public double length() { return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2])); }
        static double sq(double v) { return v * v; }
    }

    /** An area that belongs to someone ("Bob's farm"), shown as a coloured frame. Shared with zone codes. */
    public static final class Zone {
        public String dim, name, owner;
        public int color;
        public int x0, y0, z0, x1, y1, z1;
        Zone(String dim, String name, String owner, int color, int[] a, int[] b) {
            this.dim = dim; this.name = name; this.owner = owner; this.color = color;
            x0 = Math.min(a[0], b[0]); y0 = Math.min(a[1], b[1]); z0 = Math.min(a[2], b[2]);
            x1 = Math.max(a[0], b[0]); y1 = Math.max(a[1], b[1]); z1 = Math.max(a[2], b[2]);
        }
        public boolean contains(double x, double y, double z) {
            return x >= x0 && x < x1 + 1 && z >= z0 && z < z1 + 1 && y >= y0 - 2 && y < y1 + 3;
        }
        public String size() { return (x1 - x0 + 1) + " \u00d7 " + (z1 - z0 + 1) + " (" + (y1 - y0 + 1) + " high)"; }
    }

    public static final int[] ZONE_COLORS = {0x3B82F6, 0x34D399, 0xF59E0B, 0xEF4444, 0xA855F7, 0xEC4899, 0x22D3EE, 0xFDE047};
    public static final String ZONE_PREFIX = "POXZONE1:";
    public static final List<Zone> zones = new ArrayList<>();

    public static Zone addZone(String name, String owner, int[] a, int[] b) {
        Zone z = new Zone(ShapeManager.currentDim(), name, owner, ZONE_COLORS[zones.size() % ZONE_COLORS.length], a, b);
        zones.add(z);
        changed();
        return z;
    }

    /** Zone of the current dimension at a position, the smallest if several overlap. */
    public static Zone zoneAt(double x, double y, double z) {
        Zone best = null;
        long bestVol = Long.MAX_VALUE;
        String dim = ShapeManager.currentDim();
        for (Zone q : zones) {
            if (!q.dim.equals(dim) || !q.contains(x, y, z)) continue;
            long v = (long) (q.x1 - q.x0 + 1) * (q.z1 - q.z0 + 1);
            if (v < bestVol) { bestVol = v; best = q; }
        }
        return best;
    }

    public static String zoneCode(Zone z) {
        String body = String.join("|", z.dim, z.name, z.owner == null ? "" : z.owner, Integer.toHexString(z.color),
                z.x0 + "," + z.y0 + "," + z.z0, z.x1 + "," + z.y1 + "," + z.z1);
        return ZONE_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(body.getBytes(StandardCharsets.UTF_8));
    }

    /** @return the zone in the text, or null */
    public static Zone fromZoneCode(String text) {
        if (text == null) return null;
        int i = text.indexOf(ZONE_PREFIX);
        if (i < 0) return null;
        String b = text.substring(i + ZONE_PREFIX.length()).trim();
        int end = 0;
        while (end < b.length() && (Character.isLetterOrDigit(b.charAt(end)) || b.charAt(end) == '-' || b.charAt(end) == '_')) end++;
        try {
            String[] f = new String(Base64.getUrlDecoder().decode(b.substring(0, end)), StandardCharsets.UTF_8).split("\\|", -1);
            String[] a = f[4].split(","), c = f[5].split(",");
            return new Zone(f[0], f[1], f[2], Integer.parseInt(f[3], 16),
                    new int[]{Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])},
                    new int[]{Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])});
        } catch (Exception e) {
            return null;
        }
    }

    /** Adds a zone from a code; an existing zone with the same name and place is replaced. */
    public static void importZone(Zone z) {
        zones.removeIf(q -> q.name.equalsIgnoreCase(z.name) && q.dim.equals(z.dim) && q.x0 == z.x0 && q.z0 == z.z0);
        zones.add(z);
        changed();
    }

    public static final List<Project> projects = new ArrayList<>();
    public static final List<Note> notes = new ArrayList<>();
    public static final List<Measure> measures = new ArrayList<>();
    private static String loadedWorld;
    private static long saveAt;

    static void tick() {
        String w = ShapeManager.worldKey;
        if (w != null && !w.equals(loadedWorld)) load(w);
        if (saveAt > 0 && System.currentTimeMillis() > saveAt) save();
    }

    public static void changed() { saveAt = System.currentTimeMillis() + 1500; }

    public static Project project(String name) {
        for (Project p : projects) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    public static Project newProject(String base) {
        String n = base;
        for (int i = 2; project(n) != null; i++) n = base + " " + i;
        Project p = new Project(n);
        projects.add(p);
        changed();
        return p;
    }

    public static void renameProject(Project p, String to) {
        if (to.isBlank() || (project(to) != null && project(to) != p)) return;
        for (Shape s : p.shapes()) s.group = to;
        p.name = to;
        changed();
        ShapeManager.markDirty();
    }

    public static void deleteProject(Project p) {
        projects.remove(p);
        changed();
    }

    public static Note addNote(int x, int y, int z, String text, int color) {
        Note n = new Note(ShapeManager.currentDim(), x, y, z, text, color);
        notes.add(n);
        changed();
        return n;
    }

    public static void keepMeasure(int[] a, int[] b) {
        Measure m = new Measure(ShapeManager.currentDim(), a.clone(), b.clone(), "");
        measures.add(m);
        changed();
    }

    // ------------------------------------------------------------------ files
    private static Path file(String w) { return FabricPathHolder.config().resolve("poxshapes").resolve("worlds").resolve(w + ".plan.json"); }

    private static void load(String w) {
        if (loadedWorld != null && saveAt > 0) save();
        loadedWorld = w;
        projects.clear(); notes.clear(); measures.clear(); zones.clear();
        saveAt = 0;
        try {
            Path f = file(w);
            if (!Files.exists(f)) return;
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            if (o.has("projects")) for (JsonElement e : o.getAsJsonArray("projects")) {
                JsonObject q = e.getAsJsonObject();
                Project p = new Project(q.get("name").getAsString());
                if (q.has("notes")) p.notes = q.get("notes").getAsString();
                if (q.has("created")) p.created = q.get("created").getAsLong();
                if (q.has("check")) for (JsonElement c : q.getAsJsonArray("check")) {
                    JsonObject ci = c.getAsJsonObject();
                    p.checklist.add(new Item(ci.get("t").getAsString(), ci.has("d") && ci.get("d").getAsBoolean()));
                }
                projects.add(p);
            }
            if (o.has("notes")) for (JsonElement e : o.getAsJsonArray("notes")) {
                JsonObject q = e.getAsJsonObject();
                notes.add(new Note(q.get("dim").getAsString(), q.get("x").getAsInt(), q.get("y").getAsInt(), q.get("z").getAsInt(),
                        q.get("text").getAsString(), q.has("color") ? q.get("color").getAsInt() : 0xFDE047));
            }
            if (o.has("measures")) for (JsonElement e : o.getAsJsonArray("measures")) {
                JsonObject q = e.getAsJsonObject();
                JsonArray a = q.getAsJsonArray("a"), b = q.getAsJsonArray("b");
                measures.add(new Measure(q.get("dim").getAsString(), new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()},
                        new int[]{b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt()}, q.has("label") ? q.get("label").getAsString() : ""));
            }
            if (o.has("zones")) for (JsonElement e : o.getAsJsonArray("zones")) {
                Zone z = fromZoneCode(e.getAsString());
                if (z != null) zones.add(z);
            }
        } catch (Exception ex) {
            PoxShapes.LOG.warn("PoxShapes: could not read plan data: {}", ex.toString());
        }
    }

    static void save() {
        saveAt = 0;
        if (loadedWorld == null) return;
        try {
            JsonObject o = new JsonObject();
            JsonArray ps = new JsonArray();
            for (Project p : projects) {
                JsonObject q = new JsonObject();
                q.addProperty("name", p.name);
                q.addProperty("notes", p.notes);
                q.addProperty("created", p.created);
                JsonArray c = new JsonArray();
                for (Item it : p.checklist) { JsonObject ci = new JsonObject(); ci.addProperty("t", it.text); ci.addProperty("d", it.done); c.add(ci); }
                q.add("check", c);
                ps.add(q);
            }
            o.add("projects", ps);
            JsonArray ns = new JsonArray();
            for (Note n : notes) {
                JsonObject q = new JsonObject();
                q.addProperty("dim", n.dim); q.addProperty("x", n.x); q.addProperty("y", n.y); q.addProperty("z", n.z);
                q.addProperty("text", n.text); q.addProperty("color", n.color);
                ns.add(q);
            }
            o.add("notes", ns);
            JsonArray ms = new JsonArray();
            for (Measure m : measures) {
                JsonObject q = new JsonObject();
                q.addProperty("dim", m.dim);
                JsonArray a = new JsonArray(), b = new JsonArray();
                for (int v : m.a) a.add(new JsonPrimitive(v));
                for (int v : m.b) b.add(new JsonPrimitive(v));
                q.add("a", a); q.add("b", b);
                q.addProperty("label", m.label);
                ms.add(q);
            }
            o.add("measures", ms);
            JsonArray zs = new JsonArray();
            for (Zone z : zones) zs.add(new JsonPrimitive(zoneCode(z)));
            o.add("zones", zs);
            Path f = file(loadedWorld);
            Files.createDirectories(f.getParent());
            Files.writeString(f, o.toString(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            PoxShapes.LOG.warn("PoxShapes: could not save plan data: {}", ex.toString());
        }
    }

    /** Keeps FabricLoader out of the data classes above. */
    static final class FabricPathHolder {
        static Path config() { return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir(); }
    }
}
