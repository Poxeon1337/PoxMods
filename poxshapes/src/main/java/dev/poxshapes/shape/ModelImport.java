package dev.poxshapes.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 3D models made of textured boxes become blueprints: every block gets the colour the model has at that spot, and
 * the nearest block of the chosen set stands for it.
 * <p>
 * Reads Blockbench projects (.bbmodel, textures inside the file), Bedrock geometry (.geo.json with a .png next to
 * it) and Java block / item models (.json with their .png). Only boxes are read (no free meshes). Parts keep their
 * place and turn as in the model (bones / groups with pivot and rotation, single boxes with their own rotation).
 */
public final class ModelImport {
    private ModelImport() {}

    /** Faces of a box in this order: east (+x), west (-x), up, down, south (+z), north (-z). */
    private static final String[] FACES = {"east", "west", "up", "down", "south", "north"};
    private static final int NO_COLOR = 0xFFC8C8C8;

    // ------------------------------------------------------------------ files
    public static boolean supported(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".bbmodel") || n.endsWith(".json");
    }

    /** Model files in a folder and its sub folders (relative paths, sorted). */
    public static List<String> list(Path dir) {
        List<String> out = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) return out;
        try (Stream<Path> s = Files.walk(dir, 4)) {
            s.filter(Files::isRegularFile).filter(ModelImport::supported)
                    .forEach(p -> out.add(dir.relativize(p).toString().replace('\\', '/')));
        } catch (IOException ignored) {}
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Blueprint name from a file name: "pets/Robot.geo.json" becomes "Robot". */
    public static String nameOf(String file) {
        String n = file.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        String low = n.toLowerCase(Locale.ROOT);
        for (String e : new String[]{".geo.json", ".bbmodel", ".json"}) if (low.endsWith(e)) return n.substring(0, n.length() - e.length());
        return n;
    }

    // ------------------------------------------------------------------ model
    /** A texture with the size its UV numbers count in. */
    static final class Tex {
        final BufferedImage img;
        final double uvW, uvH;
        Tex(BufferedImage img, double uvW, double uvH) { this.img = img; this.uvW = uvW; this.uvH = uvH; }
    }

    /** One side of a box: where it lies on the texture. */
    static final class Face {
        double u0, v0, u1, v1;
        int rot;          // 0, 90, 180, 270
        int tex = -1;     // -1 = the side is not drawn
    }

    /** A box with its place in the model: p_model = m * p + t. */
    static final class Cube {
        final double[] from = new double[3], to = new double[3];
        double inflate;
        double[] m = IDENTITY, t = new double[3];
        final Face[] faces = new Face[6];
    }

    /** A loaded model. */
    public static final class Model {
        final List<Cube> cubes = new ArrayList<>();
        final List<Tex> textures = new ArrayList<>();
        /** Parts that are not boxes and were left out. */
        public int skipped;
        /** What to tell the player (no texture found, parts left out), or null. */
        public String note;
        public int boxes() { return cubes.size(); }
        /** Size in model pixels: {x, y, z}. */
        public double[] size() {
            double[] b = bounds();
            return new double[]{b[3] - b[0], b[4] - b[1], b[5] - b[2]};
        }
        double[] bounds() {
            double[] b = {1e9, 1e9, 1e9, -1e9, -1e9, -1e9};
            for (Cube c : cubes) for (int k = 0; k < 8; k++) {
                double[] p = apply(c.m, c.t, new double[]{(k & 1) == 0 ? c.from[0] - c.inflate : c.to[0] + c.inflate,
                        (k & 2) == 0 ? c.from[1] - c.inflate : c.to[1] + c.inflate, (k & 4) == 0 ? c.from[2] - c.inflate : c.to[2] + c.inflate});
                for (int a = 0; a < 3; a++) { b[a] = Math.min(b[a], p[a]); b[a + 3] = Math.max(b[a + 3], p[a]); }
            }
            return cubes.isEmpty() ? new double[6] : b;
        }
    }

    // ------------------------------------------------------------------ maths
    private static final double[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /** Rotation matrix for angles in degrees, turned around x first, then y, then z. */
    static double[] rotation(double rx, double ry, double rz) {
        double a = Math.toRadians(rx), b = Math.toRadians(ry), c = Math.toRadians(rz);
        double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b), cc = Math.cos(c), sc = Math.sin(c);
        // Rz * Ry * Rx
        return new double[]{
                cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa,
                sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa,
                -sb, cb * sa, cb * ca};
    }

    static double[] mul(double[] a, double[] b) {
        double[] r = new double[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++)
            r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
        return r;
    }

    static double[] apply(double[] m, double[] t, double[] p) {
        return new double[]{m[0] * p[0] + m[1] * p[1] + m[2] * p[2] + t[0], m[3] * p[0] + m[4] * p[1] + m[5] * p[2] + t[1],
                m[6] * p[0] + m[7] * p[1] + m[8] * p[2] + t[2]};
    }

    /** A place in the model: matrix and shift. */
    private record Xf(double[] m, double[] t) {
        static final Xf NONE = new Xf(IDENTITY, new double[3]);

        /** This place, then a turn around a pivot inside it. */
        Xf turned(double[] pivot, double[] rot) {
            if (rot[0] == 0 && rot[1] == 0 && rot[2] == 0) return this;
            double[] r = rotation(rot[0], rot[1], rot[2]);
            // p -> pivot + r * (p - pivot)
            double[] rp = apply(r, new double[3], pivot);
            double[] shift = {pivot[0] - rp[0], pivot[1] - rp[1], pivot[2] - rp[2]};
            return new Xf(mul(m, r), apply(m, t, shift));
        }
    }

    // ------------------------------------------------------------------ reading
    public static Model load(Path file) throws IOException {
        JsonObject root;
        try {
            root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("not a model file");
        }
        Model m = new Model();
        String low = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (low.endsWith(".bbmodel") || (root.has("meta") && root.has("elements") && root.has("outliner"))) blockbench(root, file, m);
        else if (bedrockGeometry(root) != null) bedrock(root, file, m);
        else if (root.has("elements")) javaModel(root, file, m);
        else throw new IOException("no model in this file");
        if (m.cubes.isEmpty()) throw new IOException(m.skipped > 0 ? "only free meshes in this model - boxes are needed" : "no boxes in this model");
        List<String> notes = new ArrayList<>();
        if (m.textures.isEmpty()) notes.add("no texture found - put the .png next to the model");
        if (m.skipped > 0) notes.add(m.skipped + (m.skipped == 1 ? " part is" : " parts are") + " not a box and left out");
        m.note = notes.isEmpty() ? null : String.join("; ", notes);
        return m;
    }

    private static double[] vec(JsonElement e, double def) {
        double[] v = {def, def, def};
        if (e != null && e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            for (int i = 0; i < Math.min(3, a.size()); i++) v[i] = num(a.get(i), def);
        }
        return v;
    }

    private static double num(JsonElement e, double def) {
        try { return e == null || e.isJsonNull() ? def : e.getAsDouble(); } catch (RuntimeException ex) { return def; }
    }

    private static boolean bool(JsonElement e, boolean def) {
        try { return e == null || e.isJsonNull() ? def : e.getAsBoolean(); } catch (RuntimeException ex) { return def; }
    }

    private static String str(JsonElement e) {
        try { return e == null || e.isJsonNull() ? null : e.getAsString(); } catch (RuntimeException ex) { return null; }
    }

    private static BufferedImage png(Path p) {
        try { return Files.isRegularFile(p) ? javax.imageio.ImageIO.read(p.toFile()) : null; } catch (Exception e) { return null; }
    }

    /** The picture for a model file: the same name as .png, else the only .png in the folder. */
    private static BufferedImage textureNextTo(Path file, String... names) {
        Path dir = file.toAbsolutePath().getParent();
        if (dir == null) return null;
        List<String> tries = new ArrayList<>();
        for (String n : names) if (n != null && !n.isBlank()) {
            String base = n.replace('\\', '/');
            base = base.substring(base.lastIndexOf('/') + 1);
            if (base.contains(":")) base = base.substring(base.indexOf(':') + 1);
            tries.add(base.toLowerCase(Locale.ROOT).endsWith(".png") ? base : base + ".png");
        }
        tries.add(nameOf(file.getFileName().toString()) + ".png");
        for (String n : tries) {
            BufferedImage img = png(dir.resolve(n));
            if (img != null) return img;
        }
        try (Stream<Path> s = Files.list(dir)) {
            List<Path> pngs = s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).toList();
            // a file whose name starts like the model, else the only picture there
            String base = nameOf(file.getFileName().toString()).toLowerCase(Locale.ROOT);
            for (Path p : pngs) if (p.getFileName().toString().toLowerCase(Locale.ROOT).startsWith(base)) return png(p);
            if (pngs.size() == 1) return png(pngs.get(0));
        } catch (IOException ignored) {}
        return null;
    }

    /** Box UV: the six sides unfolded around one corner of the texture. */
    private static void boxUv(Cube c, double offU, double offV, boolean mirror, int tex) {
        double sx = Math.floor(c.to[0] - c.from[0] + 1e-7), sy = Math.floor(c.to[1] - c.from[1] + 1e-7), sz = Math.floor(c.to[2] - c.from[2] + 1e-7);
        // {u, v, width, height} per side, in the FACES order
        double[][] l = {
                {0, sz, sz, sy},                 // east
                {sz + sx, sz, sz, sy},           // west
                {sz + sx, sz, -sx, -sz},         // up
                {sz + sx * 2, 0, -sx, sz},       // down
                {sz * 2 + sx, sz, sx, sy},       // south
                {sz, sz, sx, sy}};               // north
        if (mirror) {
            for (double[] f : l) { f[0] += f[2]; f[2] = -f[2]; }
            double[] e = l[0];
            l[0] = l[1];
            l[1] = e;
        }
        for (int i = 0; i < 6; i++) {
            Face f = c.faces[i] == null ? (c.faces[i] = new Face()) : c.faces[i];
            f.u0 = l[i][0] + offU; f.v0 = l[i][1] + offV; f.u1 = f.u0 + l[i][2]; f.v1 = f.v0 + l[i][3];
            f.rot = 0;
            if (f.tex != -2) f.tex = tex;
        }
        for (int i = 0; i < 6; i++) if (c.faces[i].tex == -2) c.faces[i].tex = -1;
    }

    // ---- Blockbench project
    private static void blockbench(JsonObject root, Path file, Model m) {
        JsonObject meta = root.has("meta") && root.get("meta").isJsonObject() ? root.getAsJsonObject("meta") : new JsonObject();
        String format = str(meta.get("model_format"));
        boolean bones = !"java_block".equals(format);      // block models: groups are only folders
        boolean projectBoxUv = bool(meta.get("box_uv"), false);
        double resW = 16, resH = 16;
        if (root.has("resolution") && root.get("resolution").isJsonObject()) {
            resW = num(root.getAsJsonObject("resolution").get("width"), 16);
            resH = num(root.getAsJsonObject("resolution").get("height"), 16);
        }
        if (root.has("textures") && root.get("textures").isJsonArray()) for (JsonElement te : root.getAsJsonArray("textures")) {
            if (!te.isJsonObject()) { m.textures.add(null); continue; }
            JsonObject t = te.getAsJsonObject();
            BufferedImage img = null;
            String src = str(t.get("source"));
            if (src != null && src.startsWith("data:") && src.contains(",")) {
                try { img = javax.imageio.ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(src.substring(src.indexOf(',') + 1).trim()))); }
                catch (Exception ignored) {}
            }
            if (img == null) img = textureNextTo(file, str(t.get("name")), str(t.get("relative_path")), str(t.get("path")));
            double uw = num(t.get("uv_width"), 0), uh = num(t.get("uv_height"), 0);
            m.textures.add(img == null ? null : new Tex(img, uw > 0 ? uw : resW, uh > 0 ? uh : resH));
        }
        boolean anyTex = m.textures.stream().anyMatch(t -> t != null);
        if (!anyTex) m.textures.clear();

        Map<String, JsonObject> elements = new HashMap<>(), groups = new HashMap<>();
        List<String> order = new ArrayList<>();
        JsonElement els = root.has("elements") ? root.get("elements") : root.get("cubes");
        if (els != null && els.isJsonArray()) for (JsonElement e : els.getAsJsonArray()) if (e.isJsonObject()) {
            String id = str(e.getAsJsonObject().get("uuid"));
            if (id == null) id = "#" + order.size();
            elements.put(id, e.getAsJsonObject());
            order.add(id);
        }
        if (root.has("groups") && root.get("groups").isJsonArray()) for (JsonElement e : root.getAsJsonArray("groups")) if (e.isJsonObject()) {
            String id = str(e.getAsJsonObject().get("uuid"));
            if (id != null) groups.put(id, e.getAsJsonObject());
        }
        Set<String> done = new HashSet<>();
        if (root.has("outliner") && root.get("outliner").isJsonArray())
            outliner(root.getAsJsonArray("outliner"), Xf.NONE, elements, groups, done, bones, projectBoxUv, m, 0);
        for (String id : order) if (done.add(id)) bbCube(elements.get(id), Xf.NONE, projectBoxUv, m);
    }

    private static void outliner(JsonArray list, Xf at, Map<String, JsonObject> elements, Map<String, JsonObject> groups, Set<String> done,
                                 boolean bones, boolean boxUv, Model m, int depth) {
        if (depth > 64) return;
        for (JsonElement e : list) {
            if (e.isJsonPrimitive()) {
                String id = str(e);
                if (id != null && elements.containsKey(id) && done.add(id)) bbCube(elements.get(id), at, boxUv, m);
            } else if (e.isJsonObject()) {
                JsonObject node = e.getAsJsonObject();
                String id = str(node.get("uuid"));
                // the group's own values are in the outliner (older files) or in the list of groups
                JsonObject g = node.has("origin") || node.has("rotation") || id == null || !groups.containsKey(id) ? node : groups.get(id);
                Xf next = bones ? at.turned(vec(g.get("origin"), 0), vec(g.get("rotation"), 0)) : at;
                if (node.has("children") && node.get("children").isJsonArray())
                    outliner(node.getAsJsonArray("children"), next, elements, groups, done, bones, boxUv, m, depth + 1);
            }
        }
    }

    private static void bbCube(JsonObject el, Xf at, boolean projectBoxUv, Model m) {
        String type = str(el.get("type"));
        if (type != null && !type.equals("cube")) {
            if (type.equals("mesh") || type.equals("texture_mesh") || type.equals("spline_mesh") || type.equals("billboard")) m.skipped++;
            return;
        }
        if (!el.has("from") || !el.has("to")) return;
        if (!bool(el.get("visibility"), true) || !bool(el.get("export"), true)) return;
        Cube c = new Cube();
        double[] from = vec(el.get("from"), 0), to = vec(el.get("to"), 0);
        for (int a = 0; a < 3; a++) { c.from[a] = Math.min(from[a], to[a]); c.to[a] = Math.max(from[a], to[a]); }
        c.inflate = num(el.get("inflate"), 0);
        Xf x = at.turned(vec(el.get("origin"), 0), vec(el.get("rotation"), 0));
        c.m = x.m();
        c.t = x.t();
        JsonObject faces = el.has("faces") && el.get("faces").isJsonObject() ? el.getAsJsonObject("faces") : new JsonObject();
        for (int i = 0; i < 6; i++) {
            Face f = c.faces[i] = new Face();
            JsonObject fo = faces.has(FACES[i]) && faces.get(FACES[i]).isJsonObject() ? faces.getAsJsonObject(FACES[i]) : null;
            if (fo == null) { f.tex = 0; continue; }
            JsonElement tx = fo.get("texture");
            // null = this side is switched off; a number = that texture; anything else = the first texture
            if (fo.has("texture") && tx.isJsonNull()) f.tex = -2;
            else {
                int idx = tx != null && tx.isJsonPrimitive() && tx.getAsJsonPrimitive().isNumber() ? tx.getAsInt() : 0;
                f.tex = idx >= 0 && idx < m.textures.size() && m.textures.get(idx) != null ? idx : 0;
            }
            if (fo.has("uv") && fo.get("uv").isJsonArray() && fo.getAsJsonArray("uv").size() >= 4) {
                JsonArray uv = fo.getAsJsonArray("uv");
                f.u0 = num(uv.get(0), 0); f.v0 = num(uv.get(1), 0); f.u1 = num(uv.get(2), 0); f.v1 = num(uv.get(3), 0);
            }
            f.rot = (int) Math.floorMod(Math.round(num(fo.get("rotation"), 0)), 360);
        }
        boolean box = el.has("box_uv") ? bool(el.get("box_uv"), projectBoxUv) : projectBoxUv;
        if (box) {
            double[] off = {0, 0};
            if (el.has("uv_offset") && el.get("uv_offset").isJsonArray() && el.getAsJsonArray("uv_offset").size() >= 2) {
                off[0] = num(el.getAsJsonArray("uv_offset").get(0), 0);
                off[1] = num(el.getAsJsonArray("uv_offset").get(1), 0);
            }
            int tex = 0;
            for (Face f : c.faces) if (f.tex >= 0) { tex = f.tex; break; }
            boxUv(c, off[0], off[1], bool(el.get("mirror_uv"), false), tex);
        } else for (Face f : c.faces) if (f.tex == -2) f.tex = -1;
        m.cubes.add(c);
    }

    // ---- Bedrock geometry
    private static JsonObject bedrockGeometry(JsonObject root) {
        if (root.has("minecraft:geometry") && root.get("minecraft:geometry").isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray("minecraft:geometry")) if (e.isJsonObject() && e.getAsJsonObject().has("bones")) return e.getAsJsonObject();
            return null;
        }
        for (String k : root.keySet()) if (k.startsWith("geometry.") && root.get(k).isJsonObject() && root.getAsJsonObject(k).has("bones")) return root.getAsJsonObject(k);
        return null;
    }

    private static void bedrock(JsonObject root, Path file, Model m) {
        JsonObject geo = bedrockGeometry(root);
        JsonObject desc = geo.has("description") && geo.get("description").isJsonObject() ? geo.getAsJsonObject("description") : geo;
        double tw = num(desc.has("texture_width") ? desc.get("texture_width") : desc.get("texturewidth"), 64);
        double th = num(desc.has("texture_height") ? desc.get("texture_height") : desc.get("textureheight"), 64);
        BufferedImage img = textureNextTo(file);
        if (img != null) m.textures.add(new Tex(img, tw, th));
        Map<String, JsonObject> bones = new HashMap<>();
        List<JsonObject> list = new ArrayList<>();
        if (geo.get("bones").isJsonArray()) for (JsonElement e : geo.getAsJsonArray("bones")) if (e.isJsonObject()) {
            JsonObject b = e.getAsJsonObject();
            list.add(b);
            String n = str(b.get("name"));
            if (n != null) bones.put(n.toLowerCase(Locale.ROOT), b);
        }
        Map<JsonObject, Xf> places = new HashMap<>();
        for (JsonObject b : list) {
            if (bool(b.get("neverRender"), false) || bool(b.get("never_render"), false)) continue;
            Xf at = bonePlace(b, bones, places, 0);
            boolean boneMirror = bool(b.get("mirror"), false);
            if (b.has("poly_mesh")) m.skipped++;
            if (!b.has("cubes") || !b.get("cubes").isJsonArray()) continue;
            for (JsonElement ce : b.getAsJsonArray("cubes")) {
                if (!ce.isJsonObject()) continue;
                JsonObject s = ce.getAsJsonObject();
                double[] o = vec(s.get("origin"), 0), size = vec(s.get("size"), 0);
                Cube c = new Cube();
                // Bedrock counts x the other way round
                c.from[0] = -(o[0] + size[0]); c.from[1] = o[1]; c.from[2] = o[2];
                for (int a = 0; a < 3; a++) c.to[a] = c.from[a] + size[a];
                c.inflate = num(s.has("inflate") ? s.get("inflate") : b.get("inflate"), 0);
                double[] pivot = vec(s.get("pivot"), 0), rot = vec(s.get("rotation"), 0);
                pivot[0] = -pivot[0]; rot[0] = -rot[0]; rot[1] = -rot[1];
                Xf x = at.turned(pivot, rot);
                c.m = x.m();
                c.t = x.t();
                JsonElement uv = s.get("uv");
                if (uv != null && uv.isJsonObject()) {
                    JsonObject u = uv.getAsJsonObject();
                    for (int i = 0; i < 6; i++) {
                        Face f = c.faces[i] = new Face();
                        if (!u.has(FACES[i]) || !u.get(FACES[i]).isJsonObject()) continue;
                        JsonObject fo = u.getAsJsonObject(FACES[i]);
                        JsonElement fu = fo.get("uv"), fs = fo.get("uv_size");
                        if (fu == null || !fu.isJsonArray() || fu.getAsJsonArray().size() < 2) continue;
                        double a0 = num(fu.getAsJsonArray().get(0), 0), b0 = num(fu.getAsJsonArray().get(1), 0), w, h;
                        if (fs != null && fs.isJsonArray() && fs.getAsJsonArray().size() >= 2) {
                            w = num(fs.getAsJsonArray().get(0), 0); h = num(fs.getAsJsonArray().get(1), 0);
                        } else {
                            w = i < 2 ? size[2] : size[0]; h = i == 2 || i == 3 ? size[2] : size[1];
                        }
                        f.u0 = a0; f.v0 = b0; f.u1 = a0 + w; f.v1 = b0 + h;
                        if (i == 2 || i == 3) { double x0 = f.u0, y0 = f.v0; f.u0 = f.u1; f.v0 = f.v1; f.u1 = x0; f.v1 = y0; }
                        f.rot = (int) Math.floorMod(Math.round(num(fo.get("uv_rotation"), 0)), 360);
                        f.tex = 0;
                    }
                } else {
                    double offU = 0, offV = 0;
                    if (uv != null && uv.isJsonArray() && uv.getAsJsonArray().size() >= 2) {
                        offU = num(uv.getAsJsonArray().get(0), 0); offV = num(uv.getAsJsonArray().get(1), 0);
                    }
                    boxUv(c, offU, offV, s.has("mirror") ? bool(s.get("mirror"), false) : boneMirror, 0);
                }
                m.cubes.add(c);
            }
        }
    }

    private static Xf bonePlace(JsonObject b, Map<String, JsonObject> bones, Map<JsonObject, Xf> places, int depth) {
        Xf known = places.get(b);
        if (known != null) return known;
        Xf parent = Xf.NONE;
        String pn = str(b.get("parent"));
        JsonObject p = pn == null ? null : bones.get(pn.toLowerCase(Locale.ROOT));
        if (p != null && p != b && depth < 64) parent = bonePlace(p, bones, places, depth + 1);
        double[] pivot = vec(b.get("pivot"), 0), rot = vec(b.get("rotation"), 0);
        pivot[0] = -pivot[0]; rot[0] = -rot[0]; rot[1] = -rot[1];
        Xf at = parent.turned(pivot, rot);
        places.put(b, at);
        return at;
    }

    // ---- Java block / item model
    private static void javaModel(JsonObject root, Path file, Model m) {
        Map<String, String> links = new HashMap<>();
        if (root.has("textures") && root.get("textures").isJsonObject())
            for (String k : root.getAsJsonObject("textures").keySet()) {
                String v = str(root.getAsJsonObject("textures").get(k));
                if (v != null) links.put(k, v);
            }
        Map<String, Integer> texIndex = new HashMap<>();
        for (JsonElement ee : root.getAsJsonArray("elements")) {
            if (!ee.isJsonObject()) continue;
            JsonObject el = ee.getAsJsonObject();
            Cube c = new Cube();
            double[] from = vec(el.get("from"), 0), to = vec(el.get("to"), 0);
            for (int a = 0; a < 3; a++) { c.from[a] = Math.min(from[a], to[a]); c.to[a] = Math.max(from[a], to[a]); }
            if (el.has("rotation") && el.get("rotation").isJsonObject()) {
                JsonObject r = el.getAsJsonObject("rotation");
                double[] rot = new double[3];
                String axis = str(r.get("axis"));
                rot["x".equals(axis) ? 0 : "z".equals(axis) ? 2 : 1] = num(r.get("angle"), 0);
                Xf x = Xf.NONE.turned(vec(r.get("origin"), 8), rot);
                c.m = x.m();
                c.t = x.t();
            }
            JsonObject faces = el.has("faces") && el.get("faces").isJsonObject() ? el.getAsJsonObject("faces") : new JsonObject();
            for (int i = 0; i < 6; i++) {
                Face f = c.faces[i] = new Face();
                if (!faces.has(FACES[i]) || !faces.get(FACES[i]).isJsonObject()) continue;
                JsonObject fo = faces.getAsJsonObject(FACES[i]);
                if (fo.has("uv") && fo.get("uv").isJsonArray() && fo.getAsJsonArray("uv").size() >= 4) {
                    JsonArray uv = fo.getAsJsonArray("uv");
                    f.u0 = num(uv.get(0), 0); f.v0 = num(uv.get(1), 0); f.u1 = num(uv.get(2), 0); f.v1 = num(uv.get(3), 0);
                } else {
                    // no UV given: the side shows the part of the texture it covers
                    double[] a = c.from, b = c.to;
                    double[] d = switch (i) {
                        case 0 -> new double[]{16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]};
                        case 1 -> new double[]{a[2], 16 - b[1], b[2], 16 - a[1]};
                        case 2 -> new double[]{a[0], a[2], b[0], b[2]};
                        case 3 -> new double[]{a[0], 16 - b[2], b[0], 16 - a[2]};
                        case 4 -> new double[]{a[0], 16 - b[1], b[0], 16 - a[1]};
                        default -> new double[]{16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]};
                    };
                    f.u0 = d[0]; f.v0 = d[1]; f.u1 = d[2]; f.v1 = d[3];
                }
                f.rot = (int) Math.floorMod(Math.round(num(fo.get("rotation"), 0)), 360);
                String key = str(fo.get("texture"));
                for (int hop = 0; hop < 8 && key != null && key.startsWith("#"); hop++) key = links.get(key.substring(1));
                if (key == null) key = links.isEmpty() ? "" : links.values().iterator().next();
                Integer idx = texIndex.get(key);
                if (idx == null) {
                    BufferedImage img = textureNextTo(file, key);
                    idx = -9;
                    if (img != null) { idx = m.textures.size(); m.textures.add(new Tex(img, 16, 16)); }
                    texIndex.put(key, idx);
                }
                f.tex = idx == -9 ? 0 : idx;
            }
            m.cubes.add(c);
        }
    }

    // ------------------------------------------------------------------ blocks
    /** Colour of a box at a spot inside it, read from the side that is nearest. 0 = nothing there (see-through). */
    private static int colorAt(Model m, Cube c, double[] p, double[] lo, double[] hi) {
        double[] depth = {hi[0] - p[0], p[0] - lo[0], hi[1] - p[1], p[1] - lo[1], hi[2] - p[2], p[2] - lo[2]};
        int best = -1;
        for (int i = 0; i < 6; i++) if (c.faces[i] != null && c.faces[i].tex >= 0 && (best < 0 || depth[i] < depth[best])) best = i;
        if (best < 0) return 0;
        Face f = c.faces[best];
        if (m.textures.isEmpty()) return NO_COLOR;
        Tex tex = f.tex < m.textures.size() ? m.textures.get(f.tex) : null;
        if (tex == null) return NO_COLOR;
        // position on the side, 0..1 from its first corner
        double fx = frac(p[0], c.from[0], c.to[0]), fy = frac(p[1], c.from[1], c.to[1]), fz = frac(p[2], c.from[2], c.to[2]);
        double s, t;
        switch (best) {
            case 0 -> { s = 1 - fz; t = 1 - fy; }
            case 1 -> { s = fz; t = 1 - fy; }
            case 2 -> { s = fx; t = fz; }
            case 3 -> { s = fx; t = 1 - fz; }
            case 4 -> { s = fx; t = 1 - fy; }
            default -> { s = 1 - fx; t = 1 - fy; }
        }
        for (int r = f.rot; r > 0; r -= 90) { double s0 = s; s = t; t = 1 - s0; }
        double u = f.u0 + s * (f.u1 - f.u0), v = f.v0 + t * (f.v1 - f.v0);
        int w = tex.img.getWidth(), h = tex.img.getHeight();
        // a film strip of frames: the first frame counts
        double frameH = w * tex.uvH / tex.uvW;
        if (frameH >= 1 && h >= frameH * 2) h = (int) Math.round(frameH);
        int px = (int) Math.floor(u / tex.uvW * w), py = (int) Math.floor(v / tex.uvH * h);
        // stay inside the part of the texture that belongs to this side
        int x0 = (int) Math.floor(Math.min(f.u0, f.u1) / tex.uvW * w + 1e-6), x1 = (int) Math.ceil(Math.max(f.u0, f.u1) / tex.uvW * w - 1e-6) - 1;
        int y0 = (int) Math.floor(Math.min(f.v0, f.v1) / tex.uvH * h + 1e-6), y1 = (int) Math.ceil(Math.max(f.v0, f.v1) / tex.uvH * h - 1e-6) - 1;
        px = Math.max(Math.min(x0, x1), Math.min(Math.max(x0, x1), px));
        py = Math.max(Math.min(y0, y1), Math.min(Math.max(y0, y1), py));
        if (px < 0 || py < 0 || px >= w || py >= tex.img.getHeight()) return 0;
        int argb = tex.img.getRGB(px, py);
        return (argb >>> 24) < 128 ? 0 : argb | 0xFF000000;
    }

    private static double frac(double v, double a, double b) {
        return b - a < 1e-9 ? 0.5 : Math.max(0.0005, Math.min(0.9995, (v - a) / (b - a)));
    }

    private static long key(int x, int y, int z) { return ((long) (x + 0x80000) << 42) | ((long) (y + 0x80000) << 21) | (z + 0x80000); }

    /** How many blocks across, high and deep the model is at a scale. */
    public static int[] blocks(Model m, double scale) {
        double[] s = m.size();
        return new int[]{(int) Math.max(1, Math.ceil(s[0] * scale - 1e-6)), (int) Math.max(1, Math.ceil(s[1] * scale - 1e-6)), (int) Math.max(1, Math.ceil(s[2] * scale - 1e-6))};
    }

    /**
     * Turns the model into blocks.
     *
     * @param scale  blocks per model pixel (1 = a pixel of the model is one block)
     * @param ids    blocks that may be used
     * @param colors their colours (0xRRGGBB), same order
     * @param hollow leave out the blocks nobody can see
     */
    public static Blueprint blueprint(Model m, String name, double scale, String[] ids, int[] colors, boolean hollow) throws IOException {
        if (ids.length == 0) throw new IOException("no blocks to choose from");
        int[] dim = blocks(m, scale);
        if ((long) dim[0] * dim[1] * dim[2] > 40_000_000L || dim[0] > 1024 || dim[1] > 1024 || dim[2] > 1024)
            throw new IOException("too big (" + dim[0] + " x " + dim[1] + " x " + dim[2] + ") - use a smaller size");
        // per block: how deep inside its box (the box whose surface is nearest decides the colour) and the colour
        HashMap<Long, long[]> grid = new HashMap<>();
        double half = 0.5 / scale;
        for (Cube c : m.cubes) {
            double[] lo = new double[3], hi = new double[3];
            for (int a = 0; a < 3; a++) {
                lo[a] = c.from[a] - c.inflate;
                hi[a] = c.to[a] + c.inflate;
                // flat parts get one block of thickness
                if ((hi[a] - lo[a]) * scale < 1) { double mid = (lo[a] + hi[a]) / 2; lo[a] = mid - half; hi[a] = mid + half; }
            }
            int[] mn = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, mx = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int k = 0; k < 8; k++) {
                double[] p = apply(c.m, c.t, new double[]{(k & 1) == 0 ? lo[0] : hi[0], (k & 2) == 0 ? lo[1] : hi[1], (k & 4) == 0 ? lo[2] : hi[2]});
                for (int a = 0; a < 3; a++) {
                    mn[a] = Math.min(mn[a], (int) Math.floor(p[a] * scale - 1e-6));
                    mx[a] = Math.max(mx[a], (int) Math.floor(p[a] * scale + 1e-6));
                }
            }
            double[] mm = c.m, tt = c.t;
            for (int x = mn[0]; x <= mx[0]; x++) for (int y = mn[1]; y <= mx[1]; y++) for (int z = mn[2]; z <= mx[2]; z++) {
                double wx = (x + 0.5) / scale - tt[0], wy = (y + 0.5) / scale - tt[1], wz = (z + 0.5) / scale - tt[2];
                // back into the box (the matrix only turns, so its transpose undoes it)
                double[] p = {mm[0] * wx + mm[3] * wy + mm[6] * wz, mm[1] * wx + mm[4] * wy + mm[7] * wz, mm[2] * wx + mm[5] * wy + mm[8] * wz};
                if (p[0] < lo[0] - 1e-7 || p[0] >= hi[0] - 1e-7 || p[1] < lo[1] - 1e-7 || p[1] >= hi[1] - 1e-7 || p[2] < lo[2] - 1e-7 || p[2] >= hi[2] - 1e-7) continue;
                double depth = Math.min(Math.min(Math.min(hi[0] - p[0], p[0] - lo[0]), Math.min(hi[1] - p[1], p[1] - lo[1])), Math.min(hi[2] - p[2], p[2] - lo[2]));
                long k = key(x, y, z);
                long[] cur = grid.get(k);
                if (cur != null && Double.longBitsToDouble(cur[0]) <= depth) continue;
                int col = colorAt(m, c, p, lo, hi);
                if (col == 0) continue;
                if (cur == null) grid.put(k, new long[]{Double.doubleToLongBits(depth), col});
                else { cur[0] = Double.doubleToLongBits(depth); cur[1] = col; }
                if (grid.size() > 3_000_000) throw new IOException("too many blocks - use a smaller size");
            }
        }
        if (grid.isEmpty()) throw new IOException("the model is empty (everything see-through?)");
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        Blueprint.Builder b = new Blueprint.Builder();
        Map<Integer, Integer> nearest = new HashMap<>();
        for (Map.Entry<Long, long[]> e : grid.entrySet()) {
            long k = e.getKey();
            int x = (int) (k >> 42) - 0x80000, y = (int) ((k >> 21) & 0x1FFFFF) - 0x80000, z = (int) (k & 0x1FFFFF) - 0x80000;
            if (hollow && grid.containsKey(key(x + 1, y, z)) && grid.containsKey(key(x - 1, y, z)) && grid.containsKey(key(x, y + 1, z))
                    && grid.containsKey(key(x, y - 1, z)) && grid.containsKey(key(x, y, z + 1)) && grid.containsKey(key(x, y, z - 1))) continue;
            int rgb = (int) e.getValue()[1] & 0xFFFFFF;
            Integer pick = nearest.get(rgb);
            if (pick == null) {
                int best = 0;
                double bd = Double.MAX_VALUE;
                for (int i = 0; i < colors.length; i++) { double d = dist(rgb, colors[i]); if (d < bd) { bd = d; best = i; } }
                nearest.put(rgb, pick = best);
            }
            b.add(x, y, z, ids[pick], colors[pick]);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        return b.build(name, (minX + maxX) / 2, (minZ + maxZ) / 2);
    }

    /** Colour distance as the eye sees it, roughly (weighted RGB). */
    static double dist(int a, int b) {
        int r1 = (a >> 16) & 255, g1 = (a >> 8) & 255, b1 = a & 255, r2 = (b >> 16) & 255, g2 = (b >> 8) & 255, b2 = b & 255;
        double rm = (r1 + r2) / 2.0, dr = r1 - r2, dg = g1 - g2, db = b1 - b2;
        return (2 + rm / 256) * dr * dr + 4 * dg * dg + (2 + (255 - rm) / 256) * db * db;
    }
}
