package dev.pox.poxmon.export;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.export.Columns.Column;
import dev.pox.poxmon.export.Columns.Entry;
import dev.pox.poxmon.export.Columns.Group;
import dev.pox.poxmon.export.Columns.Kind;
import dev.pox.poxmon.export.Xlsx.St;
import dev.pox.poxmon.pc.PcSearch;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * PC export (1.27.0, owner 2026-12-24: "make our own of the PC exporter, usable in PoxMon's PC and in the normal PC").
 * Own code, the idea only. An Excel workbook with: an Overview sheet (totals, types, boxes, the most frequent
 * species), the Pokemon sheet (one row each, picture, the chosen column groups, colours and filter arrows) and a sheet
 * per box laid out like the PC (6 x 5 pictures with name, level and IV %); a .csv on request. Reads the Pokemon a few
 * per tick, draws the pictures a few per tick (render thread) and writes the file on a thread of its own.
 */
public final class Exporter {
	private Exporter() {}

	public enum Scope {
		BOX("This box"), BOXES("Chosen boxes"), PC("Whole PC"), PARTY("Party"), SEARCH("Search hits");

		final String label;

		Scope(String label) {
			this.label = label;
		}
	}

	/** Where the Pokemon come from (either PC screen): Cobblemon's client PC and party, and the box shown now. */
	public record Source(Object pc, Object party, int box) {}

	static final class Options {
		Scope scope = Scope.BOX;
		Set<Integer> boxes = new TreeSet<>();
		EnumSet<Group> groups = EnumSet.allOf(Group.class);
		/** Columns switched off one by one in the Advanced tab (by header). */
		Set<String> hidden = new java.util.HashSet<>();
		boolean overview = true, boxView = true, pictures = true, colors = true, csv;
		int picPx = 48;
	}

	enum Phase { READ, PICTURES, WRITE, DONE, FAILED }

	static final class Job {
		final Options o;
		final Source src;
		final List<Object[]> todo = new ArrayList<>(); // raw Pokemon, box, slot
		final List<Entry> entries = new ArrayList<>();
		final Map<Integer, String> boxNames = new HashMap<>();
		final Map<Integer, Integer> boxSizes = new HashMap<>();
		final String player, when, label;
		volatile Phase phase = Phase.READ;
		volatile int done;
		volatile Path file, csvFile;
		volatile String error;
		/** The export window was closed while working: say it in the chat when done. */
		volatile boolean announce;

		Job(Options o, Source src) {
			this.o = o;
			this.src = src;
			MinecraftClient mc = MinecraftClient.getInstance();
			player = mc.getSession() != null ? mc.getSession().getUsername() : "";
			when = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
			label = switch (o.scope) {
				case BOX -> "Box " + (src.box + 1);
				case BOXES -> o.boxes.size() == 1 ? "Box " + (o.boxes.iterator().next() + 1) : o.boxes.size() + " boxes";
				case PC -> "Whole PC";
				case PARTY -> "Party";
				case SEARCH -> "Search \"" + PcSearch.query.trim() + "\"";
			};
		}

		int total() {
			return phase == Phase.READ ? todo.size() : entries.size();
		}
	}

	static Job job;

	// ------------------------------------------------------------------ counting (for the window)

	static List<?> boxes(Object pc) {
		return R.call(pc, "getBoxes") instanceof List<?> l ? l : List.of();
	}

	static List<?> slots(Object holder) {
		return R.call(holder, "getSlots") instanceof List<?> l ? l : List.of();
	}

	static String boxName(Object pc, int b) {
		List<?> bl = boxes(pc);
		String n = b >= 0 && b < bl.size() ? R.str(R.call(bl.get(b), "getName")) : "";
		return n.isEmpty() ? "Box " + (b + 1) : n;
	}

	static int count(List<?> slots) {
		int n = 0;
		for (Object o : slots) if (o != null) n++;
		return n;
	}

	// ------------------------------------------------------------------ starting and running

