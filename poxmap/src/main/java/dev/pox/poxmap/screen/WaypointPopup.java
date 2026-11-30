package dev.pox.poxmap.screen;

import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.ui.Button;
import dev.pox.poxmap.ui.Comp;
import dev.pox.poxmap.ui.Dialogs;
import dev.pox.poxmap.ui.Gfx;
import dev.pox.poxmap.ui.Icon;
import dev.pox.poxmap.ui.Popup;
import dev.pox.poxmap.ui.Switch;
import dev.pox.poxmap.ui.TextBox;
import dev.pox.poxmap.ui.Theme;
import net.minecraft.client.gui.DrawContext;

/** New / edit waypoint: name, position, colour, shown in the world, delete. */
final class WaypointPopup extends Popup {
	private final MapScreen screen;
	private final Waypoints.Waypoint wp;
	private final boolean isNew;
	private TextBox name, bx, by, bz;
	private int color;
	private boolean visible;
	private String error;

	WaypointPopup(MapScreen screen, Waypoints.Waypoint wp, boolean isNew) {
		super(isNew ? "New waypoint" : "Edit waypoint");
		this.screen = screen;
		this.wp = wp;
		this.isNew = isNew;
		this.color = wp.color;
		this.visible = wp.visible;
		this.titleIcon = Icon.PIN;
		this.onEnter = this::save;
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(260, sw - 16);
		center(sw, sh, w, 22 + 150);
		String keepName = name != null ? name.text() : wp.name;
		String kx = bx != null ? bx.text() : "" + wp.x, ky = by != null ? by.text() : "" + wp.y, kz = bz != null ? bz.text() : "" + wp.z;
		int cy = contentY() + 2, lx = x + 8, fw = w - 16;
		add(new Dialogs.Label("Name", fw)).bounds(lx, cy, fw, 10);
		name = add(new TextBox(screen, keepName, 48));
		name.bounds(lx, cy + 11, fw, 16);
		name.onEnter = this::save;
		cy += 32;
		add(new Dialogs.Label("Position (X  Y  Z)", fw)).bounds(lx, cy, fw, 10);
		int cw = (fw - 8) / 3;
		bx = add(new TextBox(screen, kx, 10));
		bx.bounds(lx, cy + 11, cw, 16);
		by = add(new TextBox(screen, ky, 10));
		by.bounds(lx + cw + 4, cy + 11, cw, 16);
		bz = add(new TextBox(screen, kz, 10));
		bz.bounds(lx + 2 * (cw + 4), cy + 11, fw - 2 * (cw + 4), 16);
		cy += 32;
		add(new Dialogs.Label("Colour", fw)).bounds(lx, cy, fw, 10);
		int n = Waypoints.PICK.length, sz = Math.min(16, (fw - (n - 1) * 3) / n);
		for (int i = 0; i < n; i++) {
			int c = Waypoints.PICK[i];
			add(new Swatch(c)).bounds(lx + i * (sz + 3), cy + 11, sz, sz);
		}
		cy += 32;
		add(new Switch("Shown in the world", () -> visible, v -> visible = v).desc("Beam and label in the world")).bounds(lx - 4, cy, fw + 8, 18);
		int byy = y + h - 24;
		if (!isNew) add(new Button(Icon.TRASH, this::delete).style(Button.Style.DANGER).tip("Delete")).bounds(lx, byy, 22, 18);
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 4 - 60, byy, 60, 18);
		add(new Button(isNew ? "Add" : "Save", this::save).style(Button.Style.ACCENT)).bounds(x + w - 8 - 60, byy, 60, 18);
		if (isNew) screen.focusText(name);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		if (error != null) Gfx.text(g, error, x + 8, y + h - 36, Theme.DANGER);
	}

	private void save() {
		int ix, iy, iz;
		try {
			ix = Integer.parseInt(bx.text().trim());
			iy = Integer.parseInt(by.text().trim());
			iz = Integer.parseInt(bz.text().trim());
		} catch (NumberFormatException e) {
			error = "X, Y and Z must be whole numbers";
			return;
		}
		String nm = name.text().trim();
		if (nm.isEmpty()) {
			error = "Enter a name";
			return;
		}
		wp.name = nm;
		wp.x = ix; wp.y = iy; wp.z = iz;
		wp.color = color;
		wp.visible = visible;
		if (isNew) Waypoints.add(wp);
		else Waypoints.save();
		close();
		screen.fillList();
	}

	private void delete() {
		screen.openPopup(Dialogs.confirm("Delete waypoint", "\"" + wp.name + "\" is removed.", null, "Delete", () -> {
			Waypoints.remove(wp);
			close();
			screen.fillList();
		}));
	}

	private final class Swatch extends Comp {
		final int c;

		Swatch(int c) {
			this.c = c;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean on = color == c;
			Gfx.box(g, x, y, w, h, 0xFF000000 | c, on ? Theme.WHITE : over(mx, my) ? Theme.TEXT_DIM : Theme.PANEL_BORDER);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			color = c;
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}
}
