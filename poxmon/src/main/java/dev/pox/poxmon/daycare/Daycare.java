package dev.pox.poxmon.daycare;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.breed.Breeding;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.pc.Draw;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Theme;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.component.Component;
import net.minecraft.registry.Registries;
import dev.pox.poxmon.cobble.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Panel beside a server's daycare window (owner's choice: draft A). The window is the server's own chest menu, so
 * PoxMon only reads the Pokemon tooltips the server puts on its items ("Nature: ...", "IVs: ...", "Held Item: ...",
 * "Neutered: ...") and checks each pen against the usual breeding rules and the planner's target. Nothing is
 * clicked or sent.
 */
public final class Daycare {
	private Daycare() {}

	private static final Pattern PEN = Pattern.compile("(?i)\\bpen\\s*(\\d+)");
	private static final Pattern LEVEL = Pattern.compile("(?i)\\s*lv\\.?\\s*(\\d+)");
	private static final Pattern NUM = Pattern.compile("(\\d+)");

	/** Pens seen while the window was open this session: pen number -> parents (and lock state). */
	private static final Map<Integer, List<Mon>> pens = new TreeMap<>();
	private static final Map<Integer, String> locked = new TreeMap<>();
	private static int currentPen = -1;
	private static long lastScan;
	private static boolean isDaycare;
	private static int eggs;

