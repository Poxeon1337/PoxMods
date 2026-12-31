package dev.poxshapes.shape;

/** Describes one editable property of a shape type. All values are stored as doubles. */
public final class ParamSpec {
    public enum Kind { NUMBER, INT, BOOL, ENUM }

    public final String key;
    public final String label;
    public final Kind kind;
    public final double def, min, max, step;
    public final String[] options;
    public final String hint;
    /** Section of the properties list (e.g. "Size", "Steps"); null = worked out from the key and label. */
    public String section;
    /** Place of the section in the list (set with the section names of a type; Size always comes first). */
    public int sectionOrder = 100;

    /** Puts this property into a section of the properties list. */
    public ParamSpec in(String section) { this.section = section; return this; }

    /** Finer points most people never touch: they are behind "More". */
    public boolean rare() {
        return section == null && switch (label) { case "Radius rounding", "Even mode", "Wall style", "Shells", "Gap between shells" -> true; default -> false; };
    }

    /** The section of a property: the given one, or one worked out from what it is. */
    public String sectionName() {
        if (section != null) return section;
        String l = label.toLowerCase(java.util.Locale.ROOT);
        if (l.contains("material") || l.contains("block") || l.contains("wood") || l.contains("real") || l.contains("glass")
                || l.contains("leaves") || l.contains("stone") || l.contains("colour") || l.contains("palette")) return "Blocks";
        if (l.contains("radius") || l.contains("height") || l.contains("width") || l.contains("length") || l.contains("depth")
                || l.contains("size") || l.contains("diameter") || l.contains("thick") || l.equals("r") || l.contains("span")
                || l.contains("floors") || l.contains("storeys")) return "Size";
        if (kind == Kind.BOOL) return "Options";
        return "Shape";
    }

    private ParamSpec(String key, String label, Kind kind, double def, double min, double max, double step, String[] options, String hint) {
        this.key = key; this.label = label; this.kind = kind;
        this.def = def; this.min = min; this.max = max; this.step = step;
        this.options = options; this.hint = hint;
    }

    public static ParamSpec num(String key, String label, double def, double min, double max, double step, String hint) {
        return new ParamSpec(key, label, Kind.NUMBER, def, min, max, step, null, hint);
    }

    public static ParamSpec integer(String key, String label, double def, double min, double max, String hint) {
        return new ParamSpec(key, label, Kind.INT, def, min, max, 1, null, hint);
    }

    public static ParamSpec bool(String key, String label, boolean def, String hint) {
        return new ParamSpec(key, label, Kind.BOOL, def ? 1 : 0, 0, 1, 1, null, hint);
    }

    public static ParamSpec choice(String key, String label, int def, String hint, String... options) {
        return new ParamSpec(key, label, Kind.ENUM, def, 0, options.length - 1, 1, options, hint);
    }

    public double clamp(double v) {
        if (Double.isNaN(v)) return def;
        if (kind == Kind.ENUM) {
            int n = options.length;
            int i = (int) Math.round(v);
            return ((i % n) + n) % n;
        }
        if (kind == Kind.BOOL) return v >= 0.5 ? 1 : 0;
        if (kind == Kind.INT) v = Math.round(v);
        else v = Math.round(v * 2.0) / 2.0; // half block precision
        return Math.max(min, Math.min(max, v));
    }

    public String format(double v) {
        switch (kind) {
            case BOOL: return v >= 0.5 ? "On" : "Off";
            case ENUM: return options[(int) clamp(v)];
            case INT: return Integer.toString((int) Math.round(v));
            default:
                if (v == Math.rint(v)) return String.format(java.util.Locale.ROOT, "%.1f", v);
                return String.format(java.util.Locale.ROOT, "%.1f", v);
        }
    }
}
