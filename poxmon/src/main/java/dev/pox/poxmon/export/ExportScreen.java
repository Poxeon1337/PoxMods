package dev.pox.poxmon.export;

import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.ui.KScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/**
 * Holds the export window over Cobblemon's own PC (1.27.0): the PC stays drawn behind it and comes back when the
 * window closes (the PC stays open on the server, nothing is sent).
 */
public final class ExportScreen extends KScreen {
	private final Screen parent;
	private final Exporter.Source src;
	private boolean opened;

	public ExportScreen(Screen parent, Exporter.Source src) {
		super("Export");
		this.parent = parent;
		this.src = src;
	}

	/** From Cobblemon's PC screen (PCGUI): its PC, party and the box it shows. */
	public static void open(Screen pcGui) {
		Object pc = R.call(pcGui, "getPc"), party = R.call(pcGui, "getParty");
		if (pc == null || party == null) return;
		int box = R.i(R.call(R.call(pcGui, "getStorage"), "getBox"), 0);
		MinecraftClient.getInstance().setScreen(new ExportScreen(pcGui, new Exporter.Source(pc, party, box)));
	}

	@Override
	protected void build() {
		if (opened) return;
		opened = true;
		ExportPopup p = new ExportPopup(src);
		p.onClosed = this::back;
		openPopup(p);
	}

	private void back() {
		MinecraftClient.getInstance().setScreen(parent);
	}

	@Override
	public void close() {
		back();
	}

	private boolean backdropFailed;

	@Override
	protected void drawBackdrop(DrawContext g, float delta) {
		if (!backdropFailed) {
			try {
				parent.render(g, -1, -1, delta);
				g.draw();
				return;
			} catch (Throwable t) {
				backdropFailed = true;
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: Cobblemon's PC could not be drawn behind the export window: {}", t.toString());
			}
		}
		super.drawBackdrop(g, delta);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
