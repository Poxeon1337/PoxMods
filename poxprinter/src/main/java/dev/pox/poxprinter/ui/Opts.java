package dev.pox.poxprinter.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.client.gui.DrawContext;

/**
 * PoxUI settings model (2026-12): a mod lists its options in categories, {@link SettingsView} draws them in the chosen
 * look (Stage or Pause menu) with search, Simple / Advanced, hover info, a full explanation per option, reset per
 * option and for all, and a mark on everything that is not on its default.
 */
public final class Opts {
	public enum Kind { TOGGLE, CHOICE, SLIDER, TEXT, COLOR, BUTTON, CUSTOM, INFO }

	/** Draws a small picture of what an option does into the info area. */
	public interface Preview {
		void draw(DrawContext g, int x, int y, int w, int h);
	}

	/** Builds own components (lists, editors) at x / y with width w into c and returns the height used. */
	public interface Custom {
		int build(SettingsView view, Container c, int x, int y, int w);
	}

	public static final class Cat {
		public final String name, desc;
		public final Icon icon;
		public final int tint;
		public final List<Opt> opts = new ArrayList<>();

		Cat(String name, Icon icon, String desc, int tint) {
			this.name = name;
			this.icon = icon;
			this.desc = desc == null ? "" : desc;
			this.tint = tint;
		}

		public int changedCount(boolean advanced) {
			int n = 0;
			for (Opt o : opts) if (o.shown(advanced) && o.changed()) n++;
			return n;
		}
	}

	public static final class Opt {
		public final Kind kind;
		public final String name;
		public Cat cat;
		public String tip = "", what, when, example;
		public boolean adv, isNew;
		public BooleanSupplier showIf, enabledIf;
		public Preview preview;
		Runnable onSet;

		// TOGGLE
		BooleanSupplier bget;
		Consumer<Boolean> bset;
		Boolean bdef;
		// CHOICE, COLOR
		String[] labels;
		int[] palette;
		IntSupplier iget;
		IntConsumer iset;
		Integer idef;
		// SLIDER
		double min, max, step;
		DoubleSupplier dget;
		DoubleConsumer dset;
		Double ddef;
		DoubleFunction<String> fmt = v -> String.valueOf((int) Math.round(v));
		// TEXT
		Supplier<String> sget;
		Consumer<String> sset;
		String sdef, placeholder;
		int maxLen = 256;
		// BUTTON
		String buttonLabel;
		Runnable action;
		boolean danger;
		// CUSTOM
		Custom custom;

		Opt(Kind kind, String name) {
			this.kind = kind;
			this.name = name;
		}

		/** One or two short sentences: shown in the info area when the mouse is on the option. */
		public Opt tip(String s) {
			tip = s == null ? "" : s;
			return this;
		}

		/** The full explanation behind "?": what it does in detail, when to change it. */
		public Opt details(String what, String when) {
			this.what = what;
			this.when = when;
			return this;
		}

		public Opt example(String s) {
			example = s;
			return this;
		}

		/** Only shown in Advanced. */
		public Opt adv() {
			adv = true;
			return this;
		}

		/** "NEW" mark (from the last update). */
		public Opt fresh() {
			isNew = true;
			return this;
		}

		/** Only listed while the condition is true (e.g. a sub-option of a switch). */
		public Opt showIf(BooleanSupplier s) {
			showIf = s;
			return this;
		}

		/** Greyed out while the condition is false. */
		public Opt enabledIf(BooleanSupplier s) {
			enabledIf = s;
			return this;
		}

		public Opt preview(Preview p) {
			preview = p;
			return this;
		}

		/** Slider value text, e.g. v -> (int) v + " %". */
		public Opt fmt(DoubleFunction<String> f) {
			fmt = f;
			return this;
		}

		public Opt placeholder(String p) {
			placeholder = p;
			return this;
		}

		public Opt maxLength(int n) {
			maxLen = n;
			return this;
		}

		/** Red button (destructive action; the mod asks "Sure?" itself). */
		public Opt danger() {
			danger = true;
			return this;
		}

		// ------------------------------------------------------------------ state

		public boolean shown(boolean advanced) {
			return (advanced || !adv) && (showIf == null || showIf.getAsBoolean());
		}

		public boolean enabled() {
			return enabledIf == null || enabledIf.getAsBoolean();
		}

		public boolean hasDefault() {
			return switch (kind) {
				case TOGGLE -> bdef != null;
				case CHOICE, COLOR -> idef != null;
				case SLIDER -> ddef != null;
				case TEXT -> sdef != null;
				default -> false;
			};
		}

		public boolean changed() {
			if (!hasDefault()) return false;
			try {
				return switch (kind) {
					case TOGGLE -> bget.getAsBoolean() != bdef;
					case CHOICE, COLOR -> iget.getAsInt() != idef;
					case SLIDER -> Math.abs(dget.getAsDouble() - ddef) > step / 2 + 1e-9;
					case TEXT -> !Objects.equals(sget.get(), sdef);
					default -> false;
				};
			} catch (RuntimeException e) {
				return false;
			}
		}

