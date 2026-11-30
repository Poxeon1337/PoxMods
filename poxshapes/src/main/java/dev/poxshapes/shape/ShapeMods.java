package dev.poxshapes.shape;

import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Extras that work on top of any shape: cut-out, foundation, weathering, facade details and block mixes.
 * Plain data (no Minecraft classes); {@code dev.poxshapes.Mods} applies them to the generated blocks.
 */
public final class ShapeMods {
    /** This shape is a cut-out: it is not built, it takes its blocks out of every shape it overlaps. */
    public boolean cut;
    /** Colour of the shape before it became a cut-out (cut-outs are red). */
    public int cutColor = 0x3B82F6;
    /** Foundation down to the ground: 0 off, 1 filled, 2 pillars. */
    public int found;
    /** Blocks between two pillars (pillar foundation). */
    public int foundStep = 4;
    /** Weathering 0..100 % (missing and worn blocks), seed for the random pattern. */
    public int weather;
    public int weatherSeed = 1;
    /** Worn variants (cracked / mossy) for the weathered blocks that stay. */
    public boolean weatherWorn = true;

    // facade details (0 = off)
    /** Window every N blocks along the walls. */
    public int winStep;
    public int winW = 1, winH = 2;
    /** Storey height: windows and floor bands repeat every N blocks. */
    public int floorH = 4;
    /** Pillars: 0 off, 1 corners, 2 corners and every winStep. */
    public int pillars;
    public boolean bands, battlements;
    public String glass = "minecraft:glass_pane";
    public String pillar = "minecraft:stripped_oak_log";
    public String band = "minecraft:polished_andesite";

    /** Block mixes: which block (id, or "*" for a shape without blocks) is built from which own palette. */
    public final Map<String, String> mixes = new LinkedHashMap<>();

    public boolean facade() { return winStep > 0 || pillars > 0 || bands || battlements; }

    public boolean any() { return cut || found > 0 || weather > 0 || facade() || !mixes.isEmpty(); }

    /** Part of the geometry key: every setting that changes the blocks. */
    public String key() {
        if (!any()) return "";
        StringBuilder b = new StringBuilder("|mods:");
        if (cut) b.append("cut,");
        if (found > 0) b.append("f").append(found).append('/').append(foundStep).append(',');
        if (weather > 0) b.append("w").append(weather).append('/').append(weatherSeed).append(weatherWorn ? "w" : "").append(',');
        if (facade()) b.append("fa").append(winStep).append('/').append(winW).append('/').append(winH).append('/').append(floorH)
                .append('/').append(pillars).append(bands ? "b" : "").append(battlements ? "t" : "")
                .append(glass).append(pillar).append(band).append(',');
        if (!mixes.isEmpty()) b.append("mx").append(mixes);
        return b.toString();
    }

    public void copyFrom(ShapeMods o) {
        cut = o.cut; cutColor = o.cutColor; found = o.found; foundStep = o.foundStep;
        weather = o.weather; weatherSeed = o.weatherSeed; weatherWorn = o.weatherWorn;
        winStep = o.winStep; winW = o.winW; winH = o.winH; floorH = o.floorH; pillars = o.pillars;
        bands = o.bands; battlements = o.battlements; glass = o.glass; pillar = o.pillar; band = o.band;
        mixes.clear(); mixes.putAll(o.mixes);
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        if (cut) { o.addProperty("cut", true); o.addProperty("cutColor", cutColor); }
        if (found > 0) { o.addProperty("found", found); o.addProperty("foundStep", foundStep); }
        if (weather > 0) { o.addProperty("weather", weather); o.addProperty("weatherSeed", weatherSeed); o.addProperty("weatherWorn", weatherWorn); }
        if (facade()) {
            o.addProperty("winStep", winStep); o.addProperty("winW", winW); o.addProperty("winH", winH); o.addProperty("floorH", floorH);
            o.addProperty("pillars", pillars); o.addProperty("bands", bands); o.addProperty("battlements", battlements);
            o.addProperty("glass", glass); o.addProperty("pillar", pillar); o.addProperty("band", band);
        }
        if (!mixes.isEmpty()) {
            JsonObject m = new JsonObject();
            for (Map.Entry<String, String> e : mixes.entrySet()) m.addProperty(e.getKey(), e.getValue());
            o.add("mixes", m);
        }
        return o;
    }

    public void fromJson(JsonObject o) {
        cut = b(o, "cut", false); cutColor = i(o, "cutColor", cutColor);
        found = clamp(i(o, "found", 0), 0, 2); foundStep = clamp(i(o, "foundStep", 4), 1, 32);
        weather = clamp(i(o, "weather", 0), 0, 100); weatherSeed = i(o, "weatherSeed", 1); weatherWorn = b(o, "weatherWorn", true);
        winStep = clamp(i(o, "winStep", 0), 0, 32); winW = clamp(i(o, "winW", 1), 1, 8); winH = clamp(i(o, "winH", 2), 1, 8);
        floorH = clamp(i(o, "floorH", 4), 2, 16); pillars = clamp(i(o, "pillars", 0), 0, 2);
        bands = b(o, "bands", false); battlements = b(o, "battlements", false);
        glass = s(o, "glass", glass); pillar = s(o, "pillar", pillar); band = s(o, "band", band);
        mixes.clear();
        if (o.has("mixes") && o.get("mixes").isJsonObject())
            for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("mixes").entrySet())
                mixes.put(e.getKey(), e.getValue().getAsString());
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private static int i(JsonObject o, String k, int d) { try { return o.has(k) ? o.get(k).getAsInt() : d; } catch (Exception e) { return d; } }
    private static boolean b(JsonObject o, String k, boolean d) { try { return o.has(k) ? o.get(k).getAsBoolean() : d; } catch (Exception e) { return d; } }
    private static String s(JsonObject o, String k, String d) { try { return o.has(k) ? o.get(k).getAsString() : d; } catch (Exception e) { return d; } }
}
