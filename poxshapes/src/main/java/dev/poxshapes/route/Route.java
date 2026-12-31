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
    /** A clicked block: x, y, z (y = the ground block), how wide the line is here (1 = as set) and whether a wall opens here. */
    public static final class P {
        public double x, y, z, w = 1;
        public boolean gate;

        public P(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }

        public P copy() { P p = new P(x, y, z); p.w = w; p.gate = gate; return p; }

        @Override public boolean equals(Object o) { return o instanceof P p && p.x == x && p.y == y && p.z == z && p.w == w && p.gate == gate; }
        @Override public int hashCode() { return Double.hashCode(x * 31 + y * 17 + z + w); }
    }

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
        r.ox = ox; r.oy = oy; r.oz = oz;
        return r;
    }

    public void move(int dx, int dy, int dz) {
        for (P p : points) { p.x += dx; p.y += dy; p.z += dz; }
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
            if (p.w != 1 || p.gate) b.append(',').append(num(p.w));
            if (p.gate) b.append(",g");
        }
        o.addProperty("points", b.toString());
        if (closed) o.addProperty("closed", true);
        o.addProperty("seed", seed);
        o.addProperty("at", ox + "," + oy + "," + oz);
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
                p.gate = q.length > 4;
                r.points.add(p);
            }
            r.closed = o.has("closed") && o.get("closed").getAsBoolean();
            if (o.has("seed")) r.seed = o.get("seed").getAsLong();
            if (o.has("at")) {
                String[] q = o.get("at").getAsString().split(",");
                r.ox = Integer.parseInt(q[0]); r.oy = Integer.parseInt(q[1]); r.oz = Integer.parseInt(q[2]);
            }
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
