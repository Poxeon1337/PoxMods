package dev.pox.poxprinter;

import dev.pox.poxprinter.ui.Gfx;
import dev.pox.poxprinter.ui.Icon;
import dev.pox.poxprinter.ui.KScreen;
import dev.pox.poxprinter.ui.Panel;
import dev.pox.poxprinter.ui.Slider;
import dev.pox.poxprinter.ui.Switch;
import dev.pox.poxprinter.ui.Theme;
import dev.pox.poxprinter.ui.TitleBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** PoxPrinter settings in PoxUI style. Every change is saved at once. */
public class SettingsScreen extends KScreen {
	private static final int TITLE_H = 24, STATUS_H = 16, ROW = 18;

	private final Screen parent;
	private TitleBar titleBar;

	public SettingsScreen(Screen parent) {
		super("PoxPrinter - Settings");
		this.parent = parent;
	}

	@Override
	protected void build() {
		titleBar = new TitleBar(Icon.CUBE, "PoxPrinter", "Settings");
		titleBar.bounds(0, 0, width, TITLE_H);
		int w = Math.min(300, width - 16), x = (width - w) / 2;
		int y = TITLE_H + 8;
		y = printerPanel(x, y, w) + 8;
		interfacePanel(x, y, w);
	}

	private int printerPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Printer"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Printer on", () -> Printer.on, v -> { if (v != Printer.on) Printer.toggle(client); },
			"Printer on\nWhile it is on, the missing blocks of the shown PoxShapes plans\naround you are put down by themselves (taken from the hotbar\nor the inventory). Only empty places are filled.\nMany servers do not allow printers - check their rules.");
		Slider sp = root.add(new Slider("Blocks per second", 1, 20, 1, () -> Config.speed, v -> { Config.speed = (int) Math.round(v); Config.save(); }));
		sp.tip("Blocks per second\nLower it if blocks come out wrong or the server complains.");
		sp.bounds(x + 4, cy, w - 8, ROW);
		cy += ROW;
		Slider rc = root.add(new Slider("Reach", 2, 6, 0.5, () -> Config.reach, v -> { Config.reach = Math.round(v * 2) / 2.0; Config.save(); }));
		rc.fmt(v -> String.format(java.util.Locale.ROOT, "%.1f", v));
		rc.tip("Reach\nHow far from your eyes blocks are printed\n(never further than the game allows).");
		rc.bounds(x + 4, cy, w - 8, ROW);
		cy += ROW;
		cy = sw(x, cy, w, "Turn the view for facing blocks", () -> Config.turn, v -> Config.turn = v,
			"Turn the view for facing blocks\nTells the server the right look direction for stairs,\nfurnaces ... while placing them.");
		cy = sw(x, cy, w, "Sneak while placing", () -> Config.sneak, v -> Config.sneak = v,
			"Sneak while placing\nThe printer holds sneak for each block it puts down, so the block\nit clicks on (chest, door, trapdoor, lever ...) is never opened\nor switched instead.");
		cy = sw(x, cy, w, "Place without support", () -> Config.airPlace, v -> Config.airPlace = v,
			"Place without support\nLogs, stairs, slabs ... that have no block to be clicked on the\nright way are put down in the air, turned right. Some servers\ncheck for this - switch it off there.");
		cy = sw(x, cy, w, "Panel on the HUD", () -> Config.hud, v -> Config.hud = v,
			"Panel on the HUD\nWhile the printer is on: blocks printed and what it waits for.");
		cy = sw(x, cy, w, "Sound when switched", () -> Config.toggleSound, v -> Config.toggleSound = v, null);
		String k = PoxPrinterClient.toggleKey == null ? "-" : PoxPrinterClient.toggleKey.getBoundKeyLocalizedText().getString();
		root.add(new Panel.Text(Gfx.trim("On/off key: " + k + "   (Controls > PoxPrinter)", w - 16), Theme.TEXT_DIM)).bounds(x + 8, cy + 2, w - 16, 12);
		cy += 14;
		root.add(new Panel.Text(Gfx.trim("Left out: signs, banners, heads, vines", w - 16), Theme.TEXT_MUTED)).bounds(x + 8, cy + 2, w - 16, 12);
		cy += 18;
		return finish(p, x, y, w, cy);
	}

	private int interfacePanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Interface"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Tooltips", () -> Config.tooltips, v -> Config.tooltips = v, null);
		cy = sw(x, cy, w, "Sounds", () -> Config.sounds, v -> Config.sounds = v, "Sounds\nClick sounds in this menu.");
		cy = sw(x, cy, w, "Hover sounds", () -> Config.hoverSounds, v -> Config.hoverSounds = v, null);
		cy += 6;
		return finish(p, x, y, w, cy);
	}

	private int sw(int x, int cy, int w, String label, BooleanSupplier get, Consumer<Boolean> set, String tip) {
		Switch s = root.add(new Switch(label, get, v -> {
			set.accept(v);
			Config.save();
		}));
		if (tip != null) s.desc(tip);
		s.bounds(x + 4, cy, w - 8, ROW);
		return cy + ROW;
	}

	private int finish(Panel p, int x, int y, int w, int cy) {
		p.bounds(x, y, w, cy - y);
		root.children.remove(p);
		root.children.add(0, p);
		return cy;
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		Gfx.fill(g, 0, 0, width, TITLE_H, Theme.BG);
		titleBar.render(g, mx, my, delta);
		int sy = height - STATUS_H;
		Gfx.fill(g, 0, sy, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, sy, width, 1, Theme.PANEL_BORDER);
		Gfx.text(g, "PoxPrinter " + PoxPrinterClient.version() + "  -  changes are saved immediately", 8, sy + 4, Theme.TEXT_MUTED);
		Gfx.textRight(g, "Esc: close", width - 8, sy + 4, Theme.TEXT_MUTED);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (!hasPopup() && (my < TITLE_H || my >= height - STATUS_H)) return true;
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
