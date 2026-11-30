package dev.pox.inventory;

import dev.pox.inventory.ui.Button;
import dev.pox.inventory.ui.Comp;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.KScreen;
import dev.pox.inventory.ui.TextBox;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.gui.DrawContext;

/** Small window to give a container a name and a colour (used in the storage window and for marks). */
public class LabelScreen extends KScreen {
	private static final int W = 196, H = 172;
	private final StorageMemory.Entry entry;
	private int color, sortOrder;
	private static final String[] ORDERS = orders();

	private static String[] orders() {
		String[] o = new String[Config.SORT_ORDERS.length + 1];
		o[0] = "As in settings";
		System.arraycopy(Config.SORT_ORDERS, 0, o, 1, Config.SORT_ORDERS.length);
		return o;
	}
	private TextBox name, rules;
	private int px, py;

	public LabelScreen(StorageMemory.Entry entry) {
		super("Container settings");
		this.entry = entry;
		this.color = entry.color;
		this.sortOrder = entry.sortOrder;
		this.opaque = false;
	}

	@Override
	protected void build() {
		px = (width - W) / 2;
		py = (height - H) / 2;
		root.add(new Button(Icon.CLOSE, this::close).tip("Cancel  [Esc]")).bounds(px + W - 19, py + 2, 15, 15);
		String initial = name != null ? name.text() : entry.label;
		name = root.add(new TextBox(this, initial, 32));
		name.placeholder(entry.title == null || entry.title.isEmpty() ? "Name, e.g. Ores" : entry.title);
		name.bounds(px + 8, py + 24, W - 16, 16);
		name.onEnter = this::save;
		int n = Theme.CATEGORY.length + 1;
		int sw = 13, gap = 1, total = n * sw + (n - 1) * gap;
		int sx = px + (W - total) / 2;
		for (int i = 0; i < n; i++) {
			int c = i == 0 ? 0 : Theme.CATEGORY[i - 1];
			root.add(new Swatch(c)).bounds(sx + i * (sw + gap), py + 50, sw, 13);
		}
		String initialRules = rules != null ? rules.text() : entry.rules;
		rules = root.add(new TextBox(this, initialRules, 400));
		rules.placeholder("e.g. *_ore, raw_*, coal, @create");
		rules.tip("Auto-store: items matching these filters are put\ninto this container when you open it.\nname or ID, * as wildcard, @mod, \"part of name\"");
		rules.bounds(px + 8, py + 82, W - 16, 16);
		rules.onEnter = this::save;
		root.add(new dev.pox.inventory.ui.Choice("Sort order", ORDERS, () -> sortOrder + 1, v -> sortOrder = v - 1)
			.desc("Order for middle-click sorting in this container.")).bounds(px + 8, py + 116, W - 16, 15);
		root.add(new Button("Cancel", this::close)).bounds(px + W - 8 - 60 - 4 - 60, py + H - 26, 60, 18);
		root.add(new Button("Save", this::save).style(Button.Style.ACCENT)).bounds(px + W - 8 - 60, py + H - 26, 60, 18);
		focusText(name);
	}

	private final class Swatch extends Comp {
		final int c;

		Swatch(int c) {
			this.c = c;
			this.tooltip = c == 0 ? "No colour" : null;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = color == c, hover = over(mx, my);
			Gfx.box(g, x, y, w, h, c == 0 ? Theme.INPUT_BG : c, sel ? Theme.WHITE : (hover ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER));
			if (c == 0) Gfx.fill(g, x + 3, y + h / 2, w - 6, 1, Theme.TEXT_MUTED);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			color = c;
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private void save() {
		StorageMemory.setLabel(entry, name.text(), color, rules.text(), sortOrder);
		close();
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		Gfx.box(g, px, py, W, H, 0xF017191D, color != 0 ? color : Theme.PANEL_BORDER);
		Gfx.icon(g, Icon.TAG, px + 7, py + 4, 11, Theme.WHITE, color != 0 ? color : Theme.ACCENT);
		Gfx.text(g, "Container settings", px + 22, py + 6, Theme.WHITE);
		Gfx.fill(g, px + 1, py + 18, W - 2, 1, Theme.PANEL_BORDER);
		Gfx.text(g, "COLOUR", px + 8, py + 41, Theme.TEXT_MUTED);
		Gfx.text(g, "AUTO-STORE RULES", px + 8, py + 71, Theme.TEXT_MUTED);
		Gfx.text(g, "Used each time you open it.", px + 8, py + 102, Theme.TEXT_MUTED);
	}

	@Override
	protected boolean onEmptyClick(double mx, double my, int button) {
		if (mx < px || my < py || mx >= px + W || my >= py + H) close();
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == 256) {
			close();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
