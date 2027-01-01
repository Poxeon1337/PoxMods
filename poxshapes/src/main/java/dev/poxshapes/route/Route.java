package dev.poxshapes.route;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A line through the world that becomes a path, road, wall, fence, river, bridge, railway, tunnel or a row of builds:
 * the clicked points, the kind, the style and what the player changed. The blocks are made from it by
 * {@link RouteMaker}; kept as text on the shape that shows them, so a route can be changed again at any time.
 */
public final class Route {
    /**
     * A clicked block: x, y, z (y = the ground block), how wide the line is here (1 = as set) and whether a wall opens here;
     * a corner instead of a curve, how much higher than the ground the way runs here, and how it goes on to the next point.
     */
    public static final class P {
        public double x, y, z, w = 1;
        public boolean gate, sharp;
        public int up;
        /** To the next point: {@link #AUTO}, {@link #DRAWN}, {@link #WINDING}, {@link #BRIDGE}. */
        public int go;

        public P(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }

        public P copy() { P p = new P(x, y, z); p.w = w; p.gate = gate; p.sharp = sharp; p.up = up; p.go = go; return p; }

        @Override public boolean equals(Object o) { return o instanceof P p && p.x == x && p.y == y && p.z == z && p.w == w && p.gate == gate && p.sharp == sharp && p.up == up && p.go == go; }
        @Override public int hashCode() { return Double.hashCode(x * 31 + y * 17 + z + w); }
    }

    /** How a line goes on from a point: as the options say, exactly as drawn, winding up the slope, over a bridge. */
    public static final int AUTO = 0, DRAWN = 1, WINDING = 2, BRIDGE = 3;

    /** One bridge that differs from the others: the one nearest to this place has its own design. */
    public record Own(int x, int z, int design) {}

    public final List<Own> bridges = new ArrayList<>();
    /** Drawn in an older version: keeps its course and its simple bridges until an option is changed. */
    public boolean old;

    /** The ways found up a slope, kept with the line: they stay the same whatever is built or loaded around them later. */
    public final Map<String, String> ways = new LinkedHashMap<>();

    public final List<P> points = new ArrayList<>();

    /**
     * A way that splits off from the line: from which one (0 = the drawn line, 1 = the first branch ...), where on it
     * (number of the point + share of the way to the next one), and its points; the first one is the place where it splits
     * off and follows the line.
     */
    public static final class Branch {
        public int on;
        public double at;
        public final List<P> points = new ArrayList<>();

        public Branch(int on, double at) { this.on = on; this.at = at; }
        Branch copy() { Branch b = new Branch(on, at); for (P p : points) b.points.add(p.copy()); return b; }
    }

    public final List<Branch> branches = new ArrayList<>();
    public String style = "country_lane";
    /** The line ends where it starts. */
    public boolean closed;
    public long seed = 1;
    /** Only what differs from the style: option key -> value. */
    public final Map<String, Double> values = new LinkedHashMap<>();
    /** Own blocks: role -> mix ({@code Palettes.inline}) or palette name. */
    public final Map<String, String> blocks = new LinkedHashMap<>();
    /** Row of builds: which blueprint. */
    public String build = "";
    /** Where the shape stood when its blocks were made: a shape that was moved takes its points along. */
    public int ox, oy, oz;

    public RouteStyles.Style style() { return RouteStyles.get(style); }

    public RouteStyles.Kind kind() { return style().kind(); }

    /** An option: what the player set, else the style's, else the kind's, else the option's own default. */
    public double get(String key) {
        Double v = values.get(key);
        if (v == null && old) v = RouteStyles.BEFORE.get(key);
        if (v == null) v = style().values().get(key);
        if (v == null) v = RouteStyles.kindDefault(kind(), key);
        RouteStyles.Opt o = RouteStyles.opt(key);
        if (o == null) return v == null ? 0 : v;
        return Math.max(o.min(), Math.min(o.max(), v == null ? o.def() : v));
    }

    public int i(String key) { return (int) Math.round(get(key)); }
    public boolean on(String key) { return get(key) >= 0.5; }

    public void set(String key, double v) { values.put(key, v); }

    /** Another style: own values that belong to the look go, the size and the course stay. */
    public void setStyle(String id) {
        RouteStyles.Kind before = kind();
        style = id;
        blocks.clear();
        boolean sameKind = kind() == before;
        values.keySet().removeIf(k -> !RouteStyles.COURSE.contains(k) && !(sameKind && k.equals("width")));
    }

    /** The mix of a role: the player's own, else the style's (null: the role is not used). */
    public String mix(String role) {
        String m = blocks.get(role);
        if (m != null && !m.isEmpty()) return m;
        return style().blocks().get(role);
    }

