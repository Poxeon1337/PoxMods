package dev.pox.poxhotbar.todo;

import dev.pox.poxhotbar.ui.Button;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Dialogs;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Icon;
import dev.pox.poxhotbar.ui.KScreen;
import dev.pox.poxhotbar.ui.ListView;
import dev.pox.poxhotbar.ui.ScrollBox;
import dev.pox.poxhotbar.ui.TextBox;
import dev.pox.poxhotbar.ui.Theme;
import dev.pox.poxhotbar.ui.TitleBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import dev.pox.poxhotbar.core.PoxTasks;

import java.util.ArrayList;
import java.util.List;

/**
 * To-do lists of the current server: lists on the left (own lists, then the lists of other Pox mods), the selected
 * list on the right with tasks, notes and item goals.
 */
public class TodoScreen extends KScreen {
	private final Screen parent;
	private static String selected; // own list id, or "ext:<mod>:<list>"
	private String draft = "";
	private int px0, pw;
	private ListView lists;

	public TodoScreen(Screen parent) {
		super("To-do list");
		this.parent = parent;
	}

	private TodoStore.TList ownList() {
		TodoStore.Data d = TodoStore.data();
		if (d == null) return null;
		TodoStore.TList l = TodoStore.list(selected);
		if (l == null && selected == null && !d.lists.isEmpty()) {
			l = TodoStore.list(d.selected);
			if (l == null) l = d.lists.get(0);
			selected = l.id;
		}
		return l;
	}

	private PoxTasks.Source extList() {
		if (selected == null || !selected.startsWith("ext:")) return null;
		for (PoxTasks.Source s : TodoHud.external()) if (extId(s).equals(selected)) return s;
		return null;
	}

	private static String extId(PoxTasks.Source s) {
		return "ext:" + s.modId() + ":" + s.list().id();
	}

	private void changed() {
		TodoStore.save();
		rebuild();
	}

	@Override
	protected void build() {
		pw = Math.min(width, 520);
		px0 = (width - pw) / 2;
		int pr = px0 + pw;
		TodoStore.Data d = TodoStore.data();
		root.add(new TitleBar(Icon.LIST, "To-do list", d == null ? "" : d.name)).bounds(px0, 0, pw, 24);
		root.add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(pr - 8 - 54, 3, 54, 18);
		if (d == null) return;

		if (selected != null && !selected.startsWith("ext:") && TodoStore.list(selected) == null) selected = null;
		if (selected != null && selected.startsWith("ext:") && extList() == null) selected = null;
		TodoStore.TList own = ownList();
		PoxTasks.Source ext = own == null ? extList() : null;
		if (own != null) d.selected = own.id;

		// ---- left: lists
		int lx = px0 + 8, lw = Math.min(140, pw / 3), top = 32;
		lists = root.add(new ListView());
		lists.rowH = 18;
		List<ListView.Row> rows = new ArrayList<>();
		int sel = -1;
		for (TodoStore.TList l : d.lists) {
			int total = l.taskCount();
			if (l == own) sel = rows.size();
			rows.add(new ListView.Row(l.title).right(total == 0 ? "" : l.doneCount() + "/" + total)
				.dot(l.hud ? Theme.ACCENT : Theme.TEXT_MUTED).data(l.id));
		}
		List<PoxTasks.Source> exts = TodoHud.external();
		String lastMod = null;
		for (PoxTasks.Source s : exts) {
			if (!s.modName().equals(lastMod)) {
				rows.add(ListView.Row.header(s.modName()));
				lastMod = s.modName();
			}
			int done = 0;
			for (PoxTasks.Task t : s.list().tasks()) if (TodoHud.isDone(t)) done++;
			if (ext != null && extId(s).equals(extId(ext))) sel = rows.size();
			rows.add(new ListView.Row(s.list().title()).right(done + "/" + s.list().tasks().size()).dot(Theme.LINE_B).data(extId(s)));
		}
		lists.setRows(rows);
		lists.selected = sel;
		lists.onSelect = r -> {
			selected = (String) r.data;
			draft = "";
			rebuild();
		};
		lists.bounds(lx, top, lw, height - top - 8 - 22);
		root.add(new Button("New list", () -> openPopup(Dialogs.prompt(this, "New list", "Name of the list", "", "Create", name -> {
			TodoStore.TList l = new TodoStore.TList();
			l.title = name.isBlank() ? "List" : name.trim();
			d.lists.add(l);
			selected = l.id;
			changed();
		}))).withIcon(Icon.PLUS)).bounds(lx, height - 8 - 18, lw, 18);

		// ---- right: the selected list
		int rx = lx + lw + 8, rw = pr - 8 - rx;
		if (own != null) buildOwn(own, d, rx, top, rw);
		else if (ext != null) buildExt(ext, rx, top, rw);
	}

