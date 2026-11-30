package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.render.ItemIcons;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;

import java.util.Set;

/** A button for one Pokemon of a team: its head (Cobblemon portrait), name, a right text and its item's icon. */
public class MonButton extends Button {
	final String species, item, right;
	/** Pokemon whose head is drawn (e.g. its Mega when it holds the Mega Stone); the name stays the species. */
	public String head;
	final Set<String> look;
	final boolean foe;
	public int nameColor = 0;
	/** Small key number drawn in the top left corner (the battle's Shift+1-6). */
	public String keyHint;
	/** Types shown as short chips before the item (when there is room). */
	public java.util.List<String> types = java.util.List.of();

	public MonButton(String species, Set<String> look, String right, String item, boolean foe, Runnable action) {
		super((String) null, action);
		this.species = species == null ? "" : species;
		this.look = look == null ? Set.of() : look;
		this.right = right == null ? "" : right;
		this.item = item == null ? "" : item;
		this.foe = foe;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		boolean en = isEnabled(), hover = en && over(mx, my), on = isOn();
		int text = !en ? Theme.TEXT_MUTED : on || hover ? Theme.WHITE : nameColor != 0 ? nameColor : Theme.TEXT;
		int tx = x + 4;
		int head = h - 2;
		String headOf = this.head == null || this.head.isEmpty() ? species : this.head;
		if (Config.get().models && !species.isEmpty() && Models.portrait(g, "btn", headOf, look, x + 1, y + 1, head, foe)) tx = x + head + 4;
		int iconW = 0;
		if (!item.isEmpty() && ItemIcons.has(item)) {
			int is = Math.min(12, h - 4);
			ItemIcons.draw(g, item, x + w - is - 3, y + (h - is) / 2, is);
			iconW = is + 4;
		}
		if (!types.isEmpty() && w >= 130) {
			int cw = TypeChips.width(types, true);
			// only when the whole name still fits (the name matters more)
			int rw0 = right.isEmpty() ? 0 : Gfx.width(right) + 4;
			if (x + w - 4 - iconW - cw - 4 - rw0 - (tx + Gfx.width(species)) >= 0) { TypeChips.drawRight(g, types, x + w - 4 - iconW, y + (h - 10) / 2, true); iconW += cw + 4; }
		}
		int rw = right.isEmpty() ? 0 : Gfx.width(right) + 4;
		if (!right.isEmpty()) Gfx.textRight(g, right, x + w - 4 - iconW, y + (h - 8) / 2, en ? Theme.TEXT_DIM : Theme.TEXT_MUTED);
		Gfx.text(g, Gfx.trim(species.isEmpty() ? "(empty)" : species, x + w - 4 - iconW - rw - tx), tx, y + (h - 8) / 2, text);
		if (keyHint != null) {
			var m = g.getMatrices();
			m.push();
			m.translate(x + 2, y + 2, 300);
			m.scale(0.75f, 0.75f, 1);
			Gfx.text(g, keyHint, 0, 0, Theme.TEXT_MUTED);
			m.pop();
		}
	}

	@Override
	public String tooltipAt(double mx, double my) {
		String t = super.tooltipAt(mx, my);
		if (item.isEmpty()) return t;
		return (t == null ? species : t) + "\nItem: " + item;
	}
}