    public Route copy() {
        Route r = part();
        for (P p : points) r.points.add(p.copy());
        for (Branch b : branches) r.branches.add(b.copy());
        return r;
    }

    /** The same look without any points. */
    Route part() {
        Route r = new Route();
        r.style = style; r.closed = closed; r.seed = seed; r.build = build;
        r.values.putAll(values); r.blocks.putAll(blocks);
        r.bridges.addAll(bridges);
        r.ways.putAll(ways);
        r.old = old;
        r.ox = ox; r.oy = oy; r.oz = oz;
        return r;
    }

    public void move(int dx, int dy, int dz) {
        for (P p : points) { p.x += dx; p.y += dy; p.z += dz; }
        ways.clear();       // another ground
        for (Branch b : branches) for (P p : b.points) { p.x += dx; p.y += dy; p.z += dz; }
        bridges.replaceAll(b -> new Own(b.x + dx, b.z + dz, b.design));
        ox += dx; oy += dy; oz += dz;
    }

    // ------------------------------------------------------------------ lines and their points
    // A point is told by one number: line * LINE + index (the drawn line is 0, so its points are simply counted).
    public static final int LINE = 100_000;

    public static int ref(int line, int i) { return line * LINE + i; }

    public int lines() { return 1 + branches.size(); }

    /** The points of the drawn line (0) or of a branch (1 ...). */
    public List<P> line(int no) { return no <= 0 || no > branches.size() ? points : branches.get(no - 1).points; }

    public boolean has(int ref) { return ref >= 0 && ref / LINE <= branches.size() && ref % LINE < line(ref / LINE).size(); }

    /** The point, null when it is gone. */
    public P at(int ref) { return has(ref) ? line(ref / LINE).get(ref % LINE) : null; }

    public boolean ring(int no) { return no == 0 && closed && points.size() >= 3; }

    private static double far(P a, P b) { return Math.max(0.01, Math.hypot(a.x - b.x, a.z - b.z)); }

    /** A new point in a line; what splits off there stays where it is. */
    public void insert(int no, int i, P p) {
        List<P> l = line(no);
        int c = l.size();
        i = Math.max(0, Math.min(i, c));
        if (i < c || ring(no)) for (Branch b : branches) if (b.on == no) {
            if (i == 0) { b.at++; continue; }
            int k = i - 1, seg = (int) b.at;
            double t = b.at - seg, d = far(l.get(k), p), u = d / (d + far(p, l.get(i % c)));
            if (seg > k) b.at++;
            else if (seg == k && t > 0) b.at = t < u ? k + t / u : k + 1 + (t - u) / (1 - u);
        }
        l.add(i, p);
    }

    /** Takes a point away; a branch without points goes with everything that splits off from it. */
    public void remove(int ref) {
        if (!has(ref)) return;
        int no = ref / LINE, i = ref % LINE;
        List<P> l = line(no);
        int c = l.size();
        if (no > 0 && (i == 0 || c <= 2)) { cut(no); return; }
        boolean ring = ring(no) && c > 3;
        if (c > 1) for (Branch b : branches) if (b.on == no) {
            int seg = (int) b.at;
            double t = b.at - seg;
            if (!ring && (i == 0 || i == c - 1)) { b.at = i == 0 ? Math.max(0, b.at - 1) : Math.min(c - 2, b.at); continue; }
            int k = Math.floorMod(i - 1, c), into = i == 0 ? c - 2 : i - 1;      // the pieces before and after become one
            double before = far(l.get(k), l.get(i)), after = far(l.get(i), l.get((i + 1) % c));
            if (seg == k) b.at = into + t * before / (before + after);
            else if (seg == i) b.at = into + (before + t * after) / (before + after);
            else if (seg > i) b.at--;
        }
        l.remove(i);
    }

    /** Takes a branch away, with those that split off from it. */
    public void cut(int no) {
        for (int k = branches.size(); k > no; k--) if (branches.get(k - 1).on == no) cut(k);
        branches.remove(no - 1);
        for (Branch b : branches) if (b.on > no) b.on--;
    }

    /** The drawn line runs the other way. */
    public void turn() {
        int c = points.size();
        java.util.Collections.reverse(points);
        for (Branch b : branches) if (b.on == 0) b.at = b.at > c - 1 ? c - 1 + (c - b.at) : c - 1 - b.at;
    }

    // ------------------------------------------------------------------ text
    private static String num(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e9 ? Long.toString((long) v) : String.format(Locale.ROOT, "%.3f", v);
    }

