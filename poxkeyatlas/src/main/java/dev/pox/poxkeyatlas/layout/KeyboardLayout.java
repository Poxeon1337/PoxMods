package dev.pox.poxkeyatlas.layout;

import java.util.ArrayList;
import java.util.List;

public class KeyboardLayout {
    public String name = "Layout";
    public int version = 1;
    public List<KeyDef> keys = new ArrayList<>();

    public KeyboardLayout copy() {
        KeyboardLayout c = new KeyboardLayout();
        c.name = name;
        c.version = version;
        for (KeyDef k : keys) {
            c.keys.add(k.copy());
        }
        return c;
    }

    /** Returns {minX, minY, maxX, maxY} in units, or a default box when empty. */
    public static float[] bounds(List<KeyDef> defs) {
        if (defs.isEmpty()) {
            return new float[]{0, 0, 15, 5};
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (KeyDef d : defs) {
            minX = Math.min(minX, d.minX());
            minY = Math.min(minY, d.minY());
            maxX = Math.max(maxX, d.maxX());
            maxY = Math.max(maxY, d.maxY());
        }
        return new float[]{minX, minY, maxX, maxY};
    }
}
