package dev.pox.poxhotbar.todo;

import dev.pox.poxhotbar.ui.Button;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Icon;
import dev.pox.poxhotbar.ui.Popup;
import dev.pox.poxhotbar.ui.TextBox;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * "Item goal" window: pick the item (search + item grid), how many, and the recipe in a small crafting window. The
 * ingredients for the whole amount are listed below and become part of the goal.
 */
public class GoalPopup extends Popup {
	private final Consumer<TodoStore.Entry> onSave;
	private final TodoStore.Entry editing;

	// state kept over rebuilds (resize)
	private String search = "";
	private String itemId;
	private int amount = 64;
	private int option;
	private List<Recipes.Option> options = List.of();
	private double gridScroll;
	private TextBox searchBox, amountBox;
	private boolean filtered;

	private static List<ItemStack> allItems;
	private static List<String> allNames;
	private List<ItemStack> shown = new ArrayList<>();

	public GoalPopup(TodoStore.Entry editing, String startItem, int startAmount, Consumer<TodoStore.Entry> onSave) {
		super(editing == null ? "New item goal" : "Edit item goal");
		this.titleIcon = Icon.CUBE;
		this.editing = editing;
		this.onSave = onSave;
		if (editing != null) {
			itemId = editing.item;
			amount = Math.max(1, editing.count);
		} else if (startItem != null) {
			itemId = startItem;
			amount = Math.max(1, startAmount);
		}
		if (itemId != null) {
			options = Recipes.options(itemId);
			option = 0;
			if (editing != null) {
				for (int i = 0; i < options.size(); i++) {
					String id = options.get(i).id();
					if (editing.recipe == null ? id == null : editing.recipe.equals(id)) option = i;
				}
			}
		}
		this.onEnter = this::save;
	}

	private static void loadItems() {
		if (allItems != null) return;
		allItems = new ArrayList<>();
		allNames = new ArrayList<>();
		for (Item it : Registries.ITEM) {
			if (it == Items.AIR) continue;
			ItemStack st = new ItemStack(it);
			allItems.add(st);
			allNames.add((st.getName().getString() + " " + Registries.ITEM.getId(it)).toLowerCase(Locale.ROOT));
		}
	}

	private void filter() {
		loadItems();
		shown = new ArrayList<>();
		String q = search.trim().toLowerCase(Locale.ROOT);
		for (int i = 0; i < allItems.size(); i++) if (q.isEmpty() || allNames.get(i).contains(q)) shown.add(allItems.get(i));
		gridScroll = 0;
	}

	private void select(String id) {
		if (id == null || id.equals(itemId)) return;
		itemId = id;
		options = Recipes.options(id);
		option = 0;
	}

	private Recipes.Option current() {
		return options.isEmpty() ? null : options.get(Math.max(0, Math.min(options.size() - 1, option)));
	}

	private void setAmount(int a) {
		amount = Math.max(1, Math.min(99999, a));
		if (amountBox != null) amountBox.setText(String.valueOf(amount));
	}

