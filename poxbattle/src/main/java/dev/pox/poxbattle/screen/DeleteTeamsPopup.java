package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.data.Teams;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Deletes several teams at once (owner 2027-01-02, for players with many "My party" teams): tick teams in a list
 * grouped by folder (click, Shift+click for a range, drag over rows, a folder's header ticks the folder), filter by
 * name or folder, "All shown" / "None" / "Default names"; "Delete N teams" asks once more on top of this window
 * (Cancel there comes back here with the ticks kept).
 */
public class DeleteTeamsPopup extends Popup {
	/** Names the builder gives by itself: My team, My party, My team 2, My party 14 ... */
	static final Pattern DEFAULT = Pattern.compile("(?i)(my team|my party)( \\d+)?");

	record Item(String name, String folder, int size) {}

	private final KScreen owner;
	private final String open;
	private final boolean openDirty;
	private final Consumer<List<String>> onDelete;
	private final List<Item> items = new ArrayList<>();
	private final LinkedHashSet<String> chosen = new LinkedHashSet<>();
	private final boolean folders;
	private String query = "";
	/** What the list shows now: a String is a folder header, an Item a team. */
	private final List<Object> shown = new ArrayList<>();
	private Button deleteBtn;

	public DeleteTeamsPopup(KScreen owner, String open, boolean openDirty, Collection<String> preticked, Consumer<List<String>> onDelete) {
		super("Delete teams");
		this.owner = owner;
		this.open = open;
		this.openDirty = openDirty;
		this.onDelete = onDelete;
		this.titleIcon = Icon.TRASH;
		LinkedHashMap<String, List<String>> g = Teams.byFolder();
		for (Map.Entry<String, List<String>> e : g.entrySet())
			for (String n : e.getValue()) items.add(new Item(n, e.getKey(), Teams.load(n).size()));
		folders = g.keySet().stream().anyMatch(f -> !f.isEmpty());
		if (preticked != null) for (String n : preticked) if (has(n)) chosen.add(n);
		filter();
	}

	private boolean has(String n) {
		for (Item i : items) if (i.name.equals(n)) return true;
		return false;
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(290, sw - 16), h = Math.min(Math.max(170, 106 + Math.min(items.size() + 4, 14) * Theme.ROW), sh - 16);
		center(sw, sh, w, h);
		int cy = contentY() + 4;
		TextBox box = add(new TextBox(owner, query, 40).placeholder("Filter by name or folder...").onChange(q -> { query = q; filter(); }));
		box.bounds(x + 8, cy, w - 16, 16);
		cy += 20;
		int bx = x + 8;
		Button all = add(new Button("All shown", () -> { for (Object o : shown) if (o instanceof Item i) chosen.add(i.name); }));
		all.tip("Ticks every team the list shows now (with a filter: only the ones that match)");
		all.bounds(bx, cy, all.preferredWidth(), 16);
		bx += all.w + 4;
		Button none = add(new Button("None", chosen::clear));
		none.tip("Takes every tick off");
		none.bounds(bx, cy, none.preferredWidth(), 16);
		bx += none.w + 4;
		Button def = add(new Button("Default names", () -> { for (Item i : items) if (DEFAULT.matcher(i.name).matches()) chosen.add(i.name); }));
		def.tip("Ticks the teams still called My team / My party (with or without a number)");
		if (bx + def.preferredWidth() <= x + w - 8) def.bounds(bx, cy, def.preferredWidth(), 16);
		else def.visible = false;
		cy += 20;
		add(new Checks()).bounds(x + 8, cy, w - 16, y + h - 30 - cy);
		int by = y + h - 24;
		deleteBtn = add(new Button("Delete", this::askDelete).style(Button.Style.DANGER).withIcon(Icon.TRASH).enabledWhen(() -> !chosen.isEmpty()));
		deleteBtn.tip("Deletes the ticked teams (asks once more)");
		int dw = Math.max(70, Gfx.width("Delete " + items.size() + " teams") + 24);
		deleteBtn.bounds(x + w - 8 - dw, by, dw, 18);
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - dw - 4 - 60, by, 60, 18);
		owner.focusText(box);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		if (deleteBtn != null) deleteBtn.label = chosen.isEmpty() ? "Delete" : "Delete " + chosen.size() + (chosen.size() == 1 ? " team" : " teams");
		super.render(g, mx, my, delta);
		Gfx.text(g, Gfx.trim(chosen.size() + " of " + items.size() + " ticked", deleteBtn == null ? 90 : deleteBtn.x - 68 - x - 8), x + 8, y + h - 19, chosen.isEmpty() ? Theme.TEXT_MUTED : Theme.TEXT_DIM);
	}

	private void askDelete() {
		if (chosen.isEmpty()) return;
		List<String> list = new ArrayList<>(chosen);
		int n = list.size();
		StringBuilder names = new StringBuilder();
		for (int i = 0; i < Math.min(8, n); i++) names.append(i == 0 ? "" : ", ").append(list.get(i));
		if (n > 8) names.append(" and ").append(n - 8).append(" more");
		String text = names + "." + (list.contains(open) ? "\nIncluding the open team" + (openDirty ? ": its changes that are not saved are lost too." : ".") : "");
		owner.unfocusText();   // else typing / Enter would still go to the filter under the question
		owner.openPopup(Dialogs.confirm(n == 1 ? "Delete 1 team?" : "Delete " + n + " teams?",
			(n == 1 ? "The team is" : "These " + n + " teams are") + " deleted. This cannot be undone.", text, "Delete", () -> {
				close();
				onDelete.accept(list);
			}));
	}

	private void filter() {
		shown.clear();
		String q = query.toLowerCase(Locale.ROOT).strip();
		String last = null;
		for (Item i : items) {
			if (!q.isEmpty() && !i.name.toLowerCase(Locale.ROOT).contains(q) && !i.folder.toLowerCase(Locale.ROOT).contains(q)) continue;
			if (folders && !i.folder.equals(last)) shown.add(i.folder);
			last = i.folder;
			shown.add(i);
		}
	}

	/** The teams of a folder header in the list now. */
	private List<Item> group(int headerIdx) {
		List<Item> out = new ArrayList<>();
		for (int k = headerIdx + 1; k < shown.size() && shown.get(k) instanceof Item i; k++) out.add(i);
		return out;
	}

	/** The list of teams with tick boxes. */
	final class Checks extends Comp {
		double scroll;
		int last = -1;
		Boolean paint;
		boolean bar;

		int inner() { return h - 2; }
		int content() { return shown.size() * Theme.ROW; }
		void clamp() { scroll = Math.max(0, Math.min(scroll, Math.max(0, content() - inner()))); }
		int rowAt(double my) {
			int i = (int) Math.floor((my - y - 1 + scroll) / Theme.ROW);
			return my < y + 1 || my >= y + 1 + inner() || i < 0 || i >= shown.size() ? -1 : i;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			clamp();
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			if (shown.isEmpty()) {
				Gfx.textCentered(g, items.isEmpty() ? "No saved teams" : "No team matches", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int ix = x + 1, iy = y + 1, iw = w - 2, ih = inner(), R = Theme.ROW;
			boolean scrollable = content() > ih;
			int right = ix + iw - (scrollable ? 6 : 3);
			int hov = over(mx, my) ? rowAt(my) : -1;
			g.enableScissor(ix, iy, ix + iw, iy + ih);
			for (int k = Math.max(0, (int) (scroll / R)); k <= Math.min(shown.size() - 1, (int) ((scroll + ih) / R)); k++) {
				int ry = iy + k * R - (int) scroll;
				Object o = shown.get(k);
				if (o instanceof String f) {
					List<Item> gr = group(k);
					long on = gr.stream().filter(i -> chosen.contains(i.name)).count();
					if (k == hov) Gfx.fill(g, ix, ry, iw, R, Theme.ROW_HOVER);
					tick(g, ix + 4, ry + 3, on == gr.size() && on > 0, on > 0 && on < gr.size());
					Gfx.text(g, Gfx.trim((f.isEmpty() ? "No folder" : f).toUpperCase(Locale.ROOT), right - ix - 60), ix + 18, ry + 4, k == hov ? Theme.TEXT_DIM : Theme.TEXT_MUTED);
					Gfx.textRight(g, on + "/" + gr.size(), right, ry + 4, Theme.TEXT_MUTED);
					continue;
				}
				Item i = (Item) o;
				boolean on = chosen.contains(i.name);
				if (on) Gfx.fill(g, ix, ry, iw, R, Theme.SELECTED);
				else if (k == hov) Gfx.fill(g, ix, ry, iw, R, Theme.ROW_HOVER);
				int tx = ix + 4 + (folders ? 6 : 0);
				tick(g, tx, ry + 3, on, false);
				String cnt = i.size + " Pokemon";
				boolean isOpen = i.name.equals(open);
				int rw = Gfx.width(cnt) + 6 + (isOpen ? Gfx.width("open") + 6 : 0);
				Gfx.text(g, Gfx.trim(i.name, right - tx - 14 - rw), tx + 14, ry + 4, on || k == hov ? Theme.WHITE : Theme.TEXT);
				Gfx.textRight(g, cnt, right, ry + 4, Theme.TEXT_DIM);
				if (isOpen) Gfx.textRight(g, "open", right - Gfx.width(cnt) - 6, ry + 4, Theme.ACCENT_LIGHT);
			}
			g.disableScissor();
			if (scrollable) {
				int barH = Math.max(10, ih * ih / content());
				int barY = iy + (int) ((ih - barH) * (scroll / Math.max(1, content() - ih)));
				Gfx.fill(g, ix + iw - 3, barY, 2, barH, Theme.LINE_A);
			}
		}

		/** A 10 px tick box: empty, ticked, or "some" (a folder with part of its teams ticked). */
		void tick(DrawContext g, int bx, int by, boolean on, boolean some) {
			if (on) {
				Gfx.box(g, bx, by, 10, 10, Theme.ACCENT, Theme.ACCENT);
				Gfx.icon(g, Icon.CHECK, bx + 1, by + 1, 8, Theme.WHITE, Theme.WHITE);
			} else {
				Gfx.box(g, bx, by, 10, 10, Theme.INPUT_BG, some ? Theme.ACCENT : Theme.PANEL_BORDER);
				if (some) Gfx.fill(g, bx + 3, by + 4, 4, 2, Theme.ACCENT);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return true;
			if (content() > inner() && mx >= x + w - 7) {
				bar = true;
				barTo(my);
				return true;
			}
			int k = rowAt(my);
			if (k < 0) return true;
			Object o = shown.get(k);
			if (o instanceof String) {
				List<Item> gr = group(k);
				boolean all = gr.stream().allMatch(i -> chosen.contains(i.name));
				for (Item i : gr) set(i, !all);
				paint = null;
				return true;
			}
			Item i = (Item) o;
			if (Screen.hasShiftDown() && last >= 0 && last < shown.size()) {
				boolean to = !(shown.get(last) instanceof Item li) || chosen.contains(li.name);
				for (int a = Math.min(last, k); a <= Math.max(last, k); a++) if (shown.get(a) instanceof Item x2) set(x2, to);
				paint = null;
			} else {
				paint = !chosen.contains(i.name);
				set(i, paint);
			}
			last = k;
			return true;
		}

		void set(Item i, boolean on) {
			if (on) chosen.add(i.name);
			else chosen.remove(i.name);
		}

		void barTo(double my) {
			scroll = (my - y) / Math.max(1, h) * (content() - inner());
			clamp();
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (bar) { barTo(my); return; }
			if (paint == null) return;
			if (my < y + 4) scroll -= 4;
			else if (my > y + h - 4) scroll += 4;
			clamp();
			int k = rowAt(Math.max(y + 1, Math.min(y + h - 2, my)));
			if (k >= 0 && shown.get(k) instanceof Item i) { set(i, paint); last = k; }
		}

		@Override
		public void release(double mx, double my, int button) {
			bar = false;
			paint = null;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll -= amount * Theme.ROW * 2;
			clamp();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int k = rowAt(my);
			if (k < 0) return null;
			return shown.get(k) instanceof String ? "Click: tick / untick the whole folder"
				: "Click: tick / untick  ·  Shift+click: everything up to here  ·  Hold and drag: several";
		}
	}

	/** Test bench: ticks these teams (null = the default names) and returns what is ticked. */
	public String benchTick(Collection<String> names) {
		if (names == null) { for (Item i : items) if (DEFAULT.matcher(i.name).matches()) chosen.add(i.name); }
		else for (String n : names) if (has(n)) chosen.add(n);
		return chosen.size() + " of " + items.size() + ": " + String.join(", ", chosen);
	}

	/** Test bench: filters the list like typing into the box. */
	public void benchFilter(String q) { query = q; filter(); if (screen != null) layout(screen.width, screen.height); }

	/** Test bench: presses "Delete N teams" (opens the question on top). */
	public void benchDelete() { askDelete(); }
}