	private void buildOwn(TodoStore.TList l, TodoStore.Data d, int rx, int top, int rw) {
		// header buttons (right to left)
		int bx = rx + rw;
		bx -= 18;
		root.add(new Button(Icon.TRASH, () -> openPopup(Dialogs.confirm("Delete list?", "\"" + l.title + "\" and all its tasks are deleted.",
			"This cannot be undone.", "Delete", () -> {
				d.lists.remove(l);
				selected = null;
				changed();
			}))).style(Button.Style.NORMAL).tip("Delete list")).bounds(bx, top, 18, 16);
		bx -= 20;
		root.add(new Button(Icon.PENCIL, () -> openPopup(Dialogs.prompt(this, "Rename list", "Name of the list", l.title, "Save", name -> {
			if (!name.isBlank()) l.title = name.trim();
			changed();
		}))).tip("Rename")).bounds(bx, top, 18, 16);
		bx -= 20;
		root.add(new Button(Icon.ERASER, () -> {
			l.entries.removeIf(e -> e.done && !e.isNote());
			changed();
		}).enabledWhen(() -> l.doneCount() > 0).tip("Remove finished\nDeletes the ticked tasks of this list")).bounds(bx, top, 18, 16);
		bx -= 20;
		int idx = d.lists.indexOf(l);
		root.add(new Button(Icon.DOWN, () -> {
			move(d.lists, l, 1);
			changed();
		}).enabledWhen(() -> idx < d.lists.size() - 1).tip("Move list down")).bounds(bx, top, 18, 16);
		bx -= 20;
		root.add(new Button(Icon.UP, () -> {
			move(d.lists, l, -1);
			changed();
		}).enabledWhen(() -> idx > 0).tip("Move list up")).bounds(bx, top, 18, 16);
		bx -= 4 + 64;
		root.add(new Button("On HUD", () -> {
			l.hud = !l.hud;
			changed();
		}).withIcon(l.hud ? Icon.EYE : Icon.EYE_OFF).activeWhen(() -> l.hud)
			.tip("On HUD\nShow this list in the to-do HUD\n(move it with \"Move HUD\")")).bounds(bx, top, 64, 16);
		root.add(new Label(l.title, Theme.WHITE)).bounds(rx, top, bx - rx - 4, 16);

		// add row
		int ay = top + 22;
		TextBox box = root.add(new TextBox(this, draft, 200));
		box.placeholder("New task - Enter adds it");
		box.onChange(s -> draft = s);
		box.onEnter = () -> add(l, "task");
		int bw3 = 54, gw = 72;
		box.bounds(rx, ay, rw - bw3 * 2 - gw - 12, 16);
		int b0 = rx + rw - bw3 * 2 - gw - 8;
		root.add(new Button("Task", () -> add(l, "task")).withIcon(Icon.PLUS).tip("Add the text as a task with a tick box")).bounds(b0, ay, bw3, 16);
		root.add(new Button("Note", () -> add(l, "note")).withIcon(Icon.EDIT).tip("Add the text as a note (no tick box)")).bounds(b0 + bw3 + 4, ay, bw3, 16);
		root.add(new Button("Item goal", () -> openPopup(new GoalPopup(null, GoalPopup.heldItem(), 64, e -> {
			l.entries.add(e);
			changed();
		}))).withIcon(Icon.CUBE).style(Button.Style.ACCENT)
			.tip("Item goal\nPick an item and how many you want.\nThe ingredients are added and counted;\nit ticks itself when you have them all")).bounds(b0 + bw3 * 2 + 8, ay, gw, 16);

		// entries
		ScrollBox box2 = root.add(new ScrollBox());
		int sy = ay + 22;
		box2.bounds(rx, sy, rw, height - sy - 8);
		int y = sy;
		if (l.entries.isEmpty()) {
			box2.put(new Label("Nothing to do yet. Type a task above or add an item goal.", Theme.TEXT_MUTED).bounds(rx + 4, y + 4, rw - 8, 12));
		}
		for (int i = 0; i < l.entries.size(); i++) {
			TodoStore.Entry e = l.entries.get(i);
			EntryRow r = new EntryRow(l, e, i);
			box2.put(r.bounds(rx, y, rw - 4, r.height()));
			y += r.height() + 2;
		}
		box2.contentH += 4;
		if (draft.isEmpty() && l.entries.isEmpty()) focusText(box);
	}

