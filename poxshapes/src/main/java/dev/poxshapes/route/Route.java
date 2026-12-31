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
        Route r = new Route();
        for (P p : points) r.points.add(p.copy());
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
        bridges.replaceAll(b -> new Own(b.x + dx, b.z + dz, b.design));
        ox += dx; oy += dy; oz += dz;
    }

    // ------------------------------------------------------------------ text
    private static String num(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e9 ? Long.toString((long) v) : String.format(Locale.ROOT, "%.3f", v);
    }

    public String write() {
        JsonObject o = new JsonObject();
        o.addProperty("style", style);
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
        o.addProperty("points", b.toString());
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

    /** @return the route, or null when the text cannot be read */
    public static Route read(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            Route r = new Route();
            r.style = o.get("style").getAsString();
            for (String s : o.get("points").getAsString().split(";")) {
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
                r.points.add(p);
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
