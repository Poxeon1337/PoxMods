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
            ServerInfo info = client.getCurrentServerEntry();
            if (info != null && info.address != null) return "server_" + clean(info.address);
            IntegratedServer server = client.getServer();
            if (server != null) return "world_" + clean(server.getSaveProperties().getLevelName());
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not determine world name: {}", e.toString());
        }
        return "default";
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
        if (!Files.exists(f)) return -1;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            return shapesFromJson(root, into);
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not read PoxShapes shapes for {}: {}", key, e.toString());
            return -1;
        }
    }

    /** Reads {"shapes": [...], "selected": n} into the list (appends). @return selected index or -1 */
    public static int shapesFromJson(JsonObject root, List<Shape> into) {
        for (JsonElement el : root.getAsJsonArray("shapes")) {
            JsonObject o = el.getAsJsonObject();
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
            if (o.has("mods") && o.get("mods").isJsonObject()) s.mods.fromJson(o.getAsJsonObject("mods"));
            if (o.has("swaps")) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("swaps").entrySet()) s.swaps.put(e.getKey(), e.getValue().getAsString());
            }
            if (o.has("removed")) {
                java.util.List<Integer> l = new java.util.ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("removed")) l.add(e.getAsInt());
                for (int i = 0; i + 2 < l.size(); i += 3) s.removed.add(dev.poxshapes.shape.BlueprintModel.pack(l.get(i), l.get(i + 1), l.get(i + 2)));
            }
            if (o.has("params")) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("params").entrySet()) {
                    try { s.values.put(e.getKey(), e.getValue().getAsDouble()); } catch (Exception ignored) {}
                }
            }
            into.add(s);
        }
        return root.has("selected") ? root.get("selected").getAsInt() : (into.isEmpty() ? -1 : 0);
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
            }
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
