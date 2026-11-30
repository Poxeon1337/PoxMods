package dev.pox.inventory;

import dev.pox.inventory.ui.Button;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.KScreen;
import dev.pox.inventory.ui.TextBox;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;

/** Small window to write a note on an item (opened with the note key over an item). */
public class NoteScreen extends KScreen {
	private static final int W = 220, H = 92;
	private final Screen parent;
	private final ItemStack item;
	private final String id, name;
	private TextBox text;
	private int px, py;

	public NoteScreen(Screen parent, ItemStack item) {
		this(parent, item, String.valueOf(net.minecraft.registry.Registries.ITEM.getId(item.getItem())), item.getName().getString());
	}

	/** For remembered items: the note belongs to this id + name (the icon may show another name). */
	public NoteScreen(Screen parent, ItemStack icon, String id, String name) {
		super("Item note");
		this.parent = parent;
		this.item = icon.copyWithCount(1);
		this.id = id;
		this.name = name;
		this.opaque = false;
	}

	@Override
	protected void build() {
		px = (width - W) / 2;
		py = (height - H) / 2;
		root.add(new Button(Icon.CLOSE, this::close).tip("Cancel  [Esc]")).bounds(px + W - 19, py + 2, 15, 15);
		String initial = text != null ? text.text() : ItemNotes.get(id, name);
		text = root.add(new TextBox(this, initial == null ? "" : initial, 200));
		text.placeholder("e.g. sells for 500 each");
		text.bounds(px + 8, py + 40, W - 16, 16);
		text.onEnter = this::save;
		root.add(new Button("Delete", () -> {
			ItemNotes.set(id, name, null);
			close();
		}).style(Button.Style.DANGER)).bounds(px + 8, py + H - 26, 54, 18);
		root.add(new Button("Cancel", this::close)).bounds(px + W - 8 - 54 - 4 - 54, py + H - 26, 54, 18);
		root.add(new Button("Save", this::save).style(Button.Style.ACCENT)).bounds(px + W - 8 - 54, py + H - 26, 54, 18);
		focusText(text);
	}

	private void save() {
		ItemNotes.set(id, name, text.text());
		close();
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		Gfx.box(g, px, py, W, H, 0xF017191D, Theme.PANEL_BORDER);
		g.drawItem(item, px + 5, py + 2);
		Gfx.text(g, Gfx.trim("Note: " + name, W - 50), px + 24, py + 6, Theme.WHITE);
		Gfx.fill(g, px + 1, py + 18, W - 2, 1, Theme.PANEL_BORDER);
		Gfx.text(g, "Shown in the tooltip, found by the search.", px + 8, py + 26, Theme.TEXT_MUTED);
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
