package dev.pox.poxhub;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxhub.ui.Button;
import dev.pox.poxhub.ui.Dialogs;
import dev.pox.poxhub.ui.Gfx;
import dev.pox.poxhub.ui.Icon;
import dev.pox.poxhub.ui.KScreen;
import dev.pox.poxhub.ui.Popup;
import dev.pox.poxhub.ui.Theme;
import dev.pox.poxhub.ui.TitleBar;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Identifier;

/**
 * The hub: one tile per installed Pox mod with its icon, version, description and buttons to open the mod and its
 * settings. When a newer version is out, the tile says so and asks once whether to download it. Downloaded mods are
 * used after the player restarts Minecraft; PoxHub never restarts the game itself.
 */
public final class HubScreen extends KScreen {
	private static final int TITLE_H = 24, STATUS_H = 16, TILE_H = 62, GAP = 8;
	/** The "download?" question comes once per game start. */
	private static boolean asked;

	private final Screen parent;
	private int scroll, contentH, cols, tileW, left, top;
	private Updates.State seen;

	public HubScreen(Screen parent) {
		super("PoxHub");
		this.parent = parent;
	}

	@Override
	protected void build() {
		List<PoxMods.Mod> mods = PoxMods.all();
		root.add(new TitleBar(Icon.APPS, "PoxHub", mods.size() == 1 ? "1 Pox mod" : mods.size() + " Pox mods")).bounds(0, 0, width, TITLE_H);
		seen = Updates.state;

		// top bar, right: update all, check, settings
		int bx = width - 4 - 20;
		root.add(new Button(Icon.GEAR, () -> client.setScreen(new SettingsScreen(this))).tip("PoxHub settings")).bounds(bx, 2, 20, 20);
		int cw = Math.max(Gfx.width("Check for updates") + 12, 60);
		bx -= 4 + cw;
		root.add(new Button("Check for updates", Updates::check).enabledWhen(() -> Updates.state != Updates.State.CHECKING && !Updates.downloading)
			.tip("Looks for newer versions of your Pox mods on GitHub.")).bounds(bx, 3, cw, 18);
		List<Updates.Update> open = Updates.open();
		if (!open.isEmpty()) {
			String l = "Update all (" + open.size() + ")";
			int uw = Gfx.width(l) + 12 + Button.LABEL_ICON + 4;
			bx -= 4 + uw;
			root.add(new Button(l, () -> ask(Updates.open())).withIcon(Icon.DOWNLOAD).style(Button.Style.ACCENT)
				.enabledWhen(() -> !Updates.downloading)).bounds(bx, 3, uw, 18);
		}

		// tiles
		int avail = width - 2 * GAP;
		cols = Math.max(1, Math.min(3, (avail + GAP) / (200 + GAP)));
		tileW = Math.min(300, (avail - (cols - 1) * GAP) / cols);
		left = (width - cols * tileW - (cols - 1) * GAP) / 2;
		top = TITLE_H + STATUS_H + 4;
		int rows = (mods.size() + cols - 1) / cols;
		contentH = rows * (TILE_H + GAP);
		int view = height - top - 4;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));
		for (int i = 0; i < mods.size(); i++) {
			PoxMods.Mod m = mods.get(i);
			int tx = left + (i % cols) * (tileW + GAP), ty = top + (i / cols) * (TILE_H + GAP) - scroll;
			int by = ty + TILE_H - 22, rx = tx + tileW - 6;
			List<Button> row = new ArrayList<>();
			if (m.hasSettings()) row.add(new Button("Settings", () -> {
				Screen s = m.settings(this);
				if (s != null) client.setScreen(s);
			}).withIcon(Icon.GEAR).tip("Settings of " + m.name));
			if (m.canOpen()) row.add(new Button("Open", () -> {
				Screen s = m.open(this);
				if (s != null) client.setScreen(s);
			}).tip("Open " + m.name));
			Updates.Update u = Updates.of(m.id);
			if (u != null && !u.downloaded) row.add(new Button("Update", () -> ask(List.of(u))).withIcon(Icon.DOWNLOAD)
				.style(Button.Style.ACCENT).enabledWhen(() -> !Updates.downloading).tip("Download " + m.name + " " + u.version));
			for (Button b : row) {
				int bw = b.preferredWidth();
				rx -= bw;
				root.add(b).bounds(rx, by, bw, 16);
				rx -= 4;
				b.visible = by >= top && by + 16 <= height - 4;
			}
		}
	}

	/** "Hey, there is an update - download it?" -> download -> "please restart". */
	private void ask(List<Updates.Update> list) {
		if (list.isEmpty()) return;
		asked = true;
		StringBuilder t = new StringBuilder(list.size() == 1 ? "A new version is out:\n" : "New versions are out:\n");
		for (Updates.Update u : list) t.append(u.mod.name).append("  ").append(u.mod.version).append(" -> ").append(u.version).append('\n');
		t.append("\nDownload now? Minecraft uses the new version").append(list.size() == 1 ? "" : "s").append(" after a restart.");
		String text = t.toString();
		Popup p = new Popup("Update available") {
			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(280, sw - 16);
				Dialogs.Label label = new Dialogs.Label(text, w - 16);
				center(sw, sh, w, 22 + label.h + 4 + 30);
				add(label).bounds(x + 8, contentY() + 2, w - 16, label.h);
				int by = y + h - 24;
				add(new Button("Later", this::close)).bounds(x + w - 8 - 80 - 4 - 60, by, 60, 18);
				add(new Button("Download", () -> {
					close();
					download(list);
				}).withIcon(Icon.DOWNLOAD).style(Button.Style.ACCENT)).bounds(x + w - 8 - 80, by, 80, 18);
			}
		};
		p.titleIcon = Icon.DOWNLOAD;
		p.onEnter = () -> {
			p.close();
			download(list);
		};
		openPopup(p);
	}

	private void download(List<Updates.Update> list) {
		Updates.download(new ArrayList<>(list), n -> {
			rebuild();
			if (n > 0) openPopup(Dialogs.message("Please restart",
				(n == 1 ? "The update is downloaded." : n + " updates are downloaded.")
					+ " Close Minecraft and start it again to use " + (n == 1 ? "it." : "them.")));
			else openPopup(Dialogs.message("Download failed", "The update could not be downloaded. Try again later.", true));
		});
	}

	@Override
	public void tick() {
		super.tick();
		if (Updates.state != seen) rebuild();
		if (!asked && Updates.state == Updates.State.DONE && !Updates.open().isEmpty() && !hasPopup()) ask(Updates.open());
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		// status line
		String msg = Updates.state == Updates.State.IDLE ? "Updates are not checked yet." : Updates.message;
		int col = Updates.state == Updates.State.FAILED ? Theme.DANGER : Updates.downloading || Updates.state == Updates.State.CHECKING ? Theme.TEXT_DIM
			: !Updates.open().isEmpty() ? Theme.CONFLICT : Updates.anyDownloaded() ? Theme.GOOD : Theme.TEXT_DIM;
		Gfx.text(g, Gfx.trim(msg, width - 16), left, TITLE_H + 4, col);
		if (!Updates.release.isEmpty()) Gfx.textRight(g, "newest release " + Updates.release, width - left, TITLE_H + 4, Theme.TEXT_MUTED);

		List<PoxMods.Mod> mods = PoxMods.all();
		g.enableScissor(0, top, width, height - 4);
		for (int i = 0; i < mods.size(); i++) {
			PoxMods.Mod m = mods.get(i);
			int tx = left + (i % cols) * (tileW + GAP), ty = top + (i / cols) * (TILE_H + GAP) - scroll;
			if (ty + TILE_H < top || ty > height) continue;
			boolean hover = mx >= tx && mx < tx + tileW && my >= ty && my < ty + TILE_H && my >= top;
			Gfx.box(g, tx, ty, tileW, TILE_H, hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
			Identifier icon = m.icon();
			if (icon != null) {
				RenderSystem.enableBlend();
				g.drawTexture(icon, tx + 7, ty + 7, 28, 28, 0, 0, m.iconW, m.iconH, m.iconW, m.iconH);
				RenderSystem.disableBlend();
			} else Gfx.icon(g, Icon.APPS, tx + 9, ty + 9, 24, Theme.TEXT, Theme.ACCENT);
			int textX = tx + 42, textW = tileW - 48;
			Updates.Update u = Updates.of(m.id);
			String ver = u == null ? m.version : u.downloaded ? m.version + " -> " + u.version + " (restart)" : m.version + " -> " + u.version;
			int verCol = u == null ? Theme.TEXT_MUTED : u.downloaded ? Theme.GOOD : Theme.CONFLICT;
			int vw = Gfx.width(ver);
			Gfx.text(g, Gfx.trim(m.name, textW - vw - 6), textX, ty + 7, Theme.WHITE);
			Gfx.textRight(g, ver, tx + tileW - 7, ty + 7, verCol);
			List<String> lines = Dialogs.wrap(m.description == null ? "" : m.description, textW);
			for (int l = 0; l < Math.min(2, lines.size()); l++) {
				String s = lines.get(l);
				if (l == 1 && lines.size() > 2) s = Gfx.trim(s + " ...", textW);
				Gfx.text(g, s, textX, ty + 19 + l * 10, Theme.TEXT_DIM);
			}
		}
		g.disableScissor();
		if (mods.isEmpty()) Gfx.textCentered(g, "No Pox mods installed.", width / 2, top + 20, Theme.TEXT_MUTED);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (super.mouseScrolled(mx, my, h, v)) return true;
		int old = scroll;
		scroll -= (int) (v * 24);
		if (scroll != old) rebuild();
		return true;
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}
}