    public String write() {
        JsonObject o = new JsonObject();
        o.addProperty("style", style);
        o.addProperty("points", text(points));
        if (!branches.isEmpty()) {
            com.google.gson.JsonArray l = new com.google.gson.JsonArray();
            for (Branch b : branches) {
                JsonObject q = new JsonObject();
                q.addProperty("on", b.on);
                q.addProperty("at", num(b.at));
                q.addProperty("points", text(b.points));
                l.add(q);
            }
            o.add("branches", l);
        }
        if (!old) o.addProperty("v", 2);
        if (closed) o.addProperty("closed", true);
        if (!bridges.isEmpty()) {
            StringBuilder q = new StringBuilder();
            for (Own w : bridges) q.append(q.length() > 0 ? ";" : "").append(w.x).append(',').append(w.z).append(',').append(w.design);
            o.addProperty("bridges", q.toString());
        }
        o.addProperty("seed", seed);
        o.addProperty("at", ox + "," + oy + "," + oz);
        if (!ways.isEmpty()) {
            JsonObject v = new JsonObject();
            ways.forEach(v::addProperty);
            o.add("ways", v);
        }
        if (!build.isEmpty()) o.addProperty("build", build);
        if (!values.isEmpty()) {
            JsonObject v = new JsonObject();
            values.forEach(v::addProperty);
            o.add("values", v);
        }
        if (!blocks.isEmpty()) {
            JsonObject v = new JsonObject();
            blocks.forEach(v::addProperty);
            o.add("blocks", v);
        }
        return o.toString();
    }

    private static String text(List<P> points) {
        StringBuilder b = new StringBuilder();
        for (P p : points) {
            if (b.length() > 0) b.append(';');
            b.append(num(p.x)).append(',').append(num(p.y)).append(',').append(num(p.z));
            boolean more = p.gate || p.sharp || p.up != 0 || p.go != 0;
            if (p.w != 1 || more) b.append(',').append(num(p.w));
            if (p.gate) b.append(",g");
            if (p.sharp) b.append(",s");
            if (p.up != 0) b.append(",u").append(p.up);
            if (p.go != 0) b.append(",n").append(p.go);
        }
        return b.toString();
    }

    private static void points(String text, List<P> to) {
        for (String s : text.split(";")) {
            if (s.isBlank()) continue;
            String[] q = s.split(",");
            P p = new P(Double.parseDouble(q[0]), Double.parseDouble(q[1]), Double.parseDouble(q[2]));
            if (q.length > 3) p.w = Double.parseDouble(q[3]);
            for (int i = 4; i < q.length; i++) switch (q[i].charAt(0)) {
                case 'g' -> p.gate = true;
                case 's' -> p.sharp = true;
                case 'u' -> p.up = Integer.parseInt(q[i].substring(1));
                case 'n' -> p.go = Integer.parseInt(q[i].substring(1));
                default -> { }
            }
            to.add(p);
        }
    }

    /** @return the route, or null when the text cannot be read */
    public static Route read(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            Route r = new Route();
            r.style = o.get("style").getAsString();
            points(o.get("points").getAsString(), r.points);
            if (o.has("branches")) for (JsonElement e : o.getAsJsonArray("branches")) {
                JsonObject q = e.getAsJsonObject();
                Branch b = new Branch(q.get("on").getAsInt(), q.get("at").getAsDouble());
                if (b.on < 0 || b.on > r.branches.size()) throw new IllegalArgumentException("a branch of a line that is not there");
                points(q.get("points").getAsString(), b.points);
                r.branches.add(b);
            }
            r.old = !o.has("v");
            if (o.has("bridges")) for (String s : o.get("bridges").getAsString().split(";")) {
                String[] q = s.split(",");
                r.bridges.add(new Own(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2])));
            }
            r.closed = o.has("closed") && o.get("closed").getAsBoolean();
            if (o.has("seed")) r.seed = o.get("seed").getAsLong();
            if (o.has("at")) {
                String[] q = o.get("at").getAsString().split(",");
                r.ox = Integer.parseInt(q[0]); r.oy = Integer.parseInt(q[1]); r.oz = Integer.parseInt(q[2]);
            }
            if (o.has("ways")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("ways").entrySet()) r.ways.put(e.getKey(), e.getValue().getAsString());
            if (o.has("build")) r.build = o.get("build").getAsString();
            if (o.has("values")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("values").entrySet()) r.values.put(e.getKey(), e.getValue().getAsDouble());
            if (o.has("blocks")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("blocks").entrySet()) r.blocks.put(e.getKey(), e.getValue().getAsString());
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    /** What decides the blocks (everything but where the shape stood). */
    public String key() {
        JsonObject o = JsonParser.parseString(write()).getAsJsonObject();
        o.remove("at");
        return o.toString();
    }

}
