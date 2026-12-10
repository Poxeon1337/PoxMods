package dev.pox.poxmon.cobble;

import dev.pox.poxmon.PoxMon;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Small reflection helpers for Cobblemon (no Cobblemon classes at compile time). Cobblemon's own classes are not
 * obfuscated, so their method names are the same in development and in the game. Every call fails soft: a missing
 * method gives null and is logged once.
 */
public final class R {
	private R() {}

	private static final Map<String, Method> METHODS = new HashMap<>();
	private static final Map<String, Field> FIELDS = new HashMap<>();
	private static final Set<String> WARNED = new HashSet<>();

	/** 1.10.3: no-argument methods per class (no key string built on every call; PoxMon calls these many times a tick). */
	private static final ClassValue<Map<String, Method>> NOARG = new ClassValue<>() {
		@Override
		protected Map<String, Method> computeValue(Class<?> type) {
			return new HashMap<>();
		}
	};

	/** Calls a public no-argument method (also inherited ones). */
	public static Object call(Object o, String name) {
		if (o == null) return null;
		Map<String, Method> byName = NOARG.get(o.getClass());
		try {
			Method m = byName.get(name);
			if (m == null) {
				if (byName.containsKey(name)) return null;
				m = find(o.getClass(), name, 0);
				if (m != null) m.setAccessible(true);
				byName.put(name, m);
				if (m == null) {
					warn(o.getClass().getName() + "#" + name);
					return null;
				}
			}
			return m.invoke(o);
		} catch (Throwable t) {
			warn(o.getClass().getName() + "#" + name + " " + t);
			return null;
		}
	}

	/** Calls a method with one argument (found by name and argument count). */
	public static Object call(Object o, String name, Object arg) {
		if (o == null) return null;
		String key = o.getClass().getName() + "#" + name + "/1";
		try {
			Method m = METHODS.get(key);
			if (m == null) {
				if (METHODS.containsKey(key)) return null;
				m = find(o.getClass(), name, 1);
				if (m != null) m.setAccessible(true);
				METHODS.put(key, m);
				if (m == null) {
					warn(key);
					return null;
				}
			}
			return m.invoke(o, arg);
		} catch (Throwable t) {
			warn(key + " " + t);
			return null;
		}
	}

	private static Method find(Class<?> c, String name, int args) {
		for (Method m : c.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == args) return m;
		for (Class<?> k = c; k != null; k = k.getSuperclass())
			for (Method m : k.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == args) return m;
		return null;
	}

	/** Reads a field, also private ones of super classes. */
	public static Object field(Object o, String name) {
		if (o == null) return null;
		String key = o.getClass().getName() + "." + name;
		try {
			Field f = FIELDS.get(key);
			if (f == null) {
				if (FIELDS.containsKey(key)) return null;
				for (Class<?> k = o.getClass(); k != null && f == null; k = k.getSuperclass()) {
					try {
						f = k.getDeclaredField(name);
					} catch (NoSuchFieldException ignored) {
					}
				}
				if (f != null) f.setAccessible(true);
				FIELDS.put(key, f);
				if (f == null) {
					warn(key);
					return null;
				}
			}
			return f.get(o);
		} catch (Throwable t) {
			warn(key + " " + t);
			return null;
		}
	}

	/** A static field of a class by name, e.g. Stats.HP. */
	public static Object staticField(String cls, String name) {
		try {
			Field f = Class.forName(cls).getField(name);
			return f.get(null);
		} catch (Throwable t) {
			warn(cls + "." + name);
			return null;
		}
	}

	private static final Map<String, java.lang.reflect.Constructor<?>> CTORS = new HashMap<>();

	/** Creates an object of a Cobblemon class by its public constructor with this many arguments; null on failure. */
	public static Object make(String cls, Object... args) {
		String key = cls + "/" + args.length;
		try {
			java.lang.reflect.Constructor<?> c = CTORS.get(key);
			if (c == null) {
				if (CTORS.containsKey(key)) return null;
				for (java.lang.reflect.Constructor<?> k : Class.forName(cls).getConstructors())
					if (k.getParameterCount() == args.length && !k.isSynthetic()) {
						Class<?>[] p = k.getParameterTypes();
						boolean kotlinDefault = p.length > 0 && p[p.length - 1].getName().equals("kotlin.jvm.internal.DefaultConstructorMarker");
						if (!kotlinDefault) c = k;
					}
				CTORS.put(key, c);
				if (c == null) {
					warn(key);
					return null;
				}
			}
			return c.newInstance(args);
		} catch (Throwable t) {
			warn(key + " " + t);
			return null;
		}
	}

	public static String str(Object o) {
		if (o == null) return "";
		if (o instanceof net.minecraft.text.Text t) return t.getString();
		return o.toString();
	}

	public static int i(Object o, int def) {
		return o instanceof Number n ? n.intValue() : def;
	}

	public static float f(Object o, float def) {
		return o instanceof Number n ? n.floatValue() : def;
	}

	public static boolean b(Object o) {
		return o instanceof Boolean x && x;
	}

	public static boolean isInstance(Object o, String cls) {
		if (o == null) return false;
		for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) if (k.getName().equals(cls)) return true;
		return false;
	}

	static void warn(String what) {
		if (WARNED.add(what)) PoxMon.LOG.warn("PoxMon: Cobblemon part not found ({}); that feature stays off", what);
	}
}