		public void reset() {
			if (!hasDefault()) return;
			switch (kind) {
				case TOGGLE -> setBool(bdef);
				case CHOICE, COLOR -> setInt(idef);
				case SLIDER -> setDouble(ddef);
				case TEXT -> setText(sdef);
				default -> {}
			}
		}

		public boolean bool() {
			return bget.getAsBoolean();
		}

		public void setBool(boolean v) {
			bset.accept(v);
			if (onSet != null) onSet.run();
		}

		public int index() {
			return iget.getAsInt();
		}

		public void setInt(int v) {
			iset.accept(v);
			if (onSet != null) onSet.run();
		}

		public double value() {
			return dget.getAsDouble();
		}

		public void setDouble(double v) {
			v = Math.max(min, Math.min(max, step > 0 ? min + Math.round((v - min) / step) * step : v));
			dset.accept(v);
			if (onSet != null) onSet.run();
		}

		public String text() {
			String s = sget.get();
			return s == null ? "" : s;
		}

		public void setText(String v) {
			sset.accept(v);
			if (onSet != null) onSet.run();
		}

		public String[] labels() {
			return labels;
		}

		public int[] palette() {
			return palette;
		}

		public double min() {
			return min;
		}

		public double max() {
			return max;
		}

		public double step() {
			return step;
		}

		public String format(double v) {
			return fmt.apply(v);
		}

		public void run() {
			if (action != null) action.run();
		}

		public String buttonLabel() {
			return buttonLabel;
		}

		public boolean isDanger() {
			return danger;
		}

		public Custom custom() {
			return custom;
		}

		public int maxLen() {
			return maxLen;
		}

		public String placeholderText() {
			return placeholder;
		}

		/** The current value as words ("On", "Calm", "120 %"); null for buttons and own blocks. */
		public String valueText() {
			try {
				return switch (kind) {
					case TOGGLE -> bget.getAsBoolean() ? "On" : "Off";
					case CHOICE -> label(iget.getAsInt());
					case SLIDER -> fmt.apply(dget.getAsDouble());
					case TEXT -> text().isEmpty() ? "(empty)" : text();
					case COLOR -> colorName(iget.getAsInt());
					case INFO -> sget.get();
					default -> null;
				};
			} catch (RuntimeException e) {
				return null;
			}
		}

		/** The default as words; null if the option has none. */
		public String defaultText() {
			if (!hasDefault()) return null;
			return switch (kind) {
				case TOGGLE -> bdef ? "On" : "Off";
				case CHOICE -> label(idef);
				case SLIDER -> fmt.apply(ddef);
				case TEXT -> sdef.isEmpty() ? "(empty)" : sdef;
				case COLOR -> colorName(idef);
				default -> null;
			};
		}

		private String label(int i) {
			return labels != null && i >= 0 && i < labels.length ? labels[i] : String.valueOf(i);
		}

		private String colorName(int i) {
			if (labels != null && i >= 0 && i < labels.length) return labels[i];
			return "#" + String.format("%06X", palette != null && i >= 0 && i < palette.length ? palette[i] & 0xFFFFFF : 0);
		}

		/** Text for the search: name, tip, explanation, category. */
		String haystack() {
			return (name + " " + tip + " " + (what == null ? "" : what) + " " + (cat == null ? "" : cat.name)).toLowerCase();
		}
	}

	// ------------------------------------------------------------------ building

	public final List<Cat> cats = new ArrayList<>();
	private Cat cur;
	private final Runnable onChange;
	private int nextTint;
	private static final int[] TINTS = {0xFF64748B, 0xFF7C5CFF, 0xFFE64980, 0xFFF08C00, 0xFF0C8599, 0xFF2F9E44, 0xFF1C7ED6, 0xFFAE3EC9,
		0xFFE8590C, 0xFF5C7CFA};

	/** onChange runs after every change (the mod saves its config there). */
	public Opts(Runnable onChange) {
		this.onChange = onChange;
	}

	public Cat cat(String name, Icon icon, String desc) {
		cur = new Cat(name, icon, desc, TINTS[nextTint++ % TINTS.length]);
		cats.add(cur);
		return cur;
	}

	public Cat cat(String name, Icon icon, String desc, int tint) {
		cur = new Cat(name, icon, desc, tint);
		cats.add(cur);
		return cur;
	}

	private Opt add(Opt o) {
		if (cur == null) cat("General", Icon.GEAR, "");
		o.cat = cur;
		o.onSet = onChange;
		cur.opts.add(o);
		return o;
	}

	/** On / off. def = the value a fresh config has (for the mark and the reset). */
	public Opt toggle(String name, BooleanSupplier get, Consumer<Boolean> set, boolean def) {
		Opt o = new Opt(Kind.TOGGLE, name);
		o.bget = get;
		o.bset = set;
		o.bdef = def;
		return add(o);
	}

