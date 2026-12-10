package dev.pox.poxjournal.core;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Pieces cut out of one mod's picture and kept by another, shared between the mods through {@link Share} (only Java types). */
public final class PoxClippings {
	private PoxClippings() {}

	public record Mark(String label, int x, int y, int z, int rgb) {}

	public record Clipping(String source, String title, String dimension, int x0, int z0, int x1, int z1, byte[] png, List<Mark> marks) {}

	public interface Receiver {
		boolean take(Clipping c);
	}

	/** Receivers as {owner, label, function of {source, title, dimension, x0, z0, x1, z1, png, marks as {label, x, y, z, rgb}} -> Boolean}. */
	private static final List<Object[]> RECEIVERS = Share.get("poxmods:clippings/v1", CopyOnWriteArrayList::new);

	public static void receiver(String owner, String label, Receiver r) {
		RECEIVERS.removeIf(x -> owner.equals(x[0]));
		if (r == null) return;
		Function<Object[], Object> f = a -> {
			List<Mark> marks = new ArrayList<>();
			@SuppressWarnings("unchecked") List<Object[]> raw = (List<Object[]>) a[8];
			if (raw != null) for (Object[] m : raw) marks.add(new Mark((String) m[0], (Integer) m[1], (Integer) m[2], (Integer) m[3], (Integer) m[4]));
			return r.take(new Clipping((String) a[0], (String) a[1], (String) a[2], (Integer) a[3], (Integer) a[4], (Integer) a[5], (Integer) a[6],
				(byte[]) a[7], marks));
		};
		RECEIVERS.add(new Object[] {owner, label == null ? owner : label, f});
	}

	public static boolean available() {
		return !RECEIVERS.isEmpty();
	}

	public static String label() {
		return RECEIVERS.isEmpty() ? null : (String) RECEIVERS.get(0)[1];
	}

	@SuppressWarnings("unchecked")
	public static boolean send(Clipping c) {
		List<Object[]> marks = new ArrayList<>();
		if (c.marks() != null) for (Mark m : c.marks()) marks.add(new Object[] {m.label(), m.x(), m.y(), m.z(), m.rgb()});
		Object[] args = {c.source(), c.title(), c.dimension(), c.x0(), c.z0(), c.x1(), c.z1(), c.png(), marks};
		for (Object[] r : RECEIVERS) {
			try {
				if (Boolean.TRUE.equals(((Function<Object[], Object>) r[2]).apply(args))) return true;
			} catch (Throwable t) {
				// a broken receiver must not break the cutting mod
			}
		}
		return false;
	}
}