	static Job start(Source src, Options o) {
		if (job != null && (job.phase == Phase.READ || job.phase == Phase.PICTURES || job.phase == Phase.WRITE)) return job;
		Job j = new Job(o, src);
		List<?> bl = boxes(src.pc);
		for (int b = 0; b < bl.size(); b++) {
			j.boxNames.put(b, boxName(src.pc, b));
			j.boxSizes.put(b, slots(bl.get(b)).size());
		}
		boolean party = o.scope == Scope.PARTY || o.scope == Scope.SEARCH;
		if (party) {
			List<?> ps = slots(src.party);
			j.boxSizes.put(-1, ps.size());
			j.boxNames.put(-1, "Party");
			for (int s = 0; s < ps.size(); s++) if (ps.get(s) != null) j.todo.add(new Object[] {ps.get(s), -1, s});
		}
		if (o.scope != Scope.PARTY) for (int b = 0; b < bl.size(); b++) {
			boolean take = switch (o.scope) {
				case BOX -> b == src.box;
				case BOXES -> o.boxes.contains(b);
				default -> true;
			};
			if (!take) continue;
			List<?> sl = slots(bl.get(b));
			for (int s = 0; s < sl.size(); s++) if (sl.get(s) != null) j.todo.add(new Object[] {sl.get(s), b, s});
		}
		job = j;
		return j;
	}

	/** Every client tick (game thread): reads Pokemon, then draws pictures, then hands the file to a thread. */
	public static void tick(MinecraftClient mc) {
		Job j = job;
		if (j == null) return;
		long until = System.nanoTime() + 18_000_000L;
		try {
			if (j.phase == Phase.READ) {
				while (j.done < j.todo.size() && System.nanoTime() < until) {
					Object[] t = j.todo.get(j.done++);
					Mon m = Mon.of(t[0]);
					if (m == null) continue;
					m.box = (Integer) t[1];
					m.slot = (Integer) t[2];
					if (j.o.scope == Scope.SEARCH && !PcSearch.matches(m)) continue;
					j.entries.add(Columns.read(m, j.boxNames.getOrDefault(m.box, "Box " + (m.box + 1))));
				}
				if (j.done >= j.todo.size()) {
					j.entries.sort(Comparator.comparingInt((Entry e) -> e.m.box).thenComparingInt(e -> e.m.slot));
					j.done = 0;
					if (j.entries.isEmpty()) fail(j, "No Pokemon to export");
					else if (j.o.pictures) j.phase = Phase.PICTURES;
					else write(j);
				}
			} else if (j.phase == Phase.PICTURES) {
				while (j.done < j.entries.size() && System.nanoTime() < until) {
					Entry e = j.entries.get(j.done++);
					e.png = Thumbs.render(e.m.raw, j.o.picPx * 2);
					if (benchSlow) break;
				}
				if (j.done >= j.entries.size()) {
					Thumbs.release();
					write(j);
				}
			} else if ((j.phase == Phase.DONE || j.phase == Phase.FAILED) && j.announce) {
				j.announce = false;
				announce(mc, j);
			}
		} catch (Throwable t) {
			PoxMon.LOG.warn("PoxMon: export failed", t);
			fail(j, t.toString());
		}
	}

	private static void fail(Job j, String why) {
		j.error = why;
		j.phase = Phase.FAILED;
	}