	private void add(TodoStore.TList l, String kind) {
		String t = draft.trim();
		if (t.isEmpty()) return;
		TodoStore.Entry e = new TodoStore.Entry();
		e.kind = kind;
		e.text = t;
		l.entries.add(e);
		draft = "";
		changed();
	}

	private static <T> void move(List<T> list, T t, int dir) {
		int i = list.indexOf(t), j = i + dir;
		if (i < 0 || j < 0 || j >= list.size()) return;
		list.remove(i);
		list.add(j, t);
	}

	private void buildExt(PoxTasks.Source s, int rx, int top, int rw) {
		root.add(new Label(s.list().title() + "  -  " + s.modName(), Theme.WHITE)).bounds(rx, top, rw, 16);
		root.add(new Label("This list belongs to " + s.modName() + ". Change it there; item tasks count your inventory"
			+ (Counts.chestsCounted() ? " and chests." : "."), Theme.TEXT_MUTED)).bounds(rx, top + 18, rw, 12);
		ScrollBox box = root.add(new ScrollBox());
		int sy = top + 36;
		box.bounds(rx, sy, rw, height - sy - 8);
		int y = sy;
		List<PoxTasks.Task> tasks = s.list().tasks();
		for (int i = 0; i < tasks.size(); i++) {
			ExtRow r = new ExtRow(s, tasks.get(i), i);
			box.put(r.bounds(rx, y, rw - 4, 18));
			y += 20;
		}
		box.contentH += 4;
	}

	// ------------------------------------------------------------------ rows

	private static class Label extends Comp {
		final String text;
		final int color;