	private void save() {
		Recipes.Option o = current();
		if (itemId == null || o == null) return;
		TodoStore.Entry e = editing != null ? editing : new TodoStore.Entry();
		e.kind = "goal";
		e.item = itemId;
		e.count = amount;
		e.text = Recipes.stack(itemId).getName().getString();
		e.done = Counts.inventory(itemId) >= amount && editing != null && editing.done;
		Recipes.apply(e, o);
		close();
		onSave.accept(e);
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(380, sw - 8), h = Math.min(262, sh - 8);
		center(sw, sh, w, h);
		if (!filtered) {
			filter();
			filtered = true;
		}
		int cy = contentY() + 2;
		int leftW = Math.max(110, Math.min(9 * 18 + 6, w / 2 - 8));
		// left: search + items
		searchBox = add(new TextBox(screen, search, 64));
		searchBox.placeholder("Search items");
		searchBox.onChange(s -> {
			search = s;
			filter();
		});
		searchBox.bounds(x + 8, cy, leftW, 16);
		add(new ItemGrid()).bounds(x + 8, cy + 20, leftW, h - (cy + 20 - y) - 30);
		// right: crafting window, amount, ingredients
		int rx = x + 8 + leftW + 8, rw = x + w - 8 - rx;
		add(new CraftView()).bounds(rx, cy, rw, 80);
		add(new Button(Icon.ARROW_RIGHT, () -> option = (option + 1) % Math.max(1, options.size()))
			.enabledWhen(() -> options.size() > 1).tip("Other recipe")).bounds(rx + rw - 18, cy + 64, 18, 16);
		int ay = cy + 84;
		add(new Button("-64", () -> setAmount(amount - 64))).bounds(rx, ay, 26, 16);
		add(new Button("-1", () -> setAmount(amount - 1))).bounds(rx + 28, ay, 20, 16);
		amountBox = add(new TextBox(screen, String.valueOf(amount), 5));
		amountBox.onChange(s -> {
			try {
				amount = Math.max(1, Math.min(99999, Integer.parseInt(s.trim())));
			} catch (NumberFormatException ignored) {
			}
		});
		int bw = Math.max(30, rw - 2 * (26 + 20 + 4) - 4);
		amountBox.bounds(rx + 50, ay, bw, 16);
		add(new Button("+1", () -> setAmount(amount + 1))).bounds(rx + 52 + bw, ay, 20, 16);
		add(new Button("+64", () -> setAmount(amount + 64))).bounds(rx + 74 + bw, ay, 26, 16);
		add(new Needs()).bounds(rx, ay + 20, rw, h - (ay + 20 - y) - 30);
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - 70 - 4 - 60, y + h - 24, 60, 18);
		add(new Button(editing == null ? "Add goal" : "Save", this::save).style(Button.Style.ACCENT)
			.enabledWhen(() -> itemId != null)).bounds(x + w - 8 - 70, y + h - 24, 70, 18);
		if (itemId == null) screen.focusText(searchBox);
	}

	/** Item grid with the search result. */
	private class ItemGrid extends Comp {
		int cols() {
			return Math.max(1, (w - 6) / 18);
		}

		int rows() {
			return (shown.size() + cols() - 1) / cols();
		}

		int maxScroll() {
			return Math.max(0, rows() * 18 - (h - 4));
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			if (shown.isEmpty()) {
				Gfx.textCentered(g, "No item found", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			gridScroll = Math.max(0, Math.min(maxScroll(), gridScroll));
			int c = cols(), ox = x + 3 + (w - 6 - c * 18) / 2, oy = y + 2 - (int) gridScroll;
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			ItemStack hover = null;
			int first = Math.max(0, (int) (gridScroll / 18) * c), last = Math.min(shown.size(), first + (h / 18 + 2) * c);
			for (int i = first; i < last; i++) {
				int sx = ox + (i % c) * 18, sy = oy + (i / c) * 18;
				ItemStack st = shown.get(i);
				boolean sel = Recipes.id(st.getItem()).equals(itemId);
				boolean hv = mx >= sx && mx < sx + 18 && my >= sy && my < sy + 18 && my >= y && my < y + h;
				if (sel) Gfx.fill(g, sx, sy, 18, 18, Theme.SELECTED);
				else if (hv) Gfx.fill(g, sx, sy, 18, 18, Theme.ROW_HOVER);
				g.drawItem(st, sx + 1, sy + 1);
				if (hv) hover = st;
			}
			g.disableScissor();
			if (maxScroll() > 0) {
				int th = Math.max(10, h * h / Math.max(1, rows() * 18));
				int ty = y + (int) ((h - th) * (gridScroll / maxScroll()));
				Gfx.fill(g, x + w - 3, ty, 2, th, Theme.LINE_A);
			}
			if (hover != null) tip = hover.getName().getString();
			else tip = null;
		}

		String tip;

		@Override
		public String tooltipAt(double mx, double my) {
			return tip;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int c = cols(), ox = x + 3 + (w - 6 - c * 18) / 2;
			int col = (int) Math.floor((mx - ox) / 18), row = (int) Math.floor((my - y - 2 + gridScroll) / 18);
			if (col < 0 || col >= c || row < 0) return true;
			int i = row * c + col;
			if (i < shown.size()) select(Recipes.id(shown.get(i).getItem()));
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			gridScroll = Math.max(0, Math.min(maxScroll(), gridScroll - amount * 18));
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private static void slot(DrawContext g, int x, int y) {
		Gfx.box(g, x, y, 18, 18, Theme.INPUT_BG, Theme.PANEL_BORDER);
	}

	/** The small crafting window: 3x3 grid (or furnace input), arrow, result. */
	private class CraftView extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
			Recipes.Option o = current();
			if (itemId == null || o == null) {
				Gfx.textCentered(g, "Pick an item on the left", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int gx = x + 6, gy = y + 6;
			String hoverName = null;
			if (o.kind().equals("craft")) {
				for (int i = 0; i < 9; i++) {
					int sx = gx + (i % 3) * 18, sy = gy + (i / 3) * 18;
					slot(g, sx, sy);
					List<String> cell = i < o.grid().size() ? o.grid().get(i) : List.of();
					if (!cell.isEmpty()) {
						g.drawItem(Recipes.shown(cell), sx + 1, sy + 1);
						if (mx >= sx && mx < sx + 18 && my >= sy && my < sy + 18) hoverName = TodoHud.partName(cell);
					}
				}
			} else if (o.kind().equals("smelt")) {
				slot(g, gx + 18, gy);
				List<String> cell = o.grid().isEmpty() ? List.of() : o.grid().get(0);
				if (!cell.isEmpty()) g.drawItem(Recipes.shown(cell), gx + 19, gy + 1);
				Gfx.icon(g, Icon.BOLT, gx + 21, gy + 21, 12, Theme.CONFLICT, Theme.DANGER);
				slot(g, gx + 18, gy + 36);
				if (!cell.isEmpty() && mx >= gx + 18 && mx < gx + 36 && my >= gy && my < gy + 18) hoverName = TodoHud.partName(cell);
			} else {
				Gfx.text(g, "No recipe:", gx, gy + 14, Theme.TEXT_DIM);
				Gfx.text(g, "just collect it", gx, gy + 26, Theme.TEXT_DIM);
			}
			// arrow + result
			int ax = gx + 60, ay = gy + 22;
			Gfx.icon(g, Icon.ARROW_RIGHT, ax, ay - 1, 14, Theme.TEXT_DIM, Theme.ACCENT);
			int rx = ax + 20, ry = gy + 18;
			Gfx.box(g, rx - 2, ry - 2, 22, 22, Theme.INPUT_BG, Theme.ACCENT);
			ItemStack res = Recipes.stack(itemId).copy();
			res.setCount(Math.max(1, o.yield()));
			g.drawItem(res, rx + 1, ry + 1);
			g.drawItemInSlot(Gfx.font(), res, rx + 1, ry + 1);
			int tx = rx + 26;
			Gfx.text(g, Gfx.trim(Recipes.stack(itemId).getName().getString(), x + w - 4 - tx), tx, gy + 2, Theme.WHITE);
			Gfx.text(g, Gfx.trim(o.label() + (options.size() > 1 ? "  " + (option + 1) + "/" + options.size() : ""), x + w - 4 - tx), tx, gy + 14, Theme.TEXT_DIM);
			if (o.yield() > 1) Gfx.text(g, Gfx.trim("makes " + o.yield(), x + w - 4 - tx), tx, gy + 26, Theme.TEXT_MUTED);
			int crafts = (amount + o.yield() - 1) / o.yield();
			if (!o.kind().equals("collect")) Gfx.text(g, Gfx.trim(crafts + (o.kind().equals("smelt") ? " smelts" : " crafts"), x + w - 26 - tx), tx, gy + 58, Theme.TEXT_DIM);
			if (hoverName != null) Gfx.text(g, Gfx.trim(hoverName, w - 30), x + 6, y + h - 12, Theme.ACCENT_LIGHT);
		}
	}

	/** What the whole amount needs, with what the player has. */
	private class Needs extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Recipes.Option o = current();
			Gfx.header(g, "YOU NEED", x, y + 2, w);
			int ly = y + 14;
			if (o == null || itemId == null) return;
			if (o.parts().isEmpty()) {
				int have = TodoHud.have(itemId);
				ItemStack st = Recipes.stack(itemId);
				TodoHud.item(g, st, x + 2, ly, 0.5f);
				Gfx.text(g, Gfx.trim(st.getName().getString(), w - 70), x + 14, ly, Theme.TEXT);
				Gfx.textRight(g, have + "/" + Counts.stacks(amount), x + w - 2, ly, TodoHud.haveColor(itemId, amount));
				return;
			}
			int crafts = (amount + o.yield() - 1) / o.yield();
			for (TodoStore.Part p : o.parts()) {
				if (ly + 10 > y + h) break;
				int need = p.perCraft * crafts;
				int inv = Counts.inventory(p.items), have = inv + (Counts.chestsCounted() ? Counts.chests(p.items) : 0);
				TodoHud.item(g, Recipes.shown(p.items), x + 2, ly, 0.5f);
				String right = Math.min(have, need) + "/" + Counts.stacks(need);
				Gfx.text(g, Gfx.trim(TodoHud.partName(p.items), w - 18 - Gfx.width(right) - 4), x + 14, ly, Theme.TEXT);
				Gfx.textRight(g, right, x + w - 2, ly, inv >= need ? Theme.GOOD : have >= need ? Theme.CONFLICT : Theme.TEXT_DIM);
				ly += 11;
			}
			if (Counts.chestsCounted() && ly + 10 <= y + h) Gfx.text(g, "Orange: enough with your chests", x, ly + 2, Theme.TEXT_MUTED);
		}
	}

	/** Uses the item in the main hand as the start (if there is one). */
	public static String heldItem() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.player.getMainHandStack().isEmpty()) return null;
		return Recipes.id(mc.player.getMainHandStack().getItem());
	}
}