	private static void announce(MinecraftClient mc, Job j) {
		if (mc.player == null) return;
		if (j.phase == Phase.FAILED) {
			mc.player.sendMessage(Text.literal("PoxMon: export failed: " + j.error).formatted(Formatting.RED), false);
			return;
		}
		Path f = j.file;
		mc.player.sendMessage(Text.literal("PoxMon: export saved: ").formatted(Formatting.GRAY)
			.append(Text.literal(f.getFileName().toString()).setStyle(Style.EMPTY.withColor(Formatting.AQUA).withUnderline(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, f.toAbsolutePath().toString())))), false);
	}

	/** The name shown on the box sheets and the overview: the nickname only while the Name column is exported. */
	static String shownName(Options o, Mon m) {
		return o.groups.contains(Group.BASIC) && !o.hidden.contains("Name") ? m.name : m.speciesName;
	}

	static Path folder() {
		return FabricLoader.getInstance().getGameDir().resolve("poxmon").resolve("exports");
	}

	private static void write(Job j) {
		j.phase = Phase.WRITE;
		Thread t = new Thread(() -> {
			try {
				String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
				String what = j.label.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "");
				Path f = folder().resolve("PoxMon_" + (what.isEmpty() ? "Export" : what) + "_" + stamp + ".xlsx");
				workbook(j).write(f);
				j.file = f;
				if (j.o.csv) {
					Path c = f.resolveSibling(f.getFileName().toString().replace(".xlsx", ".csv"));
					Files.writeString(c, csv(j), StandardCharsets.UTF_8);
					j.csvFile = c;
				}
				for (Entry e : j.entries) e.png = null; // let the pictures go
				j.phase = Phase.DONE;
			} catch (Throwable e) {
				PoxMon.LOG.warn("PoxMon: export write failed", e);
				fail(j, e.toString());
			}
		}, "PoxMon export");
		t.setDaemon(true);
		t.start();
	}

	// ------------------------------------------------------------------ the workbook

	static final int DARK = 0x17191D, ACCENT = 0x3B82F6, GOOD_FILL = 0xC6EFCE, GOOD_TEXT = 0x006100, BAD_FILL = 0xFFC7CE, BAD_TEXT = 0x9C0006,
		NEAR_FILL = 0xE2F5E6, SHINY_ROW = 0xFFF4CC, SHINY_MARK = 0xFFD966, HIDDEN_FILL = 0xEBDCFF, SIZE_FILL = 0xFFE0B2, MUTED = 0x6B717B;

	static Xlsx workbook(Job j) {
		Xlsx x = new Xlsx();
		x.lineColor = ACCENT;
		if (j.o.overview) overview(x, j);
		main(x, j);
		if (j.o.boxView) boxSheets(x, j);
		return x;
	}

	private static int header(Xlsx x, boolean colors) {
		St h = St.plain().bold().border(2).center().wrap();
		return x.style(colors ? h.color(0xFFFFFF).fill(DARK) : h);
	}

	static int typeRgb(String type) {
		return Dex.typeColor(type) & 0xFFFFFF;
	}

	static int onFill(int rgb) {
		double l = (0.299 * (rgb >> 16 & 255) + 0.587 * (rgb >> 8 & 255) + 0.114 * (rgb & 255)) / 255.0;
		return l > 0.62 ? 0x1F2227 : 0xFFFFFF;
	}

	/** The look of one value of the Pokemon sheet. */
	private static int cell(Xlsx x, boolean colors, Column c, Object v, boolean shinyRow) {
		Kind k = c.kind();
		St s = St.plain();
		if (k != Kind.TEXT && k != Kind.NATURE && k != Kind.TYPE) s = s.center();
		if (k == Kind.SIZE) s = s.num(2);
		if (k == Kind.DEC) s = s.num(164);
		if (!colors) return x.style(s);
		if (shinyRow) s = s.fill(SHINY_ROW);
		int n = v instanceof Number num ? num.intValue() : Integer.MIN_VALUE;
		switch (k) {
			case IV -> {
				if (n == 31) s = s.fill(GOOD_FILL).color(GOOD_TEXT).bold();
				else if (n == 0) s = s.fill(BAD_FILL).color(BAD_TEXT);
			}
			case EV -> {
				if (n >= 252) s = s.color(0x1D4ED8).bold();
			}
			case PCT -> {
				if (n >= 100) s = s.fill(GOOD_FILL).color(GOOD_TEXT).bold();
				else if (n >= 90) s = s.fill(NEAR_FILL);
			}
			case PERFECT -> {
				if (n >= 6) s = s.fill(GOOD_FILL).color(GOOD_TEXT).bold();
				else if (n == 5) s = s.fill(NEAR_FILL);
			}
			case TYPE -> {
				String t = String.valueOf(v);
				if (!t.isEmpty() && Dex.typeIndex(t) >= 0) {
					int rgb = typeRgb(t);
					s = s.fill(rgb).color(onFill(rgb)).bold().center();
				}
			}
			case YES -> {
				if ("Yes".equals(v)) {
					s = s.bold();
					if (c.header().equals("Shiny")) s = s.fill(SHINY_MARK);
					else if (c.header().equals("Hidden ability")) s = s.fill(HIDDEN_FILL);
				} else s = s.color(MUTED);
			}
			case SIZE -> {
				if (v instanceof Number f && (f.floatValue() >= 1.2f - 1e-4f || f.floatValue() <= 0.8f + 1e-4f)) s = s.fill(SIZE_FILL).bold();
			}
			case NATURE -> {
				if (String.valueOf(v).endsWith("(neutral)")) s = s.color(MUTED);
			}
			default -> {}
		}
		return x.style(s);
	}

	/** Width in pixels of an Excel column of {@code chars} characters (Calibri 11). */
	static int px(double chars) {
		return (int) Math.round(chars * 7 + 5);
	}

	private static void main(Xlsx x, Job j) {
		Options o = j.o;
		Xlsx.Sheet s = x.sheet("Pokemon");
		s.tab = ACCENT;
		List<Column> cols = Columns.of(o.groups, o.hidden);
		int c0 = o.pictures ? 1 : 0, hdr = header(x, o.colors);
		s.height(0, 30);
		double picW = Math.max(6, (o.picPx + 8 - 5) / 7.0);
		if (o.pictures) {
			s.set(0, 0, "Picture", hdr);
			s.width(0, picW);
		}
		for (int i = 0; i < cols.size(); i++) {
			s.set(0, c0 + i, cols.get(i).header(), hdr);
			s.width(c0 + i, cols.get(i).width());
		}
		int r = 1;
		for (Entry e : j.entries) {
			if (o.pictures) {
				s.height(r, o.picPx * 0.75 + 4.5);
				s.set(r, 0, null, o.colors && e.m.shiny ? x.style(St.plain().fill(SHINY_ROW)) : 0);
				if (e.png != null) s.pic(r, 0, x.image(e.png), o.picPx, o.picPx, Math.max(0, (px(picW) - o.picPx) / 2), 3);
			}
			for (int i = 0; i < cols.size(); i++) {
				Column c = cols.get(i);
				Object v = c.value().apply(e);
				s.set(r, c0 + i, v, cell(x, o.colors, c, v, e.m.shiny));
			}
			r++;
		}
		if (o.colors) {
			s.freezeRows = 1;
			String first = cols.isEmpty() ? "" : cols.get(0).header();
			s.freezeCols = c0 + (first.equals("Name") || first.equals("Species") ? 1 : 0);
			if (!cols.isEmpty()) s.filter = "A1:" + Xlsx.ref(j.entries.size(), c0 + cols.size() - 1);
		}
	}

	private static void overview(Xlsx x, Job j) {
		boolean colors = j.o.colors;
		Xlsx.Sheet s = x.sheet("Overview");
		s.grid = false;
		s.tab = 0x34D399;
		int title = x.style(St.plain().bold().size(16).color(DARK)), sub = x.style(St.plain().italic().color(MUTED));
		int hdr = header(x, colors), label = x.style(St.plain()), val = x.style(St.plain().bold().center());
		int num1 = x.style(St.plain().bold().center().num(164)), muted = x.style(St.plain().color(MUTED).center());
		s.set(0, 0, "PoxMon PC export", title);
		s.height(0, 24);
		s.set(1, 0, (j.player.isEmpty() ? "" : j.player + "  \u00b7  ") + j.label + "  \u00b7  " + j.when, sub);

		List<Entry> es = j.entries;
		int n = es.size();
		Set<String> species = new TreeSet<>();
		int shiny = 0, six = 0, five = 0, hidden = 0, skins = 0, special = 0, lvSum = 0, pctSum = 0;
		Entry top = null;
		Map<String, Integer> types = new HashMap<>();
		for (Entry e : es) {
			Mon m = e.m;
			species.add(m.speciesId);
			if (m.shiny) shiny++;
			if (m.perfectCount() == 6) six++;
			if (m.perfectCount() == 5) five++;
			if (m.hiddenAbility) hidden++;
			if (!m.skins().isEmpty()) skins++;
			if (m.info() != null && m.info().special()) special++;
			lvSum += m.level;
			pctSum += m.ivPercent();
			if (top == null || m.level > top.m.level) top = e;
			for (String t : m.types) types.merge(Dex.typeLabel(t), 1, Integer::sum);
		}
		// totals
		int row = 3;
		s.set(row, 0, "TOTALS", hdr);
		s.set(row, 1, "", hdr);
		s.width(0, 26);
		s.width(1, 14);
		Object[][] totals = {
			{"Pokemon", n}, {"Different species", species.size()}, {"Shiny", shiny}, {"All six IVs 31", six}, {"Five IVs 31", five},
			{"Hidden ability", hidden}, {"With a skin", skins}, {"Legendary, mythical & co", special},
			{"Average IV %", n == 0 ? 0 : Math.round(pctSum * 10.0 / n) / 10.0}, {"Average level", n == 0 ? 0 : Math.round(lvSum * 10.0 / n) / 10.0},
			{"Highest level", top == null ? "" : top.m.level + "  (" + shownName(j.o, top.m) + ")"}};
		for (Object[] t : totals) {
			row++;
			s.set(row, 0, t[0], label);
			boolean dec = t[1] instanceof Double;
			int st = dec ? num1 : val;
			if (colors && "Shiny".equals(t[0]) && shiny > 0) st = x.style(St.plain().bold().center().fill(SHINY_MARK));
			if (colors && "All six IVs 31".equals(t[0]) && six > 0) st = x.style(St.plain().bold().center().fill(GOOD_FILL).color(GOOD_TEXT));
			s.set(row, 1, t[1], st);
		}
		// types
		row = 3;
		s.set(row, 3, "TYPE", hdr);
		s.set(row, 4, "POKEMON", hdr);
		s.set(row, 5, "SHARE %", hdr);
		s.width(2, 3);
		s.width(3, 13);
		s.width(4, 10);
		s.width(5, 10);
		List<Map.Entry<String, Integer>> tl = new ArrayList<>(types.entrySet());
		tl.sort(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
		for (var t : tl) {
			row++;
			int rgb = typeRgb(t.getKey());
			s.set(row, 3, t.getKey(), colors && Dex.typeIndex(t.getKey()) >= 0 ? x.style(St.plain().bold().center().fill(rgb).color(onFill(rgb))) : label);
			s.set(row, 4, t.getValue(), val);
			s.set(row, 5, n == 0 ? 0 : Math.round(t.getValue() * 1000.0 / n) / 10.0, x.style(St.plain().center().num(164)));
		}
		// boxes
		row = 3;
		s.set(row, 7, "BOX", hdr);
		s.set(row, 8, "NAME", hdr);
		s.set(row, 9, "POKEMON", hdr);
		s.set(row, 10, "SHINY", hdr);
		s.width(6, 3);
		s.width(7, 8);
		s.width(8, 20);
		s.width(9, 11);
		s.width(10, 8);
		Map<Integer, int[]> perBox = new TreeMap<>();
		for (Entry e : es) {
			int[] c = perBox.computeIfAbsent(e.m.box, k -> new int[2]);
			c[0]++;
			if (e.m.shiny) c[1]++;
		}
		for (var b : perBox.entrySet()) {
			row++;
			int box = b.getKey();
			int size = j.boxSizes.getOrDefault(box, 30);
			s.set(row, 7, box < 0 ? "Party" : (Object) (box + 1), val);
			s.set(row, 8, j.boxNames.getOrDefault(box, ""), label);
			s.set(row, 9, b.getValue()[0] + " / " + size, b.getValue()[0] >= size && colors ? x.style(St.plain().center().fill(NEAR_FILL)) : x.style(St.plain().center()));
			s.set(row, 10, b.getValue()[1], b.getValue()[1] > 0 && colors ? x.style(St.plain().bold().center().fill(SHINY_MARK)) : muted);
		}
		// most frequent species
		row = 3;
		s.set(row, 12, "MOST OFTEN", hdr);
		s.set(row, 13, "COUNT", hdr);
		s.set(row, 14, "BEST IV %", hdr);
		s.width(11, 3);
		s.width(12, 18);
		s.width(13, 8);
		s.width(14, 10);
		Map<String, int[]> often = new LinkedHashMap<>(); // name -> count, best IV %
		for (Entry e : es) {
			int[] c = often.computeIfAbsent(e.m.speciesName, k -> new int[2]);
			c[0]++;
			c[1] = Math.max(c[1], e.m.ivPercent());
		}
		List<Map.Entry<String, int[]>> ol = new ArrayList<>();
		for (var e : often.entrySet()) if (e.getValue()[0] >= 2) ol.add(e);
		ol.sort((a, b) -> a.getValue()[0] != b.getValue()[0] ? b.getValue()[0] - a.getValue()[0] : a.getKey().compareToIgnoreCase(b.getKey()));
		if (ol.isEmpty()) s.set(row + 1, 12, "No species twice", x.style(St.plain().italic().color(MUTED)));
		for (int i = 0; i < Math.min(40, ol.size()); i++) {
			row++;
			var e = ol.get(i);
			s.set(row, 12, e.getKey(), label);
			s.set(row, 13, e.getValue()[0], val);
			s.set(row, 14, e.getValue()[1], e.getValue()[1] >= 100 && colors ? x.style(St.plain().bold().center().fill(GOOD_FILL).color(GOOD_TEXT)) : x.style(St.plain().center()));
		}
		s.height(3, 20);
	}

	/** A sheet per box with the Pokemon where they lie in the PC (6 per row): picture, then name, level and IV %. */
	private static void boxSheets(Xlsx x, Job j) {
		Options o = j.o;
		Map<Integer, Map<Integer, Entry>> byBox = new TreeMap<>();
		for (Entry e : j.entries) byBox.computeIfAbsent(e.m.box, k -> new HashMap<>()).put(e.m.slot, e);
		int title = x.style(St.plain().bold().size(14).color(DARK)), sub = x.style(St.plain().italic().color(MUTED));
		double colW = Math.max(14, (o.picPx + 12 - 5) / 7.0);
		int cellPx = px(colW);
		for (var b : byBox.entrySet()) {
			int box = b.getKey();
			Map<Integer, Entry> slots = b.getValue();
			String name = j.boxNames.getOrDefault(box, box < 0 ? "Party" : "Box " + (box + 1));
			Xlsx.Sheet s = x.sheet(box < 0 || name.equals("Box " + (box + 1)) ? name : (box + 1) + " " + name);
			s.grid = false;
			s.tab = 0x94A3B8;
			int size = Math.max(1, j.boxSizes.getOrDefault(box, box < 0 ? 6 : 30));
			int shiny = 0;
			for (Entry e : slots.values()) if (e.m.shiny) shiny++;
			s.set(0, 0, box < 0 ? "Party" : "Box " + (box + 1) + (name.equals("Box " + (box + 1)) ? "" : "  \u00b7  " + name), title);
			s.height(0, 22);
			s.set(1, 0, slots.size() + " / " + size + " Pokemon" + (shiny > 0 ? "  \u00b7  " + shiny + " shiny" : ""), sub);
			for (int c = 0; c < 6; c++) s.width(c, colW);
			int rows = (size + 5) / 6;
			for (int gr = 0; gr < rows; gr++) {
				int pr = 3 + gr * 2, lr = pr + 1;
				s.height(pr, o.pictures ? o.picPx * 0.75 + 9 : 8);
				s.height(lr, 30);
				for (int c = 0; c < 6; c++) {
					int slot = gr * 6 + c;
					if (slot >= size) continue;
					Entry e = slots.get(slot);
					int fill = !o.colors ? 0 : e == null ? 0xF5F6F8 : e.m.shiny ? 0xFFF1BF : 0xE9EDF3;
					St base = St.plain().fill(fill).border(1);
					s.set(pr, c, null, x.style(base));
					if (e == null) {
						s.set(lr, c, null, x.style(base));
						continue;
					}
					Mon m = e.m;
					String lbl = shownName(o, m) + (m.genderMark().isEmpty() ? "" : " " + m.genderMark()) + "\nLv " + m.level + "  \u00b7  " + m.ivPercent() + "%"
						+ (m.shiny ? "  \u2605" : "");
					s.set(lr, c, lbl, x.style(base.center().wrap().size(9).bold()));
					if (o.pictures && e.png != null) s.pic(pr, c, x.image(e.png), o.picPx, o.picPx, Math.max(0, (cellPx - o.picPx) / 2), 4);
				}
			}
		}
	}

	// ------------------------------------------------------------------ CSV

	/** The Pokemon sheet as CSV (UTF-8): ";" where the decimal mark is a comma (German Excel), else ",". */
	static String csv(Job j) {
		char dec = DecimalFormatSymbols.getInstance().getDecimalSeparator();
		String sep = dec == ',' ? ";" : ",";
		List<Column> cols = Columns.of(j.o.groups, j.o.hidden);
		StringBuilder b = new StringBuilder("\uFEFF");
		for (int i = 0; i < cols.size(); i++) b.append(i == 0 ? "" : sep).append(q(cols.get(i).header(), sep));
		b.append("\r\n");
		for (Entry e : j.entries) {
			for (int i = 0; i < cols.size(); i++) {
				Object v = cols.get(i).value().apply(e);
				String t = v instanceof Float || v instanceof Double ? String.format(Locale.ROOT, "%.2f", ((Number) v).doubleValue()).replace('.', dec) : Columns.text(v);
				b.append(i == 0 ? "" : sep).append(q(t, sep));
			}
			b.append("\r\n");
		}
		return b.toString();
	}

	private static String q(String s, String sep) {
		if (s.contains(sep) || s.contains("\"") || s.contains("\n") || s.contains("\r")) return "\"" + s.replace("\"", "\"\"") + "\"";
		return s;
	}

	// ------------------------------------------------------------------ settings <-> options

	static Options fromConfig(Config c) {
		Options o = new Options();
		try {
			o.scope = Scope.valueOf(c.exportScope);
		} catch (Exception ignored) {
		}
		if (c.exportBoxes != null) o.boxes.addAll(c.exportBoxes);
		EnumSet<Group> g = EnumSet.noneOf(Group.class);
		if (c.exportGroups != null) for (String s : c.exportGroups) {
			try {
				g.add(Group.valueOf(s));
			} catch (Exception ignored) {
			}
		}
		o.groups = g.isEmpty() ? EnumSet.of(Group.BASIC) : g;
		if (c.exportHidden != null) o.hidden.addAll(c.exportHidden);
		o.overview = c.exportOverview;
		o.boxView = c.exportBoxView;
		o.pictures = c.exportPictures;
		o.colors = c.exportColors;
		o.csv = c.exportCsv;
		o.picPx = Math.max(24, Math.min(128, c.exportPicPx));
		return o;
	}

	static void toConfig(Options o, Config c) {
		c.exportScope = o.scope.name();
		c.exportBoxes = new ArrayList<>(o.boxes);
		List<String> g = new ArrayList<>();
		for (Group x : o.groups) g.add(x.name());
		c.exportGroups = g;
		c.exportHidden = new ArrayList<>(new TreeSet<>(o.hidden));
		c.exportOverview = o.overview;
		c.exportBoxView = o.boxView;
		c.exportPictures = o.pictures;
		c.exportColors = o.colors;
		c.exportCsv = o.csv;
		c.save();
	}

	// ------------------------------------------------------------------ test bench

	/** Test bench: one picture per tick (to see the progress bar). */
	public static boolean benchSlow;

	/** Test bench: the last export's phase, file, CSV file and error. */
	public static String benchState() {
		Job j = job;
		if (j == null) return "none";
		return j.phase + "|" + j.file + "|" + j.csvFile + "|" + j.error + "|" + j.entries.size() + "|" + j.done;
	}

	/** Test bench: starts an export like the window does. */
	public static void benchStart(Source src, String scope, java.util.Collection<Integer> boxes, boolean csv) {
		Options o = fromConfig(Config.get());
		o.scope = Scope.valueOf(scope);
		o.boxes = new TreeSet<>(boxes);
		o.csv = csv;
		job = null;
		start(src, o);
	}
}