		Label(String text, int color) {
			this.text = text;
			this.color = color;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, Gfx.trim(text, w), x, y + (h - 8) / 2, color);
		}
	}

	/** One task / note / goal with its buttons (shown on hover). */
	private class EntryRow extends Comp {
		final TodoStore.TList list;
		final TodoStore.Entry e;
		final int index;
		private static final Icon[] BUTTONS = {Icon.UP, Icon.DOWN, Icon.PENCIL, Icon.TRASH};

		EntryRow(TodoStore.TList list, TodoStore.Entry e, int index) {
			this.list = list;
			this.e = e;
			this.index = index;
		}

		int height() {
			if (e.isGoal() && !e.done) return 20 + 12 * Math.max(1, e.parts.size()) + 2;
			return 18;
		}

		int buttonX(int i) {
			return x + w - (BUTTONS.length - i) * 16 - 2;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = over(mx, my);
			Gfx.box(g, x, y, w, h, hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
			int tx = x + 20;
			if (!e.isNote()) {
				boolean boxHover = hover && mx < x + 16 && my < y + 18;
				if (boxHover) Gfx.outline(g, x + 4, y + 4, 11, 11, Theme.ACCENT);
				TodoHud.box(g, x + 6, y + 6, e.done);
			} else {
				Gfx.icon(g, Icon.EDIT, x + 5, y + 4, 10, Theme.TEXT_MUTED, Theme.TEXT_DIM);
			}
			int rightEdge = hover ? buttonX(0) - 4 : x + w - 6;
			String right = "";
			int rightColor = Theme.TEXT_DIM;
			if (e.isGoal()) {
				ItemStack st = Recipes.stack(e.item);
				g.drawItem(st, tx, y + 1);
				tx += 20;
				int inv = Counts.inventory(e.item);
				right = Math.min(inv, e.count) + "/" + e.count;
				rightColor = e.done || inv >= e.count ? Theme.GOOD : Theme.TEXT_DIM;
				if (e.done) right = "done";
			}
			int rw = right.isEmpty() ? 0 : Gfx.width(right) + 8;
			String t = e.isGoal() ? e.count + " x " + Recipes.stack(e.item).getName().getString() : e.text;
			t = Gfx.trim(t, rightEdge - rw - tx);
			int col = e.isNote() ? Theme.TEXT_DIM : e.done ? Theme.TEXT_MUTED : Theme.TEXT;
			Gfx.text(g, t, tx, y + 5, col);
			if (e.done && !e.isNote()) Gfx.fill(g, tx, y + 8, Gfx.width(t), 1, Theme.TEXT_MUTED);
			if (rw > 0) Gfx.textRight(g, right, rightEdge, y + 5, rightColor);
			if (hover) {
				for (int i = 0; i < BUTTONS.length; i++) {
					int bx = buttonX(i);
					boolean bh = mx >= bx && mx < bx + 14 && my >= y + 2 && my < y + 16;
					Gfx.box(g, bx, y + 2, 14, 14, bh ? Theme.ROW_HOVER : Theme.PANEL, bh ? Theme.ACCENT : Theme.PANEL_BORDER);
					Gfx.icon(g, BUTTONS[i], bx + 2, y + 4, 10, BUTTONS[i] == Icon.TRASH && bh ? Theme.DANGER : Theme.TEXT, Theme.ACCENT);
				}
			}
			// ingredients
			if (e.isGoal() && !e.done) {
				int crafts = e.craftsLeft(Counts.inventory(e.item));
				int ly = y + 20;
				if (e.parts.isEmpty()) {
					int have = TodoHud.have(e.item);
					Gfx.text(g, "Collect: " + Math.min(have, e.count) + " of " + e.count + (Counts.chestsCounted() ? " (with chests)" : ""), x + 40, ly + 1, Theme.TEXT_MUTED);
				}
				for (int i = 0; i < e.parts.size(); i++) {
					TodoStore.Part p = e.parts.get(i);
					int need = p.perCraft * crafts;
					int inv = Counts.inventory(p.items), chest = Counts.chestsCounted() ? Counts.chests(p.items) : 0;
					TodoHud.item(g, Recipes.shown(p.items), x + 40, ly, 0.625f);
					String r = need == 0 ? "-" : Math.min(inv + chest, need) + "/" + Counts.stacks(need);
					if (chest > 0 && need > 0) r = inv + " +" + chest + " chests / " + Counts.stacks(need);
					int c = need == 0 || inv >= need ? Theme.GOOD : inv + chest >= need ? Theme.CONFLICT : Theme.TEXT_DIM;
					int plusX = x + w - 18;
					Gfx.textRight(g, r, plusX - 4, ly + 1, c);
					Gfx.text(g, Gfx.trim(TodoHud.partName(p.items), plusX - 8 - Gfx.width(r) - (x + 54)), x + 54, ly + 1, Theme.TEXT_DIM);
					if (hover && need > 0) {
						boolean ph = mx >= plusX && mx < plusX + 12 && my >= ly && my < ly + 11;
						Gfx.icon(g, Icon.PLUS, plusX, ly, 10, ph ? Theme.ACCENT_LIGHT : Theme.TEXT_MUTED, Theme.ACCENT);
					}
					ly += 12;
				}
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			if (my < y + 18) {
				if (mx < x + 16 && !e.isNote()) return e.isGoal() ? "Tick by hand\n(ticks itself when you have them)" : null;
				for (int i = 0; i < BUTTONS.length; i++) {
					int bx = buttonX(i);
					if (mx >= bx && mx < bx + 14) return new String[] {"Move up", "Move down", "Edit", "Delete"}[i];
				}
				return null;
			}
			if (mx >= x + w - 18) return "Plan as its own goal\nAdds an item goal for this ingredient";
			return null;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			if (my < y + 18) {
				if (mx < x + 16 && !e.isNote()) {
					e.done = !e.done;
					if (e.isGoal()) changed(); // the ingredient lines come / go
					else {
						TodoStore.save();
						ListView.Row r = lists == null ? null : lists.selectedRow();
						if (r != null) r.right(list.taskCount() == 0 ? "" : list.doneCount() + "/" + list.taskCount());
					}
					return true;
				}
				for (int i = 0; i < BUTTONS.length; i++) {
					int bx = buttonX(i);
					if (mx >= bx && mx < bx + 14) {
						action(i);
						return true;
					}
				}
				return true;
			}
			if (e.isGoal() && !e.done && mx >= x + w - 18) {
				int part = (int) ((my - (y + 20)) / 12);
				if (part >= 0 && part < e.parts.size()) {
					TodoStore.Part p = e.parts.get(part);
					int need = p.perCraft * e.craftsLeft(Counts.inventory(e.item));
					if (need > 0) openPopup(new GoalPopup(null, p.items.get(0), need, ne -> {
						list.entries.add(index + 1, ne);
						changed();
					}));
				}
			}
			return true;
		}

		private void action(int i) {
			switch (i) {
				case 0 -> { move(list.entries, e, -1); changed(); }
				case 1 -> { move(list.entries, e, 1); changed(); }
				case 2 -> {
					if (e.isGoal()) openPopup(new GoalPopup(e, null, 0, ne -> changed()));
					else openPopup(Dialogs.prompt(TodoScreen.this, e.isNote() ? "Edit note" : "Edit task", "Text", e.text, "Save", s -> {
						if (!s.isBlank()) e.text = s.trim();
						changed();
					}));
				}
				default -> { list.entries.remove(e); changed(); }
			}
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** A task of another mod's list: text tasks can be ticked (if the mod allows it), item tasks count by themselves. */
	private class ExtRow extends Comp {
		final PoxTasks.Source s;
		final PoxTasks.Task t;
		final int index;

		ExtRow(PoxTasks.Source s, PoxTasks.Task t, int index) {
			this.s = s;
			this.t = t;
			this.index = index;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = over(mx, my);
			Gfx.box(g, x, y, w, h, hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
			boolean done = TodoHud.isDone(t);
			TodoHud.box(g, x + 6, y + 6, done);
			int tx = x + 20;
			String right = "";
			int rc = Theme.TEXT_DIM;
			if (t.itemId() != null) {
				g.drawItem(Recipes.stack(t.itemId()), tx, y + 1);
				tx += 20;
				int inv = Counts.inventory(t.itemId()), chest = Counts.chestsCounted() ? Counts.chests(t.itemId()) : 0;
				right = (chest > 0 ? inv + " +" + chest + " chests" : String.valueOf(Math.min(inv, t.needed()))) + " / " + Counts.stacks(t.needed());
				rc = TodoHud.haveColor(t.itemId(), t.needed());
			}
			int rw = right.isEmpty() ? 0 : Gfx.width(right) + 8;
			String text = Gfx.trim(t.text(), x + w - 6 - rw - tx);
			Gfx.text(g, text, tx, y + 5, done ? Theme.TEXT_MUTED : Theme.TEXT);
			if (done) Gfx.fill(g, tx, y + 8, Gfx.width(text), 1, Theme.TEXT_MUTED);
			if (rw > 0) Gfx.textRight(g, right, x + w - 6, y + 5, rc);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button == 0 && t.itemId() == null && mx < x + 18) {
				PoxTasks.setDone(s.modId(), s.list().id(), index, !t.done());
				TodoHud.refreshExternal();
				rebuild();
			}
			return true;
		}

		@Override
		public boolean interactive() {
			return t.itemId() == null;
		}
	}

	// ------------------------------------------------------------------ screen

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		if (TodoStore.data() == null) {
			Gfx.textCentered(g, "Join a world or a server: every server has its own to-do lists.", width / 2, height / 2 - 4, Theme.TEXT_MUTED);
		}
	}

	@Override
	protected void paintBackground(DrawContext g) {
		Gfx.fill(g, px0, 0, pw, height, Theme.BG);
		Gfx.fill(g, px0 - 1, 0, 1, height, Theme.PANEL_BORDER);
		Gfx.fill(g, px0 + pw, 0, 1, height, Theme.PANEL_BORDER);
	}

	@Override
	public void close() {
		TodoStore.save();
		if (client != null) client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/** For tests: the selected list id. */
	public static void select(String id) {
		selected = id;
	}

}
