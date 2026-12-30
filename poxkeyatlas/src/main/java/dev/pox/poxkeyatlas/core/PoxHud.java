package dev.pox.poxkeyatlas.core;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/**
 * HUD parts of the Pox mods. Without PoxHud they draw where the mod puts them; with PoxHud installed its "Move HUD"
 * editor places them (shared through {@link Share}, so it works with every Pox mod's own copy of this class).
 */
public final class PoxHud {
	public interface Editor {
		void draw(DrawContext ctx, String id, String name, Runnable body);

		void open(Screen parent);

		default boolean isOpen() {
			return false;
		}

		default float[] area(String id) {
			return null;
		}
	}

	/** The editor as a plain function: {"draw", ctx, id, name, body} / {"open", parent} / {"isOpen"}. */
	private static final AtomicReference<Function<Object[], Object>> EDITOR = Share.get("poxmods:hud/editor/v1", AtomicReference::new);
	/** Vanilla HUD parts a mod draws itself: {BooleanSupplier active, Set<String> parts}. */
	private static final List<Object[]> REPLACED = Share.get("poxmods:hud/replaced/v1", CopyOnWriteArrayList::new);

	private PoxHud() {}

	public static void setEditor(Editor e) {
		EDITOR.set(e == null ? null : a -> switch ((String) a[0]) {
			case "draw" -> {
				e.draw((DrawContext) a[1], (String) a[2], (String) a[3], (Runnable) a[4]);
				yield null;
			}
			case "open" -> {
				e.open((Screen) a[1]);
				yield null;
			}
			default -> e.isOpen();
		});
	}

	public static boolean editorAvailable() {
		return EDITOR.get() != null;
	}

	public static void draw(DrawContext ctx, String id, String name, Runnable body) {
		Function<Object[], Object> e = EDITOR.get();
		if (e == null) {
			body.run();
			return;
		}
		try {
			e.apply(new Object[] {"draw", ctx, id, name, body});
		} catch (Throwable t) {
			EDITOR.compareAndSet(e, null);
			body.run();
		}
	}

	public static boolean isEditorOpen() {
		Function<Object[], Object> e = EDITOR.get();
		try {
			return e != null && Boolean.TRUE.equals(e.apply(new Object[] {"isOpen"}));
		} catch (Throwable t) {
			return false;
		}
	}

	public static boolean openEditor(Screen parent) {
		Function<Object[], Object> e = EDITOR.get();
		if (e == null) return false;
		e.apply(new Object[] {"open", parent});
		return true;
	}

	public static void replacesVanilla(BooleanSupplier active, String... parts) {
		REPLACED.add(new Object[] {active, Set.of(parts)});
	}

	@SuppressWarnings("unchecked")
	public static boolean isVanillaReplaced(String part) {
		for (Object[] r : REPLACED) {
			try {
				if (((Set<String>) r[1]).contains(part) && ((BooleanSupplier) r[0]).getAsBoolean()) return true;
			} catch (Throwable ignored) {
			}
		}
		return false;
	}
}
