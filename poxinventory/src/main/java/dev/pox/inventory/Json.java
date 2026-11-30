package dev.pox.inventory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tiny JSON reader/writer (objects -> LinkedHashMap, arrays -> ArrayList, numbers -> Double/Long). */
public final class Json {
	private Json() {}

	// ------------------------------------------------------------------ writing

	public static String write(Object o) {
		StringBuilder b = new StringBuilder();
		write(b, o, 0);
		return b.toString();
	}

	private static void indent(StringBuilder b, int n) {
		b.append('\n');
		for (int i = 0; i < n; i++) b.append("  ");
	}

	@SuppressWarnings("unchecked")
	private static void write(StringBuilder b, Object o, int depth) {
		if (o == null) b.append("null");
		else if (o instanceof String s) str(b, s);
		else if (o instanceof Boolean || o instanceof Integer || o instanceof Long) b.append(o);
		else if (o instanceof Number n) {
			double d = n.doubleValue();
			if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d);
			else b.append(d);
		} else if (o instanceof Map<?, ?> m) {
			b.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> e : m.entrySet()) {
				if (!first) b.append(',');
				first = false;
				if (depth < 2) indent(b, depth + 1);
				str(b, String.valueOf(e.getKey()));
				b.append(':');
				write(b, e.getValue(), depth + 1);
			}
			if (!m.isEmpty() && depth < 2) indent(b, depth);
			b.append('}');
		} else if (o instanceof Iterable<?> it) {
			b.append('[');
			boolean first = true;
			for (Object x : it) {
				if (!first) b.append(',');
				first = false;
				write(b, x, depth + 1);
			}
			b.append(']');
		} else str(b, o.toString());
	}

	private static void str(StringBuilder b, String s) {
		b.append('"');
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> b.append("\\\"");
				case '\\' -> b.append("\\\\");
				case '\n' -> b.append("\\n");
				case '\r' -> b.append("\\r");
				case '\t' -> b.append("\\t");
				default -> {
					if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
					else b.append(c);
				}
			}
		}
		b.append('"');
	}

	// ------------------------------------------------------------------ reading

	public static Object parse(String s) {
		Json.P p = new Json.P(s);
		p.ws();
		Object o = p.value();
		return o;
	}

	private static final class P {
		final String s;
		int i;

		P(String s) { this.s = s; }

		void ws() {
			while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
		}

		Object value() {
			ws();
			if (i >= s.length()) throw new IllegalArgumentException("unexpected end");
			char c = s.charAt(i);
			if (c == '{') return obj();
			if (c == '[') return arr();
			if (c == '"') return string();
			if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
			if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
			if (s.startsWith("null", i)) { i += 4; return null; }
			int st = i;
			while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
			String num = s.substring(st, i);
			if (num.isEmpty()) throw new IllegalArgumentException("bad json at " + st);
			if (num.contains(".") || num.contains("e") || num.contains("E")) return Double.parseDouble(num);
			return Long.parseLong(num);
		}

		Map<String, Object> obj() {
			Map<String, Object> m = new LinkedHashMap<>();
			i++;
			ws();
			if (s.charAt(i) == '}') { i++; return m; }
			while (true) {
				ws();
				String k = string();
				ws();
				i++; // ':'
				m.put(k, value());
				ws();
				char c = s.charAt(i++);
				if (c == '}') return m;
			}
		}

		List<Object> arr() {
			List<Object> l = new ArrayList<>();
			i++;
			ws();
			if (s.charAt(i) == ']') { i++; return l; }
			while (true) {
				l.add(value());
				ws();
				char c = s.charAt(i++);
				if (c == ']') return l;
			}
		}

		String string() {
			StringBuilder b = new StringBuilder();
			i++;
			while (true) {
				char c = s.charAt(i++);
				if (c == '"') return b.toString();
				if (c == '\\') {
					char e = s.charAt(i++);
					switch (e) {
						case 'n' -> b.append('\n');
						case 'r' -> b.append('\r');
						case 't' -> b.append('\t');
						case 'b' -> b.append('\b');
						case 'f' -> b.append('\f');
						case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
						default -> b.append(e);
					}
				} else b.append(c);
			}
		}
	}

	// ------------------------------------------------------------------ helpers

	public static int i(Map<String, Object> m, String k, int def) {
		Object o = m.get(k);
		return o instanceof Number n ? n.intValue() : def;
	}

	public static long l(Map<String, Object> m, String k, long def) {
		Object o = m.get(k);
		return o instanceof Number n ? n.longValue() : def;
	}

	public static double d(Map<String, Object> m, String k, double def) {
		Object o = m.get(k);
		return o instanceof Number n ? n.doubleValue() : def;
	}

	public static boolean b(Map<String, Object> m, String k, boolean def) {
		Object o = m.get(k);
		return o instanceof Boolean x ? x : def;
	}

	public static String s(Map<String, Object> m, String k, String def) {
		Object o = m.get(k);
		return o instanceof String x ? x : def;
	}
}