	public static void attach(Screen screen) {
		if (!(screen instanceof HandledScreen<?> hs)) return;
		isDaycare = false;
		ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
			try {
				if (!Config.get().daycarePanel) return;
				long now = System.currentTimeMillis();
				if (now - lastScan > 250) {
					lastScan = now;
					scan(hs);
				}
				if (isDaycare) render(g, s.width, s.height);
			} catch (Throwable t) {
				PoxMon.LOG.warn("PoxMon: daycare panel error: {}", t.toString());
			}
		});
	}

	// ------------------------------------------------------------------ reading the server's items

	private static void scan(HandledScreen<?> hs) {
		List<Mon> found = new ArrayList<>();
		int egg = 0;
		var player = MinecraftClient.getInstance().player;
		for (Slot slot : hs.getScreenHandler().slots) {
			if (slot.inventory instanceof PlayerInventory) continue;
			ItemStack st = slot.getStack();
			if (st.isEmpty()) continue;
			List<Text> lines = st.getTooltip(Item.TooltipContext.DEFAULT, player, TooltipType.BASIC);
			String name = lines.isEmpty() ? "" : lines.get(0).getString();
			Matcher pm = PEN.matcher(name);
			boolean lock = false;
			for (Text t : lines) if (t.getString().toLowerCase(Locale.ROOT).contains("unlock")) lock = true;
			if (pm.find() && name.toLowerCase(Locale.ROOT).contains("daycare")) {
				int n = Integer.parseInt(pm.group(1));
				if (lock || name.toLowerCase(Locale.ROOT).contains("locked")) {
					String price = "";
					for (Text t : lines) if (t.getString().toLowerCase(Locale.ROOT).contains("unlock")) price = t.getString().trim();
					locked.put(n, price);
				}
				continue;
			}
			if (name.toLowerCase(Locale.ROOT).contains("egg") && !lines.stream().anyMatch(t -> t.getString().startsWith("Nature:"))) egg += st.getCount();
			// a Pokemon with "Release" under it is one of your own to choose from (party list), not a pen parent
			boolean own = false;
			for (Text t : lines) if (t.getString().toLowerCase(Locale.ROOT).contains("release")) own = true;
			Mon m = own ? null : parse(lines, st);
			if (m != null) found.add(m);
			if (dump.size() < 60) dump.add("slot " + slot.id + (own ? " (own Pokemon, skipped)" : m != null ? " (pen parent)" : "") + "\n" + describe(st, lines, m));
		}
		eggs = egg;
		lastTitle = hs.getTitle().getString();
		if (isDaycare || !found.isEmpty()) writeDump();
		else dump.clear();
		int pen = penFromTitle(hs.getTitle().getString());
		if (!found.isEmpty() || pen > 0) isDaycare = isDaycare || !found.isEmpty() || hs.getTitle().getString().toLowerCase(Locale.ROOT).contains("daycare");
		if (hs.getTitle().getString().toLowerCase(Locale.ROOT).contains("daycare")) isDaycare = true;
		if (found.size() >= 1 && found.size() <= 2) {
			if (pen < 0) pen = currentPen > 0 ? currentPen : 1;
			pens.put(pen, found);
			currentPen = pen;
		}
	}

	private static int penFromTitle(String title) {
		Matcher m = PEN.matcher(title);
		return m.find() ? Integer.parseInt(m.group(1)) : -1;
	}

	/** One Pokemon from a server tooltip, or null when the lines do not look like one. */
	static Mon parse(List<Text> lines, ItemStack stack) {
		boolean nature = false, ivs = false;
		for (Text t : lines) {
			String s = t.getString().trim();
			if (s.startsWith("Nature:")) nature = true;
			if (s.startsWith("IVs:")) ivs = true;
		}
		// a Pokemon: Cobblemon's model item (species in its data) or the server's tooltip lines
		if (pokemonComponent(stack) == null && (!nature || !ivs)) return null;
		Mon m = new Mon();
		m.ivsKnown = ivs;
		m.gender = '?';
		String head = lines.get(0).getString().trim();
		if (head.contains("♀")) m.gender = 'F';
		else if (head.contains("♂")) m.gender = 'M';
		Matcher lv = LEVEL.matcher(head);
		if (lv.find()) {
			m.level = Integer.parseInt(lv.group(1));
			head = head.substring(0, lv.start());
		}
		m.name = cleanName(head);
		m.gender = genderOf(head, m.gender);
		// species: Cobblemon's own item data first (the model the server shows), then the name
		SpeciesData.Info info = null;
		Object comp = pokemonComponent(stack);
		if (comp != null) {
			info = SpeciesData.get(R.str(R.call(comp, "getSpecies")));
			Object asp = R.call(comp, "getAspects");
			if (asp instanceof Iterable<?> it) for (Object a : it) {
				String x = String.valueOf(a).toLowerCase(Locale.ROOT);
				if (x.equals("female")) m.gender = 'F';
				else if (x.equals("male")) m.gender = 'M';
				else if (!x.equals("shiny")) m.aspects.add(String.valueOf(a));
			}
		}
		if (info == null) info = byName(m.name);
		else {
			// the shown name is another species (server placeholder): show the real one
			SpeciesData.Info named = byName(m.name);
			if (named != null && named != info || m.name.isEmpty()) m.name = info.name();
		}
		if (m.gender == '?' && info != null && info.genderless()) m.gender = 'N';
		if (info != null) {
			m.speciesId = "cobblemon:" + info.id();
			m.speciesName = info.name();
		}
		boolean inIvs = false;
		int ivIndex = 0;
		for (Text t : lines) {
			String s = t.getString().trim();
			if (s.startsWith("Nature:")) m.nature = value(s);
			else if (s.startsWith("Ability:")) m.ability = value(s);
			else if (s.startsWith("Held Item:")) m.heldItem = value(s).equalsIgnoreCase("none") ? "" : value(s);
			else if (s.startsWith("Size:")) {
				try {
					m.scale = Float.parseFloat(value(s));
				} catch (NumberFormatException ignored) {
				}
			} else if (s.startsWith("Skin:") && !value(s).equalsIgnoreCase("none")) m.aspects.add(value(s));
			else if (s.startsWith("Neutered:") && value(s).toLowerCase(Locale.ROOT).startsWith("y")) m.aspects.add("neutered");
			else if (s.startsWith("Caught Ball:")) m.ball = value(s);
			else if (s.startsWith("IVs:")) {
				inIvs = true;
				continue;
			} else if (s.startsWith("EVs:") || s.startsWith("Moves:")) inIvs = false;
			if (inIvs) {
				Matcher n = NUM.matcher(s);
				while (n.find() && ivIndex < 6) m.ivs[ivIndex++] = Integer.parseInt(n.group(1));
			}
		}
		m.abilityId = SpeciesData.norm(m.ability);
		m.hiddenAbility = SpeciesData.isHidden(info, m.ability);
		return m;
	}

	/** The name without stars, server font symbols and gender marks ("★Eevee ♀" -> "Eevee"). */
	static String cleanName(String head) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < head.length(); i++) {
			char c = head.charAt(i);
			if (Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '\'' || c == '.' || c == ':') b.append(c);
		}
		return b.toString().replaceAll("\\s+", " ").trim();
	}

	/** Gender from the usual symbols; servers that draw them with their own font characters stay unknown ('?'). */
	static char genderOf(String head, char def) {
		if (head.contains("\u2640")) return 'F';
		if (head.contains("\u2642")) return 'M';
		return def;
	}

	/** Cobblemon's "pokemon item" component (species + aspects) of a model item, or null. */
	static Object pokemonComponent(ItemStack stack) {
		for (Component<?> c : stack.getComponents()) {
			Object v = c.value();
			if (v != null && v.getClass().getName().endsWith("PokemonItemComponent")) return v;
		}
		return null;
	}

	// ------------------------------------------------------------------ debug file (to fix server formats quickly)

	private static final List<String> dump = new ArrayList<>();
	private static String lastDump = "";
	private static String lastTitle = "";

	/** One Pokemon item as text: item id, name with the codes of unusual characters, tooltip lines, data components. */
	private static String describe(ItemStack st, List<Text> lines, Mon m) {
		StringBuilder b = new StringBuilder();
		b.append("item ").append(Registries.ITEM.getId(st.getItem())).append(" x").append(st.getCount()).append('\n');
		if (m != null) b.append("read as: name=").append(m.name).append(" species=").append(m.speciesId).append(" gender=").append(m.gender)
			.append(" nature=").append(m.nature).append(" ability=").append(m.ability).append(" ivs=").append(java.util.Arrays.toString(m.ivs))
			.append(" item=").append(m.heldItem).append(" ivsKnown=").append(m.ivsKnown).append('\n');
		for (Text t : lines) b.append("  | ").append(escape(t.getString())).append('\n');
		for (Component<?> c : st.getComponents()) {
			String v = String.valueOf(c.value());
			if (v.length() > 300) v = v.substring(0, 300) + "...";
			b.append("  # ").append(Registries.DATA_COMPONENT_TYPE.getId(c.type())).append(" = ").append(escape(v)).append('\n');
		}
		return b.toString();
	}

	private static String escape(String s) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= 32 && c < 127) b.append(c);
			else b.append(String.format("\\u%04x", (int) c));
		}
		return b.toString();
	}

	private static void writeDump() {
		if (dump.isEmpty()) return;
		String text = "window title: " + escape(lastTitle) + "\n\n" + String.join("\n", dump);
		dump.clear();
		if (text.equals(lastDump)) return;
		lastDump = text;
		try {
			java.nio.file.Path f = Config.dir().resolve("daycare-debug.txt");
			java.nio.file.Files.createDirectories(f.getParent());
			java.nio.file.Files.writeString(f, "PoxMon daycare: what the server's items contain (send this file if pens are read wrong)\n\n" + text);
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: could not write daycare-debug.txt: {}", e.toString());
		}
	}

	private static String value(String s) {
		int c = s.indexOf(':');
		return c < 0 ? "" : s.substring(c + 1).trim();
	}

	private static SpeciesData.Info byName(String name) {
		String n = SpeciesData.norm(name);
		SpeciesData.Info direct = SpeciesData.get(n);
		if (direct != null) return direct;
		for (SpeciesData.Info i : SpeciesData.all()) if (SpeciesData.norm(i.name()).equals(n)) return i;
		return null;
	}

	// ------------------------------------------------------------------ panel

	private static final int W = 190;

	private static void render(DrawContext g, int sw, int sh) {
		int x = sw - W - 6;
		if (x < sw / 2 + 92) x = 6;
		int y = 6;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 300);
		int h = 16;
		for (Map.Entry<Integer, List<Mon>> e : pens.entrySet()) h += penHeight(e.getValue());
		h += locked.size() * 12 + (eggs > 0 ? 12 : 0) + 4;
		h = Math.min(h, sh - 12);
		Gfx.box(g, x, y, W, h, Theme.PANEL, Theme.PANEL_BORDER);
		Draw.header(g, "POXMON - PENS", pens.isEmpty() ? "open a pen" : null, x + 6, y + 5, W - 12, Theme.TEXT_MUTED);
		int cy = y + 18;
		for (Map.Entry<Integer, List<Mon>> e : pens.entrySet()) {
			if (cy > y + h - 20) break;
			cy = pen(g, e.getKey(), e.getValue(), x + 6, cy, W - 12, e.getKey() == currentPen);
		}
		for (Map.Entry<Integer, String> e : locked.entrySet()) {
			if (pens.containsKey(e.getKey())) continue;
			Gfx.text(g, Gfx.trim("Pen " + e.getKey() + ": locked " + e.getValue(), W - 12), x + 6, cy, Theme.TEXT_MUTED);
			cy += 12;
		}
		if (eggs > 0) Gfx.text(g, "Eggs in this view: " + eggs, x + 6, cy, Theme.TEXT_DIM);
		g.getMatrices().pop();
	}

	private static int penHeight(List<Mon> ms) {
		return ms.size() < 2 ? 24 : 58;
	}

	private static int pen(DrawContext g, int n, List<Mon> ms, int x, int y, int w, boolean current) {
		if (current) Gfx.fill(g, x - 3, y - 2, w + 6, penHeight(ms) - 2, Theme.SELECTED);
		if (ms.size() < 2) {
			Gfx.text(g, "Pen " + n + ": " + ms.get(0).name + " (needs a partner)", x, y, Theme.TEXT);
			return y + 24;
		}
		Mon a = ms.get(0), b = ms.get(1);
		Gfx.text(g, Gfx.trim("Pen " + n + ": " + a.name + a.genderMark() + " x " + b.name + b.genderMark(), w), x, y, Theme.WHITE);
		String why = Breeding.whyNot(a, b);
		if (why != null && !why.equals("unknown species")) {
			Gfx.text(g, Gfx.trim("No egg: " + why, w), x, y + 11, Theme.CONFLICT);
			return y + 58;
		}
		if (!a.ivsKnown || !b.ivsKnown) {
			Gfx.text(g, Gfx.trim("Can breed - IVs not shown by the server", w), x, y + 11, Theme.TEXT_DIM);
			return y + 58;
		}
		boolean knot = isItem(a, "destiny knot") || isItem(b, "destiny knot");
		boolean ever = isItem(a, "everstone") || isItem(b, "everstone");
		int inherited = knot ? 5 : 3;
		boolean[] all = {true, true, true, true, true, true};
		double perfect = Breeding.ivChance(a.ivs, b.ivs, all, inherited);
		Gfx.text(g, Gfx.trim(inherited + " IVs inherited" + (knot ? " (Destiny Knot)" : " - no Destiny Knot"), w), x, y + 11, knot ? Theme.TEXT : Theme.CONFLICT);
		Mon mother = why == null ? Breeding.mother(a, b) : a;
		Gfx.text(g, Gfx.trim("6x31 egg: " + Breeding.chanceText(perfect) + (mother.hiddenAbility ? " - HA 60 %" : ""), w), x, y + 21, Theme.TEXT_DIM);
		String nat = ever ? "Nature from " + (isItem(a, "everstone") ? a : b).name + " (" + (isItem(a, "everstone") ? a : b).nature + ")" : "Nature random (no Everstone)";
		Gfx.text(g, Gfx.trim(nat, w), x, y + 31, ever ? Theme.TEXT_DIM : Theme.CONFLICT);
		Config.Target t = Config.get().target;
		if (!t.species.isEmpty() && why == null) {
			Breeding.Pair p = Breeding.score(a, b, t);
			String line = p == null ? "Not your target's egg" : "Target: " + Breeding.chanceText(p.chance);
			Gfx.text(g, Gfx.trim(line, w), x, y + 41, p == null ? Theme.TEXT_MUTED : p.chance > 0 ? Theme.GOOD : Theme.CONFLICT);
		}
		return y + 58;
	}

	private static boolean isItem(Mon m, String item) {
		return m.heldItem.toLowerCase(Locale.ROOT).contains(item);
	}
}
