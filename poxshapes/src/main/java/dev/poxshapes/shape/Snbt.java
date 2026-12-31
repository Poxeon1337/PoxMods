package dev.poxshapes.shape;

import java.util.List;
import java.util.Map;

/** Writes the maps and lists of {@link SchematicImport#readNbt} as text, the way the game writes and reads it. */
final class Snbt {
    private Snbt() {}

    static String of(Object v) {
        StringBuilder b = new StringBuilder();
        write(b, v);
        return b.toString();
    }

    private static void write(StringBuilder b, Object v) {
        if (v instanceof Map<?, ?> m) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                String k = String.valueOf(e.getKey());
                if (k.matches("[A-Za-z0-9._+-]+")) b.append(k); else quote(b, k);
                b.append(':');
                write(b, e.getValue());
            }
            b.append('}');
        } else if (v instanceof List<?> l) {
            b.append('[');
            for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); write(b, l.get(i)); }
            b.append(']');
        } else if (v instanceof byte[] a) {
            b.append("[B;");
            for (int i = 0; i < a.length; i++) { if (i > 0) b.append(','); b.append(a[i]).append('b'); }
            b.append(']');
        } else if (v instanceof int[] a) {
            b.append("[I;");
            for (int i = 0; i < a.length; i++) { if (i > 0) b.append(','); b.append(a[i]); }
            b.append(']');
        } else if (v instanceof long[] a) {
            b.append("[L;");
            for (int i = 0; i < a.length; i++) { if (i > 0) b.append(','); b.append(a[i]).append('L'); }
            b.append(']');
        } else if (v instanceof Byte) b.append(v).append('b');
        else if (v instanceof Short) b.append(v).append('s');
        else if (v instanceof Long) b.append(v).append('L');
        else if (v instanceof Float f) b.append(f.isNaN() || f.isInfinite() ? 0f : f).append('f');
        else if (v instanceof Double d) b.append(d.isNaN() || d.isInfinite() ? 0.0 : d).append('d');
        else if (v instanceof Integer) b.append(v);
        else quote(b, String.valueOf(v));
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\');
            b.append(c);
        }
        b.append('"');
    }
}
