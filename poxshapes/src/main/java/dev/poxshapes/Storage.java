package dev.poxshapes;

import com.google.gson.*;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.server.integrated.IntegratedServer;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Map;

/** Saves settings globally and shapes per server / singleplayer world, as JSON in config/poxshapes. */
public final class Storage {
    private Storage() {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    static Path dir() {
        Path d = FabricLoader.getInstance().getConfigDir().resolve("poxshapes");
        if (dev.poxshapes.shape.Blueprint.dir == null) dev.poxshapes.shape.Blueprint.dir = d.resolve("blueprints");
        return d;
    }

    // ------------------------------------------------------------------ settings
    public static void loadSettings() {
        try {
            Path f = dir().resolve("settings.json");
            if (Files.exists(f)) Settings.fromJson(JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not read PoxShapes settings: {}", e.toString());
        }
    }

    public static void saveSettings() {
        write(dir().resolve("settings.json"), Settings.toJson());
    }

    // ------------------------------------------------------------------ world key
    public static String currentWorldKey(MinecraftClient client) {
        try {
            IntegratedServer server = client.getServer();
            // the folder: two worlds can have the same name, but never the same folder
            if (server != null) return "world_" + unique(folder(server));
            ServerInfo info = client.getCurrentServerEntry();
            if (info != null && info.isRealm() && info.name != null) return "realm_" + unique(info.name);     // the address changes
            if (info != null && info.isLocal() && info.name != null) return "lan_" + unique(info.name);       // so does the port
            if (info != null && info.address != null) return "server_" + clean(info.address);
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not determine world name: {}", e.toString());
        }
        return "default";
    }

    private static String folder(IntegratedServer server) {
        Path p = server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName();
        return p == null ? server.getSaveProperties().getLevelName() : p.toString();
    }

    /** The key up to 1.56.1: made from the world's name, so worlds with the same name (or a name in other letters) shared everything. */
    private static String oldWorldKey(MinecraftClient client) {
        try {
            ServerInfo info = client.getCurrentServerEntry();
            IntegratedServer server = client.getServer();
            if (server != null) return "world_" + clean(server.getSaveProperties().getLevelName());
            if (info != null && info.address != null) return "server_" + clean(info.address);
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * Takes over what this world had under its old key: shapes, notes and zones, remembered chests. The old files stay, another
     * world with the same name takes its copy from them too.
     * @return true when shapes were taken over that another world has too
     */
    static boolean takeOver(MinecraftClient client, String key) {
        String old = oldWorldKey(client);
        if (old == null || old.equals(key)) return false;
        Path w = dir().resolve("worlds"), c = dir().resolve("chests");
        if (Files.exists(w.resolve(key + ".json"))) return false;
        boolean any = false;
        for (Path[] p : new Path[][]{{w.resolve(old + ".json"), w.resolve(key + ".json")}, {w.resolve(old + ".plan.json"), w.resolve(key + ".plan.json")},
                {c.resolve(old + ".json"), c.resolve(key + ".json")}}) {
            try {
                if (!Files.exists(p[0]) || Files.exists(p[1])) continue;
                Files.copy(p[0], p[1]);
                any |= p[0].getFileName().toString().equals(old + ".json") && p[0].getParent().equals(w);
            } catch (Exception e) {
                PoxShapes.LOG.warn("PoxShapes: could not take over {}: {}", p[0], e.toString());
            }
        }
        IntegratedServer server = client.getServer();
        if (!any || server == null) return false;
        String mine = folder(server), base = old.substring("world_".length());
        try (var l = Files.list(server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize().getParent())) {
            return l.anyMatch(p -> { String n = p.getFileName().toString(), c2 = clean(n); return !n.equals(mine) && Files.isDirectory(p) && (c2.equals(base) || c2.startsWith(base + "__")); });
        } catch (Exception e) {
            return false;
        }
    }

    /** {@link #clean}, but never the same for two different names: a short number behind it when something was lost. */
    static String unique(String s) {
        String l = s.toLowerCase(java.util.Locale.ROOT), c = clean(s);
        if (l.matches("[a-z0-9. -]{1,80}")) return c;
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(l.getBytes(StandardCharsets.UTF_8));
        return (c.length() > 70 ? c.substring(0, 70) : c) + "-" + Long.toHexString(crc.getValue());
    }

    static String clean(String s) {
        String c = s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
        if (c.length() > 80) c = c.substring(0, 80);
        return c.isEmpty() ? "unnamed" : c;
    }

    // ------------------------------------------------------------------ shapes
    public static int loadShapes(String key, List<Shape> into) {
        into.clear();
        Path f = dir().resolve("worlds").resolve(key + ".json");
        damaged = null;
        Path good = f.resolveSibling(key + ".json.bak");
        if (!Files.exists(f)) return -1;
        try {
            int sel = shapesFromJson(JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject(), into);
            if (unread == 0) {
                Files.copy(f, good, StandardCopyOption.REPLACE_EXISTING);
                return sel;
            }
            keep(f, key);
            return sel;
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not read PoxShapes shapes for {}: {}", key, e.toString());
            keep(f, key);
        }
        // nothing to read at all: the state when the world was opened last time
        into.clear();
        try {
            if (Files.exists(good)) {
                int sel = shapesFromJson(JsonParser.parseString(Files.readString(good, StandardCharsets.UTF_8)).getAsJsonObject(), into);
                damaged = "The saved shapes were damaged: this is how they were last time";
                return sel;
            }
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not read {}: {}", good, e.toString());
            into.clear();
        }
        return -1;
    }

    /** What to tell the player about the file read last, null when it was fine. */
    static String damaged;
    /** Shapes that could not be read by the last {@link #shapesFromJson}. */
    private static int unread;

    /** The next save writes the file again, so a damaged one is put aside first. */
    private static void keep(Path f, String key) {
        try {
            Path to = f.resolveSibling(key + ".damaged-" + System.currentTimeMillis() / 1000 + ".json");
            Files.copy(f, to, StandardCopyOption.REPLACE_EXISTING);
            damaged = (unread > 0 ? unread + (unread == 1 ? " shape" : " shapes") : "The shapes of this world") + " could not be read (kept in " + to.getFileName() + ")";
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not keep {}: {}", f, e.toString());
        }
    }

    /** Reads {"shapes": [...], "selected": n} into the list (appends). @return selected index or -1 */
    public static int shapesFromJson(JsonObject root, List<Shape> into) {
        unread = 0;
        for (JsonElement el : root.getAsJsonArray("shapes")) {
            try {
                into.add(shapeFromJson(el.getAsJsonObject()));
            } catch (Exception e) {          // one damaged entry must not cost the others
                unread++;
                PoxShapes.LOG.warn("PoxShapes: a shape could not be read: {}", e.toString());
            }
        }
        return root.has("selected") ? root.get("selected").getAsInt() : (into.isEmpty() ? -1 : 0);
    }

    private static Shape shapeFromJson(JsonObject o) {
        Shape s = new Shape(ShapeType.byId(str(o, "type", "circle")), str(o, "name", "Shape"));
        s.dim = str(o, "dim", s.dim);
        s.x = o.get("x").getAsInt(); s.y = o.get("y").getAsInt(); s.z = o.get("z").getAsInt();
        if (o.has("visible")) s.visible = o.get("visible").getAsBoolean();
        if (o.has("color")) s.color = o.get("color").getAsInt() & 0xFFFFFF;
        if (o.has("alpha")) s.alpha = Math.max(0.05f, Math.min(1f, o.get("alpha").getAsFloat()));
        if (o.has("turn")) s.turn = o.get("turn").getAsInt() & 3;
        if (o.has("mirrorX")) s.mirrorX = o.get("mirrorX").getAsBoolean();
        if (o.has("mirrorZ")) s.mirrorZ = o.get("mirrorZ").getAsBoolean();
        if (o.has("locked")) s.locked = o.get("locked").getAsBoolean();
        s.group = str(o, "group", "");
        s.text = str(o, "text", s.text);
        s.note = str(o, "note", "");
        s.demolish = o.has("demolish") && o.get("demolish").getAsBoolean();
        s.alone = o.has("alone") && o.get("alone").getAsBoolean();
        s.route = str(o, "route", "");
        if (o.has("buildMs")) s.buildMs = o.get("buildMs").getAsLong();
        if (o.has("rep")) { s.rep = o.get("rep").getAsInt(); s.repX = o.get("repX").getAsInt(); s.repY = o.get("repY").getAsInt(); s.repZ = o.get("repZ").getAsInt(); }
        if (o.has("placedMine")) s.placedMine = o.get("placedMine").getAsInt();
        if (o.has("days")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("days").entrySet())
            try { s.days.put(Integer.parseInt(e.getKey()), e.getValue().getAsInt()); } catch (NumberFormatException ignored) {}
        s.blueprint = str(o, "blueprint", "");
        s.foot = str(o, "foot", "");
        s.block = str(o, "block", "");
        if (o.has("mods") && o.get("mods").isJsonObject()) s.mods.fromJson(o.getAsJsonObject("mods"));
        if (o.has("swaps")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("swaps").entrySet()) s.swaps.put(e.getKey(), e.getValue().getAsString());
        }
        if (o.has("removed")) {
            java.util.List<Integer> l = new java.util.ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("removed")) l.add(e.getAsInt());
            for (int i = 0; i + 2 < l.size(); i += 3) s.removed.add(dev.poxshapes.shape.BlueprintModel.pack(l.get(i), l.get(i + 1), l.get(i + 2)));
            s.removedAt = o.has("removedAt") ? o.get("removedAt").getAsInt() : s.facing();
        }
        if (o.has("part")) try {
            String[] q = o.get("part").getAsString().split(",");
            int[] b = new int[6];
            for (int i = 0; i < 6; i++) b[i] = Integer.parseInt(q[i].trim());
            s.part = b;
        } catch (Exception ignored) {}
        if (o.has("params")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("params").entrySet()) {
                try { s.values.put(e.getKey(), e.getValue().getAsDouble()); } catch (Exception ignored) {}
            }
        }
        return s;
    }

    public static JsonObject shapesToJson(List<Shape> shapes, int selected) {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("selected", selected);
        JsonArray arr = new JsonArray();
        for (Shape s : shapes) {
            JsonObject o = new JsonObject();
            o.addProperty("name", s.name);
            o.addProperty("type", s.type.id);
            o.addProperty("dim", s.dim);
            o.addProperty("x", s.x); o.addProperty("y", s.y); o.addProperty("z", s.z);
            o.addProperty("visible", s.visible);
            o.addProperty("color", s.color);
            o.addProperty("alpha", s.alpha);
            if (s.turn != 0) o.addProperty("turn", s.turn);
            if (s.mirrorX) o.addProperty("mirrorX", true);
            if (s.mirrorZ) o.addProperty("mirrorZ", true);
            if (s.locked) o.addProperty("locked", true);
            if (s.demolish) o.addProperty("demolish", true);
            if (s.alone) o.addProperty("alone", true);
            if (!s.route.isEmpty()) o.addProperty("route", s.route);
            if (s.rep > 1) { o.addProperty("rep", s.rep); o.addProperty("repX", s.repX); o.addProperty("repY", s.repY); o.addProperty("repZ", s.repZ); }
            if (s.buildMs > 0) o.addProperty("buildMs", s.buildMs);
            if (s.placedMine != 0) o.addProperty("placedMine", s.placedMine);
            if (!s.days.isEmpty()) {
                JsonObject dd = new JsonObject();
                for (Map.Entry<Integer, Integer> e : s.days.entrySet()) dd.addProperty(Integer.toString(e.getKey()), e.getValue());
                o.add("days", dd);
            }
            if (!s.group.isEmpty()) o.addProperty("group", s.group);
            if (s.type.id.equals("text")) o.addProperty("text", s.text);
            if (!s.note.isEmpty()) o.addProperty("note", s.note);
            if (s.type.id.equals("blueprint")) o.addProperty("blueprint", s.blueprint);
            if (!s.foot.isEmpty()) o.addProperty("foot", s.foot);
            if (!s.block.isEmpty()) o.addProperty("block", s.block);
            if (s.mods.any()) o.add("mods", s.mods.toJson());
            if (!s.swaps.isEmpty()) {
                JsonObject sw = new JsonObject();
                for (Map.Entry<String, String> e : s.swaps.entrySet()) sw.addProperty(e.getKey(), e.getValue());
                o.add("swaps", sw);
            }
            if (!s.removed.isEmpty()) {
                JsonArray ra = new JsonArray();
                for (long k : s.removed) {
                    ra.add(new com.google.gson.JsonPrimitive(dev.poxshapes.shape.BlueprintModel.x(k)));
                    ra.add(new com.google.gson.JsonPrimitive(dev.poxshapes.shape.BlueprintModel.y(k)));
                    ra.add(new com.google.gson.JsonPrimitive(dev.poxshapes.shape.BlueprintModel.z(k)));
                }
                o.add("removed", ra);
                if (s.removedAt != s.facing()) o.addProperty("removedAt", s.removedAt);      // turned a moment ago
            }
            if (s.part != null) { StringBuilder b = new StringBuilder(); for (int v : s.part) b.append(b.length() > 0 ? "," : "").append(v); o.addProperty("part", b.toString()); }
            JsonObject p = new JsonObject();
            for (Map.Entry<String, Double> e : s.values.entrySet()) p.addProperty(e.getKey(), e.getValue());
            o.add("params", p);
            arr.add(o);
        }
        root.add("shapes", arr);
        return root;
    }

    public static void saveShapes(String key, List<Shape> shapes, int selected) {
        if (key == null) return;
        write(dir().resolve("worlds").resolve(key + ".json"), shapesToJson(shapes, selected));
    }

    // ------------------------------------------------------------------ presets (shared by all worlds)
    public static List<Shape> loadPresets() {
        List<Shape> list = new java.util.ArrayList<>();
        Path f = dir().resolve("presets.json");
        if (!Files.exists(f)) return list;
        try {
            shapesFromJson(JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject(), list);
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not read PoxShapes presets: {}", e.toString());
        }
        return list;
    }

    public static void savePresets(List<Shape> presets) {
        write(dir().resolve("presets.json"), shapesToJson(presets, 0));
    }

    // ------------------------------------------------------------------ share codes
    private static final String CODE_PREFIX = "POXSHAPES1:";

    /** Compact, chat-safe code: prefix + base64url(deflate(json)). */
    public static String toCode(List<Shape> shapes) {
        byte[] json = shapesToJson(shapes, 0).toString().getBytes(StandardCharsets.UTF_8);
        java.util.zip.Deflater d = new java.util.zip.Deflater(9);
        d.setInput(json);
        d.finish();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return CODE_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    /** @return the shapes in the code, or null if the text holds no valid code */
    public static List<Shape> fromCode(String text) {
        if (text == null) return null;
        int i = text.indexOf(CODE_PREFIX);
        if (i < 0) return null;
        String body = text.substring(i + CODE_PREFIX.length()).trim();
        int end = 0;
        while (end < body.length() && (Character.isLetterOrDigit(body.charAt(end)) || body.charAt(end) == '-' || body.charAt(end) == '_')) end++;
        body = body.substring(0, end);
        try {
            byte[] data = java.util.Base64.getUrlDecoder().decode(body);
            java.util.zip.Inflater inf = new java.util.zip.Inflater();
            inf.setInput(data);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                out.write(buf, 0, n);
                if (out.size() > 4_000_000) break;
            }
            inf.end();
            List<Shape> list = new java.util.ArrayList<>();
            shapesFromJson(JsonParser.parseString(out.toString(StandardCharsets.UTF_8)).getAsJsonObject(), list);
            return list.isEmpty() ? null : list;
        } catch (Exception e) {
            return null;
        }
    }

    static String str(JsonObject o, String k, String d) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : d;
    }

    static void write(Path f, JsonObject o) {
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(o), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not save {}: {}", f, e.toString());
        }
    }
}
