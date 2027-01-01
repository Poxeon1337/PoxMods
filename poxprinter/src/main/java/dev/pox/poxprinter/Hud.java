package dev.pox.poxprinter;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import dev.pox.poxprinter.core.PoxHud;
import dev.pox.poxprinter.core.PoxPanel;

/** Small panel while the printer is on: how many blocks, what it waits for. */
public final class Hud {
	private Hud() {}

	public static final String PART = "poxprinter:status";

	static void declare() {
		PoxPanel.declare(PART, "Printer", PoxPanel.row("count", "Blocks printed"), PoxPanel.row("pace", "Slower for this server"), PoxPanel.row("why", "What it waits for"));
	}

	static void render(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.hud || mc.player == null || mc.options.hudHidden) return;
		boolean sample = !Printer.on && PoxHud.isEditorOpen();
		if (!Printer.on && !sample) return;
		PoxHud.draw(g, PART, "Printer", () -> {
			PoxPanel.Builder p = PoxPanel.begin(PART, 120).accent(PoxPanel.GOOD);
			p.header("Printer", "On");
			if (p.shown("count")) p.row("count", "Printed", String.valueOf(sample ? 128 : Printer.printed));
			if (!sample && Clicks.slowed() && p.shown("pace")) p.row("pace", "Slower here", Math.round(Clicks.rate) + " / s");
			String why = sample ? "No Oak Stairs in the inventory" : Printer.waiting;
			if (why != null && p.shown("why")) p.text("why", PoxPanel.trim(why, p.inner()), Printer.lacking != null || sample ? PoxPanel.WARN : PoxPanel.TEXT_DIM);
			p.draw(g, g.getScaledWindowWidth() - p.width() - 6, g.getScaledWindowHeight() / 2);
		});
	}
}