	/** On / off without a default (a state, not a setting: e.g. a tool that is running); never marked, no reset. */
	public Opt toggle(String name, BooleanSupplier get, Consumer<Boolean> set) {
		Opt o = toggle(name, get, set, false);
		o.bdef = null;
		return o;
	}

	/** One of a few choices, by index; def -1 = no default (a picker, e.g. which style to edit: never marked, no reset). */
	public Opt choice(String name, String[] labels, IntSupplier get, IntConsumer set, int def) {
		Opt o = new Opt(Kind.CHOICE, name);
		o.labels = labels;
		o.iget = get;
		o.iset = set;
		o.idef = def < 0 ? null : def;
		return add(o);
	}

	/** One of the values of an enum; label gives each value's words. */
	public <E> Opt choice(String name, E[] values, Supplier<E> get, Consumer<E> set, E def, Function<E, String> label) {
		String[] labels = new String[values.length];
		int d = 0;
		for (int i = 0; i < values.length; i++) {
			labels[i] = label.apply(values[i]);
			if (Objects.equals(values[i], def)) d = i;
		}
		return choice(name, labels, () -> {
			E v = get.get();
			for (int i = 0; i < values.length; i++) if (Objects.equals(values[i], v)) return i;
			return 0;
		}, i -> set.accept(values[Math.max(0, Math.min(values.length - 1, i))]), d);
	}

	public Opt slider(String name, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, double def) {
		Opt o = new Opt(Kind.SLIDER, name);
		o.min = min;
		o.max = max;
		o.step = step;
		o.dget = get;
		o.dset = set;
		o.ddef = def;
		if (step < 1) o.fmt = v -> String.format(java.util.Locale.ROOT, step >= 0.1 ? "%.1f" : "%.2f", v);
		return add(o);
	}

	public Opt text(String name, Supplier<String> get, Consumer<String> set, String def) {
		Opt o = new Opt(Kind.TEXT, name);
		o.sget = get;
		o.sset = set;
		o.sdef = def;
		return add(o);
	}

	/** A colour out of a palette, by index; names (may be null) are the words for each colour. */
	public Opt color(String name, int[] palette, String[] names, IntSupplier get, IntConsumer set, int def) {
		Opt o = new Opt(Kind.COLOR, name);
		o.palette = palette;
		o.labels = names;
		o.iget = get;
		o.iset = set;
		o.idef = def;
		return add(o);
	}

	/** A line that only shows something (a key, a status), e.g. info("On/off key", () -> key.getBoundKeyLocalizedText().getString()). */
	public Opt info(String name, Supplier<String> text) {
		Opt o = new Opt(Kind.INFO, name);
		o.sget = text;
		return add(o);
	}

	/**
	 * The usual "Interface" category: tooltips, click sounds, hover sounds of the mod's own windows (all on by default).
	 */
	public Cat interfaceCat(BooleanSupplier tips, Consumer<Boolean> setTips, BooleanSupplier click, Consumer<Boolean> setClick,
		BooleanSupplier hover, Consumer<Boolean> setHover) {
		Cat c = cat("Interface", Icon.MOUSE, "Help texts and sounds of this mod's windows.");
		toggle("Tooltips", tips, setTips, true).tip("Help texts when the mouse rests on a control.")
			.details("After a short moment a small box explains the control under the mouse.", "Turn it off once you know the windows well.");
		toggle("Click sounds", click, setClick, true).tip("A quiet click when a control is pressed.")
			.details("Buttons, switches and keys click when pressed.", "Turn it off if the clicks bother you, e.g. while recording.");
		toggle("Hover sounds", hover, setHover, true).tip("A very quiet tick when the mouse moves onto a control.")
			.details("Helps to feel where the mouse is without looking.", "Turn it off if the ticks are too much.");
		return c;
	}

	/** A button that does something (opens a window, clears a list ...). */
	public Opt button(String name, String label, Runnable action) {
		Opt o = new Opt(Kind.BUTTON, name);
		o.buttonLabel = label;
		o.action = action;
		return add(o);
	}

	/** Own components (lists, editors) under the option's name. */
	public Opt custom(String name, Custom build) {
		Opt o = new Opt(Kind.CUSTOM, name);
		o.custom = build;
		return add(o);
	}

	/** All options, in order. */
	public List<Opt> all() {
		List<Opt> l = new ArrayList<>();
		for (Cat c : cats) l.addAll(c.opts);
		return l;
	}

	public int changedCount() {
		int n = 0;
		for (Opt o : all()) if (o.changed()) n++;
		return n;
	}

	public List<Opt> changedList() {
		List<Opt> l = new ArrayList<>();
		for (Opt o : all()) if (o.changed()) l.add(o);
		return l;
	}
}
